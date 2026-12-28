package com.ximanta.opendiary

import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView

/** Full-screen writing sheet, for new entries and edits. */
class Composer(
    private val host: MainActivity,
    start: Chapter,
    val edit: Entry?,
    restoredDraft: String?,
    restoredMood: String?
) {
    private val ui = host.ui
    private val p = ui.p

    var chapter = start
        private set
    var mood = restoredMood ?: edit?.mood ?: "Calm"
        private set
    val draft: String get() = input.text.toString()

    private var previewOpen = host.prefs.getBoolean(Screens.KEY_PREVIEW, true)
    private val badge = ui.row()
    private val count = ui.text("", 11f, p.faint, 600)
    private val heading = ui.text("", 26f, isSerif = true)
    private val chips = ui.row()
    private val moods = FlowLayout(host, ui.dp(8))
    private val preview = ui.text("", 12.5f, p.sub)
    private val previewToggle = ui.text("", 11f, GOLD, 700)
    private val saveButton = ui.text(if (edit == null) "Save entry" else "Save changes", 14f, ON_GOLD, 700)
    private val input = EditText(host)

    val view: View

    init {
        input.apply {
            hint = "Write it like you'd tell a friend…"
            contentDescription = "Entry text"
            textSize = 16f
            setTextColor(p.text)
            setHintTextColor(p.faint)
            ui.style(this)
            gravity = Gravity.TOP
            minLines = 7
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            // Older, longer entries must not be cut off when edited.
            filters = arrayOf<InputFilter>(InputFilter.LengthFilter(maxOf(2000, edit?.text?.length ?: 0)))
            background = ui.box(p.panel, 24)
            setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
            setText(restoredDraft ?: edit?.text ?: "")
            setSelection(length())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) = update()
            })
        }

        val top = ui.row().apply {
            addView(ui.iconButton(R.drawable.ic_arrow_left, p.sub, "Close composer") { host.closeComposer() })
            addView(View(host), ui.lp(0, 1, 1f))
            addView(badge)
            addView(View(host), ui.lp(0, 1, 1f))
            addView(count.apply { gravity = Gravity.END }, ui.lp(ui.dp(40)))
        }

        val toggleRow = ui.row().apply {
            background = ui.box(p.panel, 16)
            setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12))
            addView(ui.icon(R.drawable.ic_wand_2, 0xFFC084FC.toInt(), 16))
            addView(ui.column(
                ui.text("Format preview", 13f, weight = 700),
                ui.text("A rough Markdown view, made on this device", 11f, p.faint)
            ), ui.lp(0, weight = 1f, l = 10))
            addView(previewToggle)
        }
        ui.press(toggleRow) { previewOpen = !previewOpen; update() }

        preview.typeface = Typeface.MONOSPACE
        preview.background = ui.box(if (p.dark) alpha(0x000000, 0.45f) else alpha(0x221C12, 0.06f), 22)
        preview.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))

        val cancel = ui.text("Cancel", 13f, p.sub, 700).apply {
            background = ui.box(p.panel, 16)
            setPadding(ui.dp(20), ui.dp(15), ui.dp(20), ui.dp(15))
        }
        ui.press(cancel) { host.closeComposer() }
        saveButton.gravity = Gravity.CENTER
        saveButton.background = ui.gold()
        saveButton.setPadding(0, ui.dp(15), 0, ui.dp(15))
        ui.press(saveButton) { save() }

        val moodLabel = ui.text("MOOD", 11f, p.faint, 700).apply { letterSpacing = 0.18f }
        val stamp = edit?.timestamp ?: System.currentTimeMillis()
        val meta = "${Journal.dayLabel(stamp)} · ${Journal.format("h:mm a", stamp)} · saved on device first"

        val body = ui.column().apply { setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(24)) }
        body.addView(top)
        body.addView(heading, ui.lp(t = 20))
        body.addView(ui.text(meta, 12f, p.faint), ui.lp(t = 4))
        body.addView(HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
            post { chips.getChildAt(Journal.chapters.indexOf(chapter))?.let { scrollTo(it.left - ui.dp(40), 0) } }
        }, ui.lp(t = 18))
        body.addView(input, ui.lp(t = 14))
        body.addView(moodLabel, ui.lp(t = 20, b = 8))
        body.addView(moods)
        body.addView(toggleRow, ui.lp(t = 20))
        body.addView(preview, ui.lp(t = 12))
        body.addView(View(host), LinearLayout.LayoutParams(1, 0, 1f))
        body.addView(ui.row().apply {
            addView(cancel)
            addView(saveButton, ui.lp(0, weight = 1f, l = 12))
        }, ui.lp(t = 24))

        view = ScrollView(host).apply {
            setBackgroundColor(if (p.dark) 0xFA0A0A18.toInt() else 0xFAF6F1E7.toInt())
            isClickable = true // swallow touches meant for the page underneath
            isFillViewport = true
            addView(body)
        }
        buildChips()
        buildMoods()
        update()
    }

    private fun buildChips() {
        chips.removeAllViews()
        Journal.chapters.forEach { c ->
            chips.addView(
                ui.pill(c.short, c == chapter, ui.gradient(c.from, c.to, radius = 50), android.graphics.Color.WHITE) {
                    chapter = c
                    buildChips()
                    update()
                }, ui.lp(WRAP, r = 8)
            )
        }
        badge.removeAllViews()
        badge.background = ui.gradient(chapter.from, chapter.to, radius = 50)
        badge.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6))
        badge.addView(ui.icon(chapter.icon, android.graphics.Color.WHITE, 12))
        badge.addView(ui.text(chapter.title, 11f, android.graphics.Color.WHITE, 700), ui.lp(WRAP, l = 6))
    }

    private fun buildMoods() {
        moods.removeAllViews()
        Journal.moods.forEach { m ->
            moods.addView(ui.pill(m, m == mood) {
                mood = m
                buildMoods()
                update()
            })
        }
    }

    private fun update() {
        val text = draft.trim()
        heading.text = if (edit == null) chapter.prompt else "Revisit this moment."
        val words = if (text.isEmpty()) 0 else text.split(Regex("\\s+")).size
        count.text = "${words}w"
        saveButton.alpha = if (text.isEmpty()) 0.4f else 1f
        saveButton.isEnabled = text.isNotEmpty()
        previewToggle.text = if (previewOpen) "Hide" else "Show"
        preview.visibility = if (previewOpen) View.VISIBLE else View.GONE

        val sentences = (text.ifEmpty { chapter.prompt }).split(Regex("(?<=[.!?])\\s+|\\n+"))
            .filter { it.isNotBlank() }
        preview.text = buildString {
            append("## ${chapter.title} — ${Journal.dayLabel(edit?.timestamp ?: System.currentTimeMillis())}\n\n")
            sentences.forEach { append("- ${it.trim()}\n") }
            append("\n#${chapter.short.lowercase()}  #${mood.lowercase()}")
        }
    }

    private fun save() {
        val text = draft.trim()
        if (text.isEmpty()) return
        if (edit == null) {
            if (host.db.insertEntry(chapter.name, text, System.currentTimeMillis(), mood) < 0) {
                host.toast("Could not save entry")
                return
            }
        } else if (text != edit.text || mood != edit.mood || chapter.name != edit.category) {
            host.db.updateEntry(edit, chapter.name, text, mood)
        }
        host.closeComposer()
        host.toast(if (edit == null) "Saved on device" else "Entry updated")
        host.refresh()
        host.autoSync()
    }
}
