package com.funkeropt.scan

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.funkeropt.core.AssetKind
import com.funkeropt.core.AssetKinds
import com.funkeropt.core.ModEntry
import com.funkeropt.core.ScanLimits
import java.util.ArrayDeque

/** Bounded, iterative scanner. Uses the Storage Access Framework and never follows filesystem paths. */
class ModScanner(private val context: Context, private val limits: ScanLimits = ScanLimits()) {
    data class Result(
        val rootName: String,
        val entries: List<ModEntry>,
        val truncated: Boolean,
        val warnings: List<String>
    )

    private data class PendingDirectory(
        val document: DocumentFile,
        val relativePath: String,
        val depth: Int
    )

    fun scan(treeUri: Uri, onProgress: ((Int, String) -> Unit)? = null): Result {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("مجلد المود غير متاح")
        check(root.exists() && root.isDirectory) { "العنصر المحدد ليس مجلدًا" }

        val entries = ArrayList<ModEntry>(minOf(limits.maxEntries, 4096))
        val warnings = ArrayList<String>()
        val queue = ArrayDeque<PendingDirectory>()
        queue.add(PendingDirectory(root, "", 0))
        var truncated = false

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current.depth >= limits.maxDepth) {
                warnings += "تم تجاوز حد العمق في: ${current.relativePath.ifBlank { root.name ?: "root" }}"
                truncated = true
                continue
            }

            val children = try {
                current.document.listFiles()
            } catch (error: SecurityException) {
                warnings += "صلاحية قراءة مجلد سُحبت: ${current.relativePath}"
                continue
            } catch (error: Exception) {
                warnings += "تعذر تعداد مجلد: ${current.relativePath} (${error.javaClass.simpleName})"
                continue
            }

            for (child in children) {
                if (entries.size >= limits.maxEntries) {
                    truncated = true
                    break
                }
                val name = child.name?.takeIf { it.isNotBlank() } ?: "<unnamed>"
                val relative = listOf(current.relativePath, name).filter { it.isNotBlank() }.joinToString("/")
                val isDirectory = child.isDirectory
                val extension = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
                val entry = ModEntry(
                    relativePath = relative,
                    name = name,
                    extension = extension,
                    kind = if (isDirectory) AssetKind.UNKNOWN else AssetKinds.fromName(name),
                    isDirectory = isDirectory,
                    sizeBytes = child.length().coerceAtLeast(0),
                    modifiedEpochMs = child.lastModified().coerceAtLeast(0),
                    uri = child.uri
                )
                entries += entry
                if (isDirectory) queue.add(PendingDirectory(child, relative, current.depth + 1))
                if (entries.size % 250 == 0) onProgress?.invoke(entries.size, relative)
            }
            if (truncated) break
        }
        onProgress?.invoke(entries.size, "اكتمل تعداد الملفات")
        return Result(root.name ?: "Mod", entries, truncated, warnings)
    }
}
