package com.funkeropt.optimization

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.OutputStream
import kotlin.math.max

/** Creates a resized derivative. It never opens a source URI for writing. */
class ImageTransformEngine(private val resolver: ContentResolver) {
    enum class OutputFormat { PNG, JPEG, WEBP }

    data class Request(
        val source: Uri,
        val targetWidth: Int,
        val targetHeight: Int,
        val quality: Int,
        val outputFormat: OutputFormat,
        val preserveAlpha: Boolean
    )

    data class Result(
        val sourceWidth: Int,
        val sourceHeight: Int,
        val outputWidth: Int,
        val outputHeight: Int,
        val inputBytes: Long,
        val outputBytes: Long,
        val durationMs: Long,
        val format: OutputFormat
    )

    fun transform(request: Request, output: OutputStream): Result {
        require(request.targetWidth > 0 && request.targetHeight > 0)
        require(request.quality in 1..100)
        val started = System.currentTimeMillis()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(request.source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalStateException("تعذر فتح الصورة الأصلية")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "ملف الصورة غير صالح أو غير مدعوم" }
        require(request.targetWidth <= bounds.outWidth && request.targetHeight <= bounds.outHeight) {
            "محرك التصغير لا ينفذ تكبيرًا للصورة"
        }

        val sample = calculateSampleSize(bounds.outWidth, bounds.outHeight, request.targetWidth, request.targetHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = if (request.preserveAlpha) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
            inDither = true
        }
        val decoded = resolver.openInputStream(request.source)?.use { input ->
            BitmapFactory.decodeStream(BufferedInputStream(input), null, options)
        } ?: throw IllegalStateException("تعذر فك الصورة")

        decoded.useBitmap { source ->
            val scaled = if (source.width == request.targetWidth && source.height == request.targetHeight) source
            else Bitmap.createScaledBitmap(source, request.targetWidth, request.targetHeight, true)
            val ownedScaled = scaled !== source
            try {
                val format = when (request.outputFormat) {
                    OutputFormat.PNG -> Bitmap.CompressFormat.PNG
                    OutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
                    OutputFormat.WEBP -> if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                }
                val safeFormat = if (request.preserveAlpha && request.outputFormat == OutputFormat.JPEG) {
                    Bitmap.CompressFormat.PNG
                } else format
                val stream = BufferedOutputStream(output)
                check(scaled.compress(safeFormat, request.quality, stream)) { "فشل ترميز الصورة" }
                stream.flush()
                return Result(
                    bounds.outWidth, bounds.outHeight, scaled.width, scaled.height,
                    -1L, -1L, System.currentTimeMillis() - started,
                    if (request.preserveAlpha && request.outputFormat == OutputFormat.JPEG) OutputFormat.PNG else request.outputFormat
                )
            } finally {
                if (ownedScaled && !scaled.isRecycled) scaled.recycle()
            }
        }
    }

    private fun calculateSampleSize(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= targetWidth && height / (sample * 2) >= targetHeight) sample *= 2
        return max(1, sample)
    }

    private inline fun <T> Bitmap.useBitmap(block: (Bitmap) -> T): T = try { block(this) } finally {
        if (!isRecycled) recycle()
    }

}
