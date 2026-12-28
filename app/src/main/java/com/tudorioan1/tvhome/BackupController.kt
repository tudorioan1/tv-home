package com.tudorioan1.tvhome

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import java.io.File

private const val SAVE_REQUEST = 3
private const val OPEN_REQUEST = 4
private const val NAME = "tvhome-settings.json"

/**
 * Saves and restores settings with the system file picker. TVs without one use the app's own
 * folder, which needs no permission but is deleted on uninstall.
 */
class BackupController(
    private val activity: Activity,
    private val prefs: SharedPreferences,
    private val onRestored: () -> Unit,
) {
    private val local get() = activity.getExternalFilesDir(null)?.let { File(it, NAME) }

    fun save() {
        val picker = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, NAME)
        if (launch(picker, SAVE_REQUEST)) return
        val done = runCatching { local!!.writeText(SettingsFile.export(prefs)) }.isSuccess
        show(
            "Save settings",
            if (done) {
                "This TV has no file picker. Saved to ${local?.path}\n\n" +
                    "Uninstalling deletes this file, so copy it first with adb pull."
            } else "Could not save the settings"
        )
    }

    fun restore() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        if (launch(picker, OPEN_REQUEST)) return
        val file = local?.takeIf { it.exists() }
        if (file == null) {
            show("Restore settings", "This TV has no file picker. Copy the backup with adb push to ${local?.path}")
        } else confirm { file.readText() }
    }

    /** Returns true when the result belonged to the backup. */
    fun onResult(request: Int, result: Int, data: Intent?): Boolean {
        if (request != SAVE_REQUEST && request != OPEN_REQUEST) return false
        val uri: Uri = data?.data?.takeIf { result == Activity.RESULT_OK } ?: return true
        if (request == SAVE_REQUEST) {
            val done = runCatching {
                activity.contentResolver.openOutputStream(uri, "wt")!!.use {
                    it.write(SettingsFile.export(prefs).toByteArray())
                }
            }.isSuccess
            toast(if (done) "Settings saved" else "Could not save the settings")
        } else {
            confirm { activity.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
        }
        return true
    }

    /** Some TVs answer the picker intent with a stub that does nothing. */
    private fun launch(picker: Intent, request: Int): Boolean {
        val handler = activity.packageManager.resolveActivity(picker, 0)?.activityInfo?.packageName
        if (handler == null || handler.contains("stubs")) return false
        return runCatching { activity.startActivityForResult(picker, request) }.isSuccess
    }

    private fun confirm(read: () -> String) {
        AlertDialog.Builder(activity)
            .setTitle("Replace the current settings with the saved ones?")
            .setPositiveButton("Restore") { _, _ ->
                if (runCatching { SettingsFile.restore(prefs, read()) }.isSuccess) onRestored()
                else toast("The settings file can't be read")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun show(title: String, message: String) {
        AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}
