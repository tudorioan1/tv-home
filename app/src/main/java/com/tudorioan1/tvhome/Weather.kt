package com.tudorioan1.tvhome

import android.content.SharedPreferences
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class Place(val label: String, val latitude: Double, val longitude: Double)

/** Current weather from Open-Meteo (free for non-commercial use, no key). Calls [changed] on a worker thread. */
class Weather(private val prefs: SharedPreferences, private var changed: (() -> Unit)?) {
    private val worker = Executors.newSingleThreadExecutor()
    private var lastTry = 0L
    @Volatile private var closed = false
    @Volatile private var onResults: ((List<Place>?) -> Unit)? = null

    /** Call from onDestroy: drops queued work and releases the callbacks into the Activity. */
    fun close() {
        closed = true
        changed = null
        onResults = null
        worker.shutdownNow()
    }

    var enabled: Boolean
        get() = prefs.getBoolean("weather", false)
        set(value) = prefs.edit().putBoolean("weather", value).apply()
    var fahrenheit: Boolean
        get() = prefs.getBoolean("fahrenheit", false)
        set(value) = prefs.edit().putBoolean("fahrenheit", value).apply()
    val place: String get() = prefs.getString("place", "") ?: ""

    fun choose(place: Place) {
        prefs.edit().putString("place", place.label)
            .putString("lat", "${place.latitude}").putString("lon", "${place.longitude}")
            .remove("temp").remove("fetched").apply()
        lastTry = 0
        refresh()
    }

    /** Text such as "21°C", or null when there is nothing recent enough to show. */
    fun temperature(): String? {
        if (System.currentTimeMillis() - prefs.getLong("fetched", 0) > 3 * 3_600_000) return null
        val celsius = prefs.getFloat("temp", Float.NaN)
        if (celsius.isNaN()) return null
        return if (fahrenheit) "${(celsius * 9 / 5 + 32).roundToInt()}°F" else "${celsius.roundToInt()}°C"
    }

    /** Short description of the WMO weather code; strong wind replaces a dry sky. */
    fun condition(): String {
        val code = prefs.getInt("code", 3)
        if (code <= 3 && prefs.getFloat("wind", 0f) >= 35f) return "Windy"
        return when (code) {
            0 -> "Clear"
            1 -> "Mostly clear"
            2 -> "Partly cloudy"
            45, 48 -> "Fog"
            in 51..57 -> "Drizzle"
            in 61..67 -> "Rain"
            in 71..77 -> "Snow"
            in 80..82 -> "Showers"
            85, 86 -> "Snow showers"
            in 95..99 -> "Thunderstorm"
            else -> "Cloudy"
        }
    }

    /** Icon for the WMO weather code. */
    fun icon(): Int = when (prefs.getInt("code", 3)) {
        0, 1 -> if (prefs.getInt("isDay", 1) == 1) R.drawable.ic_w_sun else R.drawable.ic_w_moon
        45, 48 -> R.drawable.ic_w_fog
        in 51..67, in 80..82 -> R.drawable.ic_w_rain
        in 71..77, 85, 86 -> R.drawable.ic_w_snow
        in 95..99 -> R.drawable.ic_w_storm
        else -> R.drawable.ic_w_cloud
    }

    /** Fetches every 30 minutes; after a failure it waits a minute before trying again. */
    fun refresh() {
        val now = System.currentTimeMillis()
        if (closed || !enabled || place.isEmpty() || now - lastTry < 60_000) return
        if (now - prefs.getLong("fetched", 0) < 30 * 60_000) return
        lastTry = now
        val lat = prefs.getString("lat", "")
        val lon = prefs.getString("lon", "")
        worker.execute {
            runCatching {
                val current = get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,weather_code,is_day,wind_speed_10m").getJSONObject("current")
                prefs.edit()
                    .putFloat("temp", current.getDouble("temperature_2m").toFloat())
                    .putInt("code", current.getInt("weather_code"))
                    .putFloat("wind", current.getDouble("wind_speed_10m").toFloat())
                    .putInt("isDay", current.getInt("is_day"))
                    .putLong("fetched", System.currentTimeMillis())
                    .apply()
                changed?.invoke()
            }
        }
    }

    /** Calls [done] on a worker thread; null means the request failed. */
    fun search(name: String, done: (List<Place>?) -> Unit) {
        if (closed) return
        onResults = done // only the latest search reports back
        worker.execute {
        val found = runCatching {
            val results = get("https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&name=" +
                URLEncoder.encode(name, "UTF-8")).optJSONArray("results")
            (0 until (results?.length() ?: 0)).map {
                val item = results!!.getJSONObject(it)
                val label = listOf("name", "admin1", "country")
                    .map { key -> item.optString(key) }.filter { part -> part.isNotEmpty() }.joinToString(", ")
                Place(label, item.getDouble("latitude"), item.getDouble("longitude"))
            }
        }.getOrNull()
        if (onResults === done) onResults?.invoke(found)
        }
    }

    private fun get(address: String): JSONObject {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
