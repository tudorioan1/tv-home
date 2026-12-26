package com.tudorioan1.tvhome

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.*

private class App(val id: String, val name: String, val art: Drawable, val wide: Boolean, val intent: Intent)

private const val HOME_REQUEST = 1

class MainActivity : Activity() {
    private lateinit var grid: LinearLayout
    private lateinit var title: TextView
    private lateinit var greeting: TextView
    private lateinit var network: TextView
    private var focused: String? = null
    private val prefs by lazy { getSharedPreferences("home", MODE_PRIVATE) }
    private lateinit var spacer: View
    private lateinit var scroller: ScrollView
    private val tiles = mutableListOf<View>()
    private var dockHeight = 0
    private var hidden: Set<String>
        get() = prefs.getStringSet("hidden", emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet("hidden", value).apply()
    private var promptOpen = false
    private var moving: String? = null
    private var apps = listOf<App>()
    private var order: List<String>
        get() = prefs.getString("order", "")!!.split(",").filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("order", value.joinToString(",")).apply()
    private var columns: Int
        get() = prefs.getInt("columns", 4)
        set(value) = prefs.edit().putInt("columns", value).apply()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(size: Float, value: String = "") = TextView(this).apply {
        textSize = size
        setTextColor(Color.WHITE)
        text = value
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(24), dp(40), 0)
            setBackgroundColor(Color.BLACK)
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val clock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        greeting = text(12f).apply { alpha = 0.6f }
        clock.addView(greeting)
        clock.addView(TextClock(this).apply {
            format12Hour = "h:mm a"
            format24Hour = "HH:mm"
            textSize = 36f
            setTextColor(Color.WHITE)
        })
        clock.addView(TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"
            format24Hour = "EEEE, d MMMM"
            textLocale = java.util.Locale.ENGLISH
            setTextColor(Color.LTGRAY)
        })
        header.addView(clock, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(pill("Inputs") { showInputs() })
        network = pill("Network") { open(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        header.addView(network)
        header.addView(pill("Settings", { showLauncherSettings() }) { open(Intent(Settings.ACTION_SETTINGS)) })
        root.addView(header)

        spacer = View(this)
        root.addView(spacer, LinearLayout.LayoutParams(-1, 0, 1f))
        title = text(34f).apply { setPadding(dp(16), dp(8), 0, dp(4)) }
        root.addView(title)
        grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        scroller = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(grid)
        }
        root.addView(scroller, LinearLayout.LayoutParams(-1, -2))
        root.setPadding(dp(40), dp(24), dp(40), dp(32))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        greeting.text = when (hour) {
            in 5..11 -> "GOOD MORNING"
            in 12..17 -> "GOOD AFTERNOON"
            else -> "GOOD EVENING"
        }
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        network.text = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            else -> "Network"
        }
        apps = loadApps()
        showApps()
        promptForDefault()
    }

    override fun onPause() {
        super.onPause()
        moving = null
    }

    private fun setBrowsing(browsing: Boolean) {
        spacer.visibility = if (browsing) View.GONE else View.VISIBLE
        val params = scroller.layoutParams as LinearLayout.LayoutParams
        params.height = if (browsing) 0 else dockHeight
        params.weight = if (browsing) 1f else 0f
        scroller.layoutParams = params
        if (!browsing) scroller.post { scroller.scrollTo(0, 0) }
    }

