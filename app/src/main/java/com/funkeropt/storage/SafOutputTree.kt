package com.funkeropt.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.util.Locale

/** Creates a separate output tree and never overwrites an existing document. */
class SafOutputTree(context: Context, outputTreeUri: Uri) {
    private val root = DocumentFile.fromTreeUri(context, outputTreeUri)
        ?: throw IllegalStateException("مجلد الإخراج غير متاح")

    init { require(root.exists() && root.isDirectory) { "اختار مجلد إخراج صالح" } }

    fun ensureDirectory(relativePath: String): DocumentFile {
        var current = root
        val parts = relativePath.replace('\\', '/').split('/').filter { it.isNotBlank() }
        for (part in parts) {
            require(part != "." && part != ".." && !part.contains(':')) { "مسار غير آمن" }
            val existing = current.findFile(part)
            current = when {
                existing?.isDirectory == true -> existing
                existing != null -> throw IllegalStateException("يوجد ملف بنفس اسم مجلد الإخراج: $part")
                else -> current.createDirectory(part)
                    ?: throw IllegalStateException("تعذر إنشاء مجلد الإخراج: $part")
            }
        }
        return current
    }

    /** Checks every destination before a batch starts, so SAF name de-duplication cannot break asset references. */
    fun ensurePathsAvailable(relativePaths: Collection<String>) {
        val normalized = relativePaths.map { normalizeRelativePath(it) }
        val duplicates = normalized.groupBy { it.lowercase(Locale.ROOT) }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "توجد مسارات إخراج متكررة داخل الخطة: ${duplicates.take(5).joinToString()}" }
        normalized.forEach { path ->
            var current = root
            val parts = path.split('/')
            for (index in parts.indices) {
                val existing = current.findFile(parts[index])
                if (existing == null) break
                if (index == parts.lastIndex) {
                    throw IllegalStateException("ملف موجود مسبقًا في مجلد الإخراج؛ اختار مجلدًا فارغًا أو مختلفًا: $path")
                }
                if (!existing.isDirectory) {
                    throw IllegalStateException("يوجد ملف يعترض مسار الإخراج: ${parts.take(index + 1).joinToString("/")}")
                }
                current = existing
            }
        }
    }

    fun createFile(relativePath: String, mimeType: String): DocumentFile {
        val normalized = normalizeRelativePath(relativePath)
        val parentPath = normalized.substringBeforeLast('/', "")
        val fileName = normalized.substringAfterLast('/')
        val parent = ensureDirectory(parentPath)
        require(parent.findFile(fileName) == null) {
            "ملف موجود مسبقًا في مجلد الإخراج: $normalized"
        }
        return parent.createFile(mimeType, fileName)
            ?: throw IllegalStateException("تعذر إنشاء ملف الإخراج: $fileName")
    }

    private fun normalizeRelativePath(relativePath: String): String {
        val normalized = relativePath.replace('\\', '/').trim('/')
        require(normalized.isNotBlank() && normalized.split('/').none { it == ".." || it == "." || it.isBlank() }) {
            "مسار إخراج غير صالح"
        }
        require(normalized.split('/').none { it.contains(':') || it.contains('\u0000') }) {
            "اسم مسار إخراج غير آمن"
        }
        return normalized
    }

    fun rootName(): String = root.name ?: "Output"

    fun mimeForExtension(extension: String): String = when (extension.lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "xml" -> "application/xml"
        "json" -> "application/json"
        "lua", "txt", "ini" -> "text/plain"
        "ogg" -> "audio/ogg"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "mp4" -> "video/mp4"
        else -> "application/octet-stream"
    }
}
