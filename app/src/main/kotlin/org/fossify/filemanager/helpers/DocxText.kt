package org.fossify.filemanager.helpers

import org.xmlpull.v1.XmlPullParser

/**
 * Pulls the readable text out of word/document.xml. The parser is handed in, so the same code
 * runs on the phone and in a plain JVM test.
 */
object DocxText {
    fun read(parser: XmlPullParser): String {
        val builder = StringBuilder()
        var insideText = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "w:p" -> if (builder.isNotEmpty()) builder.append('\n')
                    "w:tab" -> builder.append('\t')
                    "w:br", "w:cr" -> builder.append('\n')
                    "w:tc" -> if (builder.isNotEmpty()) builder.append('\t')
                    "w:t" -> insideText = true
                }

                XmlPullParser.END_TAG -> if (parser.name == "w:t") {
                    insideText = false
                }

                XmlPullParser.TEXT -> if (insideText) {
                    builder.append(parser.text)
                }
            }
            event = parser.next()
        }

        return builder.toString()
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
