package com.ximanta.opendiary

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * One of the nine chapters. [name] is the stored value the backend knows,
 * so it must not change; [title] and [short] are display only.
 */
class Chapter(
    val name: String, val title: String, val short: String, val icon: Int,
    val from: Int, val to: Int, val prompt: String
)

object Journal {
    val chapters = listOf(
        Chapter("Currently Doing", "Currently Doing", "Doing", R.drawable.ic_activity, 0xFF7C5CFF.toInt(), 0xFF38BDF8.toInt(), "What has your attention right now?"),
        Chapter("What I Ate", "What I Ate", "Ate", R.drawable.ic_utensils_crossed, 0xFFF59E0B.toInt(), 0xFFEF4444.toInt(), "What did you taste today?"),
        Chapter("New Idea", "New Idea", "Idea", R.drawable.ic_lightbulb, 0xFFFACC15.toInt(), 0xFFFB923C.toInt(), "Catch it before it floats away…"),
        Chapter("Schedule/Tasks", "Schedule / Tasks", "Tasks", R.drawable.ic_list_todo, 0xFF22C55E.toInt(), 0xFF14B8A6.toInt(), "What needs doing, and by when?"),
        Chapter("Regret", "Regret", "Regret", R.drawable.ic_undo_2, 0xFF64748B.toInt(), 0xFF334155.toInt(), "Name it gently. Then let it teach you."),
        Chapter("Success of the Day", "Success of the Day", "Success", R.drawable.ic_trophy, 0xFFE8B86A.toInt(), 0xFFB45309.toInt(), "What went right today — however small?"),
        Chapter("Travelled To", "Travelled To", "Travel", R.drawable.ic_plane, 0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(), "Where did the day take you?"),
        Chapter("Plan for Tomorrow", "Plan for Tomorrow", "Tomorrow", R.drawable.ic_compass, 0xFFA855F7.toInt(), 0xFFEC4899.toInt(), "One intention for tomorrow is enough."),
        Chapter("Watched", "Watched", "Watched", R.drawable.ic_film, 0xFFF43F5E.toInt(), 0xFF7C3AED.toInt(), "What did you watch, and did it land?")
    )

    val moods = listOf("Radiant", "Calm", "Focused", "Tired", "Low", "Grateful")

    val prompts = listOf(
        "What is one small thing today that future-you will thank you for?",
        "Describe today in a single honest sentence.",
        "Who made today lighter, and how?",
        "What are you carrying that you could set down tonight?",
        "What surprised you today?"
    )

    fun of(name: String) = chapters.firstOrNull { it.name == name } ?: chapters[0]

    /** Calendar-day key; [daysAgo] counts back from today. */
    fun dayKey(timestamp: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = timestamp }
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    fun daysAgo(days: Int): Long =
        Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -days) }.timeInMillis

    fun format(pattern: String, timestamp: Long): String =
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))

    fun dayLabel(timestamp: Long): String = when (dayKey(timestamp)) {
        dayKey(daysAgo(0)) -> "Today"
        dayKey(daysAgo(1)) -> "Yesterday"
        dayKey(timestamp).takeIf { it / 1000 == dayKey(daysAgo(0)) / 1000 } -> format("EEE, d MMM", timestamp)
        else -> format("EEE, d MMM yyyy", timestamp)
    }

    /**
     * Forgiving streak: written days counted backwards, where a single missed day
     * pauses the run and two missed days in a row end it. Today is never a miss.
     */
    fun streak(entries: List<Entry>): Int {
        val days = entries.mapTo(HashSet()) { dayKey(it.timestamp) }
        var count = if (dayKey(daysAgo(0)) in days) 1 else 0
        var misses = 0
        var back = 1
        while (misses < 2) {
            if (dayKey(daysAgo(back)) in days) { count++; misses = 0 } else misses++
            back++
        }
        return count
    }
}
