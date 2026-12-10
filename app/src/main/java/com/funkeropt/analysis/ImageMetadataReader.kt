package com.funkeropt.analysis

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import com.funkeropt.core.ImageInfo
import java.io.BufferedInputStream

/** Reads image headers only; it does not decode a full bitmap or alter source data. */
class ImageMetadataReader(private val resolver: ContentResolver) {
    fun read(uri: Uri): ImageInfo? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(BufferedInputStream(input), null, options)
        } ?: return null
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val mime = options.outMimeType
        val alpha = when (mime?.lowercase()) {
            "image/jpeg" -> false
            "image/png", "image/webp", "image/gif" -> true
            "image/bmp" -> null
            else -> null
        }
        val decoded = options.outWidth.toLong() * options.outHeight.toLong() * 4L
        return ImageInfo(
            width = options.outWidth,
            height = options.outHeight,
            mimeType = mime,
            alpha = alpha,
            estimatedDecodedBytes = decoded,
            isAnimatedCandidate = mime == "image/gif" || mime == "image/webp"
        )
    }
}
