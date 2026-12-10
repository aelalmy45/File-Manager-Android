package org.fossify.filemanager.viewers

import android.os.Bundle
import android.text.TextUtils
import android.util.Xml
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.filemanager.R
import org.fossify.filemanager.activities.SimpleActivity
import org.fossify.filemanager.activities.UiKit
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.util.zip.ZipFile

/**
 * Shows the text of a .docx file. A docx is a zip with word/document.xml inside, so the text
 * comes out through the zip reader the app already has: no new library, no formatting, and
 * it reads like the app's own text reader.
 */
class DocxViewerActivity : SimpleActivity() {
    companion object {
        const val EXTRA_PATH = "extra_path"

        /** A bigger document.xml than this is refused rather than risk the phone's memory. */
        private const val MAX_XML_BYTES = 8 * 1024 * 1024
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        val file = File(path)
        if (path.isEmpty() || !file.isFile) {
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.background()
        }

        root.addView(
            ViewerChrome.appBar(
                activity = this,
                title = file.name,
                endIcons = listOf(R.drawable.ic_viewer_info to { showFileInfo(path) }),
                onBack = { finish() }
            ),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        root.addView(buildNoteRow(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val body = UiKit.text(this, "", 15f, UiKit.TEXT).apply {
            setLineSpacing(ViewerChrome.dp(this@DocxViewerActivity, 6).toFloat(), 1f)
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            gravity = Gravity.START
        }

        val scroll = ScrollView(this).apply {
            clipToPadding = false
            setPadding(ViewerChrome.dp(this@DocxViewerActivity, 20), ViewerChrome.dp(this@DocxViewerActivity, 16),
                ViewerChrome.dp(this@DocxViewerActivity, 20), ViewerChrome.dp(this@DocxViewerActivity, 24))
        }
        scroll.addView(body, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        window.statusBarColor = getProperPrimaryColor()
        window.navigationBarColor = UiKit.BG_BOTTOM

        val text = try {
            extractText(file)
        } catch (e: Exception) {
            ""
        }

        body.text = if (text.isBlank()) getString(R.string.docx_no_text) else text
    }

    private fun buildNoteRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ViewerChrome.dp(this@DocxViewerActivity, 18), ViewerChrome.dp(this@DocxViewerActivity, 9),
                ViewerChrome.dp(this@DocxViewerActivity, 18), ViewerChrome.dp(this@DocxViewerActivity, 9))
            setBackgroundColor(0xFF141828.toInt())
        }

        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_viewer_info)
            setColorFilter(UiKit.TEAL)
        }, LinearLayout.LayoutParams(ViewerChrome.dp(this, 16), ViewerChrome.dp(this, 16)))

        row.addView(UiKit.text(this, getString(R.string.docx_text_only), 12f, UiKit.MUTED).apply {
            setPadding(ViewerChrome.dp(this@DocxViewerActivity, 8), 0, 0, 0)
        })
        return row
    }

    private fun showFileInfo(path: String) {
        org.fossify.commons.dialogs.PropertiesDialog(this, path, false)
    }

    private fun extractText(file: File): String {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("word/document.xml") ?: return ""
            if (entry.size > MAX_XML_BYTES) {
                return ""
            }

            zip.getInputStream(entry).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, null)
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
    }
}
