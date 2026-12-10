package org.fossify.filemanager

import com.github.ajalt.reprint.core.Reprint
import android.content.Context
import org.fossify.commons.FossifyApp
import org.fossify.commons.extensions.baseConfig

class App : FossifyApp() {
    override val isAppLockFeatureAvailable = true

    override fun onCreate() {
        super.onCreate()
        org.fossify.filemanager.helpers.CrashLog.install(this)
        Reprint.initialize(this)
        applyModernTheme()
    }

    // One-time default colors for the modern dark look. The user can still change them in Settings.
    private fun applyModernTheme() {
        val prefs = getSharedPreferences("aelalmy_ui", Context.MODE_PRIVATE)
        if (prefs.getBoolean("modern_theme_v2", false)) return
        baseConfig.apply {
            textColor = 0xFFEEF0FA.toInt()
            backgroundColor = 0xFF0D0F1A.toInt()
            primaryColor = 0xFF7C5CFF.toInt()
            accentColor = 0xFF00D1B2.toInt()
        }
        prefs.edit().putBoolean("modern_theme_v2", true).apply()
    }
}
