package com.funkeropt.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream
import java.io.OutputStream

/** SAF-only filesystem adapter. It never resolves paths outside the granted document tree. */
class SafTreeAccess(
    private val context: Context,
    private val resolver: ContentResolver,
    private val treeUri: Uri
) {
    fun root(): DocumentFile = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IllegalStateException("تعذر فتح مجلد المود")

    fun openRead(uri: Uri): InputStream = resolver.openInputStream(uri)
        ?: throw IllegalStateException("تعذر قراءة الملف")

    fun openWrite(uri: Uri, mode: String = "wt"): OutputStream = resolver.openOutputStream(uri, mode)
        ?: throw IllegalStateException("تعذر الكتابة إلى الملف")

    fun createFile(directory: DocumentFile, mimeType: String, name: String): DocumentFile =
        directory.createFile(mimeType, name)
            ?: throw IllegalStateException("تعذر إنشاء الملف: $name")

    fun findByRelativePath(relativePath: String): DocumentFile? {
        var current = root()
        val parts = relativePath.replace('\\', '/').split('/').filter { it.isNotBlank() }
        for (part in parts) {
            if (part == "." || part == "..") return null
            current = current.findFile(part) ?: return null
        }
        return current
    }

    fun childDirectory(parent: DocumentFile, name: String): DocumentFile =
        parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name)
        ?: throw IllegalStateException("تعذر إنشاء المجلد: $name")

}
