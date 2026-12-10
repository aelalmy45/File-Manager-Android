package org.fossify.filemanager.activities

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.extensions.config
import org.fossify.filemanager.helpers.ThemeKit
import org.fossify.filemanager.helpers.VaultBiometrics
import org.fossify.filemanager.helpers.VaultCrypto
import org.fossify.filemanager.helpers.CrashLog
import org.fossify.filemanager.helpers.PinBuffer
import org.fossify.filemanager.helpers.RenamePlan
import org.fossify.filemanager.helpers.VaultEntry
import org.fossify.filemanager.helpers.VaultStore
import org.fossify.filemanager.viewers.ViewerRouter
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import javax.crypto.SecretKey

/**
 * The vault from the approved mockups: a PIN pad when locked, the file list when open, and the
 * warning sheet before any file is moved in.
 *
 * The files live encrypted in the app's private folder, so they leave their original place and no
 * other app can read them. The PIN is the only key: nothing here can recover a forgotten PIN, and
 * the warning says so before the first file goes in.
 */
class VaultActivity : SimpleActivity() {
    private lateinit var store: VaultStore
    private lateinit var body: LinearLayout
    private var dataKey: SecretKey? = null
    private var pinInput = PinBuffer()
    private var firstPin = ""
    private var confirmingPin = false
    private var entries = listOf<VaultEntry>()
    private var notice: TextView? = null
    private val openThread = Executors.newSingleThreadExecutor()

    private val bio by lazy { VaultBiometrics(this) }

