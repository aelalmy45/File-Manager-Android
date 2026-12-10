package org.fossify.filemanager.activities

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.extensions.config
import org.fossify.filemanager.helpers.Config
import org.fossify.filemanager.helpers.ThemeKit

/**
 * The customization screen from the approved mockup: a live preview on top, then icon shape,
 * corner radius, background and text size, and the theme color. Every change applies at once,
 * there is no save button.
 */
class CustomizationActivity : SimpleActivity() {
    private lateinit var content: LinearLayout
    private lateinit var previewFolderIcon: ImageView
    private lateinit var previewFileIcon: ImageView
    private lateinit var previewCard: LinearLayout
    private lateinit var radiusBadge: TextView

    private val shapes = intArrayOf(Config.SHAPE_SQUARE, Config.SHAPE_ROUNDED, Config.SHAPE_CIRCLE)
    private val shapeLabels = intArrayOf(R.string.shape_square, R.string.shape_rounded, R.string.shape_circle)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { clipToPadding = false }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeKit.background(config)
            setPadding(dp(16), dp(10), dp(16), dp(28))
        }
        scroll.addView(content)
        setContentView(scroll)
        window.statusBarColor = getProperPrimaryColor()
        window.navigationBarColor = ThemeKit.backgroundBottom(config)

        buildTopBar()
        buildPreview()
        buildIconShape()
        buildCornerRadius()
        buildBackgroundAndFont()
        buildThemeColor()
        content.addView(UiKit.text(this, getString(R.string.customization_applies_immediately), 11.5f, UiKit.MUTED).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) })

        refreshPreview()
    }

    private fun dp(value: Int) = UiKit.dp(this, value)

    private fun sectionLabel(text: String): TextView =
        UiKit.text(this, text, 12.5f, UiKit.MUTED).apply {
            setPadding(dp(4), dp(16), dp(4), dp(6))
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(if (config.trueBlack) 0xFF0A0A0A.toInt() else UiKit.CARD)
            cornerRadius = dp(ThemeKit.cardRadius(config)).toFloat()
            setStroke(dp(1), UiKit.CARD_BORDER)
        }
        setPadding(dp(14), dp(14), dp(14), dp(14))
    }

    private fun buildTopBar() {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_viewer_back)
            setColorFilter(UiKit.TEXT)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(36), dp(36)))

        bar.addView(UiKit.text(this, getString(R.string.customization), 18f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        bar.addView(UiKit.text(this, getString(R.string.customization_reset), 13f, getProperPrimaryColor()).apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { resetToDefaults() }
        })
        content.addView(bar)
    }

    private fun buildPreview() {
        content.addView(sectionLabel(getString(R.string.customization_preview)))

        val wrapper = card()
        val preview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF000000.toInt() else UiKit.BG_BOTTOM)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            clipToOutline = true
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(getProperPrimaryColor())
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        header.addView(UiKit.text(this, "\u22EF", 15f, 0xFFFFFFFF.toInt(), true))
        header.addView(UiKit.text(this, getString(R.string.customization_preview_title), 12.5f, 0xFFFFFFFF.toInt(), true).apply {
            gravity = Gravity.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        preview.addView(header)

        val folderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        previewFolderIcon = ImageView(this).apply { setImageResource(R.drawable.ic_folder_vector) }
        folderRow.addView(previewFolderIcon, LinearLayout.LayoutParams(dp(30), dp(30)))
        folderRow.addView(
            UiKit.text(this, getString(R.string.customization_preview_folder), 13f, UiKit.TEXT, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) }
        )
        preview.addView(folderRow)

        val fileRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        previewFileIcon = ImageView(this).apply { setImageResource(R.drawable.ic_viewer_info) }
        fileRow.addView(previewFileIcon, LinearLayout.LayoutParams(dp(30), dp(30)))
        fileRow.addView(
            UiKit.text(this, getString(R.string.customization_preview_file), 13f, UiKit.TEXT),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) }
        )
        preview.addView(fileRow)

        wrapper.addView(preview)
        previewCard = preview
        content.addView(wrapper)
    }

    private fun buildIconShape() {
        content.addView(sectionLabel(getString(R.string.icon_shape)))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        shapes.forEachIndexed { index, shape ->
            val option = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(10))
                background = optionBackground(config.iconShape == shape)
                isClickable = true
                setOnClickListener {
                    config.iconShape = shape
                    rebuild()
                }
            }

            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(getProperPrimaryColor())
                    cornerRadius = when (shape) {
                        Config.SHAPE_SQUARE -> 0f
                        Config.SHAPE_CIRCLE -> dp(18).toFloat()
                        else -> dp(6).toFloat()
                    }
                    if (shape == Config.SHAPE_CIRCLE) {
                        setShape(GradientDrawable.OVAL)
                    }
                }
            }
            option.addView(swatch, LinearLayout.LayoutParams(dp(34), dp(34)))
            option.addView(UiKit.text(this, getString(shapeLabels[index]), 12f, UiKit.TEXT, config.iconShape == shape).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })

            row.addView(option, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (index != shapes.lastIndex) marginEnd = dp(10)
            })
        }

        content.addView(row)
    }

    private fun buildCornerRadius() {
        content.addView(sectionLabel(getString(R.string.corner_radius_section)))
        val wrapper = card()

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        radiusBadge = UiKit.text(this, config.cornerRadius.toString(), 12f, getProperPrimaryColor(), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(0x337C5CFF)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), getProperPrimaryColor())
            }
        }
        titleRow.addView(radiusBadge)
        titleRow.addView(UiKit.text(this, getString(R.string.corner_radius_section), 15f, UiKit.TEXT, true).apply {
            gravity = Gravity.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrapper.addView(titleRow)

        val seek = SeekBar(this).apply {
            max = 28
            progress = config.cornerRadius.coerceIn(0, 28)
            progressTintList = android.content.res.ColorStateList.valueOf(getProperPrimaryColor())
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    config.cornerRadius = progress
                    radiusBadge.text = progress.toString()
                    applyRadiusLive()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
            })
        }
        wrapper.addView(seek, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val ends = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        ends.addView(UiKit.text(this, getString(R.string.corner_sharp), 11f, UiKit.MUTED), LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        ends.addView(UiKit.text(this, getString(R.string.corner_round), 11f, UiKit.MUTED).apply {
            gravity = Gravity.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrapper.addView(ends)

        content.addView(wrapper)
    }

    private fun buildBackgroundAndFont() {
        content.addView(sectionLabel(getString(R.string.background_and_font)))
        val wrapper = card()

        val blackRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val blackTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        blackTexts.addView(UiKit.text(this, getString(R.string.true_black), 15f, UiKit.TEXT, true))
        blackTexts.addView(UiKit.text(this, getString(R.string.true_black_description), 11.5f, UiKit.MUTED))
        blackRow.addView(blackTexts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val blackSwitch = Switch(this).apply {
            isChecked = config.trueBlack
            setOnCheckedChangeListener { _, checked ->
                config.trueBlack = checked
                rebuild()
            }
        }
        blackRow.addView(blackSwitch)
        wrapper.addView(blackRow)

        wrapper.addView(View(this).apply { setBackgroundColor(UiKit.CARD_BORDER) }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(1)
        ).apply { topMargin = dp(12); bottomMargin = dp(12) })

        wrapper.addView(UiKit.text(this, getString(R.string.font_size), 15f, UiKit.TEXT, true))
        val fontRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val sizes = intArrayOf(115, 100, 85)
        val labels = intArrayOf(R.string.font_large, R.string.font_normal, R.string.font_small)
        sizes.forEachIndexed { index, size ->
            val selected = config.fontSize == size || (index == 1 && config.fontSize == 100)
            val option = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(8))
                background = optionBackground(selected)
                isClickable = true
                setOnClickListener {
                    config.fontSize = size
                    rebuild()
                }
            }
            option.addView(UiKit.text(this, "Aa", 20f, UiKit.TEXT, selected).apply { gravity = Gravity.CENTER })
            option.addView(UiKit.text(this, getString(labels[index]), 11.5f, UiKit.MUTED).apply { gravity = Gravity.CENTER })
            fontRow.addView(option, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (index != sizes.lastIndex) marginEnd = dp(8)
            })
        }
        wrapper.addView(fontRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        content.addView(wrapper)
    }

    private fun buildThemeColor() {
        content.addView(sectionLabel(getString(R.string.theme_color)))
        val wrapper = card()

        val wallpaperRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(UiKit.text(this, getString(R.string.theme_from_wallpaper), 15f, UiKit.TEXT, true))
        texts.addView(UiKit.text(this, getString(R.string.theme_from_wallpaper_description), 11.5f, UiKit.MUTED))
        wallpaperRow.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        wallpaperRow.addView(Switch(this).apply {
            isChecked = config.themeFromWallpaper
            setOnCheckedChangeListener { _, checked ->
                config.themeFromWallpaper = checked
                if (checked) {
                    val sampled = ThemeKit.sampleWallpaperColor(this@CustomizationActivity)
                    if (sampled != null) {
                        config.wallpaperPrimaryColor = sampled
                    } else {
                        toast(R.string.theme_wallpaper_failed)
                    }
                }
                rebuild()
            }
        })
        wrapper.addView(wallpaperRow)

        val colors = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val palette = intArrayOf(0xFF5A8CFF.toInt(), 0xFFFF6BB5.toInt(), UiKit.ORANGE, UiKit.TEAL, UiKit.VIOLET)
        palette.forEach { color ->
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(2), if (color == getProperPrimaryColor()) Color.WHITE else Color.TRANSPARENT)
                }
                isClickable = true
                setOnClickListener {
                    config.themeFromWallpaper = false
                    config.primaryColor = color
                    rebuild()
                }
            }
            colors.addView(dot, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(10) })
        }

        val wallpaperSwatch = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
                UiKit.VIOLET, UiKit.TEAL, UiKit.ORANGE
            )).apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            isClickable = true
            setOnClickListener {
                val sampled = ThemeKit.sampleWallpaperColor(this@CustomizationActivity)
                if (sampled != null) {
                    config.wallpaperPrimaryColor = sampled
                    config.themeFromWallpaper = true
                    rebuild()
                } else {
                    toast(R.string.theme_wallpaper_failed)
                }
            }
        }
        colors.addView(wallpaperSwatch, LinearLayout.LayoutParams(dp(34), dp(30)))

        wrapper.addView(colors, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        content.addView(wrapper)
    }

    private fun optionBackground(selected: Boolean): GradientDrawable = GradientDrawable().apply {
        setColor(if (selected) 0x337C5CFF else 0x1AFFFFFF)
        cornerRadius = dp(14).toFloat()
        setStroke(dp(if (selected) 2 else 1), if (selected) getProperPrimaryColor() else UiKit.CARD_BORDER)
    }

    private fun applyRadiusLive() {
        previewCard.background = GradientDrawable().apply {
            setColor(if (config.trueBlack) 0xFF000000.toInt() else UiKit.BG_BOTTOM)
            cornerRadius = dp(ThemeKit.cardRadius(config)).toFloat()
            setStroke(dp(1), UiKit.CARD_BORDER)
        }
    }

    private fun refreshPreview() {
        val size = dp(30)
        val folderIcon = ContextCompat.getDrawable(this, R.drawable.ic_folder_vector)
        val fileIcon = ContextCompat.getDrawable(this, R.drawable.ic_viewer_info)
        if (folderIcon != null) {
            previewFolderIcon.setImageDrawable(ThemeKit.shapeIcon(folderIcon, config.iconShape, size))
        }
        if (fileIcon != null) {
            previewFileIcon.setImageDrawable(ThemeKit.shapeIcon(fileIcon, config.iconShape, size))
        }
        previewFolderIcon.setColorFilter(getProperPrimaryColor())
        previewFileIcon.setColorFilter(UiKit.TEAL)
        applyRadiusLive()
    }

    /** Rebuilds the screen so every option shows its new state. */
    private fun rebuild() {
        val scrollY = (content.parent as? ScrollView)?.scrollY ?: 0
        content.removeAllViews()
        buildTopBar()
        buildPreview()
        buildIconShape()
        buildCornerRadius()
        buildBackgroundAndFont()
        buildThemeColor()
        content.addView(UiKit.text(this, getString(R.string.customization_applies_immediately), 11.5f, UiKit.MUTED).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) })
        content.background = ThemeKit.background(config)
        window.statusBarColor = getProperPrimaryColor()
        window.navigationBarColor = ThemeKit.backgroundBottom(config)
        refreshPreview()
        (content.parent as? ScrollView)?.post { (content.parent as? ScrollView)?.scrollTo(0, scrollY) }
    }

    private fun resetToDefaults() {
        config.iconShape = Config.SHAPE_ROUNDED
        config.cornerRadius = 16
        config.trueBlack = false
        config.themeFromWallpaper = false
        config.fontSize = 100
        rebuild()
    }
}
