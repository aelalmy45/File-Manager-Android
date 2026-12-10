package org.fossify.filemanager.viewers

import android.app.Activity
import android.content.Intent
import java.util.Locale

/**
 * Sends a file to the app's own viewer when we have one for it. Returns false for anything
 * else, so the file still opens in whichever app handled it before.
 */
object ViewerRouter {
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif", "jfif")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "flv", "wmv")

    fun open(activity: Activity, path: String): Boolean {
        val extension = path.substringAfterLast('.', "").lowercase(Locale.US)
        val target = when {
            extension == "pdf" -> PdfViewerActivity::class.java
            extension == "docx" -> DocxViewerActivity::class.java
            extension in IMAGE_EXTENSIONS -> ImageViewerActivity::class.java
            extension in VIDEO_EXTENSIONS -> VideoPlayerActivity::class.java
            else -> return false
        }

        val intent = Intent(activity, target).apply {
            putExtra(PdfViewerActivity.EXTRA_PATH, path)
        }
        return try {
            activity.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
