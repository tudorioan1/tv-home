package com.tudorioan1.tvhome

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.Dialog
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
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
import android.os.Environment
import android.os.StatFs
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.RelativeSizeSpan
import android.text.format.Formatter
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.*

private class App(val id: String, val name: String, val art: Drawable, val wide: Boolean, val icon: Drawable, val intent: Intent)

private const val HOME_REQUEST = 1
private const val STORAGE_REQUEST = 2

class MainActivity : Activity() {
    private lateinit var grid: LinearLayout
    private lateinit var title: TextView
    private lateinit var greeting: TextView
    private lateinit var network: TextView
    private val pills = mutableListOf<Pair<TextView, String>>()
    private lateinit var wallpaper: Wallpapers
    private lateinit var weather: Weather
    private lateinit var weatherView: TextView
    private var iconsOnly: Boolean
        get() = prefs.getBoolean("iconsOnly", false)
        set(value) = prefs.edit().putBoolean("iconsOnly", value).apply()
    private var dockOpacity: Int
        get() = prefs.getInt("dockOpacity", 6)
        set(value) = prefs.edit().putInt("dockOpacity", value).apply()
    private var animations: Boolean
        get() = prefs.getBoolean("animations", true)
        set(value) = prefs.edit().putBoolean("animations", value).apply()
    private val font by lazy { resources.getFont(R.font.outfit) }
    private val timeTick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateGreeting()
            wallpaper.update()
            updateWeather()
            updateStats()
        }
    }
    private var focused: String? = null
    private val prefs by lazy { getSharedPreferences("home", MODE_PRIVATE) }
    private val tiles = mutableListOf<View>()
    private var page = 0
    private lateinit var addButton: TextView
    private lateinit var bell: ImageView
    private lateinit var topBar: LinearLayout
    private lateinit var pages: FrameLayout
    private var appsShade: Int
        get() = prefs.getInt("appsShade", 4)
        set(value) = prefs.edit().putInt("appsShade", value).apply()
    private lateinit var stats: TextView
    private val clocks = mutableListOf<TextClock>()
    private var topShade: Int
        get() = prefs.getInt("topShade", 0)
        set(value) = prefs.edit().putInt("topShade", value).apply()
    private var showSeconds: Boolean
        get() = prefs.getBoolean("seconds", false)
        set(value) = prefs.edit().putBoolean("seconds", value).apply()
    private var showStats: Boolean
        get() = prefs.getBoolean("stats", false)
        set(value) = prefs.edit().putBoolean("stats", value).apply()
    // Kept in a field: SharedPreferences only holds listeners weakly.
    private val notesChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> updateBell() }
    /** Every launchable app, hidden ones included, by name. */
    private var installed = listOf<String>()
    private var savedDock: List<String>?
        get() = prefs.getString("dock", null)?.split(",")?.filter { it.isNotEmpty() }
        set(value) = prefs.edit().putString("dock", value?.joinToString(",")).apply()
    private lateinit var scroller: ScrollView
    private lateinit var homePage: LinearLayout
    private lateinit var appsPage: LinearLayout
    private lateinit var dockRow: LinearLayout
    private lateinit var appsTitle: TextView
    private val nav = mutableListOf<ImageView>()
    private var listView: Boolean
        get() = prefs.getBoolean("listView", false)
        set(value) = prefs.edit().putBoolean("listView", value).apply()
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
        typeface = font
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Bottom padding lifts the dock off the screen edge; the right side is for the page buttons.
            }
        // Bottom padding lifts the dock off the screen edge.
        homePage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(56))
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val clock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        greeting = text(12f).apply {
            alpha = 0.6f
            fontVariationSettings = "'wght' 400"
        }
        clock.addView(greeting)
        clock.addView(TextClock(this).apply {
            clocks.add(this)
            typeface = font
            textSize = 36f
            fontVariationSettings = "'wght' 500"
            setTextColor(Color.WHITE)
        })
        clock.addView(TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"
            format24Hour = "EEEE, d MMMM"
            textLocale = java.util.Locale.ENGLISH
            typeface = font
            fontVariationSettings = "'wght' 400"
            setTextColor(Color.LTGRAY)
        })
        header.addView(clock, LinearLayout.LayoutParams(-2, -2))
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        header.addView(LinearLayout(this).apply {
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = rounded(0x40202026)
            addView(navButton(0, "Home", R.drawable.ic_home))
            addView(navButton(1, "Apps", R.drawable.ic_apps))
        })
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        weather = Weather(prefs) { runOnUiThread { updateWeather() } }
        weatherView = text(18f).apply {
            gravity = Gravity.CENTER_VERTICAL
            compoundDrawablePadding = dp(8)
            fontVariationSettings = "'wght' 400"
            setPadding(0, 0, dp(12), 0)
        }
        header.addView(weatherView)
        bell = ImageView(this).apply {
            setImageResource(R.drawable.ic_bell)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Notifications"
            background = rounded(0x33FFFFFF)
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { showNotifications() }
            setOnFocusChangeListener { _, on ->
                background = rounded(if (on) Color.WHITE else 0x33FFFFFF)
                imageTintList = ColorStateList.valueOf(if (on) Color.BLACK else Color.WHITE)
            }
        }
        header.addView(bell, LinearLayout.LayoutParams(dp(44), dp(44)))
        header.addView(pill("Inputs", R.drawable.ic_input) { showInputs() })
        network = pill("Network", R.drawable.ic_wifi) { open(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        header.addView(network)
        header.addView(pill("Settings", R.drawable.ic_settings, { showLauncherSettings() }) {
            open(Intent(Settings.ACTION_SETTINGS))
        })
        stats = text(12f).apply {
            alpha = 0.7f
            gravity = Gravity.END
            fontVariationSettings = "'wght' 400"
        }
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(40), dp(20), dp(40), dp(8))
            addView(header)
            addView(stats, LinearLayout.LayoutParams(-1, -2))
        }
        root.addView(topBar)

        pages = FrameLayout(this)
        root.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        pages.setPadding(dp(40), 0, dp(40), 0)
        pages.addView(homePage, -1, -1)
        homePage.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        title = text(34f).apply {
            setPadding(dp(16), dp(8), 0, dp(4))
            fontVariationSettings = "'wght' 500"
        }
        homePage.addView(title)
        dockRow = LinearLayout(this).apply {
            clipChildren = false
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        homePage.addView(dockRow, LinearLayout.LayoutParams(-1, -2))

        appsPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        appsTitle = text(17f).apply {
            alpha = 0.7f
            setPadding(dp(16), 0, 0, 0)
        }
        appsPage.addView(appsTitle)
        pages.addView(appsPage, -1, -1)
        grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(56))
        }
        scroller = object : ScrollView(this) {
            override fun computeScrollDeltaToGetChildRectOnScreen(rect: android.graphics.Rect): Int {
                val room = android.graphics.Rect(rect)
                room.inset(0, -dp(28))
                return super.computeScrollDeltaToGetChildRectOnScreen(room)
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(grid)
        }
        appsPage.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))

        val photo = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(photo, -1, -1)
            addView(root, -1, -1)
        })
        wallpaper = Wallpapers(this, photo, prefs)
        applyTopBar()
        showPage(0)
    }

    /** Clock format, top bar shade and the memory and storage line. */
    private fun applyTopBar() {
        val seconds = if (showSeconds) ":ss" else ""
        clocks.forEach {
            it.format12Hour = "h:mm$seconds a"
            it.format24Hour = "HH:mm$seconds"
        }
        topBar.setBackgroundColor(Color.argb(topShade * 255 / 10, 30, 30, 36))
        updateStats()
    }

    private fun updateStats() {
        stats.visibility = if (showStats) View.VISIBLE else View.GONE
        if (!showStats) return
        val memory = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val disk = StatFs(Environment.getDataDirectory().path)
        fun size(bytes: Long) = Formatter.formatShortFileSize(this, bytes)
        stats.text = "RAM ${size(memory.totalMem - memory.availMem)} / ${size(memory.totalMem)}    " +
            "Storage ${size(disk.totalBytes - disk.availableBytes)} / ${size(disk.totalBytes)}"
    }

    private fun navButton(index: Int, label: String, icon: Int) = ImageView(this).apply {
        setImageResource(icon)
        contentDescription = label
        scaleType = ImageView.ScaleType.CENTER
        isFocusable = true
        setOnClickListener { showPage(index) }
        // Pages change on OK only, so moving through the header never switches them.
        setOnFocusChangeListener { _, _ -> styleNavigation() }
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(38))
        nav.add(this)
    }

    private fun styleNavigation() = nav.forEachIndexed { index, button ->
        val focusedButton = button.isFocused
        button.background = when {
            focusedButton -> rounded(Color.WHITE)
            index == page -> rounded(0x40FFFFFF)
            else -> null
        }
        button.imageTintList = ColorStateList.valueOf(if (focusedButton) Color.BLACK else Color.WHITE)
    }

    private fun shadeAppsPage() =
        pages.setBackgroundColor(if (page == 1) Color.argb(appsShade * 255 / 10, 0, 0, 0) else Color.TRANSPARENT)

    private fun showPage(index: Int) {
        page = index
        shadeAppsPage()
        homePage.visibility = if (index == 0) View.VISIBLE else View.GONE
        appsPage.visibility = if (index == 1) View.VISIBLE else View.GONE
        styleNavigation()
    }

    /** The app tiles of the page on screen. */
    private fun pageTiles(): List<View> {
        val inDock = (dockRow.childCount - 1).coerceAtLeast(0) // the last child is the + button
        return if (page == 0) tiles.take(inDock) else tiles.drop(inDock)
    }

    private val perRow get() = if (page == 1 && listView) 1 else columns

    private fun focusContent() {
        val list = pageTiles()
        val target = list.firstOrNull { it.tag == focused } ?: list.firstOrNull()
        (target ?: if (page == 0) addButton else nav[1]).requestFocus()
    }

    override fun onResume() {
        super.onResume()
        updateGreeting()
        registerReceiver(timeTick, IntentFilter(Intent.ACTION_TIME_TICK))
        wallpaper.update()
        updateWeather()
        Notifications.store(this).registerOnSharedPreferenceChangeListener(notesChanged)
        updateBell()
        updateStats()
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val (label, icon) = when {
            caps == null -> "Offline" to R.drawable.ic_offline
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet" to R.drawable.ic_ethernet
            else -> "Wi-Fi" to R.drawable.ic_wifi
        }
        pills[1] = network to label
        network.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        styleTopButtons()
        apps = loadApps()
        showApps()
        promptForDefault()
        if (!promptOpen) promptForNotifications()
    }

    /** Home pressed (or the launcher reopened): start again from the first dock app. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        focused = null
        moving = null
        showPage(0)
        focusContent()
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(timeTick)
        Notifications.store(this).unregisterOnSharedPreferenceChangeListener(notesChanged)
        moving = null
    }

    private fun updateWeather() {
        weather.refresh()
        val temperature = if (weather.enabled) weather.temperature() else null
        weatherView.visibility = if (temperature == null) View.GONE else View.VISIBLE
        // Temperature on the first line, the conditions smaller under it.
        weatherView.text = temperature?.let {
            SpannableString("$it\n${weather.condition()}").apply {
                setSpan(RelativeSizeSpan(0.65f), it.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (temperature != null) weatherView.setCompoundDrawablesRelativeWithIntrinsicBounds(weather.icon(), 0, 0, 0)
    }

    private fun pickLocation(done: () -> Unit) {
        val input = EditText(this).apply {
            hint = "City name"
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Weather location")
            .setView(input)
            .setPositiveButton("Search") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) weather.search(query) { places ->
                    runOnUiThread { showPlaces(places, done) }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
        input.requestFocus()
    }

    private fun showPlaces(places: List<Place>?, done: () -> Unit) {
        if (isFinishing || isDestroyed) return
        if (places.isNullOrEmpty()) {
            val problem = if (places == null) "Can't reach the weather service" else "No city found"
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Choose a location")
            .setItems(places.map { it.label }.toTypedArray()) { _, i ->
                weather.choose(places[i])
                updateWeather()
                done()
            }
            .show()
    }

    private fun updateBell() {
        bell.visibility = if (Notifications.read(this).isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showNotifications() {
        val notes = Notifications.read(this)
        val lines = notes.map { note ->
            val name = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(note.app, 0)).toString()
            }.getOrDefault(note.app)
            listOf("$name: ${note.title}", note.text).filter { it.isNotEmpty() }.joinToString("\n")
        }
        AlertDialog.Builder(this)
            .setTitle("Notifications")
            .setItems(lines.toTypedArray()) { _, i ->
                val note = notes[i]
                val sent = runCatching { Notifications.intents[note.key]?.send() }
                if (sent.isFailure || Notifications.intents[note.key] == null) {
                    val launch = packageManager.getLeanbackLaunchIntentForPackage(note.app)
                        ?: packageManager.getLaunchIntentForPackage(note.app)
                    if (launch != null) open(launch)
                }
            }
            .setNegativeButton("Close", null)
            .setPositiveButton("Clear all") { _, _ ->
                Notifications.write(this, emptyList())
                updateBell()
                focusContent()
            }
            .show()
    }

    /** Android has no permission pop-up for this, so ask here and open the closest system screen. */
    private fun promptForNotifications() {
        if (promptOpen || isFinishing || hasNotificationAccess() || prefs.getBoolean("noNotePrompt", false)) return
        if (System.currentTimeMillis() < prefs.getLong("noteAskAfter", 0)) return
        promptOpen = true
        // Asked at most once a day, also when the system screen is left without allowing.
        prefs.edit().putLong("noteAskAfter", System.currentTimeMillis() + 24 * 60 * 60 * 1000L).apply()
        AlertDialog.Builder(this)
            .setTitle("Allow TV Home to access notifications?")
            .setPositiveButton("Allow") { _, _ -> openNotificationAccess() }
            .setNegativeButton("Not now", null)
            .setNeutralButton("Don't ask again") { _, _ -> prefs.edit().putBoolean("noNotePrompt", true).apply() }
            .setOnDismissListener { promptOpen = false }
            .show()
    }

    private fun hasNotificationAccess() =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains("$packageName/") == true

    /** Many TVs have no screen for this permission, so show the ADB command instead. */
    private fun openNotificationAccess() {
        // Android 11+ can open the switch for this app directly.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val component = ComponentName(this, Notifications::class.java).flattenToString()
            val direct = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
            if (runCatching { startActivity(direct) }.isSuccess) return
        }
        runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.onFailure {
            AlertDialog.Builder(this)
                .setTitle("Allow with ADB")
                .setMessage("adb shell cmd notification allow_listener $packageName/$packageName.Notifications")
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun updateGreeting() {
        greeting.text = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "GOOD MORNING"
            in 12..17 -> "GOOD AFTERNOON"
            in 18..20 -> "GOOD EVENING"
            else -> "GOOD NIGHT"
        }
    }

    private fun navigate(event: KeyEvent): Boolean {
        val current = currentFocus ?: return false
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        if (current == bell || current in nav || pills.any { it.first == current }) {
            if (code != KeyEvent.KEYCODE_DPAD_DOWN) return false
            if (down) {
                if (page == 1) {
                    scroller.scrollTo(0, 0)
                    pageTiles().firstOrNull()?.requestFocus()
                } else {
                    focusContent()
                }
            }
            return true
        }
        if (current == addButton) {
            if (down) when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> pageTiles().lastOrNull()?.requestFocus()
                KeyEvent.KEYCODE_DPAD_UP -> nav[0].requestFocus()
            }
            return code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
        }
        val list = pageTiles()
        val index = list.indexOf(current)
        if (index < 0) return false
        val target: View? = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (index % perRow > 0) list[index - 1] else current
            KeyEvent.KEYCODE_DPAD_RIGHT ->
                when {
                    page == 0 && index == list.lastIndex && addButton.visibility == View.VISIBLE -> addButton
                    index % perRow < perRow - 1 && index < list.lastIndex -> list[index + 1]
                    else -> current
                }
            KeyEvent.KEYCODE_DPAD_UP -> when {
                index >= perRow -> list[index - perRow]
                else -> nav[page]
            }
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (index / perRow < list.lastIndex / perRow) list[minOf(index + perRow, list.lastIndex)] else current
            else -> return false
        }
        if (down) target?.requestFocus()
        return true
    }

    /** While an app is being moved, the D-pad moves it and OK or Back drops it. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val id = moving ?: return navigate(event) || super.dispatchKeyEvent(event)
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            KeyEvent.KEYCODE_DPAD_UP -> if (page == 0) 0 else -perRow
            KeyEvent.KEYCODE_DPAD_DOWN -> if (page == 0) 0 else perRow
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    moving = null
                    showApps()
                }
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && step != 0) {
            if (page == 0) {
                val moved = Core.move(dockIds().joinToString(","), id, step)
                savedDock = Core.merge(fullDock().joinToString(","), moved).split(",")
            } else {
                val ids = Core.move(apps.joinToString(",") { it.id }, id, step)
                val byId = apps.associateBy { it.id }
                apps = ids.split(",").mapNotNull { byId[it] }
                // Hidden apps keep their places in the saved order.
                val full = Core.arrange(order.joinToString(","), installed.joinToString(","))
                order = Core.merge(full, apps.joinToString(",") { it.id }).split(",")
            }
            showApps()
        }
        return true
    }

    /** The saved dock without uninstalled apps; hidden apps stay in it. */
    private fun fullDock(): List<String> =
        savedDock?.filter { it in installed }?.distinct() ?: apps.take(columns).map { it.id }

    /** What the dock shows. */
    private fun dockIds(): List<String> {
        val visible = apps.map { it.id }.toSet()
        return fullDock().filter { it in visible }.take(columns)
    }

    private fun removeFromDock(id: String) {
        savedDock = fullDock() - id
        showApps()
    }

    /** Adds an app; when the dock is full, asks which one it replaces. */
    private fun addToDock(id: String) {
        val dock = dockIds()
        if (dock.size < columns) {
            savedDock = fullDock() - id + id
            showApps()
            Toast.makeText(this, "Added to dock", Toast.LENGTH_SHORT).show()
            return
        }
        val names = dock.map { dockId -> apps.first { it.id == dockId }.name }
        AlertDialog.Builder(this)
            .setTitle("Dock is full. Replace which app?")
            .setItems(names.toTypedArray()) { _, i ->
                savedDock = (fullDock() - id).map { if (it == dock[i]) id else it }
                showApps()
            }
            .show()
    }

    private fun pickForDock() {
        val choices = apps.filter { it.id !in dockIds() }.sortedBy { it.name.lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Add to dock")
            .setItems(choices.map { it.name }.toTypedArray()) { _, i -> addToDock(choices[i].id) }
            .show()
    }

    @Deprecated("Home screen ignores Back")
    override fun onBackPressed() {
        showPage(0)
        focused = null
        focusContent()
    }

    private fun pill(label: String, icon: Int, longAction: (() -> Unit)? = null, action: () -> Unit) =
        text(14f, label).apply {
            fontVariationSettings = "'wght' 400"
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = label
            background = rounded(0x33FFFFFF)
            isFocusable = true
            setOnClickListener { action() }
            if (longAction != null) setOnLongClickListener {
                longAction()
                true
            }
            setOnFocusChangeListener { _, on ->
                background = rounded(if (on) Color.WHITE else 0x33FFFFFF)
                val colour = if (on) Color.BLACK else Color.WHITE
                setTextColor(colour)
                compoundDrawableTintList = ColorStateList.valueOf(colour)
            }
            layoutParams = LinearLayout.LayoutParams(-2, dp(44)).apply { marginStart = dp(10) }
            pills.add(this to label)
        }

    private fun styleTopButtons() = pills.forEach { (view, label) ->
        view.text = if (iconsOnly) "" else label
        view.contentDescription = label
        view.compoundDrawablePadding = if (iconsOnly) 0 else dp(8)
        val side = if (iconsOnly) dp(11) else dp(18)
        view.setPadding(side, 0, side, 0)
    }

    private fun loadApps(): List<App> =
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .filter {
                val system = it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
                val tvApp = packageManager.getLeanbackLaunchIntentForPackage(it.activityInfo.packageName) != null
                tvApp || !system
            }
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != packageName }
            .map {
                val info = it.activityInfo
                val banner = info.loadBanner(packageManager) ?: info.applicationInfo.loadBanner(packageManager)
                val intent = Intent(Intent.ACTION_MAIN)
                    .setClassName(info.packageName, info.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                App(info.packageName, it.loadLabel(packageManager).toString(), banner ?: it.loadIcon(packageManager), banner != null, it.loadIcon(packageManager), intent)
            }
            .sortedBy { it.name.lowercase() }
            .let { found ->
                val byId = found.associateBy { it.id }
                Core.arrange(order.joinToString(","), found.map { it.id }.also { installed = it }.joinToString(","))
                    .split(",")
                    .mapNotNull { byId[it] }
                    .filter { it.id !in hidden }
            }

    private fun showApps() {
        // Removing a focused view moves focus elsewhere, which would overwrite these.
        val wanted = focused
        val wantedPage = page
        grid.removeAllViews()
        dockRow.removeAllViews()
        tiles.clear()
        val available = resources.displayMetrics.widthPixels - dp(108)
        val width = available / columns - dp(16)
        val height = width * 9 / 16
        fun cell(w: Int, h: Int) = LinearLayout.LayoutParams(w, h).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) }
        // Narrower dock tiles leave room for the + button on the same row.
        // The + button only takes room while the dock has a free place.
        val full = dockIds().size >= columns
        val dockWidth = if (full) width else (available - dp(52)) / columns - dp(16)
        val byId = apps.associateBy { it.id }
        dockIds().mapNotNull { byId[it] }.forEach { app ->
            val tile = tile(app, dockStyle = true)
            tiles.add(tile)
            dockRow.addView(tile, cell(dockWidth, dockWidth * 9 / 16))
        }
        addButton = text(24f, "+").apply {
            gravity = Gravity.CENTER
            contentDescription = "Add app to dock"
            isFocusable = true
            background = rounded(0x33FFFFFF)
            setOnClickListener { pickForDock() }
            setOnFocusChangeListener { _, on ->
                background = rounded(if (on) Color.WHITE else 0x33FFFFFF)
                setTextColor(if (on) Color.BLACK else Color.WHITE)
                if (on) title.text = "Add to dock"
            }
        }
        addButton.visibility = if (full) View.GONE else View.VISIBLE
        dockRow.addView(addButton, cell(dp(36), dockWidth * 9 / 16))
        dockRow.background = dockBackground()
        apps.chunked(if (listView) 1 else columns).forEach { chunk ->
            val row = LinearLayout(this).apply { clipChildren = false }
            chunk.forEach { app ->
                val tile = tile(app, dockStyle = false)
                tiles.add(tile)
                row.addView(tile, if (listView) cell(-1, dp(56)) else cell(width, height))
            }
            grid.addView(row)
        }
        appsTitle.text = "All apps"
        showPage(wantedPage)
        focused = wanted
        focusContent()
    }

    private fun dockBackground() = rounded(Color.argb(dockOpacity * 255 / 10, 46, 46, 52)).apply {
        setStroke(dp(1), 0x40FFFFFF)
    }

    private fun tile(app: App, dockStyle: Boolean): View = LinearLayout(this).apply {
        val image = ImageView(this@MainActivity)
        image.setImageDrawable((if (dockStyle) app.art else app.icon).constantState?.newDrawable() ?: app.icon)
        val name = text(if (listView) 17f else 13f, app.name).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        gravity = Gravity.CENTER
        val banner = dockStyle || (!listView && app.wide)
        if (banner) {
            if (!dockStyle) image.setImageDrawable(app.art.constantState?.newDrawable() ?: app.art)
            image.scaleType = if (app.wide) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            if (!app.wide) image.setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(image, -1, -1)
        } else if (listView) {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            addView(image, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(16) })
            addView(name)
        } else {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
            name.gravity = Gravity.CENTER
            addView(name, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }
        tag = app.id
        background = rounded(0xE61C1C1F.toInt())
        clipToOutline = true
        isFocusable = true
        contentDescription = app.name
        setOnClickListener { open(app.intent) }
        setOnLongClickListener {
            AlertDialog.Builder(this@MainActivity)
                .setTitle(app.name)
                .setItems(listOfNotNull("Move", "App Info", "Hide",
                    if (app.id in dockIds()) "Remove from dock" else "Add to dock",
                    if (canUninstall(app.id)) "Uninstall" else null).toTypedArray()) { _, item ->
                    if (item == 4) {
                        open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.id, null)))
                    } else if (item == 3) {
                        if (app.id in dockIds()) removeFromDock(app.id) else addToDock(app.id)
                    } else if (item == 0) {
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
            val zoom = if (!on) 1f else if (!dockStyle && listView) 1.02f else 1.08f
            v.animate().scaleX(zoom).scaleY(zoom)
                .setDuration(if (animations) 160 else 0).start()
            v.elevation = if (on) dp(12).toFloat() else 0f
            foreground = if (on) rounded(0).apply { setStroke(dp(3), Color.WHITE) } else null
            if (on) {
                focused = app.id
                val label = if (moving == app.id) "Move: ${app.name}" else app.name
                if (dockStyle) title.text = label
                else appsTitle.text = if (moving == app.id) label else "All apps"
                // Bring the "Apps" page back to the very top on its first row.
                if (!dockStyle) {
                    val row = grid.indexOfChild(v.parent as View)
                    // Show the very top or the very bottom on the first and last rows.
                    if (row == 0) scroller.post { scroller.smoothScrollTo(0, 0) }
                    else if (row == grid.childCount - 1) scroller.post { scroller.smoothScrollTo(0, grid.height) }
                }
            }
        }
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Can't open this", Toast.LENGTH_SHORT).show() }
    }

    /** Side panel: OK changes a choice, Left and Right move a slider. Changes apply at once. */
    private fun showLauncherSettings() {
        val panel = Dialog(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }
        var selected = 0
        fun build() {
            list.removeAllViews()
            val rows = mutableListOf<View>()
            list.addView(text(24f, "Settings").apply {
                fontVariationSettings = "'wght' 500"
                setPadding(dp(14), 0, 0, dp(4))
            })
            fun section(name: String) = list.addView(text(11f, name.uppercase()).apply {
                alpha = 0.7f
                fontVariationSettings = "'wght' 500"
                letterSpacing = 0.12f
                setPadding(dp(14), dp(18), 0, dp(6))
            })
            fun item(label: String, value: String, step: ((Int) -> Unit)? = null, click: () -> Unit = {}) {
                val index = rows.size
                val name = text(15f, label).apply { fontVariationSettings = "'wght' 400" }
                val state = text(14f, if (step != null) "‹  $value  ›" else value).apply {
                    fontVariationSettings = "'wght' 400"
                }
                val row = LinearLayout(this).apply {
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    gravity = Gravity.CENTER_VERTICAL
                    isFocusable = true
                    addView(name, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(state)
                    setOnFocusChangeListener { v, on ->
                        if (on) selected = index
                        v.background = if (on) rounded(Color.WHITE) else null
                        name.setTextColor(if (on) Color.BLACK else Color.WHITE)
                        state.setTextColor(if (on) Color.BLACK else Color.LTGRAY)
                    }
                    setOnClickListener {
                        click()
                        build()
                    }
                    if (step != null) setOnKeyListener { _, code, event ->
                        val direction = when (code) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> -1
                            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                            else -> 0
                        }
                        if (direction != 0 && event.action == KeyEvent.ACTION_DOWN) {
                            step(direction)
                            build()
                        }
                        direction != 0
                    }
                }
                rows.add(row)
                list.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
            /** Shows the current option; OK opens a list of all of them. */
            fun choice(label: String, options: List<String>, current: Int, set: (Int) -> Unit) =
                item(label, options[current]) {
                    AlertDialog.Builder(this)
                        .setTitle(label)
                        .setSingleChoiceItems(options.toTypedArray(), current) { dialog, i ->
                            set(i)
                            dialog.dismiss()
                            build()
                        }
                        .show()
                }
            val offOn = listOf("Off", "On")

            section("Layout")
            val perRow = (3..7).toList()
            choice("Apps per row", perRow.map { "$it" }, perRow.indexOf(columns)) {
                columns = perRow[it]
                showApps()
            }
            choice("Apps view", listOf("Tiles", "List"), if (listView) 1 else 0) {
                listView = it == 1
                showApps()
            }
            choice("Top buttons", listOf("Icons and text", "Icons"), if (iconsOnly) 1 else 0) {
                iconsOnly = it == 1
                styleTopButtons()
            }
            section("Appearance")
            item("Apps background opacity", "${appsShade * 10}%", { d ->
                appsShade = (appsShade + d).coerceIn(0, 10)
                shadeAppsPage()
            })
            item("Top bar opacity", "${topShade * 10}%", { d ->
                topShade = (topShade + d).coerceIn(0, 10)
                applyTopBar()
            })
            choice("Clock seconds", offOn, if (showSeconds) 1 else 0) {
                showSeconds = it == 1
                applyTopBar()
            }
            choice("RAM and storage", offOn, if (showStats) 1 else 0) {
                showStats = it == 1
                applyTopBar()
            }
            choice("Animations", offOn, if (animations) 1 else 0) { animations = it == 1 }
            item("Dock opacity", "${dockOpacity * 10}%", { d ->
                dockOpacity = (dockOpacity + d).coerceIn(0, 10)
                dockRow.background = dockBackground()
            })
            section("Wallpaper")
            choice("Background", listOf("Black", "Shuffle"), if (wallpaper.shuffle) 1 else 0) { wallpaper.shuffle = it == 1 }
            if (wallpaper.shuffle) {
                choice("Change", Wallpapers.INTERVALS, wallpaper.interval) { wallpaper.interval = it }
                item("Blur", "${wallpaper.blur}", { d -> wallpaper.blur = (wallpaper.blur + d).coerceIn(0, 10) })
                item("Opacity", "${wallpaper.opacity * 10}%", { d ->
                    wallpaper.opacity = (wallpaper.opacity + d).coerceIn(0, 10)
                })
            }
            section("Weather")
            choice("Weather", offOn, if (weather.enabled) 1 else 0) {
                weather.enabled = it == 1
                updateWeather()
                if (weather.enabled && weather.place.isEmpty()) pickLocation { build() }
            }
            if (weather.enabled) {
                item("Location", weather.place.substringBefore(",").ifEmpty { "Not set" }) { pickLocation { build() } }
                choice("Temperature unit", listOf("Celsius", "Fahrenheit"), if (weather.fahrenheit) 1 else 0) {
                    weather.fahrenheit = it == 1
                    updateWeather()
                }
            }
            section("System")
            item("Notification access", if (hasNotificationAccess()) "Allowed" else "Allow") {
                openNotificationAccess()
            }
            item("Show hidden apps", "${hidden.size}") {
                hidden = emptySet()
                apps = loadApps()
                showApps()
            }
            item("Default launcher", if (isDefault()) "Yes" else "Set") {
                if (!isDefault()) {
                    panel.dismiss()
                    requestDefault()
                }
            }
            item("Save settings", "") { withStorage { saveSettings() } }
            item("Restore settings", "") { withStorage { restoreSettings() } }
            item("Restart launcher", "") { restartLauncher() }
            item("About", "") { showAbout() }
            rows[selected.coerceAtMost(rows.lastIndex)].requestFocus()
        }
        panel.requestWindowFeature(Window.FEATURE_NO_TITLE)
        panel.setContentView(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(0xF2161619.toInt())
            addView(list)
        })
        build()
        panel.show()
        panel.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setGravity(Gravity.END)
            setLayout(dp(360), -1)
        }
    }

    private var storageAction: (() -> Unit)? = null

    /** The settings file is outside the app's folder, so it needs a storage permission. */
    private fun withStorage(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) return action()
            val screen = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", packageName, null),
            )
            if (runCatching { startActivity(screen) }.isSuccess) {
                toast("Allow access, then choose the option again")
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Allow with ADB")
                    .setMessage("adb shell appops set $packageName MANAGE_EXTERNAL_STORAGE allow")
                    .setPositiveButton("OK", null)
                    .show()
            }
        } else if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            storageAction = action
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), STORAGE_REQUEST)
        }
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        if (request != STORAGE_REQUEST) return
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) storageAction?.invoke()
        storageAction = null
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun saveSettings() {
        val saved = runCatching { SettingsFile.save(prefs) }.isSuccess
        toast(if (saved) "Saved to Download/tvhome-settings.json" else "Could not save the settings")
    }

    private fun restoreSettings() {
        if (!SettingsFile.file.exists()) return toast("No saved settings in Download")
        AlertDialog.Builder(this)
            .setTitle("Replace the current settings with the saved ones?")
            .setPositiveButton("Restore") { _, _ ->
                if (runCatching { SettingsFile.restore(prefs) }.isSuccess) restartLauncher()
                else toast("The settings file can't be read")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun restartLauncher() {
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }

    private fun canUninstall(id: String) = runCatching {
        packageManager.getApplicationInfo(id, 0).flags and ApplicationInfo.FLAG_SYSTEM == 0
    }.getOrDefault(false)

    override fun onDestroy() {
        wallpaper.close()
        weather.close()
        super.onDestroy()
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
            .setOnDismissListener {
                promptOpen = false
                promptForNotifications()
            }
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
            .setMessage("Version $version\n\nAuthor: tudorioan1 on GitHub\ngithub.com/tudorioan1\n\nWeather data by Open-Meteo.com (CC BY 4.0)")
            .setPositiveButton("OK", null)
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
