package org.fossify.filemanager.views

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.fossify.filemanager.R
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.filemanager.activities.UiKit

/**
 * Bottom sheet with the main actions for one file or folder, opened on long press.
 * Slides up from the bottom, then the buttons pop in one after another.
 */
class FileActionsSheet(
    private val activity: BaseSimpleActivity,
    private val itemName: String,
    private val onAction: (Action) -> Unit,
    private val onDismissWithoutAction: () -> Unit,
    private val showRemoveFromRecents: Boolean = false,
) {
    enum class Action { COPY, MOVE, SHARE, TERMUX, NEOVIM, RENAME, VAULT, DELETE, REMOVE_FROM_RECENTS, MORE }

    companion object {
        private const val SHEET_FILL = 0xFF1A1F33.toInt()
        private const val PILL_FILL = 0xFF262C47.toInt()
        private const val BORDER = 0xFF2C3352.toInt()
        private const val TERMUX_GREEN = 0xFF1E7A4E.toInt()
        private const val NEOVIM_TEAL = 0xFF136E68.toInt()
        private const val SUBTITLE = 0xFF9FB0C9.toInt()
    }

    private var acted = false
    private var dialog: Dialog? = null

    private fun dp(v: Int) = UiKit.dp(activity, v)

    fun show() {
        val sheet = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(SHEET_FILL)
                cornerRadii = floatArrayOf(
                    dp(28).toFloat(), dp(28).toFloat(),
                    dp(28).toFloat(), dp(28).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setStroke(dp(1), BORDER)
            }
            isClickable = true
            layoutDirection = View.LAYOUT_DIRECTION_INHERIT
        }

        // grab handle
        sheet.addView(View(activity).apply {
            background = GradientDrawable().apply {
                setColor(0xFF3C4467.toInt())
                cornerRadius = dp(2).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(44), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
            bottomMargin = dp(10)
        })

        // file name
        sheet.addView(UiKit.text(activity, itemName, 19f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })

        // copy / move / share pills
        val pills = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        sheet.addView(pills, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12)
        })
        addPill(pills, activity.getString(R.string.sheet_copy), Action.COPY)
        addPill(pills, activity.getString(R.string.sheet_move), Action.MOVE)
        addPill(pills, activity.getString(R.string.sheet_share), Action.SHARE)

        // open in Termux
        val termuxIcon = TextView(activity).apply {
            text = ">_"
            setTextColor(Color.WHITE)
            textSize = 11f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(0xFF1F9D55.toInt())
                cornerRadius = dp(8).toFloat()
            }
        }
        sheet.addView(
            launcherRow(
                label = activity.getString(R.string.open_in_termux),
                subtitle = activity.getString(R.string.termux_sheet_subtitle),
                colors = intArrayOf(0xFF20253C.toInt(), TERMUX_GREEN),
                icon = termuxIcon,
                action = Action.TERMUX
            )
        )

        // open in Neovim
        sheet.addView(
            launcherRow(
                label = activity.getString(R.string.open_in_neovim),
                subtitle = activity.getString(R.string.neovim_sheet_subtitle),
                colors = intArrayOf(0xFF20253C.toInt(), NEOVIM_TEAL),
                icon = LeafView(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                },
                action = Action.NEOVIM
            )
        )

        sheet.addView(textRow(activity.getString(R.string.sheet_rename), UiKit.TEXT, Action.RENAME))
        if (showRemoveFromRecents) {
            sheet.addView(textRow(activity.getString(R.string.remove_from_recents), UiKit.MUTED, Action.REMOVE_FROM_RECENTS))
        }
        sheet.addView(textRow(activity.getString(R.string.vault_add_action), UiKit.TEAL, Action.VAULT))
        sheet.addView(textRow(activity.getString(R.string.sheet_delete), UiKit.RED, Action.DELETE))

        sheet.addView(UiKit.text(activity, activity.getString(R.string.sheet_more), 12.5f, UiKit.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(6))
            isClickable = true
            setOnClickListener { pick(Action.MORE) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val container = FrameLayout(activity)
        container.addView(sheet, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        container.setOnClickListener { dismiss() }

        val d = Dialog(activity)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(container)
        d.setCanceledOnTouchOutside(true)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(0.62f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        d.setOnDismissListener { if (!acted) onDismissWithoutAction() }
        dialog = d
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        // slide the sheet up, then pop the buttons in
        sheet.translationY = dp(700).toFloat()
        sheet.animate().translationY(0f).setDuration(280)
            .setInterpolator(DecelerateInterpolator(1.6f)).start()
        for (i in 2 until sheet.childCount) {
            val child = sheet.getChildAt(i)
            child.alpha = 0f
            child.scaleX = 0.9f
            child.scaleY = 0.9f
            child.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay((70 + (i - 2) * 45).toLong())
                .setDuration(240)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        }
    }

    private fun addPill(parent: LinearLayout, text: String, action: Action) {
        val pill = UiKit.text(activity, text, 15f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(15), dp(8), dp(15))
            background = GradientDrawable().apply {
                setColor(PILL_FILL)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), BORDER)
            }
            isClickable = true
            setOnClickListener { pick(action) }
        }
        parent.addView(pill, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        })
    }

    private fun launcherRow(label: String, subtitle: String, colors: IntArray, icon: View, action: Action): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), BORDER)
            }
            isClickable = true
            setOnClickListener { pick(action) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)).apply {
                topMargin = dp(10)
            }
        }

        if (icon.layoutParams == null) {
            row.addView(icon, LinearLayout.LayoutParams(dp(30), dp(30)))
        } else {
            row.addView(icon)
        }
        row.addView(UiKit.text(activity, label, 15f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            maxLines = 1
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = dp(10)
        })
        row.addView(UiKit.text(activity, subtitle, 11f, SUBTITLE).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            maxLines = 1
        })
        return row
    }

    private fun textRow(label: String, color: Int, action: Action): TextView =
        UiKit.text(activity, label, 15f, color, false).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(dp(18), 0, dp(18), 0)
            background = GradientDrawable().apply {
                setColor(PILL_FILL)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), BORDER)
            }
            isClickable = true
            setOnClickListener { pick(action) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)).apply {
                topMargin = dp(10)
            }
        }

    private fun pick(action: Action) {
        acted = true
        dialog?.dismiss()
        activity.window?.decorView?.postDelayed({ onAction(action) }, 120)
    }

    private fun dismiss() {
        dialog?.dismiss()
    }

    /** Small leaf mark for the Neovim row. */
    private class LeafView(ctx: Context) : View(ctx) {
        private val density = ctx.resources.displayMetrics.density
        private val leaf = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6FE3B0.toInt()
            style = Paint.Style.FILL
        }
        private val rib = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0E3B34.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * density
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val path = Path().apply {
                moveTo(w * 0.10f, h * 0.90f)
                cubicTo(w * 0.06f, h * 0.34f, w * 0.44f, h * 0.04f, w * 0.94f, h * 0.08f)
                cubicTo(w * 0.96f, h * 0.62f, w * 0.58f, h * 0.96f, w * 0.10f, h * 0.90f)
                close()
            }
            canvas.drawPath(path, leaf)
            canvas.drawLine(w * 0.16f, h * 0.84f, w * 0.82f, h * 0.16f, rib)
        }
    }
}
