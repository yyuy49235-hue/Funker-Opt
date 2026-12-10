package com.funkeropt.optimization

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlSerializer
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Scales Sparrow-style atlas geometry into a new output file.
 * The caller must only use the exact scale ratio used for the paired image.
 */
class AtlasCoordinateScaler {
    data class Result(val attributesScaled: Int, val framesSeen: Int, val warnings: List<String>)

    private val xAttributes = setOf("x", "width", "framex", "framewidth")
    private val yAttributes = setOf("y", "height", "framey", "frameheight")

    fun transform(input: InputStream, output: OutputStream, scaleX: Double, scaleY: Double): Result {
        require(scaleX.isFinite() && scaleY.isFinite() && scaleX in 0.0..1.0 && scaleY in 0.0..1.0)
        require(scaleX > 0.0 && scaleY > 0.0)
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        parser.setInput(input, "UTF-8")
        val serializer = Xml.newSerializer()
        serializer.setOutput(output, "UTF-8")
        serializer.startDocument("UTF-8", null)
        var scaled = 0
        var frames = 0
        val warnings = ArrayList<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val namespace = parser.namespace.orEmpty()
                    val tag = parser.name
                    serializer.startTag(namespace, tag)
                    if (tag.equals("SubTexture", true)) frames++
                    for (index in 0 until parser.attributeCount) {
                        val attrNamespace = parser.getAttributeNamespace(index).orEmpty()
                        val attrName = parser.getAttributeName(index)
                        val original = parser.getAttributeValue(index)
                        val normalized = attrName.lowercase(Locale.ROOT)
                        val factor = when (normalized) {
                            in xAttributes -> scaleX
                            in yAttributes -> scaleY
                            else -> 1.0
                        }
                        val replacement = if (factor == 1.0) original else {
                            val value = original.toDoubleOrNull()
                            if (value == null || !value.isFinite()) {
                                warnings += "قيمة غير رقمية في $tag/$attrName"
                                original
                            } else {
                                scaled++
                                format(value * factor)
                            }
                        }
                        serializer.attribute(attrNamespace, attrName, replacement)
                    }
                }
                XmlPullParser.END_TAG -> serializer.endTag(parser.namespace.orEmpty(), parser.name)
                XmlPullParser.TEXT -> serializer.text(parser.text)
                XmlPullParser.CDSECT -> serializer.cdsect(parser.text)
                XmlPullParser.COMMENT -> serializer.comment(parser.text)
                XmlPullParser.IGNORABLE_WHITESPACE -> serializer.ignorableWhitespace(parser.text)
                XmlPullParser.PROCESSING_INSTRUCTION -> serializer.processingInstruction(parser.text)
                XmlPullParser.ENTITY_REF -> serializer.entityRef(parser.name)
            }
            event = parser.nextToken()
        }
        serializer.endDocument()
        serializer.flush()
        return Result(scaled, frames, warnings)
    }

    private fun format(value: Double): String {
        val rounded = kotlin.math.round(value)
        return if (kotlin.math.abs(value - rounded) < 0.000001) rounded.toLong().toString()
        else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }
}
