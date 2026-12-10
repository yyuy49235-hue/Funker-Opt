package com.funkeropt.reports

import android.content.ContentResolver
import android.net.Uri
import com.funkeropt.core.ModAnalysisReport
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Exports analysis metadata only. It deliberately excludes source file contents. */
class ReportExporter(private val resolver: ContentResolver) {
    fun writeJson(report: ModAnalysisReport, destination: Uri) {
        val json = toJson(report).toString(2)
        resolver.openOutputStream(destination, "wt")?.use { output ->
            OutputStreamWriter(output, StandardCharsets.UTF_8).use { it.write(json) }
        } ?: throw IllegalStateException("تعذر إنشاء تقرير JSON")
    }

    fun writeHtml(report: ModAnalysisReport, destination: Uri) {
        val html = toHtml(report)
        resolver.openOutputStream(destination, "wt")?.use { output ->
            OutputStreamWriter(output, StandardCharsets.UTF_8).use { it.write(html) }
        } ?: throw IllegalStateException("تعذر إنشاء تقرير HTML")
    }

    fun toJson(report: ModAnalysisReport): JSONObject = JSONObject().apply {
        put("schema_version", 1)
        put("application", "Funker-Opt")
        put("mod_name", report.identity.displayName)
        put("started_at_epoch_ms", report.startedAtEpochMs)
        put("completed_at_epoch_ms", report.completedAtEpochMs)
        put("duration_ms", report.durationMs)
        put("truncated", report.truncated)
        put("files_inspected", report.filesInspected)
        put("bytes_hashed", report.bytesInspected)
        put("summary", JSONObject().apply {
            put("files", report.files.size)
            put("directories", report.directories.size)
            put("images", report.count(com.funkeropt.core.AssetKind.IMAGE))
            put("atlases", report.atlases.size)
            put("json", report.count(com.funkeropt.core.AssetKind.JSON))
            put("lua", report.count(com.funkeropt.core.AssetKind.LUA))
            put("audio", report.count(com.funkeropt.core.AssetKind.AUDIO))
        })
        put("images", JSONArray().apply {
            report.images.forEach { (path, image) -> put(JSONObject().apply {
                put("path", path); put("width", image.width); put("height", image.height)
                put("mime", image.mimeType); put("alpha", image.alpha)
                put("estimated_decoded_bytes", image.estimatedDecodedBytes)
                put("animated_candidate", image.isAnimatedCandidate)
            }) }
        })
        put("atlases", JSONArray().apply {
            report.atlases.forEach { (path, atlas) -> put(JSONObject().apply {
                put("path", path); put("frame_count", atlas.frames.size)
                put("malformed_frames", atlas.malformedFrames)
                put("duplicate_names", JSONArray(atlas.duplicateFrameNames))
                put("bounds_warnings", JSONArray(atlas.boundsWarnings))
                put("frames", JSONArray().apply {
                    atlas.frames.forEach { frame -> put(JSONObject().apply {
                        put("name", frame.name); putNullable("x", frame.x); putNullable("y", frame.y)
                        putNullable("width", frame.width); putNullable("height", frame.height)
                        putNullable("frame_x", frame.frameX); putNullable("frame_y", frame.frameY)
                        putNullable("frame_width", frame.frameWidth); putNullable("frame_height", frame.frameHeight)
                        putNullable("rotated", frame.rotated)
                    }) }
                })
            }) }
        })
        put("duplicates", JSONArray().apply {
            report.duplicates.forEach { group -> put(JSONObject().apply {
                put("sha256", group.sha256); put("size_bytes", group.sizeBytes)
                put("paths", JSONArray(group.paths))
            }) }
        })
        put("references", JSONArray().apply {
            report.references.forEach { finding -> put(JSONObject().apply {
                put("target", finding.targetPath); put("referenced_by", JSONArray(finding.referencedBy))
                put("confidence", finding.confidence.name)
            }) }
        })
        put("warnings", JSONArray().apply {
            report.warnings.forEach { warning -> put(JSONObject().apply {
                put("code", warning.code); put("path", warning.path)
                put("message", warning.message); put("severity", warning.severity.name)
            }) }
        })
    }

