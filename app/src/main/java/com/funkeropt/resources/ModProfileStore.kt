package com.funkeropt.resources

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Persistent per-mod tuning profiles. Keys are normalized display names, never raw file paths. */
class ModProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("funker_mod_profiles_v1", Context.MODE_PRIVATE)
    private val key = "profiles"

    data class Profile(
        val maxImageDimension: Int = 2048,
        val imageQuality: Int = 88,
        val preserveAlpha: Boolean = true,
        val maxHeapPercent: Int = 35,
        val maxConcurrentTasks: Int = 1,
        val autoTune: Boolean = true,
        val updatedAt: Long = System.currentTimeMillis()
    ) {
        fun validate() = copy(
            maxImageDimension = maxImageDimension.coerceIn(64, 8192),
            imageQuality = imageQuality.coerceIn(1, 100),
            maxHeapPercent = maxHeapPercent.coerceIn(10, 70),
            maxConcurrentTasks = maxConcurrentTasks.coerceIn(1, 2)
        )
    }

    @Synchronized fun get(modName: String): Profile {
        val all = readAll()
        val o = all.optJSONObject(normalize(modName)) ?: return Profile()
        return Profile(
            maxImageDimension = o.optInt("max_image_dimension", 2048),
            imageQuality = o.optInt("image_quality", 88),
            preserveAlpha = o.optBoolean("preserve_alpha", true),
            maxHeapPercent = o.optInt("max_heap_percent", 35),
            maxConcurrentTasks = o.optInt("max_concurrent_tasks", 1),
            autoTune = o.optBoolean("auto_tune", true),
            updatedAt = o.optLong("updated_at", 0)
        ).validate()
    }

    @Synchronized fun put(modName: String, profile: Profile) {
        val all = readAll()
        val valid = profile.validate().copy(updatedAt = System.currentTimeMillis())
        val encoded = JSONObject()
        encoded.put("max_image_dimension", valid.maxImageDimension)
        encoded.put("image_quality", valid.imageQuality)
        encoded.put("preserve_alpha", valid.preserveAlpha)
        encoded.put("max_heap_percent", valid.maxHeapPercent)
        encoded.put("max_concurrent_tasks", valid.maxConcurrentTasks)
        encoded.put("auto_tune", valid.autoTune)
        encoded.put("updated_at", valid.updatedAt)
        all.put(normalize(modName), encoded)
        prefs.edit().putString(key, all.toString()).apply()
    }

    fun names(): List<String> = readAll().keys().asSequence().toList().sorted()

    private fun readAll(): JSONObject = runCatching { JSONObject(prefs.getString(key, "{}") ?: "{}") }
        .getOrDefault(JSONObject())

    private fun normalize(name: String): String = name.trim().lowercase(Locale.ROOT).take(100)
}
