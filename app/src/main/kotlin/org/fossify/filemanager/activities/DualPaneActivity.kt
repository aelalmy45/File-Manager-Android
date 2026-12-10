package org.fossify.filemanager.activities

import android.content.ClipData
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Environment
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.extensions.config
import org.fossify.filemanager.helpers.RenamePlan
import org.fossify.filemanager.helpers.ThemeKit
import org.fossify.filemanager.viewers.ViewerRouter
import java.io.File
import java.util.Locale

/**
 * The two-pane screen from the approved mockup: two folders side by side, each with its own path,
 * and a file can be dragged from one pane and dropped into the other to move it there.
 */
class DualPaneActivity : SimpleActivity() {
    private lateinit var leftPane: Pane
    private lateinit var rightPane: Pane
    private lateinit var hintBar: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!hasStoragePermission()) {
            handleStoragePermission { granted ->
                if (!granted) {
                    finish()
                } else {
                    build()
                }
            }
            return
        }

        build()
    }

    private fun dp(value: Int) = UiKit.dp(this, value)

    private companion object {
        const val PANE_PREFS = "dual_pane"
        const val LEFT_KEY = "left_folder"
        const val RIGHT_KEY = "right_folder"
    }

    private fun build() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeKit.background(config)
        }

        root.addView(header())

        val panes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val camera = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        leftPane = Pane(savedFolder(LEFT_KEY, downloads))
        rightPane = Pane(savedFolder(RIGHT_KEY, File(camera, "Camera")))
        panes.addView(leftPane.view, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            rightMargin = dp(4)
        })
        panes.addView(rightPane.view, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            leftMargin = dp(4)
        })
        root.addView(panes, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(6) })

        hintBar = UiKit.text(this, getString(R.string.dual_pane_hint), 11.5f, UiKit.MUTED).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF0A0A0A.toInt() else UiKit.CARD)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        root.addView(hintBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
            bottomMargin = dp(10)
            leftMargin = dp(12)
            rightMargin = dp(12)
        })

        setContentView(root)
        window.statusBarColor = ThemeKit.accent(this, UiKit.VIOLET)
        window.navigationBarColor = ThemeKit.backgroundBottom(config)

        leftPane.refresh()
        rightPane.refresh()
    }

    private fun savedFolder(key: String, fallback: File): File {
        val saved = getSharedPreferences(PANE_PREFS, MODE_PRIVATE).getString(key, null)
        val folder = if (saved.isNullOrEmpty()) null else File(saved)
        return if (folder != null && folder.isDirectory) folder else fallback
    }

    private fun rememberFolder(key: String, folder: File) {
        getSharedPreferences(PANE_PREFS, MODE_PRIVATE).edit().putString(key, folder.absolutePath).apply()
    }

    private fun header(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(6))
        }
        bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_viewer_back)
            setColorFilter(UiKit.TEXT)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        bar.addView(
            UiKit.text(this, getString(R.string.dual_pane_title), 17f, UiKit.TEXT, true).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        bar.addView(View(this), LinearLayout.LayoutParams(dp(42), dp(1)))
        return bar
    }

    /** One pane: a path header, the list of files, and the drop target behaviour. */
    private inner class Pane(var currentDir: File) {
        val view: FrameLayout = FrameLayout(this@DualPaneActivity)
        private val header = LinearLayout(this@DualPaneActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        private val title = UiKit.text(this@DualPaneActivity, "", 15f, UiKit.TEXT, true)
        private val subtitle = UiKit.text(this@DualPaneActivity, "", 11f, UiKit.MUTED)
        private val adapter = PaneAdapter()
        private val list = RecyclerView(this@DualPaneActivity).apply {
            layoutManager = LinearLayoutManager(this@DualPaneActivity)
            adapter = this@Pane.adapter
            setPadding(dp(4), dp(4), dp(4), dp(4))
            clipToPadding = false
        }
        private val selection = LinkedHashSet<String>()
        private var selectionMode = false

        private val dropPill = UiKit.text(
            this@DualPaneActivity,
            getString(R.string.dual_pane_drop_here),
            12.5f,
            Color.WHITE,
            true
        ).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(UiKit.VIOLET)
            }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
        }

        init {
            header.addView(title, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL })
            header.addView(subtitle, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL })
            header.isClickable = true
            header.setOnClickListener { chooseFolder() }
            header.background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF0A0A0A.toInt() else UiKit.CARD)
                cornerRadius = dp(ThemeKit.cardRadius(config).coerceAtLeast(14)).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }

            val column = LinearLayout(this@DualPaneActivity).apply {
                orientation = LinearLayout.VERTICAL
            }
            column.addView(header, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            column.addView(list, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
            column.background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF070707.toInt() else 0xFF101324.toInt())
                cornerRadius = dp(ThemeKit.cardRadius(config).coerceAtLeast(16)).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }

            view.addView(column, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            view.addView(dropPill, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER })

            view.setOnDragListener { _, event ->
                when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED -> true
                    DragEvent.ACTION_DRAG_ENTERED -> {
                        dropPill.visibility = View.VISIBLE
                        view.background = GradientDrawable().apply {
                            cornerRadius = dp(18).toFloat()
                            setStroke(dp(2), UiKit.VIOLET)
                        }
                        true
                    }
                    DragEvent.ACTION_DRAG_EXITED -> {
                        dropPill.visibility = View.GONE
                        view.background = null
                        true
                    }
                    DragEvent.ACTION_DROP -> {
                        dropPill.visibility = View.GONE
                        view.background = null
                        val clip = event.clipData
                        val paths = ArrayList<String>()
                        if (clip != null) {
                            for (i in 0 until clip.itemCount) {
                                clip.getItemAt(i)?.text?.toString()?.let { paths.add(it) }
                            }
                        }
                        if (paths.isNotEmpty()) {
                            moveInto(paths.map { File(it) })
                        }
                        true
                    }
                    DragEvent.ACTION_DRAG_ENDED -> {
                        dropPill.visibility = View.GONE
                        view.background = null
                        true
                    }
                    else -> false
                }
            }
        }

        fun refresh() {
            val files = currentDir.listFiles()?.toMutableList() ?: mutableListOf()
            files.sortWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.getDefault()) }))
            adapter.submit(files)
            title.text = when {
                selectionMode -> getString(R.string.dual_pane_selected, selection.size)
                currentDir.name.isEmpty() -> currentDir.absolutePath
                else -> currentDir.name
            }
            val size = files.filter { it.isFile }.sumOf { it.length() }
            subtitle.text = getString(
                R.string.dual_pane_count,
                files.size,
                UiKit.humanSize(size)
            )
        }

        /** Moves dragged files into this pane's folder, numbering a name when it is taken. */
        private fun moveInto(sources: List<File>) {
            var moved = 0
            for (source in sources) {
                if (source.parentFile?.absolutePath == currentDir.absolutePath) {
                    continue
                }

                val target = File(currentDir, source.name)
                val taken = currentDir.list()?.toSet() ?: emptySet()
                val finalTarget = if (target.exists()) {
                    File(currentDir, RenamePlan.uniqueName(source.name) { taken.contains(it) })
                } else {
                    target
                }

                val ok = try {
                    source.renameTo(finalTarget) || (source.copyTo(finalTarget, overwrite = false).let { source.delete() })
                } catch (e: Exception) {
                    false
                }

                if (ok) {
                    moved++
                } else {
                    toast(getString(R.string.dual_pane_move_failed, source.name))
                }
            }

            if (moved > 0) {
                toast(getString(R.string.dual_pane_moved_count, moved, currentDir.name))
            }
            selection.clear()
            selectionMode = false
            refresh()
            val other = if (this === leftPane) rightPane else leftPane
            other.refresh()
        }

        /** Lets him point this pane at any folder, and remembers it for the next visit. */
        private fun chooseFolder() {
            var browsing = currentDir

            fun build() {
                val children = browsing.listFiles()
                    ?.filter { it.isDirectory && !it.isHidden }
                    ?.sortedBy { it.name.lowercase(Locale.getDefault()) }
                    ?.take(50)
                    ?: emptyList()
                val labels = ArrayList<String>()
                labels.add(getString(R.string.dual_pane_choose_this, browsing.name.ifEmpty { browsing.absolutePath }))
                if (browsing.parentFile != null) {
                    labels.add("..  " + browsing.parentFile!!.name)
                }
                children.forEach { labels.add(it.name) }

                android.app.AlertDialog.Builder(this@DualPaneActivity)
                    .setTitle(browsing.name.ifEmpty { browsing.absolutePath })
                    .setItems(labels.toTypedArray()) { dialog, which ->
                        dialog.dismiss()
                        val offset = if (browsing.parentFile != null) 2 else 1
                        when {
                            which == 0 -> {
                                currentDir = browsing
                                rememberFolder(if (this === leftPane) LEFT_KEY else RIGHT_KEY, browsing)
                                selection.clear()
                                selectionMode = false
                                refresh()
                            }
                            which == 1 && browsing.parentFile != null -> {
                                browsing = browsing.parentFile!!
                                build()
                            }
                            else -> {
                                val child = children.getOrNull(which - offset)
                                if (child != null) {
                                    browsing = child
                                    build()
                                }
                            }
                        }
                    }
                    .setNegativeButton(R.string.vault_cancel, null)
                    .show()
            }

            build()
        }

        private fun toggleSelection(file: File) {
            if (!selection.remove(file.absolutePath)) {
                selection.add(file.absolutePath)
            }
            if (selection.isEmpty()) {
                selectionMode = false
            }
            refresh()
        }

        inner class PaneAdapter : RecyclerView.Adapter<PaneAdapter.Row>() {
            private val items = mutableListOf<File>()

            fun submit(files: List<File>) {
                items.clear()
                items.addAll(files)
                notifyDataSetChanged()
            }

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row {
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(6), dp(9), dp(6), dp(9))
                    layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                return Row(row)
            }

            override fun getItemCount() = items.size

            override fun onBindViewHolder(holder: Row, position: Int) {
                val file = items[position]
                holder.bind(file)
            }

            inner class Row(val root: LinearLayout) : RecyclerView.ViewHolder(root) {
                private val tile = ImageView(root.context)
                private val name = UiKit.text(root.context, "", 13.5f, UiKit.TEXT).apply {
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                }
                private val details = UiKit.text(root.context, "", 11f, UiKit.MUTED)

                init {
                    root.addView(tile, LinearLayout.LayoutParams(dp(36), dp(36)))
                    val texts = LinearLayout(root.context).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(10), 0, 0, 0)
                    }
                    texts.addView(name)
                    texts.addView(details)
                    root.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }

                fun bind(file: File) {
                    val extension = file.name.substringAfterLast('.', "").lowercase(Locale.US)
                    tile.setImageResource(
                        when {
                            file.isDirectory -> R.drawable.ic_vault_archive
                            extension in setOf("jpg", "jpeg", "png", "webp", "gif", "heic") -> R.drawable.ic_vault_image
                            extension in setOf("mp4", "mkv", "mov", "webm", "m4a", "mp3") -> R.drawable.ic_vault_video
                            else -> R.drawable.ic_vault_doc
                        }
                    )
                    tile.setColorFilter(Color.WHITE)
                    tile.background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        setColor(
                            when {
                                file.isDirectory -> UiKit.YELLOW
                                extension in setOf("jpg", "jpeg", "png", "webp", "gif", "heic") -> UiKit.TEAL
                                extension in setOf("mp4", "mkv", "mov", "webm", "m4a", "mp3") -> 0xFF5A8CFF.toInt()
                                else -> UiKit.RED
                            }
                        )
                    }
                    tile.setPadding(dp(8), dp(8), dp(8), dp(8))
                    root.alpha = when {
                        selection.contains(file.absolutePath) -> 1f
                        selectionMode -> 0.55f
                        else -> 1f
                    }
                    name.text = file.name
                    details.text = if (file.isDirectory) {
                        getString(R.string.dual_pane_folder)
                    } else {
                        UiKit.humanSize(file.length())
                    }

                    root.setOnClickListener {
                        if (selectionMode) {
                            toggleSelection(file)
                        } else if (file.isDirectory) {
                            currentDir = file
                            rememberFolder(if (this@Pane === leftPane) LEFT_KEY else RIGHT_KEY, file)
                            refresh()
                        } else if (!ViewerRouter.open(this@DualPaneActivity, file.absolutePath)) {
                            toast(R.string.vault_open_failed)
                        }
                    }

                    root.setOnLongClickListener {
                        if (!selectionMode) {
                            selectionMode = true
                        }
                        selection.add(file.absolutePath)
                        refresh()

                        val paths = selection.toList().ifEmpty { listOf(file.absolutePath) }
                        val clip = ClipData.newPlainText("paths", paths.first())
                        paths.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                        root.startDragAndDrop(clip, View.DragShadowBuilder(root), null, 0)
                        true
                    }
                }
            }
        }
    }
}
