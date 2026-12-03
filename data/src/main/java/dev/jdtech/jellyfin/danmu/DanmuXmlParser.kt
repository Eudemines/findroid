package dev.jdtech.jellyfin.danmu

import dev.jdtech.jellyfin.models.DanmuComment
import java.io.StringReader
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import timber.log.Timber

/** Parser for the XML danmu format used by Bilibili and the Jellyfin danmu plugin. */
object DanmuXmlParser {
    private val encodingPattern =
        Regex("""encoding\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    fun parse(bytes: ByteArray): List<DanmuComment> {
        if (bytes.isEmpty()) return emptyList()

        return try {
            val parser =
                XmlPullParserFactory.newInstance()
                    .apply { isNamespaceAware = false }
                    .newPullParser()
            parser.setInput(StringReader(decode(bytes)))

            val comments = mutableListOf<DanmuComment>()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (
                    event == XmlPullParser.START_TAG && parser.name.equals("d", ignoreCase = true)
                ) {
                    val attributes = parser.getAttributeValue(null, "p").orEmpty()
                    val text = StringBuilder()
                    var depth = 1
                    event = parser.next()
                    while (event != XmlPullParser.END_DOCUMENT && depth > 0) {
                        when (event) {
                            XmlPullParser.TEXT,
                            XmlPullParser.CDSECT,
                            XmlPullParser.ENTITY_REF -> text.append(parser.text)
                            XmlPullParser.START_TAG -> depth++
                            XmlPullParser.END_TAG -> depth--
                        }
                        event = parser.next()
                    }
                    parseComment(attributes, text.toString().trim())?.let(comments::add)
                    continue
                }
                event = parser.next()
            }

            comments.sortBy { it.time }
            comments
        } catch (e: Exception) {
            Timber.w(e, "Failed to parse danmu XML")
            emptyList()
        }
    }

    private fun decode(bytes: ByteArray): String {
        val header =
            bytes.take(minOf(256, bytes.size)).toByteArray().toString(StandardCharsets.ISO_8859_1)
        val declared = encodingPattern.find(header)?.groupValues?.get(1)
        val charset =
            try {
                if (declared.isNullOrBlank()) StandardCharsets.UTF_8 else Charset.forName(declared)
            } catch (_: Exception) {
                StandardCharsets.UTF_8
            }
        return String(bytes, charset)
    }

    private fun parseComment(attributes: String, text: String): DanmuComment? {
        if (text.isEmpty()) return null
        val parts = attributes.split(',')
        if (parts.size < 4) return null

        val time = parts[0].trim().toFloatOrNull() ?: return null
        val mode = parts[1].trim().toIntOrNull() ?: 1
        val fontSize = parts[2].trim().toIntOrNull() ?: 25
        val rawColor =
            parts[3].trim().removePrefix("#").toLongOrNull(16)?.takeIf {
                parts[3].trim().startsWith("#")
            } ?: parts[3].trim().toLongOrNull() ?: 0xFFFFFFL

        // Colors in the XML are usually RGB; add a fully opaque alpha channel in that case.
        val color = if (rawColor <= 0xFFFFFFL) rawColor or 0xFF000000L else rawColor

        return DanmuComment(
            time = time,
            mode = mode,
            fontSize = fontSize.coerceIn(8, 96),
            color = color,
            text = text,
        )
    }
}
