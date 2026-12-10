package org.fossify.filemanager.helpers

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import org.fossify.filemanager.extensions.config

/**
 * Turns the customization choices into colors and shapes. Kept small and plain so the screens
 * just ask for a background, a card radius or a shaped icon.
 */
object ThemeKit {
    const val BG_TOP = 0xFF141828.toInt()
    const val BG_BOTTOM = 0xFF0D0F1A.toInt()
    const val BLACK = 0xFF000000.toInt()

    fun backgroundTop(config: Config): Int = if (config.trueBlack) BLACK else BG_TOP

    fun backgroundBottom(config: Config): Int = if (config.trueBlack) BLACK else BG_BOTTOM

    fun background(config: Config) = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(backgroundTop(config), backgroundBottom(config))
    )

    fun cardRadius(config: Config): Int = config.cornerRadius.coerceIn(0, 28)

    /** Radius in dp for thumbnails; a circle gets a radius larger than any thumbnail. */
    fun thumbnailRadius(config: Config): Int =
        if (config.iconShape == Config.SHAPE_CIRCLE) 400 else cardRadius(config).coerceAtLeast(6)

    /**
     * A transparent shape used as an icon mask. The view clips its content to this outline, so a
     * photo thumbnail or a file icon is cut to the chosen shape without touching the image itself.
     * Returns null for square icons, which need no clipping.
     */
    fun iconMask(context: Context): GradientDrawable? {
        val config = context.config
        if (config.iconShape == Config.SHAPE_SQUARE) {
            return null
        }

        val drawable = GradientDrawable()
        if (config.iconShape == Config.SHAPE_CIRCLE) {
            drawable.shape = GradientDrawable.OVAL
        } else {
            drawable.cornerRadius = context.resources.displayMetrics.density * cardRadius(config).coerceAtLeast(6)
        }
        drawable.setColor(Color.TRANSPARENT)
        return drawable
    }

    /** The accent color: the wallpaper color when that is on, otherwise the app's own. */
    fun accent(context: Context, fallback: Int): Int {
        val config = context.config
        return if (config.themeFromWallpaper && config.wallpaperPrimaryColor != 0) {
            config.wallpaperPrimaryColor
        } else {
            fallback
        }
    }

    /**
     * Cuts an icon to the chosen shape: a square, a rounded square or a circle. The icon is
     * drawn into a bitmap of the requested size and clipped, which works for any drawable.
     */
    fun shapeIcon(icon: Drawable, shape: Int, sizePx: Int, radiusFraction: Float = 0.22f): Drawable {
        if (shape == Config.SHAPE_SQUARE) {
            return icon
        }

        val size = sizePx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val path = Path()
        if (shape == Config.SHAPE_CIRCLE) {
            path.addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW)
        } else {
            val radius = size * radiusFraction
            path.addRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(path)
        icon.setBounds(0, 0, size, size)
        icon.draw(canvas)
        canvas.restore()
        return BitmapDrawable(null, bitmap)
    }

    /**
     * The most present strong color in the wallpaper, used as the theme color. The wallpaper is
     * downscaled first, then pixels are bucketed by hue so one bright spot does not win.
     */
    fun sampleWallpaperColor(context: Context): Int? {
        return try {
            val wallpaper = WallpaperManager.getInstance(context).drawable ?: return null
            val width = 48
            val height = 48
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            wallpaper.setBounds(0, 0, width, height)
            wallpaper.draw(canvas)

            val buckets = HashMap<Int, IntArray>()
            for (x in 0 until width) {
                for (y in 0 until height) {
                    val color = bitmap.getPixel(x, y)
                    val hsv = FloatArray(3)
                    Color.colorToHSV(color, hsv)
                    if (hsv[1] < 0.25f || hsv[2] < 0.2f) {
                        continue
                    }
                    val bucket = (hsv[0] / 30f).toInt()
                    val entry = buckets.getOrPut(bucket) { IntArray(4) }
                    entry[0] += Color.red(color)
                    entry[1] += Color.green(color)
                    entry[2] += Color.blue(color)
                    entry[3] += 1
                }
            }

            bitmap.recycle()
            val best = buckets.values.maxByOrNull { it[3] } ?: return null
            if (best[3] == 0) {
                return null
            }

            val red = best[0] / best[3]
            val green = best[1] / best[3]
            val blue = best[2] / best[3]
            val hsv = FloatArray(3)
            Color.colorToHSV(Color.rgb(red, green, blue), hsv)
            hsv[1] = hsv[1].coerceAtLeast(0.55f)
            hsv[2] = hsv[2].coerceIn(0.55f, 0.85f)
            Color.HSVToColor(hsv)
        } catch (e: Exception) {
            null
        }
    }
}
