package org.fossify.filemanager.activities

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.filemanager.R
import java.io.File

/**
 * Every installed app and how much space it takes.
 *
 * The list is drawn as soon as the app sizes are known and the data sizes are filled in row by row
 * afterwards, so the screen never sits empty while the system answers.
 */
class AppsActivity : SimpleActivity() {
    private lateinit var content: LinearLayout
    private lateinit var summary: TextView
    private val sizeViews = HashMap<String, TextView>()
    private var permissionCardView: LinearLayout? = null

    private data class AppEntry(val packageName: String, val label: String, val size: Long, var data: Long = 0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply {
            fitsSystemWindows = true
            clipToPadding = false
            background = UiKit.background()
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = UiKit.dp(this@AppsActivity, 16)
            setPadding(padding, padding * 2, padding, padding * 4)
        }
        scroll.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setContentView(scroll)
        window.statusBarColor = UiKit.BG_TOP
        window.navigationBarColor = UiKit.BG_BOTTOM

        content.addView(UiKit.text(this, getString(R.string.apps_title), 26f, bold = true))
        summary = UiKit.text(this, getString(R.string.scanning), 13f, UiKit.MUTED)
        content.addView(summary, lp(top = 6))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun lp(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = UiKit.dp(this@AppsActivity, top)
        }

    /**
     * The system answers this only when usage access is really granted, so asking it directly beats
     * reading the app-op, which some vendor ROMs report wrongly.
     */
    private fun storageStats(): StorageStatsManager? {
        val manager = getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager ?: return null
        return try {
            manager.queryStatsForPackage(StorageManager.UUID_DEFAULT, packageName, Process.myUserHandle())
            manager
        } catch (e: Exception) {
            null
        }
    }

    private fun load() {
        ensureBackgroundThread {
            val pm = packageManager
            val entries = ArrayList<AppEntry>()
            pm.getInstalledApplications(0).forEach { info ->
                if (info.packageName == packageName) {
                    return@forEach
                }

                var apkSize = 0L
                try {
                    apkSize = File(info.sourceDir).length()
                } catch (e: Exception) {
                }

                val label = try {
                    info.loadLabel(pm).toString()
                } catch (e: Exception) {
                    info.packageName
                }

                entries.add(AppEntry(info.packageName, label, apkSize))
            }

            entries.sortByDescending { it.size }
            runOnUiThread { render(entries) }

            val statsManager = storageStats()
            if (statsManager != null) {
                entries.forEach { entry ->
                    val dataSize = try {
                        val stats = statsManager.queryStatsForPackage(StorageManager.UUID_DEFAULT, entry.packageName, Process.myUserHandle())
                        stats.appBytes + stats.dataBytes + stats.cacheBytes
                    } catch (e: Exception) {
                        0L
                    }

                    if (dataSize > 0L) {
                        entry.data = dataSize
                        runOnUiThread { updateSize(entry) }
                    }
                }
            }
        }
    }

    private fun render(entries: ArrayList<AppEntry>) {
        while (content.childCount > 2) {
            content.removeViewAt(2)
        }
        sizeViews.clear()

        val withData = entries.any { it.data > 0L }
        val total = entries.sumOf { it.size + it.data }
        summary.text = getString(R.string.apps_summary, entries.size, UiKit.humanSize(total))

        permissionCardView = null
        if (!withData) {
            val card = permissionCard()
            permissionCardView = card
            content.addView(card, lp(top = 14))
        }

        content.addView(UiKit.text(this, getString(R.string.apps_note), 12f, UiKit.MUTED), lp(top = 14))

        entries.forEach { entry ->
            content.addView(appRow(entry), lp(top = 8))
        }
    }

    private fun updateSize(entry: AppEntry) {
        sizeViews[entry.packageName]?.text = sizeText(entry)
        if (entry.data > 0L) {
            // the permission is in place now, so the explanation is no longer needed
            permissionCardView?.let { content.removeView(it) }
            permissionCardView = null
        }
    }

    private fun sizeText(entry: AppEntry): String {
        return if (entry.data > 0L) {
            getString(R.string.app_size_both, UiKit.humanSize(entry.size), UiKit.humanSize(entry.data))
        } else {
            UiKit.humanSize(entry.size)
        }
    }

    private fun permissionCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.card(this@AppsActivity, 16, 0xFF1A1F35.toInt())
            val padding = UiKit.dp(this@AppsActivity, 14)
            setPadding(padding, padding, padding, padding)
        }

        card.addView(UiKit.text(this, getString(R.string.usage_access_title), 14.5f, bold = true))
        card.addView(UiKit.text(this, getString(R.string.usage_access_body), 12.5f, UiKit.MUTED), lp(top = 6))

        val button = UiKit.button(this, getString(R.string.usage_access_button), intArrayOf(UiKit.VIOLET, 0xFF4B3BB8.toInt())).apply {
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                } catch (e: Exception) {
                    toast(e.toString())
                }
            }
        }
        card.addView(button, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = UiKit.dp(this@AppsActivity, 12) })

        return card
    }

    private fun appRow(entry: AppEntry): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.cardState(this@AppsActivity)
            val padding = UiKit.dp(this@AppsActivity, 12)
            setPadding(padding, padding, padding, padding)
        }

        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                UiKit.dp(this@AppsActivity, 40), UiKit.dp(this@AppsActivity, 40)
            )
            try {
                setImageDrawable(packageManager.getApplicationIcon(entry.packageName))
            } catch (e: Exception) {
            }
        }
        row.addView(icon)

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = UiKit.dp(this@AppsActivity, 12)
            }
        }
        texts.addView(UiKit.text(this, entry.label, 14.5f, bold = true))
        val sizeView = UiKit.text(this, sizeText(entry), 11.5f, UiKit.MUTED)
        sizeViews[entry.packageName] = sizeView
        texts.addView(sizeView, lp(top = 3))
        row.addView(texts)

        row.setOnClickListener { openAppInfo(entry.packageName) }
        row.setOnLongClickListener {
            uninstall(entry.packageName)
            true
        }
        return row
    }

    private fun openAppInfo(packageName: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            toast(e.toString())
        }
    }

    private fun uninstall(packageName: String) {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            toast(e.toString())
        }
    }
}
