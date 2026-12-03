package org.fossify.filemanager.helpers

import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.deleteFromMediaStore
import org.fossify.commons.extensions.ensureBackgroundThread
import org.fossify.commons.extensions.internalStoragePath
import org.fossify.commons.extensions.isPathOnOTG
import org.fossify.commons.extensions.isRestrictedSAFOnlyRoot
import org.fossify.commons.extensions.rescanPath
import org.fossify.commons.extensions.sdCardPath
import org.fossify.commons.models.FileDirItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A bin on the same volume as the deleted file, so moving in and out is a rename and costs nothing.
 * Files land in <volume>/.recycle_bin and an index keeps the original path and the deletion time.
 */
object RecycleBin {
    const val BIN_DIR = ".recycle_bin"
    private const val INDEX_FILE = ".index.json"
    private const val NO_MEDIA = ".nomedia"

    data class Entry(
        val id: String,
        val name: String,
        val originalPath: String,
        val binPath: String,
        val isDirectory: Boolean,
        val size: Long,
        val deletedAt: Long,
        val binRoot: String,
    )

    fun binRoots(activity: BaseSimpleActivity): List<String> {
        val roots = LinkedHashSet<String>()
        roots.add(activity.internalStoragePath)
        val sdCardPath = activity.sdCardPath
        if (sdCardPath.isNotEmpty()) {
            roots.add(sdCardPath)
        }
        return roots.toList()
    }

    fun loadEntries(activity: BaseSimpleActivity): ArrayList<Entry> {
        val entries = ArrayList<Entry>()
        binRoots(activity).forEach { root ->
            val indexFile = File(File(root, BIN_DIR), INDEX_FILE)
            if (!indexFile.exists()) {
                return@forEach
            }

            try {
                val array = JSONArray(indexFile.readText())
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val entry = Entry(
                        id = json.optString("id"),
                        name = json.optString("name"),
                        originalPath = json.optString("originalPath"),
                        binPath = json.optString("binPath"),
                        isDirectory = json.optBoolean("isDirectory", false),
                        size = json.optLong("size", 0L),
                        deletedAt = json.optLong("deletedAt", 0L),
                        binRoot = root,
                    )
                    if (File(entry.binPath).exists()) {
                        entries.add(entry)
                    }
                }
            } catch (e: Exception) {
                // a broken index must never stop the bin from opening
            }
        }

