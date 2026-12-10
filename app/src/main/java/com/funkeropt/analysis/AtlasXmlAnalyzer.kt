package com.funkeropt.analysis

import android.content.ContentResolver
import android.net.Uri
import android.util.Xml
import com.funkeropt.core.AtlasFrame
import com.funkeropt.core.AtlasInfo
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.Locale

/** Defensive parser for Psych Engine / Sparrow-style XML atlases. */
class AtlasXmlAnalyzer(private val resolver: ContentResolver) {
    fun analyze(relativePath: String, uri: Uri, imageWidth: Int? = null, imageHeight: Int? = null): AtlasInfo {
        val frames = ArrayList<AtlasFrame>()
        val malformed = ArrayList<String>()
        val names = HashSet<String>()
        val duplicates = LinkedHashSet<String>()
        val bounds = ArrayList<String>()
        resolver.openInputStream(uri)?.use { input -> parse(input, frames, malformed, names, duplicates) }
            ?: throw IllegalStateException("تعذر فتح XML: $relativePath")

        if (imageWidth != null && imageHeight != null) {
            for (frame in frames) {
                val x = frame.x ?: continue
                val y = frame.y ?: continue
                val w = frame.width ?: continue
                val h = frame.height ?: continue
                if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > imageWidth + 1 || y + h > imageHeight + 1) {
                    bounds += "${frame.name}: ${format(x)},${format(y)} ${format(w)}×${format(h)} خارج أبعاد الصورة ${imageWidth}×${imageHeight}"
                }
            }
        }
        return AtlasInfo(relativePath, frames, malformed.size, duplicates.toList(), bounds)
    }

    private fun parse(
        input: InputStream,
        frames: MutableList<AtlasFrame>,
        malformed: MutableList<String>,
        names: MutableSet<String>,
        duplicates: MutableSet<String>
    ) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        parser.setInput(input, "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.equals("SubTexture", true)) {
                val name = parser.getAttributeValue(null, "name")
                    ?: parser.getAttributeValue(null, "n")
                if (name.isNullOrBlank()) {
                    malformed += "frame without name"
                } else {
                    if (!names.add(name.lowercase(Locale.ROOT))) duplicates += name
                    val x = number(parser, "x")
                    val y = number(parser, "y")
                    val width = number(parser, "width") ?: number(parser, "w")
                    val height = number(parser, "height") ?: number(parser, "h")
                    if (x == null || y == null || width == null || height == null) malformed += name
                    frames += AtlasFrame(
                        name = name,
                        x = x,
                        y = y,
                        width = width,
                        height = height,
                        frameX = number(parser, "frameX"),
                        frameY = number(parser, "frameY"),
                        frameWidth = number(parser, "frameWidth"),
                        frameHeight = number(parser, "frameHeight"),
                        rotated = parser.getAttributeValue(null, "rotated")?.toBooleanStrictOrNull()
                    )
                }
            }
            event = parser.next()
        }
    }

    private fun number(parser: XmlPullParser, key: String): Double? =
        parser.getAttributeValue(null, key)?.toDoubleOrNull()?.takeIf { it.isFinite() }

    private fun format(value: Double): String = String.format(Locale.US, "%.1f", value)
}
