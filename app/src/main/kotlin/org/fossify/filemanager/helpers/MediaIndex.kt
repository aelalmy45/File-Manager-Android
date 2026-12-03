package org.fossify.filemanager.helpers

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteStatement
import org.fossify.commons.extensions.getStorageDirectories
import org.fossify.commons.models.FileDirItem
import java.io.File
import java.util.Locale

/**
 * A local index of every file on the phone.
 *
 * The category screens used to read Android's media database only, and on some phones that database
 * comes back empty, so the screens showed "no items" while the storage tab showed hundreds of MB.
 * This walks the storage once, keeps path/name/size/date/kind in a small local table, and every
 * screen reads from there. Rescans are cheap and only happen when the data is a minute old.
 */
object MediaIndex {
    private const val DB_NAME = "media_index.db"
    private const val DB_VERSION = 1
    private const val STALE_MS = 60 * 1000L

    private val lock = Any()
    private var lastScan = 0L
    private var helper: Helper? = null

    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "dng", "tif", "tiff", "svg")
    private val videoExt = setOf("mp4", "mkv", "3gp", "avi", "mov", "webm", "m4v", "ts", "flv", "wmv", "mpg", "mpeg")
    private val audioExt = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "mid", "midi", "wma", "3ga", "oga", "mka")
    private val docExt = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "csv", "rtf", "odt", "ods", "odp",
        "md", "json", "xml", "html", "htm", "log", "ini", "yml", "yaml", "srt", "vcf", "ics"
    )
    private val archiveExt = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "apk", "jar", "iso", "tgz", "zst")

    private val skippedFolderNames = setOf(
        ".recycle_bin", ".thumbnails", "lost+found", ".trashed", ".trash",
        "cache", "code_cache", "tmp", "temp", "no_backup"
    )

    private val skippedFileEndings = setOf(".tmp", ".temp", ".crypt", ".crypt12", ".crypt14", ".crypt15")

    private class Helper(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE files (path TEXT PRIMARY KEY, name TEXT, size INTEGER, mtime INTEGER, category TEXT)")
            db.execSQL("CREATE INDEX idx_files_category ON files (category)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS files")
            onCreate(db)
        }
    }

    private fun database(context: Context): SQLiteDatabase {
        val existing = helper ?: Helper(context).also { helper = it }
        return existing.writableDatabase
    }

    /** Walks every volume and rebuilds the index. Safe to call from any thread. */
    fun refresh(context: Context, force: Boolean = false) {
        synchronized(lock) {
            if (!force && System.currentTimeMillis() - lastScan < STALE_MS) {
                return
            }

            val db = database(context)
            try {
                db.beginTransaction()
                try {
                    db.delete("files", null, null)
                    val statement = db.compileStatement("INSERT OR REPLACE INTO files (path, name, size, mtime, category) VALUES (?, ?, ?, ?, ?)")
                    context.getStorageDirectories().forEach { root ->
                        scanFolder(File(root), statement)
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            } catch (e: Exception) {
            }

            lastScan = System.currentTimeMillis()
        }
    }

    private fun scanFolder(root: File, statement: SQLiteStatement) {
        val stack = java.util.ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val folder = stack.removeLast()
            val children = try {
                folder.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue

            for (file in children) {
                val name = file.name
                if (file.isDirectory) {
                    if (name in skippedFolderNames) {
                        continue
                    }

                    stack.add(file)
                } else {
                    val size = file.length()
                    if (size <= 0L || isCacheFile(name)) {
                        continue
                    }

                    try {
                        statement.clearBindings()
                        statement.bindString(1, file.absolutePath)
                        statement.bindString(2, name)
                        statement.bindLong(3, size)
                        statement.bindLong(4, file.lastModified())
                        statement.bindString(5, categoryOf(name))
                        statement.executeInsert()
                    } catch (e: Exception) {
                    }
                }
            }
        }
    }

    private fun isCacheFile(name: String): Boolean {
        val lower = name.lowercase(Locale.getDefault())
        if (lower.contains("_thumb") || lower.endsWith("_thumb")) {
            return true
        }
        return skippedFileEndings.any { lower.endsWith(it) }
    }

    private fun categoryOf(name: String): String {
        val extension = name.substringAfterLast('.', "").lowercase(Locale.getDefault())
        return when {
            extension in imageExt -> IMAGES
            extension in videoExt -> VIDEOS
            extension in audioExt -> AUDIO
            extension in docExt -> DOCUMENTS
            extension in archiveExt -> ARCHIVES
            else -> OTHERS
        }
    }

    fun hasData(context: Context): Boolean {
        val cursor = try {
            database(context).rawQuery("SELECT 1 FROM files LIMIT 1", null)
        } catch (e: Exception) {
            return false
        }

        return cursor.use { it.moveToFirst() }
    }

    fun getItems(
        context: Context,
        category: String,
        since: Long = 0L,
        minSize: Long = 0L,
        showHidden: Boolean = false
    ): ArrayList<FileDirItem> {
        val items = ArrayList<FileDirItem>()
        val where = StringBuilder("category = ?")
        val args = arrayListOf(category)
        if (since > 0L) {
            where.append(" AND mtime >= ?")
            args.add(since.toString())
        }
        if (minSize > 0L) {
            where.append(" AND size >= ?")
            args.add(minSize.toString())
        }
        if (!showHidden) {
            where.append(" AND name NOT LIKE '.%' AND path NOT LIKE '%/.%'")
        }

        val cursor = try {
            database(context).rawQuery("SELECT path, name, size, mtime FROM files WHERE $where", args.toTypedArray())
        } catch (e: Exception) {
            return items
        }

        cursor.use {
            while (it.moveToNext()) {
                items.add(FileDirItem(it.getString(0), it.getString(1), false, 0, it.getLong(2), it.getLong(3)))
            }
        }
        return items
    }
}
