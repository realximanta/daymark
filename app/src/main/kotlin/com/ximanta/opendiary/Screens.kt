package com.ximanta.opendiary

import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import java.util.Calendar

/** Builds the four tabs. */
class Screens(private val host: MainActivity) {
    private val ui = host.ui
    private val p = ui.p
    private val entries = host.entries
    private val pad = ui.dp(20)

    fun render(page: FrameLayout, animate: Boolean) {
        val old = page.getChildAt(0)
        // Same tab redrawn: restore where the reader was.
        val sameTab = old?.tag == host.tab
        val scrollY = if (sameTab && old is ScrollView) old.scrollY else 0
        val list = if (sameTab) old as? ListView else null
        val first = list?.firstVisiblePosition ?: 0
        val top = list?.getChildAt(0)?.top ?: 0
        val searching = host.currentFocus?.tag == SEARCH

        val view = when (host.tab) {
            MainActivity.TAB_TIMELINE -> timeline()
            MainActivity.TAB_INSIGHTS -> scroll(insights(), animate)
            MainActivity.TAB_SETTINGS -> scroll(settings(), animate)
            else -> scroll(today(), animate)
        }
        view.tag = host.tab
        page.removeAllViews()
        page.addView(view, MATCH, MATCH)
        if (view is ScrollView && scrollY > 0) view.post { view.scrollTo(0, scrollY) }
        if (view is ListView) view.setSelectionFromTop(first, top - view.paddingTop)
        if (searching) view.findViewWithTag<EditText>(SEARCH)?.let { it.requestFocus(); it.setSelection(it.length()) }
    }

