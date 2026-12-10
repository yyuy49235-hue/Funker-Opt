package com.funkeropt.optimization

import com.funkeropt.core.ImageInfo
import com.funkeropt.learning.LocalLearningStore
import com.funkeropt.resources.ResourcePolicy

/** Produces a reviewable plan only. This class does not write or replace files. */
class OptimizationPlanner(
    private val learning: LocalLearningStore,
    private val resources: ResourcePolicy
) {
    enum class Profile { LIGHT, BALANCED, STRONG, MAXIMUM }
    enum class Action { KEEP, RESIZE, REVIEW_MANUALLY }

    data class Settings(
        val profile: Profile = Profile.BALANCED,
        val maxDimension: Int = 2048,
        val quality: Int = 88,
        val preserveAlpha: Boolean = true,
        val allowLossyForOpaqueImages: Boolean = false,
        val useLearning: Boolean = true,
        val resourceSettings: ResourcePolicy.Settings = ResourcePolicy.Settings()
    )

    data class ItemPlan(
        val path: String,
        val action: Action,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val targetWidth: Int,
        val targetHeight: Int,
        val quality: Int,
        val reason: String,
        val confidence: LocalLearningStore.Confidence
    )

    data class Plan(
        val modName: String,
        val items: List<ItemPlan>,
        val estimatedSourcePixels: Long,
        val plannedPixels: Long,
        val manualReviewCount: Int,
        val keepCount: Int
    )

    fun build(modName: String, images: Map<String, ImageInfo>, settings: Settings): Plan {
        val safe = settings.copy(
            maxDimension = settings.maxDimension.coerceIn(64, 8192),
            quality = settings.quality.coerceIn(1, 100)
        )
        val resourceSnapshot = resources.snapshot(safe.resourceSettings)
        val items = images.map { (path, image) ->
            val learned = learning.recommendations(modName, if (image.alpha != false) "alpha" else "opaque")
            val rec = if (safe.useLearning && learned.sampleCount > 0) learned else
                LocalLearningStore.Recommendation(suggestedQuality = safe.quality, medianOutputRatio = null,
                    sampleCount = 0, successfulCount = 0, failureCount = 0,
                    confidence = LocalLearningStore.Confidence.LOW)
            val cap = when (safe.profile) {
                Profile.LIGHT -> minOf(safe.maxDimension, 3072)
                Profile.BALANCED -> minOf(safe.maxDimension, 2048)
                Profile.STRONG -> minOf(safe.maxDimension, 1280)
                Profile.MAXIMUM -> minOf(safe.maxDimension, 768)
            }
            val ratio = minOf(1.0, cap.toDouble() / image.longestSide.coerceAtLeast(1))
            val targetW = (image.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (image.height * ratio).toInt().coerceAtLeast(1)
            val extension = path.substringAfterLast('.', "").lowercase()
            val unsupportedFormat = extension !in setOf("png", "jpg", "jpeg")
            val risky = image.isAnimatedCandidate || unsupportedFormat || image.width <= 0 || image.height <= 0 ||
                image.alpha == null || (image.alpha != false && !safe.preserveAlpha)
            val shouldResize = ratio < 1.0
            val estimatedWorkingBytes = resources.estimateBitmapBytes(image.width, image.height) * 2L
            val memoryAllowsDecode = !resourceSnapshot.deviceLowMemory &&
                estimatedWorkingBytes <= resourceSnapshot.safeWorkingSetBytes
            val action = when {
                risky -> Action.REVIEW_MANUALLY
                shouldResize && memoryAllowsDecode -> Action.RESIZE
                shouldResize -> Action.REVIEW_MANUALLY
                else -> Action.KEEP
            }
            ItemPlan(
                path, action, image.width, image.height,
                if (action == Action.RESIZE) targetW else image.width,
                if (action == Action.RESIZE) targetH else image.height,
                minOf(safe.quality, rec.suggestedQuality),
                when {
                    risky -> if (unsupportedFormat) "صيغة الصورة غير مدعومة للتحويل الآلي الآمن حاليًا" else "نوع الصورة أو إعدادات الشفافية تحتاج مراجعة يدوية"
                    action == Action.RESIZE -> "الأبعاد تتجاوز الحد المحدد؛ تم اقتراح تصغير متناسب"
                    shouldResize -> "تم تأجيل الصورة لتجنب تجاوز ميزانية الذاكرة"
                    else -> "الأبعاد ضمن الحد الحالي"
                }, rec.confidence
            )
        }
        return Plan(
            modName, items,
            images.values.sumOf { it.pixelCount },
            items.sumOf { it.targetWidth.toLong() * it.targetHeight },
            items.count { it.action == Action.REVIEW_MANUALLY },
            items.count { it.action == Action.KEEP }
        )
    }
}
