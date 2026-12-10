package org.fossify.filemanager.viewers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * An image view with pinch zoom, double tap zoom and dragging, written here instead of
 * pulling in another library. While it is zoomed in it keeps the touch for itself, so the
 * pager behind it does not take the gesture away mid pan.
 */
class ZoomableImageView(context: Context) : ImageView(context) {
    private val drawMatrix = Matrix()
    private val scaleDetector: ScaleGestureDetector
    private val tapDetector: GestureDetector

    private var baseScale = 1f
    private var userScale = 1f
    private var panX = 0f
    private var panY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var contentWidth = 0
    private var contentHeight = 0

    /** Told the current zoom factor, so a viewer can show a "1.8x" badge. */
    var onZoomChanged: ((Float) -> Unit)? = null

    init {
        scaleType = ScaleType.MATRIX
        scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomBy(detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        })
        tapDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (userScale > 1.15f) {
                    resetZoom()
                } else {
                    zoomBy(2.5f, e.x, e.y)
                }
                return true
            }

            override fun onDown(e: MotionEvent): Boolean = true
        })
    }

    fun setPageBitmap(bitmap: Bitmap?) {
        if (bitmap == null) {
            setImageDrawable(null)
            contentWidth = 0
            contentHeight = 0
            return
        }

        contentWidth = bitmap.width
        contentHeight = bitmap.height
        setImageBitmap(bitmap)
        userScale = 1f
        panX = 0f
        panY = 0f
        post { fitToView() }
    }

    fun resetZoom() {
        userScale = 1f
        panX = 0f
        panY = 0f
        updateMatrix()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToView()
    }

    private fun fitToView() {
        if (contentWidth <= 0 || contentHeight <= 0 || width <= 0 || height <= 0) {
            return
        }
        baseScale = min(width.toFloat() / contentWidth, height.toFloat() / contentHeight)
        updateMatrix()
    }

    private fun updateMatrix() {
        if (contentWidth <= 0 || contentHeight <= 0 || width <= 0 || height <= 0) {
            return
        }
        val scale = baseScale * userScale
        val drawWidth = contentWidth * scale
        val drawHeight = contentHeight * scale
        val maxPanX = max(0f, (drawWidth - width) / 2f)
        val maxPanY = max(0f, (drawHeight - height) / 2f)
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)

        drawMatrix.reset()
        drawMatrix.postScale(scale, scale)
        drawMatrix.postTranslate((width - drawWidth) / 2f + panX, (height - drawHeight) / 2f + panY)
        imageMatrix = drawMatrix
        onZoomChanged?.invoke(userScale)
    }

    /** Zooms around the point under the fingers, keeping it where it is. */
    private fun zoomBy(factor: Float, focusX: Float, focusY: Float) {
        val target = (userScale * factor).coerceIn(1f, MAX_ZOOM)
        if (abs(target - userScale) < 0.001f) {
            return
        }

        val ratio = target / userScale
        val centerX = width / 2f
        val centerY = height / 2f
        panX = focusX - centerX - (focusX - centerX - panX) * ratio
        panY = focusY - centerY - (focusY - centerY - panY) * ratio
        userScale = target
        updateMatrix()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        tapDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                dragging = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && event.pointerCount == 1 && userScale > 1.01f) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    if (!dragging && (abs(dx) > DRAG_SLOP || abs(dy) > DRAG_SLOP)) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        panX += dx
                        panY += dy
                        updateMatrix()
                    }
                    lastX = event.x
                    lastY = event.y
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }

        return true
    }

    companion object {
        private const val MAX_ZOOM = 5f
        private const val DRAG_SLOP = 4f
    }
}
