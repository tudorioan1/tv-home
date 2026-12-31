package com.tudorioan1.tvhome

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

private const val BLUETOOTH_REQUEST = 4

/** Dropdown with the paired devices: a filled dot means connected, an empty one disconnected. */
class BluetoothMenu(private val activity: Activity, private val font: Typeface) {
    private var anchor: View? = null

    fun open(button: View) {
        anchor = button
        // Android 12+ asks before an app may read the paired devices.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            activity.requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), BLUETOOTH_REQUEST)
        } else {
            show(button)
        }
    }

    fun onPermissionResult(request: Int, results: IntArray) {
        if (request != BLUETOOTH_REQUEST) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            anchor?.let(::show)
        } else {
            Toast.makeText(activity, "Allow Nearby devices for TV Home to list devices", Toast.LENGTH_LONG).show()
        }
    }

    private fun show(button: View) {
        val popup = PopupWindow(activity)
        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val devices = runCatching {
            activity.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices
                ?.map { (runCatching { it.name }.getOrNull() ?: it.address) to isConnected(it) }
                ?.sortedWith(compareBy({ !it.second }, { it.first.lowercase() }))
        }.getOrNull().orEmpty()

        devices.forEach { (name, connected) ->
            list.addView(row(name, if (connected) "●" else "○") { openSettings(popup) })
        }
        if (devices.isEmpty()) {
            list.addView(label("No paired devices").apply {
                alpha = 0.6f
                setPadding(dp(14), dp(10), dp(14), dp(10))
            })
        }
        list.addView(
            View(activity).apply { setBackgroundColor(0x40FFFFFF) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { setMargins(dp(8), dp(6), dp(8), dp(6)) },
        )
        val pair = row("+  Pair a new device", null) { openSettings(popup) }
        list.addView(pair)

        popup.contentView = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            background = rounded(0xF2202024.toInt())
            addView(list)
        }
        popup.width = dp(280)
        popup.height = -2
        popup.isFocusable = true // the remote stays inside the menu; Back closes it
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.showAsDropDown(button, 0, dp(6), Gravity.END)
        popup.contentView.post { (list.getChildAt(0).takeIf { it.isFocusable } ?: pair).requestFocus() }
    }

    private fun row(name: String, dot: String?, click: () -> Unit) = LinearLayout(activity).apply {
        setPadding(dp(14), dp(10), dp(14), dp(10))
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        val title = label(name)
        addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val state = dot?.let { label(it) }
        if (state != null) addView(state)
        setOnFocusChangeListener { _, on ->
            background = if (on) rounded(Color.WHITE) else null
            val colour = if (on) Color.BLACK else Color.WHITE
            title.setTextColor(colour)
            state?.setTextColor(colour)
        }
        setOnClickListener { click() }
    }

    private fun label(value: String) = TextView(activity).apply {
        text = value
        textSize = 15f
        setTextColor(Color.WHITE)
        typeface = font
        fontVariationSettings = "'wght' 400"
        isSingleLine = true
    }

    /** Opens the TV's own pairing screen; the general settings are only the last resort. */
    private fun openSettings(popup: PopupWindow) {
        popup.dismiss()
        val screens = listOf(
            Intent("com.google.android.intent.action.CONNECT_INPUT"),
            Intent().setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AddAccessoryActivity"),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        // Stops at the first screen this TV can open.
        screens.firstOrNull { runCatching { activity.startActivity(it) }.isSuccess }
    }

    // Android has no public call for this; if the hidden one is blocked, the dot stays empty.
    private fun isConnected(device: BluetoothDevice) = runCatching {
        BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean
    }.getOrDefault(false)

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
}