    private fun scroll(content: LinearLayout, animate: Boolean): ScrollView {
        content.setPadding(pad, ui.dp(16), pad, ui.dp(24))
        if (animate) for (i in 0 until content.childCount) ui.rise(content.getChildAt(i), i)
        return ScrollView(host).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }
    }

    private fun title(s: String) = ui.text(s, 30f, isSerif = true)

    private fun card(vararg children: View, padding: Int = 20) = ui.column(*children).apply {
        background = ui.box(p.panel, 26)
        setPadding(ui.dp(padding), ui.dp(padding), ui.dp(padding), ui.dp(padding))
    }

    // ─── Today ───────────────────────────────────────────────────────

    private fun today(): LinearLayout {
        val page = ui.column()
        val todayKey = Journal.dayKey(System.currentTimeMillis())
        val todays = entries.filter { Journal.dayKey(it.timestamp) == todayKey }
        val done = todays.mapTo(HashSet()) { Journal.of(it.category).name }.size

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when {
            hour < 5 -> "Still up"
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
        val brand = ui.row(
            ui.icon(R.drawable.ic_book_open, GOLD, 12),
            ui.text("DAYMARK", 11f, GOLD, 700).apply { letterSpacing = 0.22f; setPadding(ui.dp(6), 0, 0, 0) }
        )
        val heading = ui.column(
            brand,
            ui.text("$greeting.", 30f, isSerif = true),
            ui.text(Journal.format("EEEE, d MMMM", System.currentTimeMillis()), 22f, p.sub, italic = true)
        )
        val themeButton = ui.iconButton(if (p.dark) R.drawable.ic_sun else R.drawable.ic_moon, GOLD, "Toggle theme", 44) {
            host.setThemeMode(if (p.dark) Config.THEME_LIGHT else Config.THEME_DARK)
        }
        page.addView(ui.row().apply {
            gravity = Gravity.TOP
            addView(heading, ui.lp(0, weight = 1f))
            addView(themeButton)
        })

        host.updateTag?.let { tag ->
            val button = ui.row(
                ui.icon(R.drawable.ic_download, ON_GOLD, 16),
                ui.text(host.updateStatus ?: "Update to $tag", 13f, ON_GOLD, 700).apply { setPadding(ui.dp(8), 0, 0, 0) }
            ).apply {
                gravity = Gravity.CENTER
                background = ui.gold()
                setPadding(0, ui.dp(12), 0, ui.dp(12))
            }
            ui.press(button) { host.installUpdate() }
            page.addView(button, ui.lp(t = 14))
        }

        page.addView(hero(done), ui.lp(t = 20))
        page.addView(search(page), ui.lp(t = 16))

        val results = ui.column().apply { tag = RESULTS }
        page.addView(results)
        showResults(results)

        val link = ui.row(
            ui.text("Timeline", 12f, GOLD, 700),
            ui.icon(R.drawable.ic_chevron_right, GOLD, 13)
        ).apply { setPadding(ui.dp(8), ui.dp(8), 0, ui.dp(8)) }
        ui.press(link) { host.go(MainActivity.TAB_TIMELINE) }
        page.addView(ui.row().apply {
            addView(ui.text("Today’s chapters", 20f, isSerif = true), ui.lp(0, weight = 1f))
            addView(link)
        }, ui.lp(t = 18, b = 6))

        // Bento grid: the first chapter spans the row, the rest sit in pairs.
        val doneToday = todays.mapTo(HashSet()) { it.category }
        page.addView(chapterCard(Journal.chapters[0], doneToday, 104))
        Journal.chapters.drop(1).chunked(2).forEach { pair ->
            val line = ui.row().apply { isBaselineAligned = false }
            pair.forEachIndexed { i, chapter ->
                line.addView(chapterCard(chapter, doneToday, 140), ui.lp(0, MATCH, 1f, l = if (i == 0) 0 else 12))
            }
            page.addView(line, ui.lp(t = 12))
        }
        return page
    }

    private fun hero(done: Int): View {
        val percent = done * 100 / Journal.chapters.size
        val ring = FrameLayout(host).apply {
            addView(RingView(host, p, percent), MATCH, MATCH)
            addView(ui.column(
                ui.text("$percent%", 22f, isSerif = true),
                ui.text("OF TODAY", 9f, p.faint, 700)
            ).apply {
                gravity = Gravity.CENTER
                for (i in 0 until childCount) (getChildAt(i).layoutParams as LinearLayout.LayoutParams).gravity = Gravity.CENTER
            }, MATCH, MATCH)
        }

        val streak = Journal.streak(entries)
        val info = ui.column(
            ui.row(
                ui.icon(R.drawable.ic_flame, 0xFFFB923C.toInt(), 14),
                ui.text("$streak-day streak", 12f, 0xFFFB923C.toInt(), 700).apply { setPadding(ui.dp(6), 0, 0, 0) }
            ),
            ui.text(
                "$done of 9 chapters written today." +
                    if (done < 9) " One more closes the day beautifully." else " A complete day. Rare and lovely.",
                13f, p.sub
            ).apply { setPadding(0, ui.dp(4), 0, 0) }
        )
        info.addView(syncChip(), ui.lp(WRAP, t = 10))

        val top = ui.row().apply {
            addView(ring, LinearLayout.LayoutParams(ui.dp(86), ui.dp(86)))
            addView(info, ui.lp(0, weight = 1f, l = 16))
        }

        val prompt = ui.text(Journal.prompts[host.promptIndex], 16f, italic = true)
        val promptRow = ui.row().apply {
            addView(ui.icon(R.drawable.ic_sparkles, GOLD, 15))
            addView(prompt, ui.lp(0, weight = 1f, l = 8, r = 8))
            addView(ui.iconButton(R.drawable.ic_refresh_cw, p.sub, "New prompt", 36, glass = false) {
                host.promptIndex = (host.promptIndex + 1) % Journal.prompts.size
                prompt.text = Journal.prompts[host.promptIndex]
                ui.rise(prompt, 0)
            })
        }

        val answer = ui.text("Answer this prompt", 13f, ON_GOLD, 700).apply {
            gravity = Gravity.CENTER
            background = ui.gold()
            setPadding(0, ui.dp(13), 0, ui.dp(13))
        }
        ui.press(answer) { host.openComposer(Journal.chapters[0]) }

        val divider = View(host).apply { setBackgroundColor(p.line) }
        return ui.column().apply {
            val a = if (p.dark) floatArrayOf(0.32f, 0.16f, 0.22f) else floatArrayOf(0.18f, 0.30f, 0.16f)
            background = ui.gradient(
                alpha(0x7C5CFF, a[0]), alpha(GOLD, a[1]), alpha(0x38BDF8, a[2]), radius = 28, stroke = p.line
            )
            setPadding(pad, pad, pad, pad)
            addView(top)
            addView(divider, ui.lp(h = ui.dp(1), t = 16, b = 8))
            addView(promptRow)
            addView(answer, ui.lp(t = 12))
        }
    }

    private fun syncChip(): View {
        val queued = entries.count { !it.synced } + host.db.getPendingDeletes().size
        val failed = host.prefs.getLong(Config.KEY_LAST_SYNC_AT, 0L) > 0 &&
            !host.prefs.getBoolean(Config.KEY_LAST_SYNC_OK, true)
        val (icon, label) = when {
            SyncService.isRunning -> R.drawable.ic_refresh_cw to "Syncing…"
            !PasscodeStore.hasPasscode(host) -> R.drawable.ic_cloud_off to "Set passcode to sync"
            queued > 0 && failed -> R.drawable.ic_cloud_off to "Sync needs attention · $queued queued"
            queued > 0 -> R.drawable.ic_cloud_off to "Offline-first · $queued queued"
            else -> R.drawable.ic_check to "Synced · offline-first"
        }
        return ui.row(
            ui.icon(icon, p.text, 12),
            ui.text(label, 11f, weight = 700).apply { setPadding(ui.dp(6), 0, 0, 0) }
        ).apply {
            background = ui.box(p.panel2, 50)
            setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7))
            ui.press(this) { host.syncNow() }
        }
    }

    private fun search(page: LinearLayout): View {
        val input = EditText(host).apply {
            tag = SEARCH
            hint = "Search your days…"
            setText(host.query)
            textSize = 14f
            setTextColor(p.text)
            setHintTextColor(p.faint)
            ui.style(this)
            background = null
            isSingleLine = true
        }
        val clear = ui.iconButton(R.drawable.ic_x, p.faint, "Clear search", 36, glass = false) { input.setText("") }
        clear.visibility = if (host.query.isEmpty()) View.INVISIBLE else View.VISIBLE
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                host.query = s?.toString().orEmpty()
                clear.visibility = if (host.query.isEmpty()) View.INVISIBLE else View.VISIBLE
                page.findViewWithTag<LinearLayout>(RESULTS)?.let { showResults(it) }
            }
        })
        return ui.row().apply {
            background = ui.box(p.panel, 16)
            setPadding(ui.dp(16), ui.dp(2), ui.dp(8), ui.dp(2))
            addView(ui.icon(R.drawable.ic_search, p.faint, 16))
            addView(input, ui.lp(0, weight = 1f, l = 6))
            addView(clear)
        }
    }

    private fun showResults(box: LinearLayout) {
        box.removeAllViews()
        val q = host.query.trim()
        if (q.isEmpty()) return
        val found = entries.filter {
            "${it.text} ${Journal.of(it.category).title} ${it.category} ${it.mood}".contains(q, ignoreCase = true)
        }
        found.take(30).forEach { box.addView(entryCard(it), ui.lp(t = 10)) }
        val note = when {
            found.isEmpty() -> "Nothing matches “$q” yet."
            found.size > 30 -> "Showing 30 of ${found.size} matches. Type more to narrow it down."
            else -> return
        }
        box.addView(ui.text(note, 13f, p.faint).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(12), 0, 0) })
    }

    private fun chapterCard(chapter: Chapter, doneToday: Set<String>, minHeight: Int): View {
        val own = entries.filter { it.category == chapter.name }
        val status = if (chapter.name in doneToday) {
            ui.row(
                ui.icon(R.drawable.ic_check, 0xFF10B981.toInt(), 10),
                ui.text("Today", 10f, 0xFF10B981.toInt(), 700).apply { setPadding(ui.dp(3), 0, 0, 0) }
            ).apply { background = ui.box(alpha(0x34D399, 0.18f), 50, null) }
        } else {
            ui.row(ui.text("${own.size} ${if (own.size == 1) "entry" else "entries"}", 10f, p.faint, 700))
                .apply { background = ui.box(p.panel2, 50, null) }
        }
        status.setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3))

        val head = ui.row().apply {
            gravity = Gravity.TOP
            addView(ui.badge(chapter.icon, chapter.from, chapter.to, 40, 18, 16))
            addView(View(host), ui.lp(0, 1, 1f))
            addView(status)
        }
        return ui.column(
            head,
            ui.text(chapter.title, 15f, weight = 600).apply { setPadding(0, ui.dp(12), 0, ui.dp(4)) },
            ui.text(own.firstOrNull()?.text ?: chapter.prompt, 12f, p.faint).apply {
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        ).apply {
            val wash = GradientDrawable(
                GradientDrawable.Orientation.TR_BL,
                intArrayOf(alpha(chapter.from, 0.20f), p.panel, p.panel)
            )
            wash.cornerRadius = ui.dp(24).toFloat()
            wash.setStroke(ui.dp(1), p.line)
            background = wash
            minimumHeight = ui.dp(minHeight)
            setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
            contentDescription = "Write in ${chapter.title}"
            ui.press(this) { host.openComposer(chapter) }
        }
    }

    private fun entryCard(e: Entry): View {
        val chapter = Journal.of(e.category)
        val meta = "${Journal.dayLabel(e.timestamp)} · ${Journal.format("h:mm a", e.timestamp)} · ${e.mood}" +
            if (e.synced) "" else " · queued"
        val head = ui.row().apply {
            addView(ui.badge(chapter.icon, chapter.from, chapter.to, 32, 15))
            addView(ui.column(
                ui.text(chapter.title, 13f, weight = 600).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                ui.text(meta, 11f, p.faint)
            ), ui.lp(0, weight = 1f, l = 10))
            val edit = ui.text("Edit", 11f, p.sub, 600).apply {
                background = ui.box(p.panel2, 50, null)
                setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
                contentDescription = "Edit entry in ${chapter.title}"
            }
            ui.press(edit) { host.openComposer(chapter, e) }
            addView(edit)
            addView(ui.iconButton(R.drawable.ic_trash_2, p.faint, "Delete entry in ${chapter.title}", 34, glass = false) {
                host.delete(e)
            })
        }
        return ui.column(
            head,
            ui.text(e.text, 14f, p.sub).apply { setPadding(0, ui.dp(10), 0, 0); setLineSpacing(0f, 1.15f) }
        ).apply {
            background = ui.box(p.panel, 22)
            setPadding(ui.dp(16), ui.dp(14), ui.dp(12), ui.dp(16))
        }
    }

    // ─── Timeline ────────────────────────────────────────────────────

    /** A recycling list, so years of entries stay smooth. */
    private fun timeline(): ListView {
        val shown = entries.filter { host.filter == null || it.category == host.filter }
        val days = entries.mapTo(HashSet()) { Journal.dayKey(it.timestamp) }.size

        val chips = ui.row()
        chips.addView(ui.pill("All", host.filter == null) { host.filter = null; host.refresh() })
        Journal.chapters.forEach { c ->
            chips.addView(ui.pill(c.short, host.filter == c.name) { host.filter = c.name; host.refresh() }, ui.lp(WRAP, l = 8))
        }
        val header = ui.column(
            title("Timeline"),
            ui.text("${entries.size} entries across $days days.", 13f, p.sub),
            HorizontalScrollView(host).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, ui.dp(16), 0, ui.dp(4))
                addView(chips)
                val index = Journal.chapters.indexOfFirst { it.name == host.filter }
                if (index >= 0) post { chips.getChildAt(index + 1)?.let { scrollTo(it.left - ui.dp(40), 0) } }
            }
        )

        // Rows are the header, then day labels (String) interleaved with entries.
        val rows = ArrayList<Any>()
        rows.add(header)
        var lastDay = -1
        shown.forEach {
            val day = Journal.dayKey(it.timestamp)
            if (day != lastDay) { rows.add(Journal.dayLabel(it.timestamp)); lastDay = day }
            rows.add(it)
        }
        if (shown.isEmpty()) rows.add(Unit)

        return ListView(host).apply {
            divider = null
            isVerticalScrollBarEnabled = false
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            clipToPadding = false
            setPadding(pad, ui.dp(16), pad, ui.dp(24))
            adapter = object : BaseAdapter() {
                override fun getCount() = rows.size
                override fun getItem(i: Int) = rows[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun areAllItemsEnabled() = false
                override fun isEnabled(i: Int) = false
                override fun getViewTypeCount() = 1
                override fun getItemViewType(i: Int) = android.widget.Adapter.IGNORE_ITEM_VIEW_TYPE
                override fun getView(i: Int, convert: View?, parent: ViewGroup): View = when (val item = rows[i]) {
                    is Entry -> ui.column().apply { setPadding(0, 0, 0, ui.dp(10)); addView(entryCard(item)) }
                    is String -> dayHeader(item)
                    is View -> item
                    else -> ui.text("No entries here yet — tap a chapter on Today.", 13f, p.faint).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, ui.dp(56), 0, 0)
                    }
                }
            }
        }
    }

    private fun dayHeader(day: String) = ui.row().apply {
        setPadding(0, ui.dp(18), 0, ui.dp(12))
        addView(ui.icon(R.drawable.ic_calendar_days, GOLD, 12))
        addView(ui.text(day.uppercase(), 11f, GOLD, 700).apply { letterSpacing = 0.18f }, ui.lp(WRAP, l = 8, r = 8))
        addView(View(host).apply { setBackgroundColor(p.line) }, ui.lp(0, ui.dp(1), 1f))
    }

    // ─── Insights ────────────────────────────────────────────────────

    private fun insights(): LinearLayout {
        val perDay = entries.groupingBy { Journal.dayKey(it.timestamp) }.eachCount()
        val week = IntArray(7) { perDay[Journal.dayKey(Journal.daysAgo(6 - it))] ?: 0 }
        val max = maxOf(1, week.maxOrNull() ?: 1)

        val bars = ui.row().apply { gravity = Gravity.BOTTOM }
        week.forEachIndexed { i, n ->
            val bar = View(host).apply {
                background = if (i == 6) ui.gradient(GOLD_LIGHT, GOLD_DEEP, radius = 10, orientation = GradientDrawable.Orientation.TOP_BOTTOM)
                else ui.gradient(alpha(0x7C5CFF, 0.85f), alpha(0x38BDF8, 0.55f), radius = 10, orientation = GradientDrawable.Orientation.TOP_BOTTOM)
            }
            val column = ui.column().apply { gravity = Gravity.CENTER_HORIZONTAL }
            column.addView(ui.text(if (n == 0) "" else "$n", 11f, GOLD, 700).apply { gravity = Gravity.CENTER })
            column.addView(bar, ui.lp(h = ui.dp(maxOf(6, n * 84 / max)), t = 6, b = 6))
            column.addView(ui.text(Journal.format("EEEEE", Journal.daysAgo(6 - i)), 11f, p.faint, 600).apply { gravity = Gravity.CENTER })
            bars.addView(column, ui.lp(0, weight = 1f, l = 5, r = 5))
        }
        val weekCard = card(
            ui.row().apply {
                addView(ui.text("This week", 13f, weight = 700), ui.lp(0, weight = 1f))
                addView(ui.text("${week.sum()} entries", 12f, p.faint))
            }
        )
        weekCard.addView(bars, ui.lp(h = ui.dp(136), t = 12))

        val heat = IntArray(35) { perDay[Journal.dayKey(Journal.daysAgo(34 - it))] ?: 0 }
        val heatCard = card(
            ui.row(
                ui.icon(R.drawable.ic_flame, 0xFFFB923C.toInt(), 15),
                ui.text("Last 5 weeks", 13f, weight = 700).apply { setPadding(ui.dp(8), 0, 0, 0) }
            )
        )
        heatCard.addView(HeatView(host, p, heat).apply {
            contentDescription = "${heat.count { it > 0 }} of the last 35 days have entries"
        }, ui.lp(t = 14, b = 12))
        heatCard.addView(ui.text("Brighter squares, fuller days. Missed days simply stay quiet — no broken chains.", 12f, p.faint))

        val spread = card(ui.text("Where your words go", 13f, weight = 700))
        val counts = entries.groupingBy { it.category }.eachCount()
        Journal.chapters.forEach { c ->
            val n = counts[c.name] ?: 0
            val share = if (entries.isEmpty()) 0f else n.toFloat() / entries.size
            val track = ui.row().apply {
                background = ui.box(p.panel2, 50, null)
                weightSum = 1f
                addView(View(host).apply { background = ui.gradient(c.from, c.to, radius = 50) }, ui.lp(0, MATCH, share))
            }
            val line = ui.row().apply {
                addView(ui.badge(c.icon, c.from, c.to, 32, 14))
                addView(ui.text(c.short, 12f, p.sub, 600), ui.lp(ui.dp(72), l = 12))
                addView(track, ui.lp(0, ui.dp(8), 1f, l = 8, r = 8))
                addView(ui.text("$n", 12f, weight = 700).apply { gravity = Gravity.END }, ui.lp(ui.dp(34)))
                contentDescription = "${c.title}: $n entries"
            }
            ui.press(line) { host.filter = c.name; host.go(MainActivity.TAB_TIMELINE) }
            spread.addView(line, ui.lp(t = 12))
        }

        val page = ui.column(title("Insights"), ui.text("The shape of your week, gently.", 13f, p.sub))
        page.addView(weekCard, ui.lp(t = 20))
        page.addView(heatCard, ui.lp(t = 12))
        page.addView(spread, ui.lp(t = 12))
        return page
    }

    // ─── Settings ────────────────────────────────────────────────────

    private fun settingRow(leading: View, name: String, detail: String, trailing: View?, onClick: (() -> Unit)? = null) =
        ui.row().apply {
            setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
            addView(leading)
            addView(ui.column(ui.text(name, 14f, weight = 600), ui.text(detail, 12f, p.faint)), ui.lp(0, weight = 1f, l = 14, r = 8))
            if (trailing != null) addView(trailing)
            if (onClick != null) ui.press(this, onClick)
        }

    private fun group(vararg rows: View) = ui.column().apply {
        background = ui.box(p.panel, 26)
        rows.forEachIndexed { i, row ->
            if (i > 0) addView(View(host).apply { setBackgroundColor(p.line) }, ui.lp(h = ui.dp(1)))
            addView(row)
        }
    }

    private fun toggle(on: Boolean, label: String, onClick: () -> Unit): View = FrameLayout(host).apply {
        background = if (on) ui.gradient(GOLD_DEEP, GOLD, radius = 50, orientation = GradientDrawable.Orientation.LEFT_RIGHT)
        else ui.box(if (p.dark) p.panel2 else alpha(0x3C2D14, 0.14f), 50)
        val knob = View(host).apply { background = ui.box(Color.WHITE, 50, null) }
        addView(knob, FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER_VERTICAL or if (on) Gravity.END else Gravity.START).apply {
            setMargins(ui.dp(4), 0, ui.dp(4), 0)
        })
        layoutParams = LinearLayout.LayoutParams(ui.dp(48), ui.dp(28))
        contentDescription = "$label, ${if (on) "on" else "off"}"
        ui.press(this, onClick)
    }

    private fun chevron() = ui.icon(R.drawable.ic_chevron_right, p.faint, 16)

    private fun plainBadge(res: Int) = ui.badge(res, p.panel2, p.panel2, 40, 17, 16).apply {
        (getChildAt(0) as android.widget.ImageView).imageTintList = android.content.res.ColorStateList.valueOf(GOLD)
    }

    private fun settings(): LinearLayout {
        val prefs = host.prefs
        val mode = host.themeMode()

        val themes = ui.row()
        listOf("Auto" to Config.THEME_SYSTEM, "Light" to Config.THEME_LIGHT, "Dark" to Config.THEME_DARK).forEach { (label, value) ->
            themes.addView(ui.pill(label, mode == value) { host.setThemeMode(value) }.apply {
                setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
                textSize = 11f
            }, ui.lp(WRAP, l = 4))
        }

        val reminders = prefs.getBoolean(Config.KEY_REMINDER_ENABLED, Config.DEFAULT_REMINDER_ENABLED)
        val hour = prefs.getInt(Config.KEY_REMINDER_HOUR, Config.DEFAULT_REMINDER_HOUR)
        val minute = prefs.getInt(Config.KEY_REMINDER_MIN, Config.DEFAULT_REMINDER_MIN)
        val time = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }.timeInMillis
        val preview = prefs.getBoolean(KEY_PREVIEW, true)

        val general = group(
            settingRow(
                ui.badge(if (p.dark) R.drawable.ic_moon else R.drawable.ic_sun, 0xFF312E81.toInt(), 0xFF7C5CFF.toInt(), 40, 17, 16),
                "Appearance", if (p.dark) "Midnight ink" else "Morning paper", themes
            ),
            settingRow(
                ui.badge(R.drawable.ic_bell, 0xFFF59E0B.toInt(), 0xFFEF4444.toInt(), 40, 17, 16),
                "Smart reminders", "A nudge at ${Journal.format("h:mm a", time)}, only if the day is unwritten. Tap to change the time.",
                toggle(reminders, "Smart reminders") {
                    prefs.edit().putBoolean(Config.KEY_REMINDER_ENABLED, !reminders).apply()
                    host.scheduleAlarms()
                    host.toast(if (reminders) "Reminders off" else "Reminder set for ${Journal.format("h:mm a", time)}")
                    host.refresh()
                }
            ) {
                host.show(TimePickerDialog(host, { _, h, m ->
                    prefs.edit().putInt(Config.KEY_REMINDER_HOUR, h).putInt(Config.KEY_REMINDER_MIN, m).apply()
                    host.scheduleAlarms()
                    host.refresh()
                }, hour, minute, android.text.format.DateFormat.is24HourFormat(host)))
            },
            settingRow(
                ui.badge(R.drawable.ic_wand_2, 0xFFA855F7.toInt(), 0xFFEC4899.toInt(), 40, 17, 16),
                "Format preview", "Open the Markdown preview while writing",
                toggle(preview, "Format preview") {
                    prefs.edit().putBoolean(KEY_PREVIEW, !preview).apply()
                    host.refresh()
                }
            )
        )

        val locked = PinStore.isEnabled(host)
        val lockRow = settingRow(
            ui.badge(R.drawable.ic_lock, 0xFF0F766E.toInt(), 0xFF22C55E.toInt(), 40, 17, 16),
            "Passcode lock", "Require a 4-digit code to open Daymark",
            toggle(locked, "Passcode lock") {
                host.showPinPad(if (locked) LockScreen.Mode.CONFIRM else LockScreen.Mode.CREATE) {
                    if (locked) PinStore.clear(host)
                    host.applySecureFlag()
                    host.toast(if (locked) "Passcode lock off" else "Passcode lock on")
                    host.refresh()
                }
            }
        )

        val last = prefs.getLong(Config.KEY_LAST_SYNC_AT, 0L)
        val error = prefs.getString(Config.KEY_LAST_SYNC_ERROR, null)
        val queued = entries.count { !it.synced } + host.db.getPendingDeletes().size
        val status = when {
            SyncService.isRunning -> "Syncing…"
            !PasscodeStore.hasPasscode(host) -> "$queued queued · set a sync passcode first"
            last > 0 && error != null -> "$queued queued · $error"
            queued > 0 -> "$queued queued · stored on device first"
            else -> "All entries synced"
        }
        val security = group(
            lockRow,
            settingRow(
                plainBadge(R.drawable.ic_key_round), "Sync passcode",
                if (PasscodeStore.hasPasscode(host)) "Set · tap to change" else "Not set · needed to sync to GitHub", chevron()
            ) { host.askSyncPasscode() },
            settingRow(plainBadge(R.drawable.ic_cloud_upload), "Sync now", status, chevron()) { host.syncNow() }
        )

        val about = ui.column(
            ui.row(
                ui.icon(R.drawable.ic_sparkles, GOLD, 12),
                ui.text("DAYMARK", 11f, GOLD, 700).apply { letterSpacing = 0.2f; setPadding(ui.dp(6), 0, 0, 0) }
            ),
            ui.text("Your days, kept beautifully — offline first, private by design.", 20f, isSerif = true)
                .apply { setPadding(0, ui.dp(8), 0, 0) }
        ).apply {
            background = ui.gradient(alpha(GOLD, 0.28f), alpha(0x7C5CFF, 0.22f), radius = 26, stroke = p.line)
            setPadding(pad, pad, pad, pad)
        }

        val footer = ui.text("Daymark v${host.versionName()} · github.com/realximanta/daymark", 11f, p.faint).apply {
            gravity = Gravity.CENTER
            setPadding(0, ui.dp(12), 0, ui.dp(12))
        }
        ui.press(footer) {
            try {
                host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/realximanta/daymark")))
            } catch (_: Exception) {
                host.toast("No browser available")
            }
        }

        val page = ui.column(title("Settings"), ui.text("Tuned to feel like yours.", 13f, p.sub))
        page.addView(general, ui.lp(t = 20))
        page.addView(security, ui.lp(t = 12))
        page.addView(about, ui.lp(t = 12))
        page.addView(footer, ui.lp(t = 8))
        return page
    }

    companion object {
        const val KEY_PREVIEW = "format_preview"
        private const val SEARCH = "search"
        private const val RESULTS = "results"
    }
}