    fun toHtml(report: ModAnalysisReport): String {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(report.completedAtEpochMs))
        val warnings = report.warnings.joinToString("") { warning ->
            "<tr><td>${escape(warning.severity.name)}</td><td>${escape(warning.path.orEmpty())}</td><td>${escape(warning.message)}</td></tr>"
        }
        val images = report.images.entries.sortedByDescending { it.value.estimatedDecodedBytes }.take(500).joinToString("") { (path, info) ->
            "<tr><td>${escape(path)}</td><td>${info.width}×${info.height}</td><td>${formatBytes(info.estimatedDecodedBytes)}</td><td>${escape(info.mimeType.orEmpty())}</td></tr>"
        }
        val duplicates = report.duplicates.joinToString("") { group ->
            "<tr><td>${formatBytes(group.sizeBytes)}</td><td>${group.paths.size}</td><td>${group.paths.joinToString("<br>") { escape(it) }}</td></tr>"
        }
        val atlases = report.atlases.entries.joinToString("") { (path, atlas) ->
            "<tr><td>${escape(path)}</td><td>${atlas.frames.size}</td><td>${atlas.malformedFrames}</td><td>${atlas.duplicateFrameNames.size}</td><td>${atlas.boundsWarnings.size}</td></tr>"
        }
        return """<!doctype html>
<html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Funker-Opt — ${escape(report.identity.displayName)}</title>
<style>body{font-family:system-ui,sans-serif;background:#10151d;color:#eaf0f6;margin:0;padding:20px;line-height:1.6}main{max-width:1100px;margin:auto}section{background:#1b232e;padding:16px;border-radius:12px;margin:14px 0;overflow:auto}h1,h2{color:#73e0b2}table{border-collapse:collapse;width:100%;font-size:14px}td,th{padding:8px;border-bottom:1px solid #3a4655;text-align:right;vertical-align:top}small,.muted{color:#a6b3c2}.stats{display:flex;gap:12px;flex-wrap:wrap}.stat{background:#263342;padding:10px 14px;border-radius:8px}</style></head><body><main>
<h1>Funker-Opt — تقرير تحليل المود</h1><p class="muted">${escape(report.identity.displayName)} · ${escape(date)} · ${report.durationMs} ms</p>
<section><h2>الملخص</h2><div class="stats"><div class="stat">الملفات: ${report.files.size}</div><div class="stat">المجلدات: ${report.directories.size}</div><div class="stat">الصور: ${report.images.size}</div><div class="stat">ملفات XML: ${report.atlases.size}</div><div class="stat">التكرارات: ${report.duplicates.size}</div><div class="stat">التحذيرات: ${report.warnings.size}</div></div><p>${if (report.truncated) "<b>تنبيه:</b> الفحص جزئي بسبب حد الأمان." else "اكتمل الفحص ضمن حدود الأمان."}</p></section>
<section><h2>تحليل الصور</h2><table><tr><th>المسار</th><th>الأبعاد</th><th>ذاكرة فك تقريبية</th><th>النوع</th></tr>$images</table></section>
<section><h2>ملفات Atlas</h2><table><tr><th>المسار</th><th>الإطارات</th><th>ناقصة</th><th>أسماء مكررة</th><th>خارج الحدود</th></tr>$atlases</table></section>
<section><h2>ملفات متطابقة</h2><table><tr><th>الحجم</th><th>العدد</th><th>المسارات</th></tr>$duplicates</table></section>
<section><h2>التحذيرات</h2><table><tr><th>الخطورة</th><th>المسار</th><th>التفاصيل</th></tr>$warnings</table></section>
<section><small>هذا التقرير يحتوي على بيانات وصفية فقط. لم يتم تضمين محتوى الصور أو Lua أو ملفات المود، ولم يتم تعديل أي ملف أثناء التحليل.</small></section>
</main></body></html>"""
    }

    private fun JSONObject.putNullable(key: String, value: Any?) { put(key, value ?: org.json.JSONObject.NULL) }
    private fun escape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
    private fun formatBytes(value: Long): String = when {
        value >= 1024L * 1024 -> String.format(Locale.US, "%.2f MB", value / 1024.0 / 1024.0)
        value >= 1024 -> String.format(Locale.US, "%.1f KB", value / 1024.0)
        else -> "$value B"
    }
}
