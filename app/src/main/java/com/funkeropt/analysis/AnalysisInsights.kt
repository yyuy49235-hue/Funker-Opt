package com.funkeropt.analysis

import com.funkeropt.core.AssetKind
import com.funkeropt.core.ModEntry
import com.funkeropt.core.ModAnalysisReport
import java.util.Locale

/** Converts raw analysis evidence into conservative, explainable recommendations. */
class AnalysisInsights {
    enum class Priority { LOW, MEDIUM, HIGH }
    data class Insight(val code: String, val title: String, val explanation: String, val priority: Priority, val evidence: List<String>)
    data class Structure(
        val looksLikePsychEngineMod: Boolean,
        val foundFolders: List<String>,
        val missingCommonFolders: List<String>,
        val largestFiles: List<Pair<String, Long>>
    )

    fun inspect(entries: List<ModEntry>): Structure {
        val folders = entries.filter { it.isDirectory }.map {
            it.relativePath.substringAfterLast('/').lowercase(Locale.ROOT)
        }.toSet()
        val common = listOf("images", "data", "songs", "characters", "stages", "scripts")
        val found = common.filter { it in folders }
        val likely = "images" in folders && ("data" in folders || "songs" in folders)
        val largest = entries.asSequence().filter { !it.isDirectory }
            .sortedByDescending { it.sizeBytes }.take(20).map { it.relativePath to it.sizeBytes }.toList()
        return Structure(likely, found, common - found.toSet(), largest)
    }

    fun generate(report: ModAnalysisReport): List<Insight> {
        val insights = ArrayList<Insight>()
        val hugeImages = report.images.filterValues { it.longestSide > 4096 }
        if (hugeImages.isNotEmpty()) insights += Insight(
            "VERY_LARGE_IMAGES", "صور كبيرة جدًا",
            "هذه الصور تتجاوز 4096 بكسل في أحد الأبعاد. راجع استخدامها قبل اختيار حد تصغير مناسب.",
            Priority.HIGH, hugeImages.keys.take(20)
        )
        val highMemory = report.images.filterValues { it.estimatedDecodedBytes > 64L * 1024 * 1024 }
        if (highMemory.isNotEmpty()) insights += Insight(
            "HIGH_DECODE_MEMORY", "استهلاك ذاكرة مرتفع عند فك الصور",
            "تقدير الذاكرة لصورة واحدة يتجاوز 64 MiB عند فكها إلى RGBA؛ هذا تقدير وليس قياسًا فعليًا.",
            Priority.HIGH, highMemory.map { "${it.key}: ${it.value.estimatedDecodedBytes} bytes" }.take(20)
        )
        if (report.duplicates.isNotEmpty()) insights += Insight(
            "EXACT_DUPLICATES", "ملفات متطابقة بايتًا ببايت",
            "تم العثور على مجموعات لها SHA-256 متطابق وحجم متطابق. لا تحذفها تلقائيًا؛ قد تكون المسارات المختلفة مطلوبة.",
            Priority.MEDIUM, report.duplicates.take(20).map { it.paths.joinToString(" ↔ ") }
        )
        val badAtlases = report.atlases.filterValues { it.malformedFrames > 0 || it.boundsWarnings.isNotEmpty() || it.duplicateFrameNames.isNotEmpty() }
        if (badAtlases.isNotEmpty()) insights += Insight(
            "ATLAS_REVIEW", "ملفات Atlas تحتاج مراجعة",
            "بعض بيانات الإطارات ناقصة أو مكررة أو خارج أبعاد الصورة المرتبطة. لا تُعدّل هذه الملفات آليًا قبل التحقق.",
            Priority.HIGH, badAtlases.keys.take(30)
        )
        val bigAudio = report.files.filter { it.kind == AssetKind.AUDIO && it.sizeBytes > 20L * 1024 * 1024 }
        if (bigAudio.isNotEmpty()) insights += Insight(
            "LARGE_AUDIO", "ملفات صوت كبيرة",
            "تم رصد ملفات صوت أكبر من 20 MiB. هذا الإصدار لا يعيد ترميز الصوت؛ المعلومات للمراجعة فقط.",
            Priority.LOW, bigAudio.map { "${it.relativePath}: ${it.sizeBytes} bytes" }.take(20)
        )
        if (report.truncated) insights += Insight(
            "SCAN_TRUNCATED", "التحليل غير مكتمل",
            "تم بلوغ حد الأمان للفحص. لا تستخدم هذه النتيجة لبناء خطة تحسين شاملة قبل إعادة الفحص بحد مناسب.",
            Priority.HIGH, emptyList()
        )
        return insights
    }
}
