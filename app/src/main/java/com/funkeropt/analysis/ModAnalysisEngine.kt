package com.funkeropt.analysis

import android.content.Context
import android.net.Uri
import com.funkeropt.core.AnalysisWarning
import com.funkeropt.core.AssetKind
import com.funkeropt.core.ModAnalysisReport
import com.funkeropt.core.ModIdentity
import com.funkeropt.core.ScanLimits
import com.funkeropt.core.Severity
import com.funkeropt.scan.ModScanner

/** Coordinates the read-only analysis pipeline. Every stage reports partial failures instead of hiding them. */
class ModAnalysisEngine(
    private val context: Context,
    private val limits: ScanLimits = ScanLimits()
) {
    fun analyze(treeUri: Uri, onProgress: ((String, Int) -> Unit)? = null): ModAnalysisReport {
            val started = System.currentTimeMillis()
            val warnings = ArrayList<AnalysisWarning>()
            val scan = ModScanner(context, limits).scan(treeUri) { count, path ->
                onProgress?.invoke("فحص المجلدات", count)
            }
            scan.warnings.forEach { warnings += AnalysisWarning("SCAN_WARNING", null, it, Severity.WARNING) }
            val files = scan.entries.filterNot { it.isDirectory }
            val resolver = context.contentResolver

            val imageReader = ImageMetadataReader(resolver)
            val images = LinkedHashMap<String, com.funkeropt.core.ImageInfo>()
            val imageEntries = files.filter { it.kind == AssetKind.IMAGE }
            imageEntries.take(25_000).forEachIndexed { index, entry ->
                runCatching { imageReader.read(entry.uri) }.onSuccess { info ->
                    if (info != null) images[entry.relativePath] = info
                    else warnings += AnalysisWarning("IMAGE_HEADER_UNREADABLE", entry.relativePath, "تعذر قراءة أبعاد الصورة", Severity.WARNING)
                }.onFailure { error ->
                    warnings += AnalysisWarning("IMAGE_READ_ERROR", entry.relativePath, error.message ?: "خطأ قراءة", Severity.WARNING)
                }
                if (index % 25 == 0) onProgress?.invoke("تحليل أبعاد الصور", index + 1)
            }
            if (imageEntries.size > 25_000) warnings += AnalysisWarning(
                "IMAGE_ANALYSIS_LIMIT", null, "تم تحليل أول 25000 صورة فقط لتحديد استهلاك الموارد.", Severity.WARNING
            )

            val atlasMatches = AtlasImageMatcher().match(files)
            atlasMatches.ambiguousXml.forEach { path -> warnings += AnalysisWarning(
                "ATLAS_IMAGE_AMBIGUOUS", path, "يوجد أكثر من ملف صورة محتمل لهذا الـAtlas؛ لم يتم اختيار صورة بالتخمين.", Severity.WARNING
            ) }
            atlasMatches.missingXml.forEach { path -> warnings += AnalysisWarning(
                "ATLAS_IMAGE_MISSING", path, "لم يتم العثور على صورة شقيقة مطابقة لاسم ملف XML.", Severity.INFO
            ) }
            val imageByPath = files.associateBy { it.relativePath }
            val imageForAtlas = atlasMatches.matches.associate { it.xmlPath to it.imagePath }
            val atlasReader = AtlasXmlAnalyzer(resolver)
            val atlases = LinkedHashMap<String, com.funkeropt.core.AtlasInfo>()
            files.filter { it.kind == AssetKind.ATLAS_XML }.forEach { entry ->
                if (entry.sizeBytes > 8L * 1024 * 1024) {
                    warnings += AnalysisWarning("ATLAS_TOO_LARGE", entry.relativePath,
                        "تم تخطي XML أكبر من 8 MiB لحماية الذاكرة.", Severity.WARNING)
                    return@forEach
                }
                runCatching {
                    val imagePath = imageForAtlas[entry.relativePath]
                    val image = imagePath?.let { imageByPath[it] }
                    val size = image?.let { images[it.relativePath] }
                    atlasReader.analyze(entry.relativePath, entry.uri, size?.width, size?.height)
                }.onSuccess { atlas ->
                    atlases[entry.relativePath] = atlas
                    if (atlas.malformedFrames > 0) warnings += AnalysisWarning(
                        "ATLAS_MALFORMED_FRAMES", entry.relativePath,
                        "يوجد ${atlas.malformedFrames} إطار ببيانات ناقصة", Severity.WARNING
                    )
                    atlas.duplicateFrameNames.forEach { name -> warnings += AnalysisWarning(
                        "ATLAS_DUPLICATE_FRAME", entry.relativePath, "اسم إطار مكرر: $name", Severity.WARNING
                    ) }
                    atlas.boundsWarnings.forEach { detail -> warnings += AnalysisWarning(
                        "ATLAS_OUT_OF_BOUNDS", entry.relativePath, detail, Severity.WARNING
                    ) }
                }.onFailure { error -> warnings += AnalysisWarning(
                    "ATLAS_PARSE_ERROR", entry.relativePath, error.message ?: "تعذر تحليل XML", Severity.WARNING
                ) }
            }

            onProgress?.invoke("البحث عن الملفات المتطابقة", 0)
            val duplicateResult = DuplicateDetector(resolver, limits.maxHashes, limits.maxTotalBytesForHashing).find(files)
            if (duplicateResult.skippedFiles > 0) warnings += AnalysisWarning(
                "HASH_LIMIT_OR_ERROR", null,
                "تم تخطي ${duplicateResult.skippedFiles} ملف أثناء مقارنة التطابق لتطبيق حدود الذاكرة والقراءة.",
                Severity.INFO
            )

            onProgress?.invoke("تحليل مراجع الملفات", 0)
            val referenceResult = TextReferenceAnalyzer(
                resolver, limits.maxFileBytesForTextAnalysis, limits.maxReferencesPerFile
            ).analyze(files)
            if (referenceResult.unreadable > 0) warnings += AnalysisWarning(
                "TEXT_READ_ERRORS", null, "تعذر قراءة ${referenceResult.unreadable} ملف نصي.", Severity.INFO
            )
            if (referenceResult.budgetExhausted) warnings += AnalysisWarning(
                "TEXT_SCAN_BUDGET", null,
                "توقف البحث النصي عند ميزانية 64 MiB؛ نتائج المراجع قد تكون جزئية.", Severity.INFO
            )

            val completed = System.currentTimeMillis()
        val baseReport = ModAnalysisReport(
            identity = ModIdentity(scan.rootName, treeUri),
            startedAtEpochMs = started,
            completedAtEpochMs = completed,
            entries = scan.entries,
            images = images,
            atlases = atlases,
            duplicates = duplicateResult.groups,
            references = referenceResult.findings,
            warnings = warnings,
            truncated = scan.truncated,
            bytesInspected = duplicateResult.bytesHashed,
            filesInspected = files.size
        )
        val insights = AnalysisInsights().generate(baseReport)
        val insightWarnings = insights.map { insight ->
            AnalysisWarning("INSIGHT_${insight.code}", null, "${insight.title}: ${insight.explanation}",
                when (insight.priority) {
                    AnalysisInsights.Priority.HIGH -> Severity.WARNING
                    AnalysisInsights.Priority.MEDIUM -> Severity.INFO
                    AnalysisInsights.Priority.LOW -> Severity.INFO
                })
        }
        return baseReport.copy(warnings = baseReport.warnings + insightWarnings)
    }
}
