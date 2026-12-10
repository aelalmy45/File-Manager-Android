package org.fossify.filemanager.helpers

import android.content.Context
import android.content.res.Configuration
import org.fossify.commons.extensions.getInternalStoragePath
import org.fossify.commons.helpers.BaseConfig
import java.io.File
import java.util.Locale

class Config(context: Context) : BaseConfig(context) {
    companion object {
        const val SHAPE_SQUARE = 0
        const val SHAPE_ROUNDED = 1
        const val SHAPE_CIRCLE = 2

        fun newInstance(context: Context) = Config(context)
    }

    var showHidden: Boolean
        get() = prefs.getBoolean(SHOW_HIDDEN, false)
        set(show) = prefs.edit().putBoolean(SHOW_HIDDEN, show).apply()

    var temporarilyShowHidden: Boolean
        get() = prefs.getBoolean(TEMPORARILY_SHOW_HIDDEN, false)
        set(temporarilyShowHidden) = prefs.edit().putBoolean(TEMPORARILY_SHOW_HIDDEN, temporarilyShowHidden).apply()

    fun shouldShowHidden() = showHidden || temporarilyShowHidden

    var pressBackTwice: Boolean
        get() = prefs.getBoolean(PRESS_BACK_TWICE, true)
        set(pressBackTwice) = prefs.edit().putBoolean(PRESS_BACK_TWICE, pressBackTwice).apply()

    var homeFolder: String
        get(): String {
            var path = prefs.getString(HOME_FOLDER, "")!!
            if (path.isEmpty() || !File(path).isDirectory) {
                path = context.getInternalStoragePath()
                homeFolder = path
            }
            return path
        }
        set(homeFolder) = prefs.edit().putString(HOME_FOLDER, homeFolder).apply()

    fun addFavorite(path: String) {
        val currFavorites = HashSet<String>(favorites)
        currFavorites.add(path)
        favorites = currFavorites
    }

    fun moveFavorite(oldPath: String, newPath: String) {
        if (!favorites.contains(oldPath)) {
            return
        }

        val currFavorites = HashSet<String>(favorites)
        currFavorites.remove(oldPath)
        currFavorites.add(newPath)
        favorites = currFavorites
    }

    fun removeFavorite(path: String) {
        if (!favorites.contains(path)) {
            return
        }

        val currFavorites = HashSet<String>(favorites)
        currFavorites.remove(path)
        favorites = currFavorites
    }

    var isRootAvailable: Boolean
        get() = prefs.getBoolean(IS_ROOT_AVAILABLE, false)
        set(isRootAvailable) = prefs.edit().putBoolean(IS_ROOT_AVAILABLE, isRootAvailable).apply()

    var enableRootAccess: Boolean
        get() = prefs.getBoolean(ENABLE_ROOT_ACCESS, false)
        set(enableRootAccess) = prefs.edit().putBoolean(ENABLE_ROOT_ACCESS, enableRootAccess).apply()

    var editorTextZoom: Float
        get() = prefs.getFloat(EDITOR_TEXT_ZOOM, 1.2f)
        set(editorTextZoom) = prefs.edit().putFloat(EDITOR_TEXT_ZOOM, editorTextZoom).apply()

    fun saveFolderViewType(path: String, value: Int) {
        if (path.isEmpty()) {
            viewType = value
        } else {
            prefs.edit().putInt(VIEW_TYPE_PREFIX + path.lowercase(Locale.getDefault()), value).apply()
        }
    }

    fun getFolderViewType(path: String) = prefs.getInt(VIEW_TYPE_PREFIX + path.lowercase(Locale.getDefault()), viewType)

    fun removeFolderViewType(path: String) {
        prefs.edit().remove(VIEW_TYPE_PREFIX + path.lowercase(Locale.getDefault())).apply()
    }

    fun hasCustomViewType(path: String) = prefs.contains(VIEW_TYPE_PREFIX + path.lowercase(Locale.getDefault()))

