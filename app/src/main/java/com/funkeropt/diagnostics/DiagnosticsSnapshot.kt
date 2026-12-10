package com.funkeropt.diagnostics

import android.content.Context
import android.os.Build
import android.os.Debug
import org.json.JSONObject

/** Opt-in diagnostic payload. Never collects asset bytes, image pixels, Lua source, or credentials. */
class DiagnosticsSnapshot(private val context: Context) {
    data class Event(
        val appVersion: String,
        val stage: String,
        val errorType: String,
        val errorMessage: String,
        val filePath: String?,
        val elapsedMs: Long,
        val javaHeapUsed: Long,
        val nativeHeapUsed: Long
    )

    fun create(event: Event): JSONObject = JSONObject().apply {
        put("schema_version", 1)
        put("app", "Funker-Opt")
        put("app_version", event.appVersion)
        put("android_release", Build.VERSION.RELEASE)
        put("android_sdk", Build.VERSION.SDK_INT)
        put("device_model", Build.MODEL.take(80))
        put("stage", event.stage.take(100))
        put("error_type", event.errorType.take(160))
        put("error_message", event.errorMessage.take(1000))
        put("file_path", event.filePath?.take(500))
        put("elapsed_ms", event.elapsedMs.coerceAtLeast(0))
        put("java_heap_used_bytes", event.javaHeapUsed)
        put("native_heap_used_bytes", event.nativeHeapUsed)
        put("native_heap_allocated_bytes", Debug.getNativeHeapAllocatedSize())
        put("automatic_upload", false)
        put("contains_file_contents", false)
    }

    fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")
}