    /** Up and down between rows is handled here, because hidden rows are outside the dock's viewport. */
    private fun moveBetweenRows(event: KeyEvent): Boolean {
        val index = tiles.indexOf(currentFocus)
        if (index < 0) return false
        val target = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (index / columns < tiles.lastIndex / columns) minOf(index + columns, tiles.lastIndex) else index
            KeyEvent.KEYCODE_DPAD_UP -> if (index >= columns) index - columns else return false
            else -> return false
        }
        if (event.action == KeyEvent.ACTION_DOWN) tiles[target].requestFocus()
        return true
    }

    /** While an app is being moved, the D-pad moves it and OK or Back drops it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val id = moving ?: return moveBetweenRows(event) || super.dispatchKeyEvent(event)
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            KeyEvent.KEYCODE_DPAD_UP -> -columns
            KeyEvent.KEYCODE_DPAD_DOWN -> columns
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    moving = null
                    showApps()
                }
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val ids = Core.move(apps.joinToString(",") { it.id }, id, step)
            val byId = apps.associateBy { it.id }
            apps = ids.split(",").mapNotNull { byId[it] }
            order = apps.map { it.id }
            showApps()
        }
        return true
    }

    @Deprecated("Home screen ignores Back")
    override fun onBackPressed() {
        tiles.firstOrNull()?.requestFocus()
    }

    private fun pill(label: String, longAction: (() -> Unit)? = null, action: () -> Unit) = text(14f, label).apply {
        setPadding(dp(20), dp(10), dp(20), dp(10))
        background = rounded(0x33FFFFFF)
        isFocusable = true
        setOnClickListener { action() }
        if (longAction != null) setOnLongClickListener {
            longAction()
            true
        }
        setOnFocusChangeListener { _, on ->
            background = rounded(if (on) Color.WHITE else 0x33FFFFFF)
            setTextColor(if (on) Color.BLACK else Color.WHITE)
        }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) }
    }

    private fun loadApps(): List<App> =
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .filter {
                val system = it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                val tvApp = packageManager.getLeanbackLaunchIntentForPackage(it.activityInfo.packageName) != null
                tvApp || !system
            }
            .filter { it.activityInfo.packageName !in hidden }
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .map {
                val info = it.activityInfo
                val banner = info.loadBanner(packageManager) ?: info.applicationInfo.loadBanner(packageManager)
                val intent = Intent(Intent.ACTION_MAIN)
                    .setClassName(info.packageName, info.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                App(info.packageName, it.loadLabel(packageManager).toString(), banner ?: it.loadIcon(packageManager), banner != null, intent)
            }
            .sortedBy { it.name.lowercase() }
            .let { found ->
                val byId = found.associateBy { it.id }
                Core.arrange(order.joinToString(","), found.joinToString(",") { it.id })
                    .split(",")
                    .mapNotNull { byId[it] }
            }

    private fun showApps() {
        grid.removeAllViews()
        tiles.clear()
        val width = (resources.displayMetrics.widthPixels - dp(96)) / columns
        dockHeight = (width - dp(16)) * 9 / 16 + dp(32)
        var target: View? = null
        apps.chunked(columns).forEachIndexed { index, chunk ->
            val row = LinearLayout(this).apply {
                clipChildren = false
                // The first row is the dock.
                if (index == 0) background = rounded(0xCC141416.toInt())
            }
            chunk.forEach { app ->
                val tile = tile(app)
                tiles.add(tile)
                row.addView(tile, LinearLayout.LayoutParams(width - dp(16), (width - dp(16)) * 9 / 16).apply {
                    setMargins(dp(8), dp(8), dp(8), dp(8))
                })
                if (target == null || app.id == focused) target = tile
            }
            grid.addView(row)
        }
        target?.requestFocus()
    }

    private fun tile(app: App) = ImageView(this).apply {
        setImageDrawable(app.art)
        scaleType = if (app.wide) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        if (!app.wide) setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(0xFF1C1C1F.toInt())
        clipToOutline = true
        isFocusable = true
        contentDescription = app.name
        setOnClickListener { open(app.intent) }
        setOnLongClickListener {
            AlertDialog.Builder(this@MainActivity)
                .setTitle(app.name)
                .setItems(arrayOf("Move", "App Info", "Hide")) { _, item ->
                    if (item == 0) {
                        moving = app.id
                        focused = app.id
                        showApps()
                    } else if (item == 2) {
                        hidden = hidden + app.id
                        apps = loadApps()
                        showApps()
                    } else {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.id, null)))
                    }
                }
                .show()
            true
        }
        setOnFocusChangeListener { v, on ->
            v.animate().scaleX(if (on) 1.08f else 1f).scaleY(if (on) 1.08f else 1f).setDuration(160).start()
            v.elevation = if (on) dp(12).toFloat() else 0f
            foreground = if (on) rounded(0).apply { setStroke(dp(3), Color.WHITE) } else null
            if (on) {
                focused = app.id
                setBrowsing(tiles.indexOf(v) >= columns)
                title.text = if (moving == app.id) "Move: ${app.name}" else app.name
            }
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Can't open this", Toast.LENGTH_SHORT).show() }
    }

    private fun showLauncherSettings() {
        AlertDialog.Builder(this)
            .setTitle("Launcher settings")
            .setItems(arrayOf(
                "Apps per row: $columns", "Show hidden apps",
                if (isDefault()) "Default launcher: yes" else "Set as default launcher", "About")) { _, item ->
                when (item) {
                    0 -> pickColumns()
                    1 -> {
                        hidden = emptySet()
                        apps = loadApps()
                        showApps()
                    }
                    2 -> if (!isDefault()) requestDefault()
                    else -> showAbout()
                }
            }
            .show()
    }

    private fun isDefault(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == packageName
    }

    private fun promptForDefault() {
        if (promptOpen || isDefault()) return
        if (System.currentTimeMillis() < prefs.getLong("askAfter", 0)) return
        promptOpen = true
        val question = text(18f, "Do you want to set TV Home as the default launcher for this TV?").apply {
            setPadding(dp(24), dp(20), dp(24), dp(8))
        }
        val day = 24 * 60 * 60 * 1000L
        fun askAgain(time: Long) = prefs.edit().putLong("askAfter", time).apply()
        AlertDialog.Builder(this)
            .setCustomTitle(question)
            .setItems(arrayOf("Yes", "No", "Maybe later", "Don't show again")) { _, choice ->
                when (choice) {
                    0 -> requestDefault()
                    1 -> askAgain(System.currentTimeMillis() + 7 * day)
                    2 -> askAgain(System.currentTimeMillis() + day)
                    else -> askAgain(Long.MAX_VALUE)
                }
            }
            .setOnCancelListener { askAgain(System.currentTimeMillis() + day) }
            .setOnDismissListener { promptOpen = false }
            .show()
    }

    /** Android 10+ has a system dialog for this; many TVs lack it, so fall back to Home settings. */
    private fun requestDefault() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) {
                val asked = runCatching {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), HOME_REQUEST)
                }
                if (asked.isSuccess) return
            }
        }
        openHomeSettings()
    }

    @Deprecated("Deprecated in Activity")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == HOME_REQUEST && result != RESULT_OK && !isDefault()) openHomeSettings()
    }

    private fun openHomeSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }.onFailure {
            AlertDialog.Builder(this)
                .setTitle("Not available on this TV")
                .setMessage("This TV has no launcher setting. See the README for the ADB method.")
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun showAbout() {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        AlertDialog.Builder(this)
            .setTitle("About TV Home")
            .setMessage("Version $version\n\nThis app may be unstable.\n\nAuthor: tudorioan1 on GitHub\ngithub.com/tudorioan1")
            .setPositiveButton("OK", null)
            .show()
    }

    private fun pickColumns() {
        val choices = (3..7).toList()
        AlertDialog.Builder(this)
            .setTitle("Apps per row")
            .setSingleChoiceItems(choices.map { "$it" }.toTypedArray(), choices.indexOf(columns)) { dialog, i ->
                columns = choices[i]
                dialog.dismiss()
                showApps()
            }
            .show()
    }

    private fun showInputs() {
        val manager = getSystemService(TvInputManager::class.java)
        val inputs = manager?.tvInputList.orEmpty().filter { it.isPassthroughInput }
        if (manager == null || inputs.isEmpty()) {
            Toast.makeText(this, "No inputs found", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = inputs.map {
            val connected = runCatching { manager.getInputState(it.id) == TvInputManager.INPUT_STATE_CONNECTED }
            "${it.loadLabel(this)}${if (connected.getOrDefault(false)) "  •  Connected" else ""}"
        }
        AlertDialog.Builder(this)
            .setTitle("Inputs")
            .setItems(labels.toTypedArray()) { _, i ->
                open(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(inputs[i].id)))
            }
            .show()
    }
}