    private var pendingPaths: ArrayList<String>? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) {
            return@registerForActivityResult
        }
        addFiles(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = VaultStore(File(filesDir, "vault"))
        pendingPaths = intent.getStringArrayListExtra(EXTRA_IMPORT_PATHS)
        val scroll = ScrollView(this).apply { clipToPadding = false }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeKit.background(config)
            setPadding(dp(16), dp(10), dp(16), dp(24))
        }
        scroll.addView(body)
        setContentView(scroll)
        window.statusBarColor = getProperPrimary()
        window.navigationBarColor = ThemeKit.backgroundBottom(config)

        when {
            !store.isSetUp() -> renderSetup()
            else -> renderLocked()
        }
    }

    override fun onDestroy() {
        openThread.shutdown()
        clearPreviewCache()
        super.onDestroy()
    }

    private fun dp(value: Int) = UiKit.dp(this, value)

    private fun getProperPrimary(): Int = ThemeKit.accent(this, UiKit.VIOLET)

    private fun clearBody() {
        body.removeAllViews()
    }

    // ---------------------------------------------------------------- header

    private fun addHeader(title: String) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(10))
        }
        val back = ImageView(this).apply {
            setImageResource(R.drawable.ic_viewer_back)
            setColorFilter(UiKit.TEXT)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { finish() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(42), dp(42)))
        val label = UiKit.text(this, title, 17f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER
        }
        bar.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(View(this), LinearLayout.LayoutParams(dp(42), dp(1)))
        body.addView(bar)
    }

    // ---------------------------------------------------------------- setup

    private fun renderSetup() {
        clearBody()
        addHeader(getString(R.string.vault_title))
        val title = if (confirmingPin) R.string.vault_confirm_title else R.string.vault_setup_title
        body.addView(
            UiKit.text(this, getString(title), 20f, UiKit.TEXT, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(6))
            }
        )
        body.addView(
            UiKit.text(this, getString(R.string.vault_setup_subtitle), 13f, UiKit.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(dp(18), 0, dp(18), dp(4))
            }
        )
        addPinDots()
        addKeypad()
    }

    // ---------------------------------------------------------------- locked

    private fun renderLocked() {
        clearBody()
        pinInput.clear()
        addHeader(getString(R.string.vault_title))

        val circle = ImageView(this).apply {
            setImageResource(R.drawable.ic_vault_lock)
            setColorFilter(UiKit.TEXT)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x1A7C5CFF)
                setStroke(dp(1), 0x667C5CFF)
            }
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        body.addView(circle, LinearLayout.LayoutParams(dp(110), dp(110)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(28)
        })

        body.addView(
            UiKit.text(this, getString(R.string.vault_locked_title), 20f, UiKit.TEXT, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(8))
            }
        )
        body.addView(
            UiKit.text(this, getString(R.string.vault_locked_subtitle), 13f, UiKit.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), 0, dp(20), 0)
            }
        )
        addPinDots()
        addKeypad()

        body.addView(
            UiKit.text(this, getString(R.string.vault_forgot_pin), 13f, UiKit.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(8))
                setOnClickListener { showNoRecoveryDialog() }
            }
        )
        body.addView(
            UiKit.text(this, getString(R.string.vault_footer_pin), 11.5f, UiKit.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(10), dp(20), 0)
            }
        )
    }

    private var dotsRow: LinearLayout? = null
    private var pinError: TextView? = null

    private fun addPinDots() {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(6))
        }
        for (i in 0 until 4) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (pinInput.size > i) getProperPrimary() else Color.TRANSPARENT)
                    setStroke(dp(1), 0xFF3A4166.toInt())
                }
            }
            row.addView(dot, LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                leftMargin = dp(7)
                rightMargin = dp(7)
            })
        }
        dotsRow = row
        body.addView(row)
        pinError = UiKit.text(this, getString(R.string.vault_pin_wrong), 12.5f, UiKit.RED).apply {
            gravity = Gravity.CENTER
            visibility = View.INVISIBLE
            setPadding(0, dp(4), 0, 0)
        }
        body.addView(pinError)
    }

    private fun addKeypad() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF0A0A0A.toInt() else UiKit.CARD)
                cornerRadius = dp(ThemeKit.cardRadius(config).coerceAtLeast(16)).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            setPadding(dp(8), dp(14), dp(8), dp(14))
        }

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(BACKSPACE, "0", if (bio.isAvailable() && bio.isEnabled()) BIOMETRIC else "")
        )
        for (keys in rows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (key in keys) {
                row.addView(keypadKey(key), LinearLayout.LayoutParams(0, dp(64), 1f))
            }
            card.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }

        body.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })
    }

    private fun keypadKey(key: String): View {
        if (key.isEmpty()) {
            return View(this)
        }

        if (key == BIOMETRIC) {
            return TextView(this).apply {
                text = getString(R.string.vault_biometric)
                gravity = Gravity.CENTER
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(UiKit.TEAL)
                isClickable = true
                setOnClickListener { unlockWithBiometrics() }
            }
        }

        if (key == BACKSPACE) {
            return LinearLayout(this).apply {
                gravity = Gravity.CENTER
                addView(ImageView(this@VaultActivity).apply {
                    setImageResource(R.drawable.ic_vault_backspace)
                    setColorFilter(UiKit.MUTED)
                }, LinearLayout.LayoutParams(dp(26), dp(26)))
                setOnClickListener { onBackspace() }
            }
        }

        return TextView(this).apply {
            text = localizeDigits(key)
            gravity = Gravity.CENTER
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(UiKit.TEXT)
            isClickable = true
            setOnClickListener { onDigit(key) }
        }
    }

    private fun localizeDigits(digits: String): String = PinBuffer.localize(digits, PinBuffer.isArabic())

    private fun onDigit(digit: String) {
        val complete = pinInput.append(digit)
        renderPinDotsOnly()
        if (complete) {
            body.postDelayed({ onPinComplete() }, 90)
        }
    }

    private fun onBackspace() {
        if (!pinInput.isEmpty()) {
            pinInput.backspace()
            renderPinDotsOnly()
        }
    }

    /** Redraws the four dots in place so typing does not rebuild the whole keypad. */
    private fun renderPinDotsOnly() {
        val row = dotsRow ?: return
        for (i in 0 until row.childCount) {
            (row.getChildAt(i).background as? GradientDrawable)?.setColor(
                if (pinInput.size > i) getProperPrimary() else Color.TRANSPARENT
            )
        }
    }

    private fun onPinComplete() {
        try {
            completePin()
        } catch (e: Exception) {
            pinInput.clear()
            showPinError()
        }
    }

    private fun showPinError() {
        pinError?.visibility = View.VISIBLE
        dotsRow?.let { row ->
            for (i in 0 until row.childCount) {
                (row.getChildAt(i).background as? GradientDrawable)?.setColor(UiKit.RED)
            }
        }
    }

    private fun completePin() {
        val pin = pinInput.value()
        if (confirmingPin) {
            if (pin == firstPin) {
                val key = store.create(pin.toCharArray())
                dataKey = key
                confirmingPin = false
                firstPin = ""
                pinInput.clear()
                toast(R.string.vault_created)
                openVault(key)
            } else {
                confirmingPin = false
                firstPin = ""
                pinInput.clear()
                toast(R.string.vault_pin_mismatch)
                renderSetup()
            }
            return
        }

        if (!store.isSetUp()) {
            firstPin = pin
            pinInput.clear()
            confirmingPin = true
            renderSetup()
            return
        }

        val key = store.unlock(pin.toCharArray())
        if (key == null) {
            pinInput.clear()
            showPinError()
            return
        }

        openVault(key)
    }

    // ---------------------------------------------------------------- open

    private fun renderOpen() {
        try {
            buildOpenScreen()
        } catch (e: Exception) {
            dataKey = null
            toast(R.string.vault_open_failed)
            renderLocked()
        }
    }

    private fun buildOpenScreen() {
        val key = dataKey ?: return
        clearBody()
        entries = store.list(key)
        addHeader(getString(R.string.vault_title))

        val summary = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF0A0A0A.toInt() else UiKit.CARD)
                cornerRadius = dp(ThemeKit.cardRadius(config).coerceAtLeast(14)).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(
            UiKit.text(
                this,
                getString(R.string.vault_files_count, entries.size),
                15f, UiKit.TEXT, true
            )
        )
        texts.addView(
            UiKit.text(
                this,
                "${UiKit.humanSize(store.totalSize(key))} · ${getString(R.string.vault_not_in_manager)}",
                12f, UiKit.MUTED
            )
        )
        summary.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val pill = UiKit.text(this, getString(R.string.vault_encrypted_badge), 11f, UiKit.TEAL).apply {
            background = GradientDrawable().apply {
                setColor(0x1A00D1B2)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), UiKit.TEAL)
            }
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        summary.addView(pill)
        body.addView(summary, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        if (entries.isEmpty()) {
            body.addView(
                UiKit.text(this, getString(R.string.vault_empty), 13f, UiKit.MUTED).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(20), dp(40), dp(20), dp(20))
                }
            )
        } else {
            for (entry in entries) {
                body.addView(entryRow(entry), LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
        }

        if (bio.isAvailable()) {
            val toggleText = if (bio.isEnabled()) R.string.vault_biometric_disable else R.string.vault_biometric_enable
            body.addView(
                UiKit.text(this, getString(toggleText), 13f, UiKit.TEAL).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(18), 0, 0)
                    isClickable = true
                    setOnClickListener {
                        if (bio.isEnabled()) {
                            bio.disable()
                            toast(R.string.vault_biometric_disabled)
                            renderOpen()
                        } else {
                            enableBiometrics()
                        }
                    }
                }
            )
        }

        body.addView(
            UiKit.text(this, getString(R.string.vault_footer_moved), 11.5f, UiKit.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(20), dp(20), dp(10))
            }
        )

        val add = UiKit.button(
            this,
            "+  " + getString(R.string.vault_add_files),
            intArrayOf(UiKit.VIOLET, 0xFF6C4CF0.toInt())
        )
        add.setOnClickListener { showAddSheet() }
        body.addView(add, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })
    }

    private fun entryRow(entry: VaultEntry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(10), dp(6), dp(10))
            isClickable = true
        }

        val tile = ImageView(this).apply {
            setImageResource(iconFor(entry.name))
            setColorFilter(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(colorFor(entry.name))
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        row.addView(tile, LinearLayout.LayoutParams(dp(42), dp(42)))

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(UiKit.text(this, entry.name, 14f, UiKit.TEXT))
        texts.addView(UiKit.text(this, UiKit.humanSize(entry.size), 11.5f, UiKit.MUTED))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        row.setOnClickListener { openEntry(entry) }
        row.setOnLongClickListener {
            showEntryActions(entry)
            true
        }
        return row
    }

    private fun iconFor(name: String): Int {
        return when (extension(name)) {
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic" -> R.drawable.ic_vault_image
            "mp4", "mkv", "mov", "webm", "m4a", "mp3", "aac", "3gp" -> R.drawable.ic_vault_video
            "zip", "rar", "7z", "tar", "gz" -> R.drawable.ic_vault_archive
            else -> R.drawable.ic_vault_doc
        }
    }

    private fun colorFor(name: String): Int {
        return when (extension(name)) {
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic" -> UiKit.TEAL
            "mp4", "mkv", "mov", "webm", "m4a", "mp3", "aac", "3gp" -> 0xFF5A8CFF.toInt()
            "zip", "rar", "7z", "tar", "gz" -> UiKit.ORANGE
            else -> UiKit.RED
        }
    }

    private fun extension(name: String) = name.substringAfterLast('.', "").lowercase(Locale.US)

    /**
     * Opening a vault file must never close the app. The file is decrypted off the main thread,
     * because a big file used to freeze the screen, and anything that goes wrong ends up as a
     * sentence on the screen instead of an exception nobody sees.
     */
    private fun openEntry(entry: VaultEntry) {
        val key = dataKey ?: return
        showNotice(getString(R.string.vault_preparing))
        openThread.execute {
            val temp = try {
                decryptToTemp(key, entry)
            } catch (t: Throwable) {
                CrashLog.record(this, "vault decrypt", t)
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    return@runOnUiThread
                }
                if (temp == null) {
                    showNotice(getString(R.string.vault_open_failed))
                    return@runOnUiThread
                }

                val opened = try {
                    ViewerRouter.open(this, temp.absolutePath)
                } catch (t: Throwable) {
                    CrashLog.record(this, "vault open", t)
                    false
                }

                if (opened) {
                    hideNotice()
                } else {
                    temp.delete()
                    showNotice(getString(R.string.vault_no_viewer))
                }
            }
        }
    }

    /** A line above the list that says what just happened, so nothing fails silently. */
    private fun showNotice(message: String) {
        val label = notice ?: UiKit.text(this, message, 12.5f, UiKit.TEXT).apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(UiKit.CARD)
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            setTextIsSelectable(false)
        }
        notice = label
        label.text = message
        if (label.parent == null) {
            body.addView(label, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
        label.visibility = View.VISIBLE
        label.removeCallbacks(hideNoticeRunnable)
        label.postDelayed(hideNoticeRunnable, 6000)
    }

    private fun hideNotice() {
        notice?.removeCallbacks(hideNoticeRunnable)
        notice?.visibility = View.GONE
    }

    private val hideNoticeRunnable = Runnable { notice?.visibility = View.GONE }

    /** Decrypts into the app's own cache so nothing appears in the gallery or the file manager. */
    private fun decryptToTemp(key: SecretKey, entry: VaultEntry): File? {
        return try {
            val tempDir = File(cacheDir, PREVIEW_DIR).apply { mkdirs() }
            val temp = File(tempDir, entry.name)
            val ok = temp.outputStream().use { store.extract(key, entry.id, it) }
            if (ok) temp else null
        } catch (e: Exception) {
            null
        }
    }

    private fun clearPreviewCache() {
        try {
            File(cacheDir, PREVIEW_DIR).listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            // nothing to clean
        }
    }

    // ---------------------------------------------------------------- vault file actions

    /**
     * The action sheet from the approved mockup: a rounded sheet from the bottom, the file at the
     * top, one row per action with its icon, and delete alone in red at the end.
     */
    private fun showEntryActions(entry: VaultEntry) {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(
                    dp(28).toFloat(), dp(28).toFloat(),
                    dp(28).toFloat(), dp(28).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setColor(UiKit.CARD)
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            setPadding(0, dp(14), 0, dp(26))
        }

        val handle = View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(3).toFloat()
                setColor(0xFF3A4166.toInt())
            }
        }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(46), dp(5)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(16)
        })

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), 0, dp(24), dp(16))
        }
        val tile = ImageView(this).apply {
            setImageResource(iconFor(entry.name))
            setColorFilter(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(colorFor(entry.name))
            }
            setPadding(dp(13), dp(13), dp(13), dp(13))
        }
        head.addView(tile, LinearLayout.LayoutParams(dp(52), dp(52)))

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        texts.addView(UiKit.text(this, entry.name, 18f, UiKit.TEXT, true))
        texts.addView(UiKit.text(this, savedOnText(entry), 13f, UiKit.MUTED).apply {
            setPadding(0, dp(4), 0, 0)
        })
        head.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sheet.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        sheet.addView(divider())

        sheet.addView(actionRow(R.drawable.ic_vault_open, R.string.vault_action_open, false) {
            dialog.dismiss()
            openEntry(entry)
        })
        sheet.addView(actionRow(R.drawable.ic_vault_restore, R.string.vault_action_restore, false) {
            dialog.dismiss()
            restoreToOriginal(entry)
        })
        sheet.addView(actionRow(R.drawable.ic_vault_folder, R.string.vault_action_restore_to, false) {
            dialog.dismiss()
            chooseRestoreFolder(entry)
        })
        sheet.addView(actionRow(R.drawable.ic_viewer_share, R.string.vault_action_share, false) {
            dialog.dismiss()
            shareEntry(entry)
        })
        sheet.addView(actionRow(R.drawable.ic_viewer_info, R.string.vault_action_info, false) {
            dialog.dismiss()
            showEntryInfo(entry)
        })

        val band = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0F1322.toInt())
        }
        band.addView(divider())
        band.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)))
        band.addView(divider())
        sheet.addView(band, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(10)
            bottomMargin = dp(10)
        })

        sheet.addView(actionRow(R.drawable.ic_viewer_delete, R.string.vault_action_delete, true) {
            dialog.dismiss()
            confirmRemove(entry)
        })

        sheet.addView(
            UiKit.text(this, getString(R.string.vault_delete_note), 12f, 0xFF6C7396.toInt()).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(16), dp(20), 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.62f)
        }
        dialog.show()
    }

    private fun divider(): View {
        val line = View(this)
        line.setBackgroundColor(UiKit.CARD_BORDER)
        line.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        return line
    }

    private fun actionRow(iconRes: Int, labelRes: Int, danger: Boolean, onClick: () -> Unit): View {
        val color = if (danger) UiKit.RED else UiKit.TEXT
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(26), 0, dp(26), 0)
            isClickable = true
            setOnClickListener { onClick() }
        }
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(color)
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(23), dp(23)))
        row.addView(UiKit.text(this, getString(labelRes), 16.5f, color).apply {
            setPadding(dp(16), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58))
        return row
    }

    private fun savedOnText(entry: VaultEntry): String {
        val date = java.text.SimpleDateFormat("d MMMM", Locale.getDefault()).format(java.util.Date(entry.addedAt))
        return getString(
            R.string.vault_saved_on,
            UiKit.humanSize(entry.size),
            PinBuffer.localize(date, PinBuffer.isArabic())
        )
    }

    private fun restoreToOriginal(entry: VaultEntry) {
        val key = dataKey ?: return
        val original = entry.originalPath
        val target = if (original.isNotEmpty() && !original.startsWith("content://")) {
            File(original)
        } else {
            null
        }

        if (target == null) {
            chooseRestoreFolder(entry)
            return
        }

        restoreTo(key, entry, target.parentFile ?: File(Environment.getExternalStorageDirectory().absolutePath))
    }

    private fun chooseRestoreFolder(entry: VaultEntry) {
        var browsing = File(Environment.getExternalStorageDirectory().absolutePath)

        fun build() {
            val children = browsing.listFiles()
                ?.filter { it.isDirectory && !it.isHidden }
                ?.sortedBy { it.name.lowercase(Locale.getDefault()) }
                ?.take(50)
                ?: emptyList()
            val labels = ArrayList<String>()
            labels.add(getString(R.string.vault_restore_here, browsing.absolutePath))
            if (browsing.parentFile != null) {
                labels.add("..  " + browsing.parentFile!!.name)
            }
            children.forEach { labels.add(it.name) }

            android.app.AlertDialog.Builder(this)
                .setTitle(browsing.absolutePath)
                .setItems(labels.toTypedArray()) { dialog, which ->
                    dialog.dismiss()
                    val offset = if (browsing.parentFile != null) 2 else 1
                    when {
                        which == 0 -> restoreTo(dataKey, entry, browsing)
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

    private fun restoreTo(key: SecretKey?, entry: VaultEntry, folder: File) {
        key ?: return
        try {
            folder.mkdirs()
            var target = File(folder, entry.name)
            if (target.exists()) {
                val taken = folder.list()?.toSet() ?: emptySet()
                target = File(folder, RenamePlan.uniqueName(entry.name) { taken.contains(it) })
            }
            val ok = target.outputStream().use { store.extract(key, entry.id, it) }
            if (ok && store.remove(key, entry.id)) {
                toast(getString(R.string.vault_restored, target.absolutePath))
                renderOpen()
            } else {
                target.delete()
                toast(R.string.vault_restore_failed)
            }
        } catch (e: Exception) {
            toast(R.string.vault_restore_failed)
        }
    }

    private fun shareEntry(entry: VaultEntry) {
        val key = dataKey ?: return
        val temp = decryptToTemp(key, entry) ?: return toast(R.string.vault_open_failed)
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "$packageName.provider",
                temp
            )
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = entry.mime.ifEmpty { "application/octet-stream" }
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(android.content.Intent.createChooser(intent, getString(R.string.vault_action_share)))
        } catch (e: Exception) {
            toast(R.string.vault_open_failed)
        }
    }

    private fun showEntryInfo(entry: VaultEntry) {
        val added = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            .format(java.util.Date(entry.addedAt))
        val body = buildString {
            append(getString(R.string.vault_info_size)).append(": ").append(UiKit.humanSize(entry.size)).append("\n")
            append(getString(R.string.vault_info_added)).append(": ").append(added).append("\n")
            append(getString(R.string.vault_info_type)).append(": ").append(entry.mime.ifEmpty { "-" })
            if (entry.originalPath.isNotEmpty()) {
                append("\n").append(getString(R.string.vault_info_origin)).append(": ").append(entry.originalPath)
            }
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(entry.name)
            .setMessage(body)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun confirmRemove(entry: VaultEntry) {
        val key = dataKey ?: return
        org.fossify.commons.dialogs.ConfirmationDialog(
            this,
            getString(R.string.vault_delete_message, entry.name),
            R.string.vault_delete_title,
            R.string.yes,
            R.string.no
        ) {
            if (store.remove(key, entry.id)) {
                toast(R.string.vault_deleted)
                renderOpen()
            }
        }
    }

    // ---------------------------------------------------------------- add files

    private fun showAddSheet() {
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(if (config.trueBlack) 0xFF0A0A0A.toInt() else 0xFF12152A.toInt())
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), UiKit.CARD_BORDER)
            }
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        val dialog = android.app.Dialog(this).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        }

        val grabber = View(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(3).toFloat()
                setColor(0xFF3A4166.toInt())
            }
        }
        sheet.addView(grabber, LinearLayout.LayoutParams(dp(36), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(10)
        })

        sheet.addView(
            UiKit.text(this, getString(R.string.vault_add_sheet_title), 18f, UiKit.TEXT, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(12))
            }
        )

        sheet.addView(noteBox(R.drawable.ic_vault_plus, UiKit.TEAL, R.string.vault_add_info))
        sheet.addView(noteBox(R.drawable.ic_vault_warning, UiKit.ORANGE, R.string.vault_add_warning))
        sheet.addView(noteBox(R.drawable.ic_vault_warning, UiKit.ORANGE, R.string.vault_add_uninstall))

        val choose = UiKit.button(
            this,
            "+  " + getString(R.string.vault_choose_files),
            intArrayOf(UiKit.VIOLET, 0xFF6C4CF0.toInt())
        )
        choose.setOnClickListener {
            dialog.dismiss()
            picker.launch(arrayOf("*/*"))
        }
        sheet.addView(choose, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14) })

        val cancel = UiKit.text(this, getString(R.string.vault_cancel), 14f, UiKit.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(10))
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }
        sheet.addView(cancel)

        dialog.setContentView(sheet)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun noteBox(icon: Int, tint: Int, textRes: Int): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor((tint and 0x00FFFFFF) or 0x14000000)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), tint)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        box.addView(ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(tint)
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        box.addView(
            UiKit.text(this, getString(textRes), 12.5f, UiKit.TEXT).apply {
                setPadding(dp(10), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        return box.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
    }

    private fun addFiles(uris: List<Uri>) {
        val key = dataKey ?: return
        var added = 0
        var failed = 0
        var leftBehind = 0
        for (uri in uris) {
            val name = displayName(uri) ?: continue
            val mime = contentResolver.getType(uri) ?: "application/octet-stream"
            val entry = try {
                contentResolver.openInputStream(uri)?.use { input ->
                    store.add(key, name, mime, input, originalPath = uri.toString())
                }
            } catch (e: Exception) {
                null
            }

            if (entry == null) {
                failed++
                continue
            }

            added++
            if (!deleteOriginal(uri)) {
                leftBehind++
            }
        }

        renderOpen()
        if (added > 0) {
            toast(getString(R.string.vault_added, added))
        }
        if (failed > 0) {
            toast(getString(R.string.vault_add_failed, failed))
        }
        if (leftBehind > 0) {
            toast(getString(R.string.vault_original_left, leftBehind))
        }
    }

    private fun displayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Removes the original after it has been encrypted. When the source app does not allow it, the
     * file stays where it was and the user is told, rather than being told it moved when it did not.
     */
    private fun deleteOriginal(uri: Uri): Boolean {
        return try {
            DocumentsContract.deleteDocument(contentResolver, uri)
        } catch (e: Exception) {
            try {
                contentResolver.delete(uri, null, null) > 0
            } catch (e2: Exception) {
                false
            }
        }
    }

    private fun showNoRecoveryDialog() {
        org.fossify.commons.dialogs.ConfirmationDialog(
            this,
            getString(R.string.vault_no_recovery_body),
            R.string.vault_no_recovery_title,
            R.string.ok
        ) { }
    }

    /** Shows the vault and, when the screen was opened from the file sheet, takes the files in. */
    private fun openVault(key: SecretKey) {
        dataKey = key
        pinInput.clear()
        renderOpen()
        importPending(key)
        offerBiometricSetup()
    }

    private fun importPending(key: SecretKey) {
        val paths = pendingPaths ?: return
        pendingPaths = null
        var added = 0
        var failed = 0
        var leftBehind = 0
        for (path in paths) {
            val file = File(path)
            if (!file.isFile) {
                failed++
                continue
            }

            val mime = try {
                android.webkit.MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(file.extension.lowercase(Locale.US))
                    ?: "application/octet-stream"
            } catch (e: Exception) {
                "application/octet-stream"
            }
            val entry = try {
                file.inputStream().use { store.add(key, file.name, mime, it, originalPath = file.absolutePath) }
            } catch (e: Exception) {
                null
            }

            if (entry == null) {
                failed++
                continue
            }

            added++
            if (!file.delete()) {
                leftBehind++
            }
        }

        renderOpen()
        if (added > 0) toast(getString(R.string.vault_added, added))
        if (failed > 0) toast(getString(R.string.vault_add_failed, failed))
        if (leftBehind > 0) toast(getString(R.string.vault_original_left, leftBehind))
    }

    private fun unlockWithBiometrics() {
        bio.unlock(this) { dataKeyBytes ->
            if (dataKeyBytes == null) {
                toast(R.string.vault_biometric_failed)
                return@unlock
            }

            openVault(VaultCrypto.toKey(dataKeyBytes))
        }
    }

    /** Offers fingerprint unlock once the vault is open, only on a phone that can really do it. */
    private fun offerBiometricSetup() {
        if (!bio.isAvailable() || bio.isEnabled()) {
            return
        }

        org.fossify.commons.dialogs.ConfirmationDialog(
            this,
            getString(R.string.vault_biometric_ask_body),
            R.string.vault_biometric_ask_title,
            R.string.yes,
            R.string.no
        ) {
            enableBiometrics()
        }
    }

    private fun enableBiometrics() {
        val key = dataKey ?: return
        bio.enroll(this, key.encoded) { ok ->
            runOnUiThread {
                toast(if (ok) R.string.vault_biometric_enabled else R.string.vault_biometric_failed)
                if (ok) {
                    renderOpen()
                }
            }
        }
    }

    companion object {
        private const val PREVIEW_DIR = "vault-preview"
        const val EXTRA_IMPORT_PATHS = "import_paths"
        private const val BACKSPACE = "back"
        private const val BIOMETRIC = "bio"
    }
}
