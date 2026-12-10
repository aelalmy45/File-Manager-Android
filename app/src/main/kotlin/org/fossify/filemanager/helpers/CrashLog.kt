package org.fossify.filemanager.helpers

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.widget.ScrollView
import android.widget.TextView
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes the last crash to a file in the app's own storage. A screen that dies silently leaves a
 * trace we can read, instead of the user only being able to say "it closes".
 */
object CrashLog {
    private const val FILE_NAME = "last-crash.txt"
    private const val MAX_BYTES = 200_000

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                write(appContext, thread, throwable)
            } catch (e: Throwable) {
                // never make the crash worse
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun write(context: Context, thread: Thread, throwable: Throwable) {
        val text = StringWriter()
        PrintWriter(text).use { writer ->
            writer.println(time())
            writer.println("thread: ${thread.name}")
            throwable.printStackTrace(writer)
        }
        file(context).writeText(text.toString().take(MAX_BYTES))
    }

    /** Records a handled failure too, so a screen that stayed alive still leaves a trace. */
    fun record(context: Context, where: String, throwable: Throwable) {
        try {
            val text = StringWriter()
            PrintWriter(text).use { writer ->
                writer.println(time())
                writer.println("handled at: $where")
                throwable.printStackTrace(writer)
            }
            file(context).writeText(text.toString().take(MAX_BYTES))
        } catch (e: Exception) {
            // nothing to do
        }
    }

    fun read(context: Context): String {
        val f = file(context)
        return if (f.isFile) f.readText() else ""
    }

    fun clear(context: Context) {
        try {
            file(context).delete()
        } catch (e: Exception) {
            // nothing to clear
        }
    }

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    private fun time(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    /**
     * The screen behind the menu item: the last crash, a way to send it, and a way to wipe it.
     *
     * The clear button deletes the file. It used to be a label on a dialog that only wired the
     * other button, so pressing it closed the dialog and left the log exactly as it was.
     */
    fun showDialog(activity: Activity) {
        val log = read(activity)
        if (log.isEmpty()) {
            activity.toast(R.string.crash_log_empty)
            return
        }

        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        val view = TextView(activity).apply {
            text = log
            setTextIsSelectable(true)
            setPadding(pad, pad, pad, pad)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        val scroll = ScrollView(activity).apply { addView(view) }

        AlertDialog.Builder(activity)
            .setTitle(R.string.crash_log_title)
            .setView(scroll)
            .setPositiveButton(R.string.crash_log_share) { _, _ -> share(activity, log) }
            .setNegativeButton(R.string.crash_log_clear) { _, _ ->
                clear(activity)
                activity.toast(R.string.crash_log_cleared)
            }
            .show()
    }

    private fun share(activity: Activity, log: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, log)
        }
        activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.crash_log_title)))
    }
}
