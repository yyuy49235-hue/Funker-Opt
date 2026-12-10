package com.funkeropt.optimization

import com.funkeropt.core.ModAnalysisReport
import java.util.Locale

/** Human-readable preview of the exact files an optimization copy would create. */
class OptimizationPreview {
    enum class Risk { LOW, REVIEW, BLOCKED }
    data class PreviewItem(
        val sourcePath: String,
        val outputPath: String,
        val action: String,
        val sourceDimensions: String?,
        val outputDimensions: String?,
        val risk: Risk,
        val explanation: String
    )
    data class Summary(
        val modName: String,
        val items: List<PreviewItem>,
        val resizedImages: Int,
        val atlasFilesAdjusted: Int,
        val unchangedFiles: Int,
        val manualReviewFiles: Int,
        val blockedFiles: Int,
        val sourceImagePixels: Long,
        val outputImagePixels: Long,
        val estimatedPixelReductionPercent: Double?,
        val sourceTreeWillBeModified: Boolean = false
    )

    fun build(report: ModAnalysisReport, plan: OptimizationPlanner.Plan): Summary {
        require(report.identity.displayName == plan.modName) { "المود لا يطابق خطة التحسين" }
        val resized = plan.items.filter { it.action == OptimizationPlanner.Action.RESIZE }
        val atlasByImage = HashMap<String, String>()
        val atlasMatches = com.funkeropt.analysis.AtlasImageMatcher().match(report.files)
        for (match in atlasMatches.matches) {
            if (report.atlases.containsKey(match.xmlPath)) atlasByImage[match.imagePath] = match.xmlPath
        }
        val preview = ArrayList<PreviewItem>()
        for (item in plan.items) {
            val info = report.images[item.path]
            val sourceDims = info?.let { "${it.width}×${it.height}" }
            val targetDims = "${item.targetWidth}×${item.targetHeight}"
            val outputPath = when {
                item.action != OptimizationPlanner.Action.RESIZE -> item.path
                else -> replaceExtension(item.path, outputExtension(item.path))
            }
            val risk = when {
                report.truncated -> Risk.BLOCKED
                item.action == OptimizationPlanner.Action.REVIEW_MANUALLY -> Risk.REVIEW
                item.action == OptimizationPlanner.Action.RESIZE && info?.isAnimatedCandidate == true -> Risk.BLOCKED
                item.action == OptimizationPlanner.Action.RESIZE && atlasByImage[item.path] == null -> Risk.REVIEW
                else -> Risk.LOW
            }
            val explanation = when (risk) {
                Risk.BLOCKED -> if (report.truncated) "التحليل غير مكتمل؛ التنفيذ ممنوع." else "هذا الملف غير مؤهل للتنفيذ الآلي."
                Risk.REVIEW -> if (item.action == OptimizationPlanner.Action.REVIEW_MANUALLY) item.reason
                    else "لم يتم العثور على XML شقيق؛ راجع طريقة تحميل الصورة قبل التصغير."
                Risk.LOW -> if (item.action == OptimizationPlanner.Action.RESIZE) "سيتم تصغير الصورة وتحديث إحداثيات XML الشقيق." else item.reason
            }
            preview += PreviewItem(
                item.path, outputPath, item.action.name, sourceDims,
                if (item.action == OptimizationPlanner.Action.RESIZE) targetDims else sourceDims,
                risk, explanation
            )
        }
        val sourcePixels = plan.estimatedSourcePixels
        val outputPixels = plan.plannedPixels
        val reduction = if (sourcePixels <= 0) null else
            ((sourcePixels - outputPixels).toDouble() * 100.0 / sourcePixels).coerceIn(-100.0, 100.0)
        return Summary(
            report.identity.displayName, preview,
            resizedImages = resized.count { item -> preview.any { it.sourcePath == item.path && it.risk != Risk.BLOCKED } },
            atlasFilesAdjusted = atlasByImage.values.distinct().size,
            unchangedFiles = plan.keepCount,
            manualReviewFiles = preview.count { it.risk == Risk.REVIEW },
            blockedFiles = preview.count { it.risk == Risk.BLOCKED },
            sourceImagePixels = sourcePixels,
            outputImagePixels = outputPixels,
            estimatedPixelReductionPercent = reduction
        )
    }

    private fun outputExtension(path: String): String =
        path.substringAfterLast('.', "").lowercase(Locale.ROOT)

    private fun replaceExtension(path: String, extension: String): String {
        val dot = path.lastIndexOf('.')
        return if (dot > path.lastIndexOf('/')) path.substring(0, dot + 1) + extension else "$path.$extension"
    }
}
