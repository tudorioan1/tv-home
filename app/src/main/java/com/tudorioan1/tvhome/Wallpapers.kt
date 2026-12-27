package com.tudorioan1.tvhome

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.ImageView
import java.util.concurrent.Executors

/** Black background, or the bundled pictures in assets/wallpapers in random order. */
class Wallpapers(private val context: Context, private val view: ImageView, private val prefs: SharedPreferences) {
    private val files = context.assets.list("wallpapers").orEmpty()
    private val worker = Executors.newSingleThreadExecutor()
    private var shown = ""

    var shuffle: Boolean
        get() = prefs.getBoolean("shuffle", false)
        set(value) { prefs.edit().putBoolean("shuffle", value).apply(); update() }
    var interval: Int
        get() = prefs.getInt("interval", 2)
        set(value) { prefs.edit().putInt("interval", value).apply(); update() }
    var blur: Int
        get() = prefs.getInt("blur", 0)
        set(value) { prefs.edit().putInt("blur", value).apply(); update() }
    var opacity: Int
        get() = prefs.getInt("opacity", 6)
        set(value) { prefs.edit().putInt("opacity", value).apply(); view.alpha = value / 10f }

    /** Cheap to call often: it only decodes when the picture or the blur changes. */
    fun update() {
        view.alpha = opacity / 10f
        if (!shuffle || files.isEmpty()) {
            shown = ""
            view.setImageDrawable(null)
            return
        }
        val now = System.currentTimeMillis()
        var index = prefs.getInt("picture", -1)
        val since = prefs.getLong("changed", 0)
        val due = when (interval) {
            0 -> now - since >= 10 * 60_000
            1 -> now - since >= 30 * 60_000
            else -> day(now) != day(since)
        }
        if (due || index !in files.indices) {
            index = files.indices.filter { it != index }.randomOrNull() ?: 0
            prefs.edit().putInt("picture", index).putLong("changed", now).apply()
        }
        val radius = blur
        val key = "$index/$radius"
        if (key == shown) return
        shown = key
        worker.execute {
            val bitmap = load(files[index], radius)
            view.post { if (shown == key) view.setImageBitmap(bitmap) }
        }
    }

    private fun day(time: Long) =
        java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

    private fun load(name: String, radius: Int): Bitmap? {
        // Blur works on a quarter-size copy, which is fast enough for weak TV hardware.
        val options = BitmapFactory.Options().apply { inSampleSize = if (radius > 0) 4 else 1 }
        val bitmap = context.assets.open("wallpapers/$name").use { BitmapFactory.decodeStream(it, null, options) }
        if (bitmap == null || radius == 0) return bitmap
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        Core.blur(pixels, bitmap.width, radius)
        return Bitmap.createBitmap(pixels, bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    }

    companion object {
        val INTERVALS = listOf("every 10 minutes", "every 30 minutes", "daily")
    }
}
