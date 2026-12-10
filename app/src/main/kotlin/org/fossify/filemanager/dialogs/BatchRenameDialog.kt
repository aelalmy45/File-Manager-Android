package org.fossify.filemanager.dialogs

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.renameFile
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.activities.UiKit
import java.io.File

/**
 * Renames several files in one go: a prefix, a suffix and automatic numbering, with the new
 * names shown before anything is touched. The extension of each file is kept.
 */
class BatchRenameDialog(
    private val activity: BaseSimpleActivity,
    private val paths: ArrayList<String>,
    private val onFinished: () -> Unit,
) {
    private val dialog = Dialog(activity)
    private lateinit var prefixInput: EditText
    private lateinit var suffixInput: EditText
    private lateinit var startInput: EditText
    private lateinit var numberingCheck: CheckBox
    private lateinit var preview: TextView

    private fun dp(v: Int) = UiKit.dp(activity, v)

    fun show() {
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(16))
            background = UiKit.card(activity, 22, UiKit.CARD)
        }

        content.addView(UiKit.text(activity, activity.getString(R.string.batch_rename_title, paths.size), 18f, UiKit.TEXT, true))
        content.addView(UiKit.text(activity, activity.getString(R.string.batch_rename_hint), 12f, UiKit.MUTED).apply {
            setPadding(0, dp(4), 0, dp(10))
        })

        prefixInput = input(activity.getString(R.string.batch_rename_prefix))
        content.addView(prefixInput, rowParams())
        suffixInput = input(activity.getString(R.string.batch_rename_suffix))
        content.addView(suffixInput, rowParams())

        val numberingRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        numberingCheck = CheckBox(activity).apply {
            text = activity.getString(R.string.batch_rename_numbering)
            setTextColor(UiKit.TEXT)
            buttonTintList = android.content.res.ColorStateList.valueOf(UiKit.VIOLET)
            isChecked = true
        }
        numberingRow.addView(numberingCheck, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        startInput = input(activity.getString(R.string.batch_rename_start)).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText("1")
        }
        numberingRow.addView(startInput, LinearLayout.LayoutParams(dp(70), ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(numberingRow, rowParams())

        preview = UiKit.text(activity, "", 12f, UiKit.MUTED).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = UiKit.card(activity, 14, 0xFF20253C.toInt())
        }
        content.addView(preview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val buttons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(14), 0, 0)
        }
        buttons.addView(UiKit.text(activity, activity.getString(R.string.cancel), 15f, UiKit.MUTED).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { dialog.dismiss() }
        })
        buttons.addView(UiKit.button(activity, activity.getString(R.string.batch_rename_apply), intArrayOf(UiKit.VIOLET, 0xFF5B3FD6.toInt())).apply {
            setPadding(dp(20), dp(10), dp(20), dp(10))
            setOnClickListener { applyRenames() }
        })
        content.addView(buttons)

        val scroll = ScrollView(activity).apply { addView(content) }
        val container = FrameLayout(activity).apply {
            setPadding(dp(14), 0, dp(14), 0)
            addView(scroll, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            ))
            setOnClickListener { dialog.dismiss() }
        }

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(container)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.6f)
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updatePreview()
            override fun afterTextChanged(s: Editable?) = Unit
        }
        prefixInput.addTextChangedListener(watcher)
        suffixInput.addTextChangedListener(watcher)
        startInput.addTextChangedListener(watcher)
        numberingCheck.setOnCheckedChangeListener { _, _ -> updatePreview() }

        updatePreview()
        dialog.show()
    }

    private fun input(hint: String) = EditText(activity).apply {
        this.hint = hint
        setTextColor(UiKit.TEXT)
        setHintTextColor(UiKit.MUTED)
        textSize = 14f
        setSingleLine(true)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = UiKit.card(activity, 14, 0xFF20253C.toInt())
    }

    private fun rowParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(8) }

    private fun startNumber(): Int = startInput.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 1

    private fun numberDigits(): Int {
        val last = startNumber() + (paths.size - 1).coerceAtLeast(0)
        return last.toString().length.coerceAtLeast(1)
    }

    private fun newNameFor(originalPath: String, index: Int): String {
        val originalName = File(originalPath).name
        val isFolder = File(originalPath).isDirectory
        val dot = if (isFolder) -1 else originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val extension = if (dot > 0) originalName.substring(dot) else ""
        val number = if (numberingCheck.isChecked) {
            (startNumber() + index).toString().padStart(numberDigits(), '0')
        } else {
            ""
        }
        val newBase = prefixInput.text.toString() + base + number + suffixInput.text.toString()
        return newBase.trim().ifEmpty { base } + extension
    }

    private fun updatePreview() {
        val builder = StringBuilder()
        val shown = paths.take(PREVIEW_ROWS)
        shown.forEachIndexed { index, path ->
            val original = File(path).name
            val updated = newNameFor(path, index)
            builder.append(if (original == updated) "· $original" else "$original\n  → $updated")
            if (index != shown.lastIndex) builder.append('\n')
        }
        if (paths.size > shown.size) {
            builder.append('\n').append(activity.getString(R.string.batch_rename_more, paths.size - shown.size))
        }
        preview.text = builder.toString()
    }

    private fun applyRenames() {
        val jobs = paths.mapIndexed { index, path ->
            val target = File(File(path).parentFile, newNameFor(path, index)).absolutePath
            path to target
        }.filter { (old, new) -> old != new }

        if (jobs.isEmpty()) {
            activity.toast(R.string.batch_rename_nothing_changed)
            return
        }

        dialog.dismiss()
        renameNext(activity, jobs, 0, 0) {
            activity.toast(activity.getString(R.string.batch_rename_done, it))
            onFinished()
        }
    }

    private fun renameNext(activity: BaseSimpleActivity, jobs: List<Pair<String, String>>, index: Int, done: Int, finished: (Int) -> Unit) {
        if (index >= jobs.size) {
            finished(done)
            return
        }

        val (oldPath, newPath) = jobs[index]
        val target = File(newPath)
        val safeTarget = if (target.exists() && target.absolutePath != oldPath) {
            uniqueName(target)
        } else {
            newPath
        }

        activity.renameFile(oldPath, safeTarget, false) { success, _ ->
            activity.runOnUiThread {
                renameNext(activity, jobs, index + 1, done + if (success) 1 else 0, finished)
            }
        }
    }

    private fun uniqueName(target: File): String {
        val dot = target.name.lastIndexOf('.')
        val base = if (dot > 0) target.name.substring(0, dot) else target.name
        val extension = if (dot > 0) target.name.substring(dot) else ""
        var counter = 2
        var candidate: File
        do {
            candidate = File(target.parentFile, "$base ($counter)$extension")
            counter++
        } while (candidate.exists() && counter < 1000)
        return candidate.absolutePath
    }

    companion object {
        private const val PREVIEW_ROWS = 8
    }
}
