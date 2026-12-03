package org.fossify.filemanager.activities

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

/** Small helpers for the new modern dark screens. */
object UiKit {
    const val BG_TOP = 0xFF141828.toInt()
    const val BG_BOTTOM = 0xFF0D0F1A.toInt()
    const val CARD = 0xFF171B2E.toInt()
    const val CARD_BORDER = 0xFF232946.toInt()
    const val TEXT = 0xFFEEF0FA.toInt()
    const val MUTED = 0xFF8F96B8.toInt()
    const val VIOLET = 0xFF7C5CFF.toInt()
    const val TEAL = 0xFF00D1B2.toInt()
    const val ORANGE = 0xFFFF8A4C.toInt()
    const val YELLOW = 0xFFFFD166.toInt()
    const val RED = 0xFFFF5C7A.toInt()
    val PALETTE = intArrayOf(VIOLET, TEAL, ORANGE, YELLOW, 0xFF5A8CFF.toInt(), 0xFFFF6BB5.toInt())

    fun dp(ctx: Context, v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics
    ).toInt()

    fun background() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(BG_TOP, BG_BOTTOM)
    )

    fun card(ctx: Context, radiusDp: Int = 18, fill: Int = CARD) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(ctx, radiusDp).toFloat()
        setStroke(dp(ctx, 1), CARD_BORDER)
    }

    /** Rounded card that turns violet when selected. */
    fun cardState(ctx: Context): android.graphics.drawable.Drawable {
        fun shape(fill: Int, stroke: Int) = card(ctx, 16, fill).apply { setStroke(dp(ctx, 1), stroke) }
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_selected), shape(0x667C5CFF, VIOLET))
            addState(intArrayOf(), shape(CARD, CARD_BORDER))
        }
    }

    fun text(ctx: Context, s: String, sizeSp: Float, color: Int = TEXT, bold: Boolean = false) =
        TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun button(ctx: Context, s: String, colors: IntArray): TextView = TextView(ctx).apply {
        text = s
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        val pad = dp(ctx, 14)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
            cornerRadius = dp(ctx, 26).toFloat()
        }
        isClickable = true
        setOnTouchListener { v, e ->
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }
            false
        }
    }

    /** Fade and slide up each child, one after the other. */
    fun staggerIn(container: ViewGroup, startIndex: Int = 0) {
        for (i in startIndex until container.childCount) {
            val v = container.getChildAt(i)
            v.alpha = 0f
            v.translationY = dp(container.context, 24).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(((i - startIndex) * 45L).coerceAtMost(600L))
                .setDuration(320).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    fun humanSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = bytes.toDouble() / 1024
        var i = 0
        while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
        return String.format(Locale.US, if (v >= 100) "%.0f %s" else "%.1f %s", v, units[i])
    }

    /** A bar that fills from 0 to [fraction] when shown. */
    fun bar(ctx: Context, fraction: Float, color: Int): View = object : View(ctx) {
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFF262C47.toInt() }
        private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private var p = 0f
        init {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 700
                startDelay = 150
                interpolator = DecelerateInterpolator()
                addUpdateListener { p = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        override fun onDraw(c: Canvas) {
            val r = height / 2f
            c.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, bg)
            val w = (width * fraction.coerceIn(0.02f, 1f) * p)
            c.drawRoundRect(RectF(0f, 0f, w, height.toFloat()), r, r, fg)
        }
    }.apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 5)) }

    /** Donut chart whose slices sweep in. */
    class Donut(ctx: Context, private val parts: List<Pair<Float, Int>>, private val centerTop: String, private val centerBottom: String) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
        private val t1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXT; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; textSize = dp(ctx, 20).toFloat() }
        private val t2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MUTED; textAlign = Paint.Align.CENTER; textSize = dp(ctx, 11).toFloat() }
        private var progress = 0f
        init {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900
                interpolator = DecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        override fun onDraw(c: Canvas) {
            val sw = dp(context, 18).toFloat()
            paint.strokeWidth = sw
            val size = minOf(width, height) - sw
            val rect = RectF(sw / 2, sw / 2, sw / 2 + size, sw / 2 + size)
            paint.color = 0xFF2A3050.toInt()
            c.drawArc(rect, 0f, 360f, false, paint)
            var start = -90f
            val limit = 360f * progress
            var drawn = 0f
            for ((frac, color) in parts) {
                val sweep = (frac * 360f).coerceAtMost(limit - drawn)
                if (sweep <= 0f) break
                paint.color = color
                c.drawArc(rect, start, sweep, false, paint)
                start += frac * 360f
                drawn += frac * 360f
            }
            c.drawText(centerTop, width / 2f, height / 2f, t1)
            c.drawText(centerBottom, width / 2f, height / 2f + dp(context, 18), t2)
        }
    }
}
