package org.fossify.filemanager.helpers

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.fossify.filemanager.R
import java.io.File

object TermuxLauncher {
    private const val TERMUX_PACKAGE = "com.termux"
    private const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    private const val PREFIX = "/data/data/com.termux/files/usr/bin/"

    /** Opens Termux in the folder of [path]. If [nvim] is true, starts Neovim there. */
    fun open(activity: Activity, path: String, nvim: Boolean) {
        if (!isTermuxInstalled(activity)) {
            toast(activity, R.string.termux_not_installed)
            return
        }

        val granted = ContextCompat.checkSelfPermission(activity, PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(activity, arrayOf(PERMISSION), 4711)
            toast(activity, R.string.termux_permission_needed)
            return
        }

        val file = File(path)
        val dir = if (file.isDirectory) file.absolutePath else file.parent ?: "/"

        val intent = Intent("com.termux.RUN_COMMAND").apply {
            setClassName(TERMUX_PACKAGE, "com.termux.app.RunCommandService")
            if (nvim) {
                putExtra("com.termux.RUN_COMMAND_PATH", PREFIX + "nvim")
                val target = if (file.isDirectory) "." else file.name
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf(target))
            } else {
                putExtra("com.termux.RUN_COMMAND_PATH", PREFIX + "login")
            }
            putExtra("com.termux.RUN_COMMAND_WORKDIR", dir)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        }

        try {
            ContextCompat.startForegroundService(activity, intent)
        } catch (e: Exception) {
            toast(activity, R.string.termux_open_failed)
        }
    }

    private fun isTermuxInstalled(activity: Activity): Boolean {
        return try {
            activity.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun toast(activity: Activity, res: Int) {
        Toast.makeText(activity, res, Toast.LENGTH_LONG).show()
    }
}
