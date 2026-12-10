package org.fossify.filemanager.viewers

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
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
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.dialogs.PropertiesDialog
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.activities.SimpleActivity
import org.fossify.filemanager.activities.UiKit
import org.fossify.filemanager.extensions.sharePaths
import java.io.File
import java.util.Locale

/**
 * Full screen image viewer for the images in the same folder: swipe between them, pinch or
 * double tap to zoom, and the actions Ahmed asked for at the bottom (share, rotate, info,
 * delete). Images are decoded at screen size in 16 bit color so big photos stay light.
 */
class ImageViewerActivity : SimpleActivity() {
    companion object {
        const val EXTRA_PATH = "extra_path"
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif", "jfif")
    }

    private lateinit var imagesList: RecyclerView
    private lateinit var titleView: TextView
    private lateinit var counter: TextView
    private lateinit var zoomBadge: TextView
    private lateinit var hint: TextView

    private val images = ArrayList<File>()
    private var currentPosition = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        val file = File(path)
        if (path.isEmpty() || !file.isFile) {
            finish()
            return
        }

        loadFolder(file)
        buildScreen(file)
    }

    private fun loadFolder(current: File) {
        val folder = current.parentFile
        if (folder == null) {
            images.add(current)
            return
        }

        val siblings = folder.listFiles()
            ?.filter { it.isFile && it.extension.lowercase(Locale.US) in IMAGE_EXTENSIONS }
            ?.sortedBy { it.name.lowercase(Locale.US) }
            ?: emptyList()

        if (siblings.isEmpty()) {
            images.add(current)
            return
        }

        images.addAll(siblings)
        currentPosition = siblings.indexOfFirst { it.absolutePath == current.absolutePath }.coerceAtLeast(0)
    }

    private fun buildScreen(file: File) {
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF0B0E18.toInt()) }

        imagesList = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@ImageViewerActivity, RecyclerView.HORIZONTAL, false)
            itemAnimator = null
            setHasFixedSize(true)
            setItemViewCacheSize(3)
        }
        PagerSnapHelper().attachToRecyclerView(imagesList)
        root.addView(imagesList, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        root.addView(buildHeader(file), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))

        zoomBadge = UiKit.text(this, "", 13f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER
            setPadding(ViewerChrome.dp(this@ImageViewerActivity, 12), ViewerChrome.dp(this@ImageViewerActivity, 7),
                ViewerChrome.dp(this@ImageViewerActivity, 12), ViewerChrome.dp(this@ImageViewerActivity, 7))
            background = ViewerChrome.pill(this@ImageViewerActivity, 18, 0xCC1A1F33.toInt())
            visibility = View.GONE
        }
        root.addView(zoomBadge, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL
        ).apply { marginEnd = ViewerChrome.dp(this@ImageViewerActivity, 16) })

        root.addView(buildBottomBar(), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))

        setContentView(root)
        window.statusBarColor = 0xFF0B0E18.toInt()
        window.navigationBarColor = 0xFF0B0E18.toInt()

        imagesList.adapter = ImagesAdapter()
        imagesList.scrollToPosition(currentPosition)
        updateChrome(currentPosition)

        imagesList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val position = manager.findFirstCompletelyVisibleItemPosition()
                    .takeIf { it >= 0 }
                    ?: manager.findFirstVisibleItemPosition()
                if (position >= 0) {
                    updateChrome(position)
                }
            }
        })
    }

    private fun buildHeader(file: File): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ViewerChrome.dp(this@ImageViewerActivity, 10),
                ViewerChrome.statusBarHeight(this@ImageViewerActivity) + ViewerChrome.dp(this@ImageViewerActivity, 8),
                ViewerChrome.dp(this@ImageViewerActivity, 14), ViewerChrome.dp(this@ImageViewerActivity, 12))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF20B0E18.toInt(), 0x000B0E18)
            )
        }

        header.addView(ViewerChrome.iconButton(this, R.drawable.ic_viewer_back) { finish() }, LinearLayout.LayoutParams(
            ViewerChrome.dp(this, 40), ViewerChrome.dp(this, 40)
        ))

        titleView = UiKit.text(this, file.name, 16f, UiKit.TEXT, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = ViewerChrome.dp(this@ImageViewerActivity, 6)
        })

        counter = UiKit.text(this, "", 12.5f, UiKit.TEXT).apply {
            gravity = Gravity.CENTER
            setPadding(ViewerChrome.dp(this@ImageViewerActivity, 12), ViewerChrome.dp(this@ImageViewerActivity, 6),
                ViewerChrome.dp(this@ImageViewerActivity, 12), ViewerChrome.dp(this@ImageViewerActivity, 6))
            background = ViewerChrome.pill(this@ImageViewerActivity, 18, 0xCC1A1F33.toInt())
        }
        header.addView(counter, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        return header
    }

    private fun buildBottomBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ViewerChrome.dp(this@ImageViewerActivity, 14), ViewerChrome.dp(this@ImageViewerActivity, 8),
                ViewerChrome.dp(this@ImageViewerActivity, 14), ViewerChrome.dp(this@ImageViewerActivity, 20))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xF20B0E18.toInt(), 0x000B0E18)
            )
        }

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = ViewerChrome.pill(this@ImageViewerActivity, 24, 0xE61A1F33.toInt())
            setPadding(ViewerChrome.dp(this@ImageViewerActivity, 8), ViewerChrome.dp(this@ImageViewerActivity, 10),
                ViewerChrome.dp(this@ImageViewerActivity, 8), ViewerChrome.dp(this@ImageViewerActivity, 10))
        }

        actions.addView(actionItem(R.drawable.ic_viewer_share, getString(R.string.viewer_share)) { shareCurrent() }, weight())
        actions.addView(actionItem(R.drawable.ic_viewer_rotate, getString(R.string.viewer_rotate)) { rotateCurrent() }, weight())
        actions.addView(actionItem(R.drawable.ic_viewer_info, getString(R.string.viewer_info)) { showInfo() }, weight())
        actions.addView(actionItem(R.drawable.ic_viewer_delete, getString(R.string.viewer_delete)) { askDelete() }, weight())

        bar.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        hint = UiKit.text(this, getString(R.string.viewer_image_hint), 11.5f, 0x99EEF0FA.toInt()).apply {
            gravity = Gravity.CENTER
        }
        bar.addView(hint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = ViewerChrome.dp(this@ImageViewerActivity, 10) })

        return bar
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun actionItem(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { onClick() }
            setPadding(0, ViewerChrome.dp(this@ImageViewerActivity, 4), 0, ViewerChrome.dp(this@ImageViewerActivity, 4))
        }
        item.addView(ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(UiKit.TEXT)
            setPadding(ViewerChrome.dp(this@ImageViewerActivity, 2), ViewerChrome.dp(this@ImageViewerActivity, 2),
                ViewerChrome.dp(this@ImageViewerActivity, 2), ViewerChrome.dp(this@ImageViewerActivity, 2))
        }, LinearLayout.LayoutParams(ViewerChrome.dp(this, 22), ViewerChrome.dp(this, 22)))
        item.addView(UiKit.text(this, label, 11f, 0xCCEEF0FA.toInt()).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = ViewerChrome.dp(this@ImageViewerActivity, 5)
        })
        return item
    }

    private fun updateChrome(position: Int) {
        currentPosition = position
        val file = images.getOrNull(position) ?: return
        titleView.text = file.name
        counter.text = getString(R.string.viewer_page_of, position + 1, images.size)
        zoomBadge.visibility = View.GONE
    }

    private fun currentFile(): File? = images.getOrNull(currentPosition)

    private fun currentImage(): ZoomableImageView? {
        val holder = imagesList.findViewHolderForAdapterPosition(currentPosition) as? ImageHolder
        return holder?.image
    }

    private fun shareCurrent() {
        val file = currentFile() ?: return
        sharePaths(arrayListOf(file.absolutePath))
    }

    private fun rotateCurrent() {
        val image = currentImage() ?: return
        val drawable = image.drawable as? BitmapDrawable ?: return
        val source = drawable.bitmap ?: return
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        image.setPageBitmap(rotated)
        toast(R.string.viewer_rotated)
    }

    private fun showInfo() {
        val file = currentFile() ?: return
        PropertiesDialog(this, file.absolutePath, false)
    }

    private fun askDelete() {
        val file = currentFile() ?: return
        ConfirmationDialog(
            activity = this,
            message = getString(R.string.viewer_delete_confirmation, file.name),
            positive = R.string.yes,
            negative = R.string.no,
            dialogTitle = getString(R.string.viewer_delete)
        ) {
            if (file.delete()) {
                images.remove(file)
                if (images.isEmpty()) {
                    finish()
                } else {
                    imagesList.adapter?.notifyDataSetChanged()
                    updateChrome(currentPosition.coerceAtMost(images.size - 1))
                }
            } else {
                toast(R.string.viewer_delete_failed)
            }
        }
    }

    private inner class ImageHolder(val image: ZoomableImageView) : RecyclerView.ViewHolder(image)

    private inner class ImagesAdapter : RecyclerView.Adapter<ImageHolder>() {
        override fun getItemCount() = images.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ImageHolder {
            val image = ZoomableImageView(this@ImageViewerActivity).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(0xFF0B0E18.toInt())
            }
            return ImageHolder(image)
        }

        override fun onBindViewHolder(holder: ImageHolder, position: Int) {
            val file = images[position]
            val metrics = resources.displayMetrics
            holder.image.onZoomChanged = { scale ->
                if (position == currentPosition) {
                    if (scale > 1.05f) {
                        zoomBadge.text = String.format(Locale.US, "%.1f\u00D7", scale)
                        zoomBadge.visibility = View.VISIBLE
                    } else {
                        zoomBadge.visibility = View.GONE
                    }
                }
            }

            Glide.with(this@ImageViewerActivity)
                .asBitmap()
                .load(file)
                // a small fast copy lands first so the screen is never blank, then the full size one
                .thumbnail(0.12f)
                .format(DecodeFormat.PREFER_RGB_565)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .priority(com.bumptech.glide.Priority.HIGH)
                .dontAnimate()
                .override(metrics.widthPixels, metrics.heightPixels)
                .into(object : com.bumptech.glide.request.target.CustomTarget<Bitmap>() {
                    override fun onResourceReady(
                        resource: Bitmap,
                        transition: com.bumptech.glide.request.transition.Transition<in Bitmap>?
                    ) {
                        if (holder.bindingAdapterPosition == position) {
                            holder.image.setPageBitmap(resource)
                        }
                    }

                    override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                        holder.image.setPageBitmap(null)
                    }

                    override fun onLoadFailed(errorDrawable: android.graphics.drawable.Drawable?) {
                        holder.image.setPageBitmap(null)
                    }
                })
        }

        override fun onViewRecycled(holder: ImageHolder) {
            Glide.with(this@ImageViewerActivity).clear(holder.image)
            holder.image.onZoomChanged = null
            holder.image.setPageBitmap(null)
            super.onViewRecycled(holder)
        }
    }
}
