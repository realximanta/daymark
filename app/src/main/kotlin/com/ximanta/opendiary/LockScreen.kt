package com.ximanta.opendiary

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** 4-digit pad used to create, confirm and unlock. */
class LockScreen(private val host: MainActivity, private val mode: Mode, private val done: (Boolean) -> Unit) {
    enum class Mode { CREATE, CONFIRM, UNLOCK }

    private val ui = host.ui
    private val cream = 0xFFF4F1EA.toInt()
    private var pin = ""
    private var first: String? = null

    private val title = ui.text(
        when (mode) { Mode.CREATE -> "Choose a code."; Mode.CONFIRM -> "Turn off lock."; Mode.UNLOCK -> "Welcome back." },
        28f, cream, isSerif = true
    )
    private val hint = ui.text(
        if (mode == Mode.CREATE) "Enter 4 digits." else "Enter your 4-digit code.", 13f, alpha(cream, 0.55f)
    )
    private val dots = ui.row()

    val view: View

    init {
        val lockBadge = ui.badge(R.drawable.ic_lock, GOLD_LIGHT, GOLD_DEEP, 56, 24, 19)
        val column = ui.column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(32), ui.dp(56), ui.dp(32), ui.dp(32))
        }
        fun centred(v: View, top: Int, w: Int = WRAP, h: Int = WRAP) =
            column.addView(v, LinearLayout.LayoutParams(w, h).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ui.dp(top) })

        centred(lockBadge, 0, ui.dp(56), ui.dp(56))
        centred(title, 18)
        centred(hint, 4)
        centred(dots, 24)

        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "del")
        keys.chunked(3).forEachIndexed { index, line ->
            val row = ui.row()
            line.forEach { key ->
                val cell = FrameLayout(host)
                if (key.isNotEmpty()) {
                    cell.background = ui.box(alpha(Color.WHITE, 0.07f), 32, alpha(Color.WHITE, 0.12f))
                    val label = if (key == "del") ui.icon(R.drawable.ic_delete, cream, 20) else ui.text(key, 22f, cream, 300)
                    val size = if (key == "del") ui.dp(20) else WRAP
                    cell.addView(label, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
                    cell.contentDescription = if (key == "del") "Delete digit" else "Digit $key"
                    ui.press(cell) { tap(key) }
                }
                row.addView(cell, ui.lp(ui.dp(64), ui.dp(64), l = 7, r = 7))
            }
            centred(row, if (index == 0) 34 else 14)
        }

        val link = when {
            mode != Mode.UNLOCK -> "Cancel"
            PasscodeStore.hasPasscode(host) -> "Forgot code?"
            else -> null
        }
        if (link != null) {
            val action = ui.text(link, 12f, GOLD, 700).apply { setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)) }
            ui.press(action) { if (mode == Mode.UNLOCK) recover() else done(false) }
            centred(action, 24)
        }

        view = ScrollView(host).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF261F5C.toInt(), 0xFF08081A.toInt(), 0xFF08081A.toInt())
            )
            isClickable = true
            isFillViewport = true
            addView(column)
        }
        drawDots()
    }

    private fun drawDots() {
        dots.removeAllViews()
        for (i in 0 until 4) {
            val dot = View(host).apply {
                background = ui.box(if (i < pin.length) GOLD else Color.TRANSPARENT, 7, alpha(GOLD, 0.6f))
            }
            dots.addView(dot, ui.lp(ui.dp(14), ui.dp(14), l = 7, r = 7))
        }
        dots.contentDescription = "${pin.length} of 4 digits entered"
    }

    private fun tap(key: String) {
        if (key == "del") {
            pin = pin.dropLast(1)
            drawDots()
            return
        }
        if (pin.length >= 4) return
        pin += key
        drawDots()
        if (pin.length == 4) view.postDelayed({ submit() }, 180)
    }

    private fun submit() {
        val entered = pin
        pin = ""
        drawDots()
        when {
            mode == Mode.CREATE && first == null -> {
                first = entered
                hint.text = "Enter it again to confirm."
            }
            mode == Mode.CREATE && first != entered -> {
                first = null
                hint.text = "Codes did not match. Start again."
            }
            mode == Mode.CREATE -> {
                PinStore.set(host, entered)
                done(true)
            }
            PinStore.verify(host, entered) -> done(true)
            else -> {
                val wait = PinStore.secondsLocked(host)
                hint.text = if (wait > 0) "Too many tries. Wait $wait seconds." else "Wrong code. Try again."
            }
        }
    }

    /** The sync passcode doubles as the way back in, so no entries are lost. */
    private fun recover() {
        val input = EditText(host).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Sync passcode"
        }
        val wrap = FrameLayout(host).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0); addView(input) }
        val d = host.dialog().setTitle("Reset app lock").setMessage("Enter your sync passcode to turn the lock off.")
            .setView(wrap).setPositiveButton("Reset", null).setNegativeButton("Cancel", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (input.text.toString().trim() != PasscodeStore.get(host)) {
                    input.error = "Does not match"
                    return@setOnClickListener
                }
                d.dismiss()
                PinStore.clear(host)
                host.applySecureFlag()
                host.toast("App lock turned off")
                done(true)
                host.refresh()
            }
        }
        host.show(d)
    }
}
