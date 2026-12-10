package com.funkeropt.optimization

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.funkeropt.core.AssetKind
import com.funkeropt.core.ModAnalysisReport
import com.funkeropt.storage.SafOutputTree
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Builds a derivative copy in a separately selected output tree. The source mod is read-only.
 * Current executor supports safe image downscaling and paired atlas-coordinate correction.
 */
class OptimizationExecutor(private val context: Context) {
    data class FileResult(val sourcePath: String, val outputPath: String?, val status: Status, val note: String)
    enum class Status { COPIED, RESIZED, ATLAS_SCALED, SKIPPED, FAILED }
    data class Result(val files: List<FileResult>, val outputBytes: Long, val failures: Int, val completedAt: Long)

    fun execute(
        report: ModAnalysisReport,
        plan: OptimizationPlanner.Plan,
        outputTreeUri: Uri,
        onProgress: ((Int, Int, String) -> Unit)? = null
    ): Result {
        require(!report.truncated) { "الفحص جزئي؛ أعد التحليل قبل تنفيذ التحسين" }
        require(plan.modName == report.identity.displayName) { "خطة التحسين لا تخص هذا المود" }
        val validation = OptimizationPlanValidator().validate(report, plan)
        require(validation.allowed) { validation.blockers.joinToString("\n") }
        val separateTree = runCatching {
            if (report.identity.treeUri.authority != outputTreeUri.authority) true else {
                val sourceId = DocumentsContract.getTreeDocumentId(report.identity.treeUri).trimEnd('/')
                val outputId = DocumentsContract.getTreeDocumentId(outputTreeUri).trimEnd('/')
                sourceId != outputId && !sourceId.startsWith("$outputId/") && !outputId.startsWith("$sourceId/")
            }
        }.getOrDefault(report.identity.treeUri != outputTreeUri)
        require(separateTree) { "مجلد الإخراج يجب أن يكون منفصلًا عن المود الأصلي ومجلداته الأب/الفرعية" }
        val resolver = context.contentResolver
        val learningStore = com.funkeropt.learning.LocalLearningStore(context)
        val output = SafOutputTree(context, outputTreeUri)
        val planByPath = plan.items.associateBy { it.path }
        // Preserve every source-relative path; changing extensions can invalidate explicit Lua/JSON references.
        val plannedOutputPaths = report.files.map { it.relativePath }
        output.ensurePathsAvailable(plannedOutputPaths)
        val scaleByImage = plan.items.filter { it.action == OptimizationPlanner.Action.RESIZE }.associate { item ->
            item.path to (item.targetWidth.toDouble() / item.sourceWidth to item.targetHeight.toDouble() / item.sourceHeight)
        }
        val xmlScale = HashMap<String, Pair<Double, Double>>()
        val matchedAtlases = com.funkeropt.analysis.AtlasImageMatcher().match(report.files)
        for (match in matchedAtlases.matches) {
            val scale = scaleByImage[match.imagePath] ?: continue
            xmlScale[match.xmlPath.lowercase(Locale.ROOT)] = scale
        }

        val results = ArrayList<FileResult>(report.files.size)
        var totalBytes = 0L
        var index = 0
        val files = report.files
        for (entry in files) {
            index++
            onProgress?.invoke(index, files.size, entry.relativePath)
            val outputFile = runCatching {
                val ext = entry.extension.lowercase(Locale.ROOT)
                val planItem = planByPath[entry.relativePath]
                when {
                    entry.kind == AssetKind.IMAGE && planItem?.action == OptimizationPlanner.Action.RESIZE -> {
                        val imageInfo = report.images[entry.relativePath]
                            ?: throw IllegalStateException("بيانات أبعاد الصورة غير موجودة")
                        check(com.funkeropt.resources.ResourcePolicy(context).canDecode(
                            imageInfo.width, imageInfo.height, com.funkeropt.resources.ResourcePolicy.Settings()
                        )) { "تم تأجيل الصورة لحماية ذاكرة الجهاز" }
                        val format = when {
                            imageInfo.alpha != false -> ImageTransformEngine.OutputFormat.PNG
                            ext in setOf("jpg", "jpeg") -> ImageTransformEngine.OutputFormat.JPEG
                            ext == "webp" -> ImageTransformEngine.OutputFormat.WEBP
                            else -> ImageTransformEngine.OutputFormat.PNG
                        }
                        // Keep the original extension and relative path so explicit mod references remain valid.
                        val outputExt = ext
                        val outputPath = entry.relativePath
                        val doc = output.createFile(outputPath, output.mimeForExtension(outputExt))
                        val result = try {
                            resolver.openOutputStream(doc.uri, "wt")?.use { stream ->
                                ImageTransformEngine(resolver).transform(
                                    ImageTransformEngine.Request(
                                        entry.uri, planItem.targetWidth, planItem.targetHeight,
                                        planItem.quality, format, imageInfo.alpha != false
                                    ), stream
                                )
                            } ?: throw IllegalStateException("تعذر إنشاء ملف الإخراج")
                        } catch (error: Exception) {
                            doc.delete()
                            throw error
                        }
                        val writtenBytes = doc.length().coerceAtLeast(0)
                        totalBytes += writtenBytes
                        learningStore.record(learningStore.newObservation(
                            modName = report.identity.displayName,
                            assetClass = if (imageInfo.alpha != false) "alpha" else "opaque",
                            sourceWidth = result.sourceWidth, sourceHeight = result.sourceHeight,
                            targetWidth = result.outputWidth, targetHeight = result.outputHeight,
                            quality = planItem.quality, format = result.format.name,
                            inputBytes = entry.sizeBytes, outputBytes = writtenBytes,
                            durationMs = result.durationMs,
                            outcome = com.funkeropt.learning.LocalLearningStore.Outcome.SUCCESS
                        ))
                        FileResult(entry.relativePath, outputPath, Status.RESIZED,
                            "${result.sourceWidth}×${result.sourceHeight} → ${result.outputWidth}×${result.outputHeight}")
                    }
                    entry.kind == AssetKind.ATLAS_XML && xmlScale.containsKey(entry.relativePath.lowercase(Locale.ROOT)) -> {
                        val (sx, sy) = xmlScale.getValue(entry.relativePath.lowercase(Locale.ROOT))
                        val doc = output.createFile(entry.relativePath, "application/xml")
                        val stats = try {
                            resolver.openInputStream(entry.uri)?.use { input ->
                                resolver.openOutputStream(doc.uri, "wt")?.use { stream ->
                                    AtlasCoordinateScaler().transform(input, stream, sx, sy)
                                }
                            } ?: throw IllegalStateException("تعذر معالجة XML")
                        } catch (error: Exception) {
                            doc.delete()
                            throw error
                        }
                        totalBytes += doc.length().coerceAtLeast(0)
                        FileResult(entry.relativePath, entry.relativePath, Status.ATLAS_SCALED,
                            "تم تصحيح ${stats.attributesScaled} قيمة في ${stats.framesSeen} إطار")
                    }
                    else -> {
                        val doc = output.createFile(entry.relativePath, output.mimeForExtension(ext))
                        val copied = try {
                            copyStream(resolver.openInputStream(entry.uri), resolver.openOutputStream(doc.uri, "wt"))
                        } catch (error: Exception) {
                            doc.delete()
                            throw error
                        }
                        totalBytes += copied
                        FileResult(entry.relativePath, entry.relativePath, Status.COPIED, "نسخة مطابقة")
                    }
                }
            }.getOrElse { error ->
                val failedPlan = planByPath[entry.relativePath]
                val imageInfo = report.images[entry.relativePath]
                if (failedPlan?.action == OptimizationPlanner.Action.RESIZE && imageInfo != null) {
                    learningStore.record(learningStore.newObservation(
                        modName = report.identity.displayName,
                        assetClass = if (imageInfo.alpha != false) "alpha" else "opaque",
                        sourceWidth = imageInfo.width, sourceHeight = imageInfo.height,
                        targetWidth = failedPlan.targetWidth, targetHeight = failedPlan.targetHeight,
                        quality = failedPlan.quality, format = entry.extension,
                        inputBytes = entry.sizeBytes, outputBytes = 0,
                        durationMs = 0,
                        outcome = com.funkeropt.learning.LocalLearningStore.Outcome.FAILED
                    ))
                }
                FileResult(entry.relativePath, null, Status.FAILED, error.message ?: error.javaClass.simpleName)
            }
            results += outputFile
        }
        return Result(results, totalBytes, results.count { it.status == Status.FAILED }, System.currentTimeMillis())
    }

    private fun copyStream(input: InputStream?, output: OutputStream?): Long {
        val source = requireNotNull(input) { "تعذر فتح ملف المصدر" }
        val destination = output ?: run {
            source.close()
            throw IllegalStateException("تعذر إنشاء ملف الإخراج")
        }
        var count = 0L
        source.use { sourceStream -> destination.use { destinationStream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = sourceStream.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                destinationStream.write(buffer, 0, read)
                count += read
            }
            destinationStream.flush()
        } }
        return count
    }

}
