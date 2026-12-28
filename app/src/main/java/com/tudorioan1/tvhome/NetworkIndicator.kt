package com.tudorioan1.tvhome

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.LayerDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.view.Gravity
import android.widget.TextView

/** Icon of the network button: white when fine, orange for weak Wi-Fi, red with "!" without internet. */
class NetworkIndicator(
    private val activity: Activity,
    private val view: TextView,
    private val onLabel: (String) -> Unit,
) {
    private val connectivity = activity.getSystemService(ConnectivityManager::class.java)
    private val wifi = activity.applicationContext.getSystemService(WifiManager::class.java)
    private var icon = R.drawable.ic_wifi
    private var warning: Int? = null
    private var alert = false
    private var running = false

    private val refresh = Runnable { if (running) update() }
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = later()
        override fun onLost(network: Network) = later()
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = later()
    }
    private val signal = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = update()
    }

    init {
        // Runs after the button's own focus styling, which would reset the icon colour.
        val style = view.onFocusChangeListener
        view.setOnFocusChangeListener { v, focused ->
            style?.onFocusChange(v, focused)
            draw()
        }
    }

    // Callbacks arrive on a background thread.
    private fun later() {
        view.post(refresh)
    }

    fun start() {
        if (running) return
        running = true
        connectivity.registerDefaultNetworkCallback(callback)
        activity.registerReceiver(signal, IntentFilter(WifiManager.RSSI_CHANGED_ACTION))
        update()
    }

    fun stop() {
        if (!running) return
        running = false
        connectivity.unregisterNetworkCallback(callback)
        activity.unregisterReceiver(signal)
        view.removeCallbacks(refresh)
    }

    @Suppress("DEPRECATION")
    private fun update() {
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val online = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val onWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val ethernet = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val weak = onWifi && (wifi?.connectionInfo?.rssi ?: 0) < WEAK_RSSI
        alert = !online
        warning = when {
            !online -> Color.rgb(255, 82, 82)
            weak -> Color.rgb(255, 179, 0)
            else -> null
        }
        icon = when {
            capabilities == null -> R.drawable.ic_offline
            ethernet -> R.drawable.ic_ethernet
            else -> R.drawable.ic_wifi
        }
        onLabel(
            when {
                capabilities == null -> "Offline"
                !online -> "No internet"
                ethernet -> "Ethernet"
                else -> "Wi-Fi"
            }
        )
        draw()
    }

    private fun draw() {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val base = activity.getDrawable(icon) ?: return
        val drawable = if (!alert) base else {
            LayerDrawable(arrayOf(base, activity.getDrawable(R.drawable.ic_alert)!!)).apply {
                setLayerSize(0, dp(22), dp(22))
                setLayerGravity(0, Gravity.LEFT or Gravity.CENTER_VERTICAL)
                setLayerSize(1, dp(8), dp(22))
                setLayerInset(1, dp(22), 0, 0, 0)
            }
        }
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null)
        val normal = if (view.isFocused) Color.BLACK else Color.WHITE
        view.compoundDrawableTintList = ColorStateList.valueOf(warning ?: normal)
    }

    private companion object {
        const val WEAK_RSSI = -70
    }
}
