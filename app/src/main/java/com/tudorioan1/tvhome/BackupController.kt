package com.tudorioan1.tvhome

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import java.io.File

private const val STORAGE_REQUEST = 3
private const val FOLDER = "tv-home-data"
private const val NAME = "tvhome-settings.json"

/** Keeps the backup in Download/tv-home-data, which stays on the TV after a reinstall. */
class BackupController(
    private val activity: Activity,
    private val prefs: SharedPreferences,
    private val onRestored: () -> Unit,
) {
    private var pending: (() -> Unit)? = null

    @Suppress("DEPRECATION")
    private val file
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "$FOLDER/$NAME")

    fun save() = withStorage {
        val done = runCatching {
            file.parentFile?.mkdirs()
            file.writeText(SettingsFile.export(prefs))
        }.isSuccess
        toast(if (done) "Saved to Download/$FOLDER" else "Could not save the settings")
    }

    fun restore() = withStorage {
        if (!file.exists()) {
            toast("No backup in Download/$FOLDER")
        } else {
            AlertDialog.Builder(activity)
                .setTitle("Replace the current settings with the saved ones?")
                .setPositiveButton("Restore") { _, _ ->
                    if (runCatching { SettingsFile.restore(prefs, file.readText()) }.isSuccess) onRestored()
                    else toast("The backup can't be read")
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    fun onPermissionResult(request: Int, results: IntArray) {
        if (request != STORAGE_REQUEST) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) pending?.invoke()
        pending = null
    }

    /** Reading the file after a reinstall needs storage access. */
    private fun withStorage(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) return action()
            val screen = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", activity.packageName, null),
            )
            if (runCatching { activity.startActivity(screen) }.isSuccess) {
                toast("Allow access, then choose the option again")
            } else {
                AlertDialog.Builder(activity)
                    .setTitle("Allow with ADB")
                    .setMessage("adb shell appops set ${activity.packageName} MANAGE_EXTERNAL_STORAGE allow")
                    .setPositiveButton("OK", null)
                    .show()
            }
        } else if (activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pending = action
            activity.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), STORAGE_REQUEST)
        }
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}
