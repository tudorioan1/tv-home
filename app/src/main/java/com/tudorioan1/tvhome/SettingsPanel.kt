package com.tudorioan1.tvhome

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The side panel of the launcher settings. [content] lists the rows and runs again after each change. */
class SettingsPanel(
    private val activity: Activity,
    private val font: Typeface,
    private val onClose: () -> Unit = {},
    private val content: SettingsPanel.() -> Unit,
) {
    private val dialog = Dialog(activity)
    private val list = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(24), dp(20), dp(24))
    }
    private val rows = mutableListOf<View>()
    private var selected = 0

    fun show() {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(0xF2161619.toInt())
            addView(list)
        })
        rebuild()
        dialog.setOnDismissListener { onClose() }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setGravity(Gravity.END)
            setLayout(dp(360), -1)
        }
    }

    fun dismiss() = dialog.dismiss()

    fun rebuild() {
        list.removeAllViews()
        rows.clear()
        list.addView(text(24f, "Settings", 500).apply { setPadding(dp(14), 0, 0, dp(4)) })
        content()
        rows.getOrNull(selected.coerceAtMost(rows.lastIndex))?.requestFocus()
    }

    fun section(name: String) {
        list.addView(text(11f, name.uppercase(), 500).apply {
            alpha = 0.7f
            letterSpacing = 0.12f
            setPadding(dp(14), dp(18), 0, dp(6))
        })
    }

    /** A row. With [step], Left and Right change the value; OK runs [click]. */
    fun item(label: String, value: String, step: ((Int) -> Unit)? = null, click: () -> Unit = {}) {
        val index = rows.size
        val name = text(15f, label, 400)
        val state = text(14f, if (step != null) "‹  $value  ›" else value, 400)
        val row = LinearLayout(activity).apply {
            setPadding(dp(14), dp(11), dp(14), dp(11))
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            addView(name, LinearLayout.LayoutParams(0, -2, 1f))
            addView(state)
            setOnFocusChangeListener { v, on ->
                if (on) selected = index
                v.background = if (on) highlight() else null
                name.setTextColor(if (on) Color.BLACK else Color.WHITE)
                state.setTextColor(if (on) Color.BLACK else Color.LTGRAY)
            }
            setOnClickListener {
                click()
                rebuild()
            }
            if (step != null) setOnKeyListener { _, code, event ->
                val direction = when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> -1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                    else -> 0
                }
                if (direction != 0 && event.action == KeyEvent.ACTION_DOWN) {
                    step(direction)
                    rebuild()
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
            AlertDialog.Builder(activity)
                .setTitle(label)
                .setSingleChoiceItems(options.toTypedArray(), current) { picker, i ->
                    set(i)
                    picker.dismiss()
                    rebuild()
                }
                .show()
        }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun highlight() = GradientDrawable().apply {
        setColor(Color.WHITE)
        cornerRadius = dp(14).toFloat()
    }

    private fun text(size: Float, value: String, weight: Int) = TextView(activity).apply {
        textSize = size
        setTextColor(Color.WHITE)
        text = value
        typeface = font
        fontVariationSettings = "'wght' $weight"
    }
}
