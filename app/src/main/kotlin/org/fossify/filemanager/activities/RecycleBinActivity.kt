package org.fossify.filemanager.activities

import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.ensureBackgroundThread
import org.fossify.commons.extensions.formatDate
import org.fossify.commons.extensions.formatSize
import org.fossify.commons.extensions.getTimeFormat
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.extensions.config
import org.fossify.filemanager.helpers.RecycleBin

/** The deleted files, where they came from, and the way back. */
class RecycleBinActivity : SimpleActivity() {
    private lateinit var content: LinearLayout
    private lateinit var summary: TextView
    private lateinit var emptyButton: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            clipToPadding = false
            background = UiKit.background()
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = UiKit.dp(this@RecycleBinActivity, 16)
            setPadding(padding, padding * 2, padding, padding * 4)
        }
        scroll.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setContentView(scroll)
        window.statusBarColor = UiKit.BG_TOP
        window.navigationBarColor = UiKit.BG_BOTTOM

        content.addView(UiKit.text(this, getString(R.string.recycle_bin), 26f, bold = true))
        summary = UiKit.text(this, "", 13f, UiKit.MUTED)
        content.addView(summary, lp(top = 6))

        emptyButton = UiKit.button(this, getString(R.string.empty_bin), intArrayOf(UiKit.RED, 0xFFB03A55.toInt())).apply {
            setOnClickListener { confirmEmpty() }
        }
        content.addView(emptyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@RecycleBinActivity, 14) })

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        ensureBackgroundThread {
            val entries = RecycleBin.loadEntries(this)
            runOnUiThread { render(entries) }
        }
    }

    private fun render(entries: ArrayList<RecycleBin.Entry>) {
        while (content.childCount > 3) {
            content.removeViewAt(3)
        }

        val totalSize = entries.sumOf { it.size }
        summary.text = if (entries.isEmpty()) {
            getString(R.string.bin_empty)
        } else {
            getString(R.string.bin_summary, entries.size, totalSize.formatSize())
        }
        emptyButton.beVisibleIf(entries.isNotEmpty())

        if (entries.isEmpty()) {
            content.addView(UiKit.text(this, getString(R.string.bin_empty_hint), 14f, UiKit.MUTED), lp(top = 20))
            return
        }

        entries.forEach {
            content.addView(card(it), lp(top = 10))
        }
        UiKit.staggerIn(content, 3)
    }

    private fun card(entry: RecycleBin.Entry): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.card(this@RecycleBinActivity)
            val padding = UiKit.dp(this@RecycleBinActivity, 14)
            setPadding(padding, padding, padding, padding)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(UiKit.text(this, entry.name, 15f, UiKit.TEXT, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(UiKit.text(this, entry.size.formatSize(), 12f, UiKit.MUTED))
        box.addView(header)

        val folder = entry.originalPath.substringBeforeLast('/', "")
        if (folder.isNotEmpty()) {
            box.addView(UiKit.text(this, folder, 11f, UiKit.MUTED).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.START
            }, lp(top = 4))
        }

        val deletedOn = entry.deletedAt.formatDate(this, config.dateFormat, getTimeFormat())
        box.addView(UiKit.text(this, getString(R.string.deleted_on, deletedOn), 11f, UiKit.MUTED), lp(top = 2))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(pill(getString(R.string.restore), UiKit.TEXT, UiKit.VIOLET, 0x227C5CFF) { restore(entry) }, pillParams(start = 0))
        buttons.addView(pill(getString(R.string.delete_forever), UiKit.RED, UiKit.RED, 0x22FF5C7A) { confirmDeleteForever(entry) }, pillParams(start = 8))
        box.addView(buttons, lp(top = 12))
        return box
    }

    private fun pill(label: String, textColor: Int, strokeColor: Int, fillColor: Int, onClick: () -> Unit): TextView =
        UiKit.text(this, label, 13f, textColor, true).apply {
            gravity = Gravity.CENTER
            setPadding(
                UiKit.dp(this@RecycleBinActivity, 14), UiKit.dp(this@RecycleBinActivity, 10),
                UiKit.dp(this@RecycleBinActivity, 14), UiKit.dp(this@RecycleBinActivity, 10)
            )
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(fillColor)
                cornerRadius = UiKit.dp(this@RecycleBinActivity, 14).toFloat()
                setStroke(UiKit.dp(this@RecycleBinActivity, 1), strokeColor)
            }
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun pillParams(start: Int) = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { marginStart = UiKit.dp(this@RecycleBinActivity, start) }

    private fun restore(entry: RecycleBin.Entry) {
        ensureBackgroundThread {
            val restored = RecycleBin.restore(this, entry)
            runOnUiThread {
                toast(if (restored) R.string.restored else R.string.unknown_error_occurred)
                refresh()
            }
        }
    }

    private fun confirmDeleteForever(entry: RecycleBin.Entry) {
        ConfirmationDialog(
            activity = this,
            message = getString(R.string.delete_forever_confirm, entry.name),
            positive = R.string.ok,
            negative = R.string.cancel
        ) {
            ensureBackgroundThread {
                RecycleBin.deleteForever(entry)
                runOnUiThread { refresh() }
            }
        }
    }

    private fun confirmEmpty() {
        ConfirmationDialog(
            activity = this,
            message = getString(R.string.empty_bin_confirm),
            positive = R.string.ok,
            negative = R.string.cancel
        ) {
            ensureBackgroundThread {
                val deleted = RecycleBin.empty(this)
                runOnUiThread {
                    toast(getString(R.string.bin_emptied, deleted))
                    refresh()
                }
            }
        }
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = UiKit.dp(this@RecycleBinActivity, top) }
}
