package com.funkeropt.learning

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Local outcome memory for the recommendation engine. Data stays in app-private preferences.
 * It records settings and outcomes, not source image/script bytes.
 */
class LocalLearningStore(context: Context) {
    private val prefs = context.getSharedPreferences("funker_local_learning_v1", Context.MODE_PRIVATE)
    private val key = "observations"
    private val maxObservations = 5000

    data class Observation(
        val id: String,
        val modFingerprint: String,
        val assetClass: String,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val targetWidth: Int,
        val targetHeight: Int,
        val quality: Int,
        val format: String,
        val inputBytes: Long,
        val outputBytes: Long,
        val durationMs: Long,
        val outcome: Outcome,
        val timestamp: Long
    )

    enum class Outcome { SUCCESS, REJECTED, FAILED, ROLLED_BACK }

    @Synchronized fun record(value: Observation) {
        val all = read().toMutableList()
        all.add(value)
        val array = JSONArray()
        all.takeLast(maxObservations).forEach { array.put(it.toJson()) }
        prefs.edit().putString(key, array.toString()).apply()
    }

    fun newObservation(
        modName: String, assetClass: String, sourceWidth: Int, sourceHeight: Int,
        targetWidth: Int, targetHeight: Int, quality: Int, format: String,
        inputBytes: Long, outputBytes: Long, durationMs: Long, outcome: Outcome
    ) = Observation(
        id = UUID.randomUUID().toString(),
        modFingerprint = fingerprint(modName), assetClass = assetClass.lowercase(Locale.ROOT),
        sourceWidth = sourceWidth, sourceHeight = sourceHeight,
        targetWidth = targetWidth, targetHeight = targetHeight, quality = quality.coerceIn(1, 100),
        format = format.lowercase(Locale.ROOT), inputBytes = inputBytes.coerceAtLeast(0),
        outputBytes = outputBytes.coerceAtLeast(0), durationMs = durationMs.coerceAtLeast(0),
        outcome = outcome, timestamp = System.currentTimeMillis()
    )

    fun recommendations(modName: String, assetClass: String): Recommendation {
        val relevant = read().filter {
            it.modFingerprint == fingerprint(modName) && it.assetClass == assetClass.lowercase(Locale.ROOT)
        }
        val successful = relevant.filter { it.outcome == Outcome.SUCCESS }
        val failed = relevant.count { it.outcome == Outcome.FAILED || it.outcome == Outcome.ROLLED_BACK }
        val quality = if (successful.isEmpty()) 82 else successful.map { it.quality }.sorted()[successful.size / 2]
        val ratios = successful.mapNotNull {
            if (it.inputBytes > 0) it.outputBytes.toDouble() / it.inputBytes else null
        }.sorted()
        val medianRatio = ratios.getOrNull(ratios.size / 2)
        return Recommendation(
            suggestedQuality = quality,
            medianOutputRatio = medianRatio,
            sampleCount = relevant.size,
            successfulCount = successful.size,
            failureCount = failed,
            confidence = when {
                relevant.size >= 30 -> Confidence.HIGH
                relevant.size >= 8 -> Confidence.MEDIUM
                else -> Confidence.LOW
            }
        )
    }

    fun read(): List<Observation> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                runCatching {
                    Observation(
                        o.getString("id"), o.getString("mod_fingerprint"), o.getString("asset_class"),
                        o.getInt("source_width"), o.getInt("source_height"), o.getInt("target_width"),
                        o.getInt("target_height"), o.getInt("quality"), o.getString("format"),
                        o.getLong("input_bytes"), o.getLong("output_bytes"), o.getLong("duration_ms"),
                        Outcome.valueOf(o.getString("outcome")), o.getLong("timestamp")
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    /** Intentionally no reset method: user-approved app cleanup must preserve learning data. */
    private fun fingerprint(name: String): String = name.trim().lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9_-]"), "_").take(100)

    private fun Observation.toJson() = JSONObject().apply {
        put("id", id); put("mod_fingerprint", modFingerprint); put("asset_class", assetClass)
        put("source_width", sourceWidth); put("source_height", sourceHeight)
        put("target_width", targetWidth); put("target_height", targetHeight)
        put("quality", quality); put("format", format); put("input_bytes", inputBytes)
        put("output_bytes", outputBytes); put("duration_ms", durationMs)
        put("outcome", outcome.name); put("timestamp", timestamp)
    }

    data class Recommendation(
        val suggestedQuality: Int,
        val medianOutputRatio: Double?,
        val sampleCount: Int,
        val successfulCount: Int,
        val failureCount: Int,
        val confidence: Confidence
    )
    enum class Confidence { LOW, MEDIUM, HIGH }
}
