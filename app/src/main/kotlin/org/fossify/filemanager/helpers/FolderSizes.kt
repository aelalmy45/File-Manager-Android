package org.fossify.filemanager.helpers

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Total size of a folder, computed in the background and remembered.
 *
 * Folder rows show their item count right away and the size as soon as this finishes, so opening a
 * folder with hundreds of subfolders never blocks the list. Walks run one at a time on a low
 * priority thread, and an entry is refreshed after it goes stale or after the list changes.
 */
object FolderSizes {
    private const val TTL_MS = 30 * 1000L

    private val cache = ConcurrentHashMap<String, Pair<Long, Long>>()
    private val pending = ConcurrentHashMap<String, Boolean>()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "folder-sizes").apply { priority = Thread.MIN_PRIORITY }
    }

    @Volatile
    private var staleBefore = 0L

    /** The last known size, even if it is old, so the row never goes back to count-only. */
    fun cached(path: String): Long? = cache[path]?.first

    /** Treats every known size as stale, but keeps showing it until the new number is ready. */
    fun invalidateAll() {
        staleBefore = System.currentTimeMillis()
    }

    fun request(path: String, onReady: (String, Long) -> Unit) {
        val entry = cache[path]
        val now = System.currentTimeMillis()
        val fresh = entry != null && entry.second >= staleBefore && now - entry.second < TTL_MS
        if (fresh) {
            return
        }

        if (pending.putIfAbsent(path, true) != null) {
            return
        }

        executor.execute {
            val size = compute(path)
            cache[path] = Pair(size, System.currentTimeMillis())
            pending.remove(path)
            try {
                onReady(path, size)
            } catch (e: Exception) {
            }
        }
    }

    private fun compute(path: String): Long {
        val root = File(path)
        if (!root.exists()) {
            return 0L
        }

        var total = 0L
        val stack = java.util.ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val folder = stack.removeLast()
            val children = try {
                folder.listFiles()
            } catch (e: Exception) {
                null
            } ?: continue

            for (child in children) {
                try {
                    if (child.isDirectory) {
                        if (!isSymlink(child)) {
                            stack.add(child)
                        }
                    } else {
                        total += child.length()
                    }
                } catch (e: Exception) {
                }
            }
        }

        return total
    }

    private fun isSymlink(file: File): Boolean = try {
        file.canonicalPath != file.absolutePath
    } catch (e: Exception) {
        true
    }
}
