package com.funkeropt.storage

import android.content.Context
import android.content.ContentResolver
import android.net.Uri
import com.funkeropt.core.ModEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Creates a verified copy of selected source files in a separately selected SAF destination. */
class BackupManager(private val context: Context) {
    data class Item(val sourcePath: String, val backupPath: String, val bytes: Long, val sha256: String)
    data class Result(val items: List<Item>, val failures: List<String>, val finishedAt: Long) {
        val verified: Boolean get() = failures.isEmpty() && items.isNotEmpty()
    }

    fun backup(entries: List<ModEntry>, backupTreeUri: Uri, onProgress: ((Int, Int) -> Unit)? = null): Result {
        val resolver = context.contentResolver
        val destination = SafOutputTree(context, backupTreeUri)
        val items = ArrayList<Item>()
        val failures = ArrayList<String>()
        val sourceFiles = entries.filterNot { it.isDirectory }
        sourceFiles.forEachIndexed { index, entry ->
            onProgress?.invoke(index + 1, sourceFiles.size)
            runCatching {
                val target = destination.createFile(entry.relativePath, destination.mimeForExtension(entry.extension))
                val sourceHash = MessageDigest.getInstance("SHA-256")
                var bytes = 0L
                val buffer = ByteArray(64 * 1024)
                val input = resolver.openInputStream(entry.uri) ?: error("تعذر فتح المصدر")
                val output = resolver.openOutputStream(target.uri, "wt") ?: error("تعذر فتح وجهة النسخ")
                input.use { src -> output.use { dst ->
                    while (true) {
                        val count = src.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        sourceHash.update(buffer, 0, count)
                        dst.write(buffer, 0, count)
                        bytes += count
                    }
                    dst.flush()
                } }
                val sourceDigest = sourceHash.digest().toHex()
                val backupHash = MessageDigest.getInstance("SHA-256")
                var backupBytes = 0L
                resolver.openInputStream(target.uri)?.use { verify ->
                    while (true) {
                        val count = verify.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        backupHash.update(buffer, 0, count)
                        backupBytes += count
                    }
                } ?: error("تعذر إعادة قراءة النسخة للتحقق")
                check(sourceDigest == backupHash.digest().toHex() && bytes == backupBytes) {
                    "فشل التحقق من النسخة الاحتياطية"
                }
                Item(entry.relativePath, entry.relativePath, bytes, sourceDigest)
            }.onSuccess { items.add(it) }.onFailure { failures += "${entry.relativePath}: ${it.message ?: it.javaClass.simpleName}" }
        }
        writeManifest(resolver, destination, items, failures)
        return Result(items, failures, System.currentTimeMillis())
    }

    private fun writeManifest(resolver: ContentResolver, destination: SafOutputTree, items: List<Item>, failures: List<String>) {
        val manifest = JSONObject().apply {
            put("format", "Funker-Opt backup manifest v1")
            put("created_at", System.currentTimeMillis())
            put("verified", failures.isEmpty())
            put("items", JSONArray().apply {
                items.forEach { item -> put(JSONObject().apply {
                    put("source", item.sourcePath); put("backup", item.backupPath)
                    put("bytes", item.bytes); put("sha256", item.sha256)
                }) }
            })
            put("failures", JSONArray(failures))
        }
        val doc = destination.createFile("backup-manifest.json", "application/json")
        resolver.openOutputStream(doc.uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(manifest.toString(2)) }
            ?: throw IllegalStateException("تعذر حفظ بيان النسخة الاحتياطية")
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