        entries.sortByDescending { it.deletedAt }
        return entries
    }

    /** Moves the files into the bin. Returns how many were moved and how many could not be. */
    fun trash(activity: BaseSimpleActivity, files: List<FileDirItem>, callback: (trashed: Int, failed: List<FileDirItem>) -> Unit) {
        ensureBackgroundThread {
            var trashed = 0
            val failed = ArrayList<FileDirItem>()
            files.forEach {
                if (moveToBin(activity, it)) trashed++ else failed.add(it)
            }
            activity.runOnUiThread { callback(trashed, failed) }
        }
    }

    private fun moveToBin(activity: BaseSimpleActivity, item: FileDirItem): Boolean {
        val path = item.path
        if (activity.isPathOnOTG(path) || activity.isRestrictedSAFOnlyRoot(path)) {
            return false
        }

        val source = File(path)
        if (!source.exists()) {
            return false
        }

        val root = volumeRootFor(activity, path) ?: return false
        val binDir = File(root, BIN_DIR)
        if (!binDir.exists() && !binDir.mkdirs()) {
            return false
        }

        val noMedia = File(binDir, NO_MEDIA)
        if (!noMedia.exists()) {
            noMedia.createNewFile()
        }

        val target = uniqueTarget(binDir, item.name)
        var moved = try {
            source.renameTo(target)
        } catch (e: Exception) {
            false
        }

        if (!moved) {
            moved = try {
                source.copyRecursively(target, overwrite = true)
                source.deleteRecursively()
            } catch (e: Exception) {
                false
            }
        }

        if (!moved) {
            return false
        }

        val size = if (target.isDirectory) folderSize(target) else target.length()
        val entry = Entry(
            id = "${System.currentTimeMillis()}-${(1000..9999).random()}",
            name = item.name,
            originalPath = path,
            binPath = target.absolutePath,
            isDirectory = item.isDirectory,
            size = size,
            deletedAt = System.currentTimeMillis(),
            binRoot = root,
        )
        addEntry(root, entry)
        activity.deleteFromMediaStore(path) { }
        return true
    }

    fun restore(activity: BaseSimpleActivity, entry: Entry): Boolean {
        val source = File(entry.binPath)
        if (!source.exists()) {
            removeEntry(entry)
            return false
        }

        val original = File(entry.originalPath)
        original.parentFile?.takeIf { !it.exists() }?.mkdirs()
        val target = if (original.exists()) uniqueRestoreTarget(original) else original

        val restored = try {
            source.renameTo(target) || (source.copyRecursively(target, overwrite = true) && source.deleteRecursively())
        } catch (e: Exception) {
            false
        }

        if (restored) {
            removeEntry(entry)
            activity.rescanPath(target.absolutePath) { }
        }
        return restored
    }

    fun deleteForever(entry: Entry): Boolean {
        val file = File(entry.binPath)
        val deleted = try {
            !file.exists() || file.deleteRecursively()
        } catch (e: Exception) {
            false
        }
        if (deleted) {
            removeEntry(entry)
        }
        return deleted
    }

    fun empty(activity: BaseSimpleActivity): Int {
        var deleted = 0
        loadEntries(activity).forEach {
            if (deleteForever(it)) {
                deleted++
            }
        }
        return deleted
    }

    private fun volumeRootFor(activity: BaseSimpleActivity, path: String): String? {
        val internalStorage = activity.internalStoragePath
        if (path.startsWith(internalStorage)) {
            return internalStorage
        }

        val sdCardPath = activity.sdCardPath
        if (sdCardPath.isNotEmpty() && path.startsWith(sdCardPath)) {
            return sdCardPath
        }
        return null
    }

    private fun uniqueTarget(binDir: File, name: String): File {
        var target = File(binDir, name)
        if (!target.exists()) {
            return target
        }

        val base = name.substringBeforeLast('.', name)
        val extension = if (name.contains('.')) ".${name.substringAfterLast('.')}" else ""
        var index = 1
        while (target.exists()) {
            target = File(binDir, "$base ($index)$extension")
            index++
        }
        return target
    }

    private fun uniqueRestoreTarget(original: File): File {
        val parent = original.parentFile ?: return original
        val name = original.name
        val base = name.substringBeforeLast('.', name)
        val extension = if (name.contains('.')) ".${name.substringAfterLast('.')}" else ""
        var index = 1
        var target = File(parent, "$base (restored)$extension")
        while (target.exists()) {
            target = File(parent, "$base (restored $index)$extension")
            index++
        }
        return target
    }

    private fun folderSize(dir: File): Long {
        var size = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            children.forEach {
                if (it.isDirectory) stack.add(it) else size += it.length()
            }
        }
        return size
    }

    private fun indexFile(root: String) = File(File(root, BIN_DIR), INDEX_FILE)

    private fun readIndex(root: String): JSONArray {
        val file = indexFile(root)
        if (!file.exists()) {
            return JSONArray()
        }

        return try {
            JSONArray(file.readText())
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun writeIndex(root: String, array: JSONArray) {
        val file = indexFile(root)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "$INDEX_FILE.tmp")
        temp.writeText(array.toString())
        if (!temp.renameTo(file)) {
            file.writeText(array.toString())
            temp.delete()
        }
    }

    private fun addEntry(root: String, entry: Entry) {
        val array = readIndex(root)
        array.put(entryToJson(entry))
        writeIndex(root, array)
    }

    private fun removeEntry(entry: Entry) {
        val array = readIndex(entry.binRoot)
        val updated = JSONArray()
        for (i in 0 until array.length()) {
            val json = array.optJSONObject(i) ?: continue
            if (json.optString("id") != entry.id) {
                updated.put(json)
            }
        }
        writeIndex(entry.binRoot, updated)
    }

    private fun entryToJson(entry: Entry) = JSONObject().apply {
        put("id", entry.id)
        put("name", entry.name)
        put("originalPath", entry.originalPath)
        put("binPath", entry.binPath)
        put("isDirectory", entry.isDirectory)
        put("size", entry.size)
        put("deletedAt", entry.deletedAt)
    }
}
