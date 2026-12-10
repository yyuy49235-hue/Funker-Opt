package com.funkeropt.analysis

import com.funkeropt.core.ImageInfo
import java.util.Locale

/** Format decisions are conservative: alpha/animation are preserved or sent to manual review. */
object ImageFormatSafety {
    enum class Recommendation { KEEP_ORIGINAL, PNG, JPEG, WEBP, MANUAL_REVIEW }
    data class Decision(val recommendation: Recommendation, val reason: String)

    fun choose(fileName: String, info: ImageInfo, allowLossyOpaque: Boolean): Decision {
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (info.isAnimatedCandidate || extension == "gif") return Decision(
            Recommendation.MANUAL_REVIEW, "قد تكون الصورة متحركة؛ التحويل الحالي لا يحافظ على جميع الإطارات."
        )
        if (info.width <= 0 || info.height <= 0) return Decision(Recommendation.MANUAL_REVIEW, "أبعاد الصورة غير صالحة.")
        if (info.alpha != false) return Decision(Recommendation.PNG, "الحفاظ على الشفافية يتطلب صيغة تدعم Alpha.")
        if (!allowLossyOpaque) return Decision(Recommendation.KEEP_ORIGINAL, "التحويل الفاقد غير مسموح في الإعداد الحالي.")
        if (extension !in setOf("png", "jpg", "jpeg")) return Decision(
            Recommendation.MANUAL_REVIEW, "صيغة الصورة تحتاج محولًا مخصصًا غير متاح في هذا الإصدار."
        )
        return when (extension) {
            "jpg", "jpeg" -> Decision(Recommendation.JPEG, "الصورة معتمة وبصيغة JPEG بالفعل.")
            "webp" -> Decision(Recommendation.WEBP, "الحفاظ على WebP للصورة المعتمة.")
            else -> Decision(Recommendation.WEBP, "يمكن تجربة WebP للصورة المعتمة مع مراجعة الجودة.")
        }
    }
}
