package org.fossify.filemanager.activities

import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import java.io.File
import java.util.PriorityQueue

class StorageAnalyzerActivity : SimpleActivity() {
    private lateinit var content: LinearLayout
    private lateinit var status: View

    @Volatile
    private var cancelled = false

    private class Entry(val path: String, val size: Long)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Environment.getExternalStorageDirectory()
        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        scroll.clipToPadding = false
        scroll.background = UiKit.background()
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = UiKit.dp(this@StorageAnalyzerActivity, 16)
            setPadding(p, p * 2, p, p * 4)
        }
        scroll.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setContentView(scroll)
        window.statusBarColor = UiKit.BG_TOP
        window.navigationBarColor = UiKit.BG_BOTTOM

        content.addView(UiKit.text(this, getString(org.fossify.filemanager.R.string.storage_analyzer), 26f, bold = true))
        status = ProgressBar(this).apply { isIndeterminate = true }
        content.addView(UiKit.text(this, getString(org.fossify.filemanager.R.string.scanning), 13f, UiKit.MUTED))
        content.addView(status)

        Thread {
            val folders = ArrayList<Entry>()
            val top = PriorityQueue<Entry>(compareBy { it.size })
            var files = 0L
            val children = root.listFiles() ?: emptyArray()
            var rootFilesSize = 0L
            for (child in children) {
                if (cancelled) return@Thread
                if (child.isDirectory) {
                    var sum = 0L
                    val stack = ArrayDeque<File>()
                    stack.add(child)
                    while (stack.isNotEmpty() && !cancelled) {
                        val dir = stack.removeLast()
                        val list = dir.listFiles() ?: continue
                        for (f in list) {
                            if (f.isDirectory) {
                                if (!java.nio.file.Files.isSymbolicLink(f.toPath())) stack.add(f)
                            } else {
                                val len = f.length()
                                sum += len
                                files++
                                if (top.size < 15) top.add(Entry(f.absolutePath, len))
                                else if (len > top.peek()!!.size) { top.poll(); top.add(Entry(f.absolutePath, len)) }
                            }
                        }
                    }
                    folders.add(Entry(child.absolutePath, sum))
                } else {
                    rootFilesSize += child.length()
                    files++
                }
            }
            if (rootFilesSize > 0) folders.add(Entry(root.absolutePath + "/(files)", rootFilesSize))
            folders.sortByDescending { it.size }
            val biggest = top.sortedByDescending { it.size }
            runOnUiThread { if (!cancelled) show(root, folders, biggest, files) }
        }.start()
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    private fun show(root: File, folders: List<Entry>, biggest: List<Entry>, files: Long) {
        while (content.childCount > 1) content.removeViewAt(1)
        val ctx = this
        val stat = StatFs(root.absolutePath)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val used = total - free
        val shown = folders.take(6)
        val parts = shown.mapIndexed { i, e -> Pair(e.size.toFloat() / total, UiKit.PALETTE[i % UiKit.PALETTE.size]) }

        content.addView(UiKit.text(ctx, "$files " + getString(org.fossify.filemanager.R.string.files_scanned), 12f, UiKit.MUTED))

        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.card(ctx, 22)
            val p = UiKit.dp(ctx, 14)
            setPadding(p, p, p, p)
        }
        val donut = UiKit.Donut(ctx, parts, UiKit.humanSize(used), getString(org.fossify.filemanager.R.string.used_of) + " " + UiKit.humanSize(total))
        head.addView(donut, UiKit.dp(ctx, 140), UiKit.dp(ctx, 140))
        val legend = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(ctx, 14), 0, 0, 0)
        }
        shown.forEachIndexed { i, e ->
            legend.addView(UiKit.text(ctx, "\u25CF " + File(e.path).name, 12f, UiKit.PALETTE[i % UiKit.PALETTE.size]))
        }
        legend.addView(UiKit.text(ctx, UiKit.humanSize(free) + " " + getString(org.fossify.filemanager.R.string.free_space), 13f, UiKit.TEAL, true))
        head.addView(legend)
        content.addView(head, lp(top = 12))

        content.addView(UiKit.text(ctx, getString(org.fossify.filemanager.R.string.folders), 15f, UiKit.TEXT, true), lp(top = 18))
        val max = folders.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
        folders.take(15).forEachIndexed { i, e ->
            content.addView(row(File(e.path).name, e.path, e.size, e.size.toFloat() / max, UiKit.PALETTE[i % UiKit.PALETTE.size]), lp(top = 8))
        }
        content.addView(UiKit.text(ctx, getString(org.fossify.filemanager.R.string.largest_files), 15f, UiKit.TEXT, true), lp(top = 18))
        val bmax = biggest.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
        biggest.forEach { e ->
            content.addView(row(File(e.path).name, File(e.path).parent ?: "", e.size, e.size.toFloat() / bmax, UiKit.ORANGE), lp(top = 8))
        }
        UiKit.staggerIn(content, 1)
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = UiKit.dp(this@StorageAnalyzerActivity, top) }

    private fun row(title: String, sub: String, size: Long, fraction: Float, color: Int): View {
        val ctx = this
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.card(ctx)
            val p = UiKit.dp(ctx, 12)
            setPadding(p, p, p, p)
        }
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(UiKit.text(ctx, title, 15f, UiKit.TEXT, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
        mid.addView(UiKit.text(ctx, sub, 11f, UiKit.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START })
        mid.addView(UiKit.bar(ctx, fraction, color), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 5)).apply { topMargin = UiKit.dp(ctx, 6) })
        box.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(UiKit.text(ctx, UiKit.humanSize(size), 14f, Color.WHITE, true).apply { setPadding(UiKit.dp(ctx, 10), 0, 0, 0) })
        return box
    }
}
