package com.tudorioan1.tvhome

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** The JSON format of a settings backup. */
object SettingsFile {
    private val switches = listOf(
        "animations", "fahrenheit", "iconsOnly", "listView", "noNotePrompt",
        "seconds", "shuffle", "stats", "weather", "bluetooth", "greetingShown",
    )
    private val numbers = mapOf(
        "columns" to 3..7, "interval" to 0..2, "blur" to 0..10, "opacity" to 0..10,
        "dockOpacity" to 0..10, "topShade" to 0..10, "appsShade" to 0..10,
        "uiScale" to 80..120, "fontSize" to 85..130,
    )
    private val texts = listOf("order", "dock", "place", "lat", "lon")

    fun export(prefs: SharedPreferences): String {
        val json = JSONObject()
        val all = prefs.all
        (switches + numbers.keys + texts).forEach { key -> all[key]?.let { json.put(key, it) } }
        (all["hidden"] as? Set<*>)?.let { json.put("hidden", JSONArray(it.toList())) }
        return json.toString(2)
    }

    /** Replaces only the settings that belong to a backup; everything else in [prefs] stays. */
    fun restore(prefs: SharedPreferences, content: String) {
        val json = JSONObject(content)
        val keys = switches + numbers.keys + texts + "hidden"
        require(keys.any(json::has)) { "Not a TV Home backup" }
        val editor = prefs.edit()
        keys.forEach { editor.remove(it) }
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
