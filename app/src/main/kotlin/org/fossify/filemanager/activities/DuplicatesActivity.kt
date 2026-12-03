package org.fossify.filemanager.activities

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

class DuplicatesActivity : SimpleActivity() {
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private var button: View? = null
    private val selected = HashSet<File>()
    private val boxes = HashMap<File, CheckBox>()
    private var selectedSizeView: android.widget.TextView? = null

    @Volatile
    private var cancelled = false

    companion object {
        private const val MIN_SIZE = 100L * 1024
        private const val TRASH_DIR = ".AelalmyTrash"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val frame = android.widget.FrameLayout(this)
        frame.background = UiKit.background()
        frame.fitsSystemWindows = true
        scroll = ScrollView(this)
        scroll.clipToPadding = false
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiKit.dp(this@DuplicatesActivity, 16)
            setPadding(p, p * 2, p, p * 10)
        }
        scroll.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        frame.addView(scroll)
        setContentView(frame)
        window.statusBarColor = UiKit.BG_TOP
        window.navigationBarColor = UiKit.BG_BOTTOM

        content.addView(UiKit.text(this, getString(org.fossify.filemanager.R.string.duplicate_finder), 26f, bold = true))
        content.addView(UiKit.text(this, getString(org.fossify.filemanager.R.string.scanning), 13f, UiKit.MUTED))
        content.addView(ProgressBar(this).apply { isIndeterminate = true })

        Thread {
            val root = Environment.getExternalStorageDirectory()
            val bySize = HashMap<Long, MutableList<File>>()
            val stack = ArrayDeque<File>()
            stack.add(root)
            while (stack.isNotEmpty() && !cancelled) {
                val dir = stack.removeLast()
                val list = dir.listFiles() ?: continue
                for (f in list) {
                    if (f.name == TRASH_DIR || f.name.startsWith(".")) continue
                    if (f.isDirectory) {
                        if (!java.nio.file.Files.isSymbolicLink(f.toPath()) && !isSkipped(f)) stack.add(f)
                    } else {
                        val len = f.length()
                        if (len >= MIN_SIZE) bySize.getOrPut(len) { ArrayList() }.add(f)
                    }
                }
            }
            val groups = ArrayList<List<File>>()
            for ((_, files) in bySize) {
                if (cancelled) return@Thread
                if (files.size < 2) continue
                val byHash = HashMap<String, MutableList<File>>()
                for (f in files) {
                    val h = hash(f) ?: continue
                    byHash.getOrPut(h) { ArrayList() }.add(f)
                }
                byHash.values.filter { it.size > 1 }.forEach { groups.add(it.sortedBy { f -> f.lastModified() }) }
            }
            groups.sortByDescending { it[0].length() * (it.size - 1) }
            runOnUiThread { if (!cancelled) show(groups) }
        }.start()
    }

    // Only user files: skip hidden folders, caches, app-owned data, stickers and system themes.
    private val skippedNames = setOf(
        "android", "cache", "caches", "thumbnails", "thumbs", "themestore", "temp", "tmp",
        "lost.dir", "stickers", "whatsapp stickers", "backups", "databases", "log", "logs"
    )

    private fun isSkipped(dir: File): Boolean {
        val n = dir.name.lowercase()
        return n.startsWith(".") || n in skippedNames
    }

    private fun hash(f: File): String? {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(f).use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            null
        }
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    private fun show(groups: List<List<File>>) {
        val ctx = this
        while (content.childCount > 1) content.removeViewAt(1)
        val savable = groups.sumOf { it[0].length() * (it.size - 1) }
        if (groups.isEmpty()) {
            content.addView(UiKit.text(ctx, getString(org.fossify.filemanager.R.string.no_duplicates), 15f, UiKit.TEAL, true))
            return
        }
        val hero = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = UiKit.card(ctx, 22)
            val p = UiKit.dp(ctx, 16)
            setPadding(p, p, p, p)
        }
        hero.addView(UiKit.text(ctx, UiKit.humanSize(savable), 30f, UiKit.TEAL, true))
        hero.addView(UiKit.text(ctx, "${groups.size} " + getString(org.fossify.filemanager.R.string.duplicate_groups), 12f, UiKit.MUTED))
        content.addView(hero, lp(12))

        groups.take(60).forEachIndexed { gi, g ->
            content.addView(
                UiKit.text(ctx, "${gi + 1} \u00B7 ${g.size} \u00D7 ${UiKit.humanSize(g[0].length())}", 12f, UiKit.MUTED),
                lp(14)
            )
            g.forEachIndexed { i, f ->
                val keep = i == 0
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiKit.card(ctx)
                    val p = UiKit.dp(ctx, 10)
                    setPadding(p, p, p, p)
                }
                val cb = CheckBox(ctx).apply {
                    isChecked = !keep
                    buttonTintList = android.content.res.ColorStateList.valueOf(UiKit.VIOLET)
                    setOnCheckedChangeListener { _, c -> if (c) selected.add(f) else selected.remove(f); updateButton() }
                }
                if (!keep) selected.add(f)
                boxes[f] = cb
                row.addView(cb)
                val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                mid.addView(UiKit.text(ctx, f.name, 14f, UiKit.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
                val tag = if (keep) getString(org.fossify.filemanager.R.string.oldest_kept) + " \u00B7 " else ""
                mid.addView(UiKit.text(ctx, tag + (f.parent ?: ""), 11f, if (keep) UiKit.TEAL else UiKit.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START })
                row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                content.addView(row, lp(6))
            }
        }
        UiKit.staggerIn(content, 1)

        val b = UiKit.button(ctx, "", intArrayOf(UiKit.RED, UiKit.ORANGE))
        selectedSizeView = b
        b.setOnClickListener { confirmTrash() }
        (scroll.parent as android.widget.FrameLayout).addView(
            b,
            android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
                val m = UiKit.dp(ctx, 18); setMargins(m, m, m, m)
            }
        )
        button = b
        b.translationY = UiKit.dp(ctx, 100).toFloat()
        b.animate().translationY(0f).setDuration(400).setStartDelay(300).start()
        updateButton()
    }

    private fun updateButton() {
        val total = selected.sumOf { it.length() }
        selectedSizeView?.text = getString(org.fossify.filemanager.R.string.move_to_trash) + " (${selected.size} \u00B7 ${UiKit.humanSize(total)})"
        button?.alpha = if (selected.isEmpty()) 0.4f else 1f
    }

    private fun confirmTrash() {
        if (selected.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(org.fossify.filemanager.R.string.move_to_trash)
            .setMessage(getString(org.fossify.filemanager.R.string.trash_confirm, selected.size, TRASH_DIR))
            .setPositiveButton(android.R.string.ok) { _, _ -> doTrash() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun doTrash() {
        val trash = File(Environment.getExternalStorageDirectory(), TRASH_DIR)
        trash.mkdirs()
        var moved = 0
        for (f in selected.toList()) {
            var target = File(trash, f.name)
            if (target.exists()) target = File(trash, "${System.currentTimeMillis()}_${f.name}")
            if (f.renameTo(target)) {
                moved++
                selected.remove(f)
                boxes[f]?.let { (it.parent as? View)?.visibility = View.GONE }
            }
        }
        Toast.makeText(this, getString(org.fossify.filemanager.R.string.moved_n, moved), Toast.LENGTH_LONG).show()
        updateButton()
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = UiKit.dp(this@DuplicatesActivity, top) }
}
