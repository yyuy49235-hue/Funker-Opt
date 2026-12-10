package com.funkeropt.optimization

import com.funkeropt.core.ModAnalysisReport
import java.util.Locale

/** Final preflight validation immediately before creating an output copy. */
class OptimizationPlanValidator {
    data class Validation(val allowed: Boolean, val blockers: List<String>, val warnings: List<String>)

    fun validate(report: ModAnalysisReport, plan: OptimizationPlanner.Plan): Validation {
        val blockers = ArrayList<String>()
        val warnings = ArrayList<String>()
        if (report.truncated) blockers += "الفحص غير مكتمل؛ أعد التحليل قبل التنفيذ."
        if (report.identity.displayName != plan.modName) blockers += "خطة التحسين تخص مودًا مختلفًا."
        if (plan.items.isEmpty()) blockers += "لا توجد عناصر في خطة التحسين."

        val imagePaths = report.images.keys
        val entriesByPath = report.files.associateBy { it.relativePath }
        val atlasMatches = com.funkeropt.analysis.AtlasImageMatcher().match(report.files)
        val ambiguousAtlasKeys = atlasMatches.ambiguousXml.map { atlasKey(it) }.toSet()
        val matchedAtlasByImage = atlasMatches.matches.groupBy { it.imagePath }

        for (item in plan.items) {
            if (item.path !in imagePaths) blockers += "الصورة غير موجودة في التقرير: ${item.path}"
            if (item.targetWidth <= 0 || item.targetHeight <= 0) blockers += "أبعاد هدف غير صالحة: ${item.path}"
            if (item.targetWidth > item.sourceWidth || item.targetHeight > item.sourceHeight) {
                blockers += "الخطة تحاول تكبير صورة بدل تصغيرها: ${item.path}"
            }
            if (item.action != OptimizationPlanner.Action.RESIZE) continue
            if (item.sourceWidth <= 0 || item.sourceHeight <= 0) blockers += "أبعاد المصدر غير صالحة: ${item.path}"
            val sourceEntry = entriesByPath[item.path]
            if (sourceEntry?.extension?.lowercase(Locale.ROOT) !in setOf("png", "jpg", "jpeg")) {
                blockers += "صيغة الصورة غير مدعومة للتحويل الآلي الآمن في هذا الإصدار: ${item.path}"
            }
            val relatedXml = matchedAtlasByImage[item.path].orEmpty()
            if (atlasKey(item.path) in ambiguousAtlasKeys) {
                blockers += "ارتباط XML بالصورة غير محسوم: ${item.path}"
            }
            if (relatedXml.isEmpty()) {
                blockers += "لا يوجد Atlas مرتبط يمكن تصحيح إحداثياته بأمان؛ الصورة تحتاج مراجعة يدوية: ${item.path}"
            }
            for (match in relatedXml) {
                val atlas = report.atlases[match.xmlPath]
                if (atlas == null) {
                    blockers += "تعذر تحليل Atlas المرتبط: ${match.xmlPath}"
                } else if (atlas.malformedFrames > 0 || atlas.duplicateFrameNames.isNotEmpty() || atlas.boundsWarnings.isNotEmpty()) {
                    blockers += "ملف Atlas يحتاج إصلاحًا يدويًا قبل تصغير الصورة: ${match.xmlPath}"
                }
            }
            if (item.confidence == com.funkeropt.learning.LocalLearningStore.Confidence.LOW) {
                warnings += "توصية منخفضة الثقة: ${item.path}"
            }
        }
        if (plan.manualReviewCount > 0) warnings += "يوجد ${plan.manualReviewCount} عنصر يحتاج مراجعة يدوية ولن يُصغّر تلقائيًا."
        return Validation(blockers.isEmpty(), blockers.distinct(), warnings.distinct())
    }

    private fun atlasKey(path: String): String {
        val normalized = path.replace('\\', '/').lowercase(Locale.ROOT)
        val parent = normalized.substringBeforeLast('/', "")
        val base = normalized.substringAfterLast('/').substringBeforeLast('.')
        return "$parent/$base"
    }
}
