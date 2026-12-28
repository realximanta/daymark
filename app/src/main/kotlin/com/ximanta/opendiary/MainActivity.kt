package com.ximanta.opendiary

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Shell of the app: theme, bottom navigation, overlays, sync and lock state. */
class MainActivity : Activity() {

    lateinit var db: EntryDbHelper
    lateinit var ui: Ui
    lateinit var prefs: SharedPreferences
    var entries: List<Entry> = emptyList()

    var tab = TAB_TODAY
    var query = ""
    var filter: String? = null
    var promptIndex = 0
    var updateTag: String? = null
    var updateStatus: String? = null

    private lateinit var root: FrameLayout
    private lateinit var page: FrameLayout
    private lateinit var nav: LinearLayout
    private lateinit var toastView: TextView
    private var composer: Composer? = null
    private var lock: View? = null
    private var needsLock = false
    private var appliedTheme = ""
    private val dialogs = ArrayList<Dialog>()
    private val hideToast = Runnable { toastView.visibility = View.GONE }
    private val refreshLater = Runnable { refresh(animate = false) }

    // Kept in a field: SharedPreferences only holds listeners weakly.
    private val syncListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Config.KEY_LAST_SYNC_AT) {
            root.removeCallbacks(refreshLater)
            root.postDelayed(refreshLater, 250)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences(Config.PREFS, Context.MODE_PRIVATE)
        appliedTheme = themeMode()
        val dark = isDark()
        setTheme(if (dark) R.style.AppTheme_Dark else R.style.AppTheme)
        super.onCreate(savedInstanceState)

        db = EntryDbHelper(this)
        ui = Ui(this, Palette(dark))
        savedInstanceState?.let {
            tab = it.getInt("tab")
            query = it.getString("query", "")
            filter = it.getString("filter")
            promptIndex = it.getInt("prompt")
        }
        if (intent.hasExtra(EXTRA_TAB)) tab = intent.getIntExtra(EXTRA_TAB, TAB_TODAY)
        buildShell()
        refresh(animate = true)

        savedInstanceState?.getString("draftChapter")?.let {
            val id = savedInstanceState.getLong("draftId", -1L)
            openComposer(Journal.of(it), if (id < 0) null else db.getEntry(id),
                savedInstanceState.getString("draft"), savedInstanceState.getString("draftMood"))
        }

        needsLock = PinStore.isEnabled(this) && !unlocked
        applySecureFlag()

        if (savedInstanceState == null) {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            if (PasscodeStore.hasPasscode(this)) startSyncService(this)
        }
        scheduleAlarms()
        checkForUpdates()
    }

    private fun buildShell() {
        val p = ui.p
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        if (!p.dark) {
            var flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= 27) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            window.decorView.systemUiVisibility = flags
        }
        page = FrameLayout(this)
        nav = ui.row().apply {
            background = ui.box(if (p.dark) 0xF0101022.toInt() else 0xF0FFFFFF.toInt(), 26)
            setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6))
        }
        val shell = ui.column()
        shell.addView(page, ui.lp(h = 0, weight = 1f))
        shell.addView(nav, ui.lp(l = 16, r = 16, b = 12, t = 4))

        toastView = ui.text("", 12f, ON_GOLD, 700).apply {
            background = ui.gold(50)
            gravity = Gravity.CENTER
            setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10))
            visibility = View.GONE
            elevation = ui.dp(20).toFloat()
        }
        root = FrameLayout(this)
        root.addView(AuroraView(this, p), MATCH, MATCH)
        root.addView(shell, MATCH, MATCH)
        root.addView(toastView, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(ui.dp(24), ui.dp(16), ui.dp(24), 0)
        })
        setContentView(root)
    }

    /** Reloads entries and redraws the current tab, keeping scroll position. */
    fun refresh(animate: Boolean = false) {
        entries = db.getAllEntries()
        renderNav()
        Screens(this).render(page, animate)
    }

    private fun renderNav() {
        nav.removeAllViews()
        val items = listOf(
            "Today" to R.drawable.ic_home, "Timeline" to R.drawable.ic_book_open,
            "Insights" to R.drawable.ic_bar_chart_3, "Settings" to R.drawable.ic_settings
        )
        items.forEachIndexed { index, (label, icon) ->
            val active = tab == index
            val color = if (active) ON_GOLD else ui.p.faint
            val item = ui.column(
                ui.icon(icon, color, 19),
                ui.text(label, 10f, color, 700)
            ).apply {
                gravity = Gravity.CENTER
                if (active) background = ui.gold(20)
                setPadding(0, ui.dp(8), 0, ui.dp(8))
                isSelected = active
            }
            ui.press(item) { go(index) }
            nav.addView(item, ui.lp(0, weight = 1f))
        }
    }

    fun go(target: Int) {
        if (tab == target) return
        hideKeyboard()
        tab = target
        refresh(animate = true)
    }

    fun openComposer(chapter: Chapter, edit: Entry? = null, draft: String? = null, mood: String? = null) {
        if (composer != null) return
        hideKeyboard()
        composer = Composer(this, chapter, edit, draft, mood).also {
            root.addView(it.view, root.indexOfChild(toastView), FrameLayout.LayoutParams(MATCH, MATCH))
            it.view.translationY = ui.dp(42).toFloat()
            it.view.alpha = 0f
            it.view.animate().translationY(0f).alpha(1f).setDuration(280).start()
        }
    }

    fun closeComposer() {
        val current = composer ?: return
        hideKeyboard()
        root.removeView(current.view)
        composer = null
    }

    fun toast(message: String) {
        toastView.removeCallbacks(hideToast)
        toastView.text = message
        toastView.visibility = View.VISIBLE
        toastView.postDelayed(hideToast, 2800)
    }

    /** Dialogs are tracked so none stays on top of the lock screen. */
    fun show(dialog: Dialog) {
        dialogs.add(dialog)
        dialog.setOnDismissListener { dialogs.remove(dialog) }
        dialog.show()
    }

    fun dialog() = AlertDialog.Builder(this)

    fun hideKeyboard() {
        val focused = currentFocus ?: return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(focused.windowToken, 0)
        focused.clearFocus()
    }

    // ─── Sync ────────────────────────────────────────────────────────

    fun syncNow() {
        if (!PasscodeStore.hasPasscode(this)) {
            askSyncPasscode()
            return
        }
        if (entries.none { !it.synced } && db.getPendingDeletes().isEmpty()) toast("Everything is synced")
        else toast("Sync started")
        startSyncService(this)
        root.postDelayed(refreshLater, 120)
    }

    /** Pushes changes quietly after a save or delete. */
    fun autoSync() {
        if (PasscodeStore.hasPasscode(this)) startSyncService(this)
    }

    fun askSyncPasscode() {
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Matches DAYMARK_PASSCODE"
            setText(PasscodeStore.get(this@MainActivity).orEmpty())
        }
        val wrap = FrameLayout(this).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0); addView(input) }
        val d = dialog().setTitle("Sync passcode").setView(wrap)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = input.text.toString().trim()
                if (code.length < 4) {
                    input.error = "At least 4 characters"
                    return@setOnClickListener
                }
                PasscodeStore.save(this, code)
                d.dismiss()
                toast("Passcode saved. Sync is enabled.")
                startSyncService(this)
                refresh()
            }
        }
        show(d)
    }

    fun delete(entry: Entry) {
        val current = db.getEntry(entry.id) ?: return
        val d = dialog().setTitle("Delete this entry?").setNegativeButton("Cancel", null)
        if (current.synced) {
            d.setMessage("This device only keeps the copy in your GitHub journal. Both removes it from GitHub too.")
                .setNeutralButton("This device") { _, _ -> remove(current, alsoRemote = false) }
                .setPositiveButton("Both") { _, _ -> remove(current, alsoRemote = true) }
        } else {
            d.setMessage("This cannot be undone.")
                .setPositiveButton("Delete") { _, _ -> remove(current, alsoRemote = false) }
        }
        show(d.create())
    }

    private fun remove(entry: Entry, alsoRemote: Boolean) {
        if (alsoRemote) db.queueRemoteDelete(entry.category, entry.timestamp)
        db.deleteEntry(entry.id)
        toast(if (alsoRemote) "Deleted · GitHub removal queued" else "Entry deleted")
        refresh()
        autoSync()
    }

    // ─── Theme, reminders, updates ───────────────────────────────────

    fun themeMode(): String = prefs.getString(Config.KEY_THEME, Config.THEME_SYSTEM) ?: Config.THEME_SYSTEM

    private fun isDark(): Boolean {
        val mode = themeMode()
        return mode == Config.THEME_DARK ||
            (mode == Config.THEME_SYSTEM && (resources.configuration.uiMode and 0x30) == 0x20)
    }

    fun setThemeMode(mode: String) {
        if (mode == themeMode()) return
        prefs.edit().putString(Config.KEY_THEME, mode).apply()
        recreate()
    }

    fun scheduleAlarms() {
        AlarmScheduler.scheduleSync(this)
        if (prefs.getBoolean(Config.KEY_REMINDER_ENABLED, Config.DEFAULT_REMINDER_ENABLED)) {
            AlarmScheduler.scheduleReminder(
                this,
                prefs.getInt(Config.KEY_REMINDER_HOUR, Config.DEFAULT_REMINDER_HOUR),
                prefs.getInt(Config.KEY_REMINDER_MIN, Config.DEFAULT_REMINDER_MIN)
            )
        } else AlarmScheduler.cancelReminder(this)
    }

    fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0"
    } catch (_: Exception) {
        "0.0"
    }

    private fun checkForUpdates() {
        UpdateChecker.check(versionName()) { info ->
            if (info != null && !isDestroyed) {
                updateTag = info.tag
                refresh()
            }
        }
    }

    fun installUpdate() {
        if (updateStatus != null) return
        updateStatus = "Preparing…"
        refresh()
        UpdateChecker.check(versionName()) { info ->
            if (info == null) {
                updateStatus = null
                toast("Could not fetch the update")
                refresh()
            } else UpdateDownloader.downloadAndInstall(this, info.apkUrl) { message, finished ->
                updateStatus = if (finished) null else message
                if (finished) toast(message)
                if (!isDestroyed) refresh()
            }
        }
    }

    // ─── App lock ────────────────────────────────────────────────────

    fun applySecureFlag() {
        if (PinStore.isEnabled(this)) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** Shows the PIN pad over everything; [onDone] runs only after success. */
    fun showPinPad(mode: LockScreen.Mode, onDone: () -> Unit = {}) {
        if (lock != null) return
        hideKeyboard()
        val screen = LockScreen(this, mode) { success ->
            lock?.let { root.removeView(it) }
            lock = null
            if (success) {
                unlocked = true
                onDone()
            }
        }
        lock = screen.view
        root.addView(screen.view, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ─── Lifecycle ───────────────────────────────────────────────────

    override fun onStart() {
        super.onStart()
        if (needsLock && PinStore.isEnabled(this)) {
            // A half-finished "set PIN" pad must not stand in for the lock.
            lock?.let { root.removeView(it) }
            lock = null
            showPinPad(LockScreen.Mode.UNLOCK) {
                needsLock = false
                unlocked = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != themeMode()) {
            recreate()
            return
        }
        prefs.registerOnSharedPreferenceChangeListener(syncListener)
        refresh()
    }

    override fun onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(syncListener)
        super.onPause()
    }

    override fun onStop() {
        if (!isChangingConfigurations && PinStore.isEnabled(this)) {
            needsLock = true
            unlocked = false
            dialogs.toList().forEach { it.dismiss() }
        }
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(EXTRA_TAB)) go(intent.getIntExtra(EXTRA_TAB, TAB_TODAY))
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab)
        out.putString("query", query)
        out.putString("filter", filter)
        out.putInt("prompt", promptIndex)
        composer?.let {
            out.putString("draftChapter", it.chapter.name)
            out.putLong("draftId", it.edit?.id ?: -1L)
            out.putString("draft", it.draft)
            out.putString("draftMood", it.mood)
        }
    }

    override fun onBackPressed() {
        when {
            lock != null -> if (needsLock) moveTaskToBack(true) else { root.removeView(lock); lock = null }
            composer != null -> closeComposer()
            tab != TAB_TODAY -> go(TAB_TODAY)
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::db.isInitialized) db.close()
        super.onDestroy()
    }

    companion object {
        const val TAB_TODAY = 0
        const val TAB_TIMELINE = 1
        const val TAB_INSIGHTS = 2
        const val TAB_SETTINGS = 3
        const val EXTRA_TAB = "tab"

        /** Survives a theme-change recreate, but not leaving the app or process death. */
        private var unlocked = false

        fun startSyncService(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, SyncService::class.java))
            } catch (_: Throwable) {
                Toast.makeText(ctx, "Sync could not start", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
