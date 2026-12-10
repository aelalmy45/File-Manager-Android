package org.fossify.filemanager.viewers

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.filemanager.R
import org.fossify.filemanager.activities.SimpleActivity
import org.fossify.filemanager.activities.UiKit
import java.io.File
import java.util.concurrent.Executors

/**
 * Reads a PDF inside the app with Android's own PdfRenderer: one page per screen, pinch to
 * zoom, arrows and a page counter at the bottom. Pages are rendered one at a time on a
 * worker thread at a size this phone can hold, and only a couple of pages are kept around.
 */
class PdfViewerActivity : SimpleActivity() {
    companion object {
        const val EXTRA_PATH = "extra_path"

        /** A page is never rendered bigger than this, roughly 7 MB as ARGB. */
        private const val MAX_PAGE_PIXELS = 1_800_000L
        private const val RENDER_WIDTH_FACTOR = 1.6f
        private const val CACHED_PAGES = 3
    }

    private lateinit var pagesList: RecyclerView
    private lateinit var pageLabel: TextView
    private lateinit var pageProgress: View
    private lateinit var placeholder: TextView

    private var fileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var pageCount = 0
    private var currentPage = 0

    private val mainHandler = Handler(Looper.getMainLooper())
    private val renderThread = Executors.newSingleThreadExecutor()
    private val pageCache = LruCache<Int, Bitmap>(CACHED_PAGES)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        if (path.isEmpty() || !File(path).isFile) {
            finish()
            return
        }

        // a PDF that cannot be shown must never take the screen, or the app, down with it
        try {
            buildScreen(File(path).name)
            openDocument(path)
        } catch (e: Exception) {
            org.fossify.filemanager.helpers.CrashLog.record(this, "pdf screen", e)
            showFailureScreen("${e.javaClass.simpleName}: ${e.message}")
        } catch (t: Throwable) {
            org.fossify.filemanager.helpers.CrashLog.record(this, "pdf screen", t)
            showFailureScreen("${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun showFailureScreen(detail: String = "") {
        try {
            val root = FrameLayout(this).apply { setBackgroundColor(UiKit.BG_BOTTOM) }
            val body = if (detail.isEmpty()) {
                getString(R.string.viewer_cannot_open)
            } else {
                getString(R.string.viewer_cannot_open) + "\n\n" + detail
            }
            val message = UiKit.text(this, body, 14f, UiKit.TEXT).apply {
                gravity = android.view.Gravity.CENTER
                setOnClickListener { finish() }
            }
            root.addView(message, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            setContentView(root)
        } catch (e: Exception) {
            finish()
        }
    }

    private fun buildScreen(fileName: String) {
        val root = FrameLayout(this).apply { setBackgroundColor(UiKit.BG_BOTTOM) }

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        content.addView(
            ViewerChrome.appBar(
                activity = this,
                title = fileName,
                endIcons = listOf(
                    R.drawable.ic_viewer_search to { askForPage() },
                    R.drawable.ic_viewer_info to { showFileInfo() }
                ),
                onBack = { finish() }
            ),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val pageArea = FrameLayout(this)
        content.addView(pageArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        pagesList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@PdfViewerActivity, RecyclerView.HORIZONTAL, false)
            setHasFixedSize(true)
            itemAnimator = null
            setBackgroundColor(UiKit.BG_BOTTOM)
        }
        PagerSnapHelper().attachToRecyclerView(pagesList)
        pageArea.addView(pagesList, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        placeholder = UiKit.text(this, getString(R.string.viewer_loading), 14f, UiKit.MUTED).apply {
            gravity = Gravity.CENTER
        }
        pageArea.addView(placeholder, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))

        content.addView(buildBottomBar(), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        setContentView(root)
        window.statusBarColor = getProperPrimaryColor()
        window.navigationBarColor = UiKit.BG_BOTTOM

        pagesList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val page = manager.findFirstCompletelyVisibleItemPosition()
                    .takeIf { it >= 0 }
                    ?: manager.findFirstVisibleItemPosition()
                if (page >= 0 && page != currentPage) {
                    currentPage = page
                    updateCounter()
                }
            }
        })
    }

