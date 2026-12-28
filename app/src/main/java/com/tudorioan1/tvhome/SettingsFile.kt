package com.tudorioan1.tvhome

import android.content.SharedPreferences
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saves the launcher settings to Download/tvhome-settings.json, which survives a reinstall. */
object SettingsFile {
    private val switches = listOf(
        "animations", "fahrenheit", "iconsOnly", "listView", "noNotePrompt",
        "seconds", "shuffle", "stats", "weather",
    )
    private val numbers = mapOf(
        "columns" to 3..7, "interval" to 0..2, "blur" to 0..10, "opacity" to 0..10,
        "dockOpacity" to 0..10, "topShade" to 0..10, "appsShade" to 0..10,
    )
    private val texts = listOf("order", "dock", "place", "lat", "lon")

    @Suppress("DEPRECATION")
    val file: File
        get() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "tvhome-settings.json")

    fun save(prefs: SharedPreferences) {
        val json = JSONObject()
        val all = prefs.all
        (switches + numbers.keys + texts).forEach { key -> all[key]?.let { json.put(key, it) } }
        (all["hidden"] as? Set<*>)?.let { json.put("hidden", JSONArray(it.toList())) }
        file.parentFile?.mkdirs()
        file.writeText(json.toString(2))
    }

    /** Reads the whole file before changing anything; unknown or out of range values are ignored. */
    fun restore(prefs: SharedPreferences) {
        val json = JSONObject(file.readText())
        val editor = prefs.edit().clear()
        switches.filter(json::has).forEach { editor.putBoolean(it, json.getBoolean(it)) }
        numbers.filterKeys(json::has).forEach { (key, range) ->
            editor.putInt(key, json.getInt(key).coerceIn(range.first, range.last))
        }
        texts.filter(json::has).forEach { editor.putString(it, json.getString(it)) }
        json.optJSONArray("hidden")?.let { list ->
            editor.putStringSet("hidden", (0 until list.length()).map { list.getString(it) }.toSet())
        }
        // Written now, because the launcher restarts right after.
        check(editor.commit())
    }
}
