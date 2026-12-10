package org.fossify.filemanager.viewers

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.filemanager.R
import org.fossify.filemanager.activities.UiKit

/** Shared pieces of the viewer screens, so all four look like one app. */
object ViewerChrome {
    const val PILL_FILL = 0xFF1A1F33.toInt()
    const val PILL_BORDER = 0xFF2C3352.toInt()

    fun dp(ctx: Context, value: Int) = UiKit.dp(ctx, value)

    fun statusBarHeight(ctx: Context): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(ctx, 24)
    }

    /** Violet app bar with the back arrow, a centered title and any end icons. */
    fun appBar(
        activity: BaseSimpleActivity,
        title: String,
        subtitle: String? = null,
        endIcons: List<Pair<Int, () -> Unit>> = emptyList(),
        onBack: () -> Unit,
    ): LinearLayout {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(activity.getProperPrimaryColor())
            setPadding(dp(activity, 8), statusBarHeight(activity) + dp(activity, 8), dp(activity, 8), dp(activity, 8))
        }

        bar.addView(iconButton(activity, R.drawable.ic_viewer_back, onBack), LinearLayout.LayoutParams(
            dp(activity, 40), dp(activity, 40)
        ))

        val titles = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        titles.addView(UiKit.text(activity, title, 17f, 0xFFFFFFFF.toInt(), true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            gravity = Gravity.CENTER
        })
        if (!subtitle.isNullOrEmpty()) {
            titles.addView(UiKit.text(activity, subtitle, 11.5f, 0xCCFFFFFF.toInt()).apply {
                maxLines = 1
                gravity = Gravity.CENTER
            })
        }
        bar.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        endIcons.forEach { (iconRes, action) ->
            bar.addView(iconButton(activity, iconRes, action), LinearLayout.LayoutParams(
                dp(activity, 40), dp(activity, 40)
            ))
        }
        if (endIcons.isEmpty()) {
            bar.addView(View(activity), LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40)))
        }

        return bar
    }

    fun iconButton(ctx: Context, iconRes: Int, onClick: () -> Unit): ImageView = ImageView(ctx).apply {
        setImageDrawable(ContextCompat.getDrawable(ctx, iconRes)?.mutate()?.apply {
            setTint(0xFFFFFFFF.toInt())
        })
        setPadding(dp(ctx, 9), dp(ctx, 9), dp(ctx, 9), dp(ctx, 9))
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun pill(ctx: Context, radiusDp: Int = 26, fill: Int = PILL_FILL): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(ctx, radiusDp).toFloat()
        setStroke(dp(ctx, 1), PILL_BORDER)
    }

    /** A round, violet action button with a glyph on it. */
    fun roundButton(ctx: Context, glyph: String, sizeDp: Int, colors: IntArray, onClick: () -> Unit): TextView =
        UiKit.text(ctx, glyph, (sizeDp * 0.42f), 0xFFFFFFFF.toInt(), true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply {
                shape = GradientDrawable.OVAL
            }
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun caption(ctx: Context, text: String, color: Int = UiKit.MUTED, sizeSp: Float = 11.5f): TextView =
        UiKit.text(ctx, text, sizeSp, color).apply { gravity = Gravity.CENTER }

    fun boldLabel(ctx: Context, text: String, sizeSp: Float = 11f, color: Int = UiKit.MUTED): TextView =
        UiKit.text(ctx, text, sizeSp, color).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

    fun tintSeekBar(seekBar: android.widget.SeekBar, color: Int) {
        seekBar.progressTintList = ColorStateList.valueOf(color)
        seekBar.thumbTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
        seekBar.progressBackgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
    }
}