    private fun buildBottomBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ViewerChrome.dp(this@PdfViewerActivity, 16), ViewerChrome.dp(this@PdfViewerActivity, 6),
                ViewerChrome.dp(this@PdfViewerActivity, 16), ViewerChrome.dp(this@PdfViewerActivity, 18))
        }

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ViewerChrome.pill(this@PdfViewerActivity)
            setPadding(ViewerChrome.dp(this@PdfViewerActivity, 8), ViewerChrome.dp(this@PdfViewerActivity, 6),
                ViewerChrome.dp(this@PdfViewerActivity, 8), ViewerChrome.dp(this@PdfViewerActivity, 6))
        }

        val previous = chevron(false) { goToPage(currentPage - 1) }
        val next = chevron(true) { goToPage(currentPage + 1) }
        pill.addView(previous, LinearLayout.LayoutParams(
            ViewerChrome.dp(this, 44), ViewerChrome.dp(this, 44)
        ))

        pageLabel = UiKit.text(this, "", 15f, UiKit.TEXT).apply { gravity = Gravity.CENTER }
        pill.addView(pageLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pill.addView(next, LinearLayout.LayoutParams(ViewerChrome.dp(this, 44), ViewerChrome.dp(this, 44)))

        bar.addView(pill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        pageProgress = View(this).apply {
            background = GradientDrawable().apply {
                setColor(getProperPrimaryColor())
                cornerRadius = ViewerChrome.dp(this@PdfViewerActivity, 2).toFloat()
            }
        }
        bar.addView(pageProgress, LinearLayout.LayoutParams(
            0, ViewerChrome.dp(this, 4)
        ).apply { topMargin = ViewerChrome.dp(this@PdfViewerActivity, 10) })

        return bar
    }

    private fun chevron(pointsForward: Boolean, onClick: () -> Unit): ImageView =
        ImageView(this).apply {
            setImageResource(R.drawable.ic_viewer_back)
            setColorFilter(UiKit.TEXT)
            rotation = if (pointsForward) 180f else 0f
            setPadding(ViewerChrome.dp(this@PdfViewerActivity, 10), ViewerChrome.dp(this@PdfViewerActivity, 10),
                ViewerChrome.dp(this@PdfViewerActivity, 10), ViewerChrome.dp(this@PdfViewerActivity, 10))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun goToPage(page: Int) {
        if (pageCount <= 0) {
            return
        }
        val target = page.coerceIn(0, pageCount - 1)
        pagesList.smoothScrollToPosition(target)
        currentPage = target
        updateCounter()
    }

    private fun askForPage() {
        if (pageCount <= 0) {
            return
        }
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.pdf_page_number)
            setText((currentPage + 1).toString())
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.pdf_go_to_page)
            .setView(input)
            .setPositiveButton(R.string.ok) { _, _ ->
                input.text.toString().toIntOrNull()?.let { goToPage(it - 1) }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showFileInfo() {
        org.fossify.commons.dialogs.PropertiesDialog(this, intent.getStringExtra(EXTRA_PATH).orEmpty(), false)
    }

    private fun updateCounter() {
        if (pageCount <= 0) {
            pageLabel.text = ""
            return
        }
        pageLabel.text = getString(R.string.pdf_page_label, currentPage + 1, pageCount)
        val fraction = (currentPage + 1).toFloat() / pageCount
        pageProgress.post {
            val parentWidth = (pageProgress.parent as? View)?.width ?: 0
            val targetWidth = (parentWidth * fraction).toInt()
            pageProgress.layoutParams = (pageProgress.layoutParams as LinearLayout.LayoutParams).apply {
                width = targetWidth.coerceAtLeast(0)
            }
            pageProgress.requestLayout()
        }
    }

    private fun openDocument(path: String) {
        renderThread.execute {
            var failure: String? = null
            try {
                val descriptor = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(descriptor)
                fileDescriptor = descriptor
                renderer = pdfRenderer
                pageCount = pdfRenderer.pageCount
                if (pageCount <= 0) {
                    failure = getString(R.string.viewer_cannot_open)
                }
            } catch (e: Exception) {
                org.fossify.filemanager.helpers.CrashLog.record(this, "pdf open", e)
                failure = getString(R.string.viewer_cannot_open) + "\n\n" + e.javaClass.simpleName + ": " + e.message
            } catch (t: Throwable) {
                org.fossify.filemanager.helpers.CrashLog.record(this, "pdf open", t)
                failure = getString(R.string.viewer_cannot_open) + "\n\n" + t.javaClass.simpleName + ": " + t.message
            }

            mainHandler.post {
                if (failure != null) {
                    showFailure(failure)
                    return@post
                }

                placeholder.visibility = View.GONE
                pagesList.adapter = PagesAdapter()
                updateCounter()
            }
        }
    }

    private fun showFailure(message: String) {
        placeholder.text = message
        placeholder.visibility = View.VISIBLE
        placeholder.setOnClickListener { finish() }
        pageLabel.text = ""
    }

    private fun renderPage(index: Int): Bitmap? {
        val pdfRenderer = renderer ?: return null
        return try {
            synchronized(pdfRenderer) {
                pdfRenderer.openPage(index).use { page ->
                    val (width, height) = PdfPageSizing.pageSize(
                        pageWidth = page.width,
                        pageHeight = page.height,
                        screenWidth = resources.displayMetrics.widthPixels.coerceAtLeast(1),
                        renderFactor = RENDER_WIDTH_FACTOR,
                        maxPixels = MAX_PAGE_PIXELS
                    )

                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        } catch (e: Exception) {
            null
        } catch (t: Throwable) {
            null
        }
    }


    private inner class PagesAdapter : RecyclerView.Adapter<PdfPageHolder>() {
        override fun getItemCount() = pageCount

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PdfPageHolder =
            newPdfPageHolder(this@PdfViewerActivity)

        override fun onBindViewHolder(holder: PdfPageHolder, position: Int) {
            holder.boundPage = position
            val cached = pageCache.get(position)
            if (cached != null) {
                holder.image.setPageBitmap(cached)
                return
            }

            holder.image.setPageBitmap(null)
            renderThread.execute {
                val bitmap = renderPage(position)
                if (bitmap != null) {
                    pageCache.put(position, bitmap)
                }
                mainHandler.post {
                    if (holder.boundPage != position) {
                        return@post
                    }
                    if (bitmap != null && !bitmap.isRecycled) {
                        holder.image.setPageBitmap(bitmap)
                    }
                }
            }
        }

        override fun onViewRecycled(holder: PdfPageHolder) {
            holder.boundPage = -1
            holder.image.setPageBitmap(null)
            super.onViewRecycled(holder)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pagesList.adapter = null
        pageCache.evictAll()
        renderThread.execute {
            try {
                renderer?.close()
            } catch (e: Exception) {
                // already closed
            }
            try {
                fileDescriptor?.close()
            } catch (e: Exception) {
                // already closed
            }
            renderer = null
            fileDescriptor = null
        }
        renderThread.shutdown()
    }
}

/**
 * One page of the PDF: a padded frame with the page image inside it.
 *
 * The frame is the row, never the image. RecyclerView refuses to build a row whose view already
 * sits inside another view, and it says so as "ViewHolder views must not be attached when
 * created", which is the crash the phone showed whenever a PDF was opened.
 */
internal class PdfPageHolder(val row: FrameLayout, val image: ZoomableImageView) :
    RecyclerView.ViewHolder(row) {
    var boundPage = -1
}

internal fun newPdfPageHolder(context: Context): PdfPageHolder {
    val inset = ViewerChrome.dp(context, 10)
    val row = FrameLayout(context).apply {
        setPadding(inset, inset, inset, inset)
    }
    val image = ZoomableImageView(context).apply {
        background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = inset.toFloat()
        }
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
    }
    row.addView(image)
    row.layoutParams = RecyclerView.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
    )
    return PdfPageHolder(row, image)
}