    var fileColumnCnt: Int
        get() = prefs.getInt(getFileColumnsField(), getDefaultFileColumnCount())
        set(fileColumnCnt) = prefs.edit().putInt(getFileColumnsField(), fileColumnCnt).apply()

    private fun getFileColumnsField(): String {
        val isPortrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        return if (isPortrait) {
            FILE_COLUMN_CNT
        } else {
            FILE_LANDSCAPE_COLUMN_CNT
        }
    }

    private fun getDefaultFileColumnCount(): Int {
        val isPortrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        return if (isPortrait) 4 else 8
    }

    var displayFilenames: Boolean
        get() = prefs.getBoolean(DISPLAY_FILE_NAMES, true)
        set(displayFilenames) = prefs.edit().putBoolean(DISPLAY_FILE_NAMES, displayFilenames).apply()

    var showTabs: Int
        get() = prefs.getInt(SHOW_TABS, ALL_TABS_MASK)
        set(showTabs) = prefs.edit().putInt(SHOW_TABS, showTabs).apply()

    var wasStorageAnalysisTabAdded: Boolean
        get() = prefs.getBoolean(WAS_STORAGE_ANALYSIS_TAB_ADDED, false)
        set(wasStorageAnalysisTabAdded) = prefs.edit().putBoolean(WAS_STORAGE_ANALYSIS_TAB_ADDED, wasStorageAnalysisTabAdded).apply()

    /** 0 square, 1 rounded, 2 circle. Applies to file and folder icons. */
    var iconShape: Int
        get() = prefs.getInt(ICON_SHAPE, SHAPE_ROUNDED)
        set(value) = prefs.edit().putInt(ICON_SHAPE, value).apply()

    /** Corner radius of the cards, in dp. */
    var cornerRadius: Int
        get() = prefs.getInt(CORNER_RADIUS, 16)
        set(value) = prefs.edit().putInt(CORNER_RADIUS, value).apply()

    /** True black instead of the dark navy, for AMOLED screens. */
    var trueBlack: Boolean
        get() = prefs.getBoolean(TRUE_BLACK, false)
        set(value) = prefs.edit().putBoolean(TRUE_BLACK, value).apply()

    /** Take the accent color from the wallpaper instead of the picked one. */
    var themeFromWallpaper: Boolean
        get() = prefs.getBoolean(THEME_FROM_WALLPAPER, false)
        set(value) = prefs.edit().putBoolean(THEME_FROM_WALLPAPER, value).apply()

    /** The color pulled out of the wallpaper, remembered so the screens do not resample it. */
    var wallpaperPrimaryColor: Int
        get() = prefs.getInt(WALLPAPER_PRIMARY_COLOR, 0)
        set(value) = prefs.edit().putInt(WALLPAPER_PRIMARY_COLOR, value).apply()

    /** Files modified at or before this moment stay out of Recents until they are touched again. */
    var recentsClearedAt: Long
        get() = prefs.getLong(RECENTS_CLEARED_AT, 0L)
        set(value) = prefs.edit().putLong(RECENTS_CLEARED_AT, value).apply()

    /** One entry is stored per hidden file as "modifiedMillis|path", so a newer edit shows up again. */
    fun hideFromRecents(path: String, modified: Long) {
        val entries = HashSet(prefs.getStringSet(RECENTS_HIDDEN_PATHS, emptySet())!!)
        entries.add("$modified|$path")
        prefs.edit().putStringSet(RECENTS_HIDDEN_PATHS, entries).apply()
    }

    fun isHiddenFromRecents(path: String, modified: Long): Boolean {
        val entries = prefs.getStringSet(RECENTS_HIDDEN_PATHS, emptySet()) ?: return false
        return entries.contains("$modified|$path")
    }

    fun clearRecents() {
        prefs.edit()
            .putLong(RECENTS_CLEARED_AT, System.currentTimeMillis())
            .remove(RECENTS_HIDDEN_PATHS)
            .apply()
    }
}
