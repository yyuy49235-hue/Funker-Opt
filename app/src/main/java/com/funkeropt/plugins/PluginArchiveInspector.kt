package com.funkeropt.plugins

import java.io.InputStream
import java.util.zip.ZipInputStream

/** ZIP safety inspection: path traversal, oversized entries, suspicious executable payloads. */
class PluginArchiveInspector(
    private val maxEntries: Int = 500,
    private val maxExpandedBytes: Long = 32L * 1024 * 1024,
    private val maxSingleEntryBytes: Long = 8L * 1024 * 1024
) {
    data class Inspection(
        val safeToReview: Boolean,
        val entryCount: Int,
        val expandedBytes: Long,
        val manifestFound: Boolean,
        val suspiciousFiles: List<String>,
        val blockedReasons: List<String>
    )

    fun inspect(input: InputStream): Inspection {
        var entries = 0
        var total = 0L
        var manifest = false
        val suspicious = ArrayList<String>()
        val blocked = ArrayList<String>()
        val buffer = ByteArray(16 * 1024)
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                val name = entry.name.replace('\\', '/')
                if (name.startsWith('/') || name.split('/').any { it == ".." } || name.contains(':')) {
                    blocked += "مسار غير آمن داخل الحزمة: ${name.take(160)}"
                }
                if (entries > maxEntries) {
                    blocked += "عدد الملفات يتجاوز الحد المسموح"
                    break
                }
                if (name == "plugin.json" || name == "manifest.json") manifest = true
                val lower = name.lowercase()
                if (lower.endsWith(".so") || lower.endsWith(".dex") || lower.endsWith(".jar") || lower.endsWith(".apk")) {
                    suspicious += name
                }
                var entryBytes = 0L
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    entryBytes += read
                    total += read
                    if (entryBytes > maxSingleEntryBytes || total > maxExpandedBytes) {
                        blocked += "حجم فك الضغط يتجاوز حد الأمان"
                        break
                    }
                }
                zip.closeEntry()
                if (blocked.isNotEmpty()) break
            }
        }
        if (!manifest) blocked += "ملف manifest غير موجود"
        if (suspicious.isNotEmpty()) blocked += "الحزمة تحتوي ملفات تنفيذية تحتاج مراجعة أمنية مستقلة"
        return Inspection(blocked.isEmpty(), entries, total, manifest, suspicious, blocked.distinct())
    }
}
