package com.example.domain.schedule

import com.example.data.local.AppSettingsEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * The working window for a given weekday.
 *
 * One window for all seven days was the previous model, and it does not describe anyone's actual
 * week: people work Monday to Friday, or four long days, or weekends only. Auto-Schedule was
 * therefore filling Saturdays with work blocks and refusing to place anything on a shift that
 * started at 06:00 on Tuesdays alone.
 *
 * A day can be [DayHours.Off], which does not mean "empty". A day off is where the personal side
 * of a life goes, so Auto-Schedule still places health, exercise, home and relationship blocks --
 * it just stops filling the day with work.
 */
sealed interface DayHours {

    /** A working day, with the window Auto-Schedule may place into. */
    data class Working(val startMinutes: Int, val endMinutes: Int) : DayHours

    /**
     * A day off. [startMinutes]/[endMinutes] still bound where a personal block may land -- being
     * off work is not an invitation to schedule a 04:00 yoga session.
     */
    data class Off(val startMinutes: Int, val endMinutes: Int) : DayHours

    val start: Int get() = when (this) {
        is Working -> startMinutes
        is Off -> startMinutes
    }

    val end: Int get() = when (this) {
        is Working -> endMinutes
        is Off -> endMinutes
    }

    val isDayOff: Boolean get() = this is Off
}

object WeeklyHours {

    /** Storage order, and the order the settings screen lists them in. */
    val DAY_KEYS = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    val DAY_LABELS = mapOf(
        "MON" to "Monday", "TUE" to "Tuesday", "WED" to "Wednesday", "THU" to "Thursday",
        "FRI" to "Friday", "SAT" to "Saturday", "SUN" to "Sunday"
    )

    val SHORT_LABELS = mapOf(
        "MON" to "Mon", "TUE" to "Tue", "WED" to "Wed", "THU" to "Thu",
        "FRI" to "Fri", "SAT" to "Sat", "SUN" to "Sun"
    )

    /**
     * Categories that only belong on a working day.
     *
     * On a day marked off these are skipped and everything else is still placed, which is what
     * makes a day off restful rather than blank.
     */
    private val WORK_CATEGORIES = setOf("Work", "Deep Work", "Essential")

    fun isWorkCategory(category: String): Boolean = category.trim() in WORK_CATEGORIES

    /**
     * Reads the per-day overrides out of settings.
     *
     * Any day the string does not mention falls back to the app-wide window, so an empty value --
     * which is what every existing install has -- behaves exactly as it did before: the same hours,
     * seven days a week.
     */
    fun parse(settings: AppSettingsEntity): Map<String, DayHours> {
        val fallback = DayHours.Working(settings.dayStartMinutes, settings.dayEndMinutes)
        val overrides = parseCsv(settings.weeklyHoursCsv, settings.dayStartMinutes, settings.dayEndMinutes)
        return DAY_KEYS.associateWith { key -> overrides[key] ?: fallback }
    }

    private fun parseCsv(csv: String, defaultStart: Int, defaultEnd: Int): Map<String, DayHours> {
        if (csv.isBlank()) return emptyMap()
        val parsed = mutableMapOf<String, DayHours>()
        for (entry in csv.split(';')) {
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) continue
            val key = trimmed.substringBefore('=', "").trim().uppercase()
            if (key !in DAY_KEYS) continue
            val value = trimmed.substringAfter('=', "").trim()
            parsed[key] = when {
                value.equals("OFF", ignoreCase = true) -> DayHours.Off(defaultStart, defaultEnd)
                value.startsWith("OFF:", ignoreCase = true) -> {
                    val (start, end) = parseRange(value.substringAfter(':'), defaultStart, defaultEnd)
                    DayHours.Off(start, end)
                }
                else -> {
                    val (start, end) = parseRange(value, defaultStart, defaultEnd)
                    DayHours.Working(start, end)
                }
            }
        }
        return parsed
    }

    /** A malformed half falls back rather than failing the whole row -- settings should not throw. */
    private fun parseRange(raw: String, defaultStart: Int, defaultEnd: Int): Pair<Int, Int> {
        val start = raw.substringBefore('-', "").trim().toIntOrNull() ?: defaultStart
        val end = raw.substringAfter('-', "").trim().toIntOrNull() ?: defaultEnd
        return start.coerceIn(0, 1440) to end.coerceIn(0, 1440)
    }

    fun format(hours: Map<String, DayHours>): String = DAY_KEYS.joinToString(";") { key ->
        when (val day = hours[key]) {
            null -> "$key=OFF"
            is DayHours.Off -> "$key=OFF:${day.startMinutes}-${day.endMinutes}"
            is DayHours.Working -> "$key=${day.startMinutes}-${day.endMinutes}"
        }
    }

    /** The three-letter key for a `yyyy-MM-dd` date, or null if it cannot be parsed. */
    fun dayKeyFor(dateString: String): String? {
        val date = runCatching { DATE_FORMAT.parse(dateString) }.getOrNull() ?: return null
        val calendar = Calendar.getInstance().apply { time = date }
        return when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "MON"
            Calendar.TUESDAY -> "TUE"
            Calendar.WEDNESDAY -> "WED"
            Calendar.THURSDAY -> "THU"
            Calendar.FRIDAY -> "FRI"
            Calendar.SATURDAY -> "SAT"
            Calendar.SUNDAY -> "SUN"
            else -> null
        }
    }

    /**
     * The window that applies on a given date. An unparseable date falls back to the app-wide
     * window rather than refusing to schedule.
     */
    fun forDate(dateString: String, settings: AppSettingsEntity): DayHours {
        val key = dayKeyFor(dateString)
            ?: return DayHours.Working(settings.dayStartMinutes, settings.dayEndMinutes)
        return parse(settings)[key]
            ?: DayHours.Working(settings.dayStartMinutes, settings.dayEndMinutes)
    }

    /** A one-line summary for the settings row, e.g. "Mon–Fri 8 AM–9:30 PM · Sat, Sun off". */
    fun summarise(hours: Map<String, DayHours>, formatTime: (Int) -> String): String {
        val offDays = DAY_KEYS.filter { hours[it]?.isDayOff == true }
        val workingDays = DAY_KEYS.filter { hours[it]?.isDayOff == false }
        if (workingDays.isEmpty()) return "Every day off"

        val windows = workingDays.mapNotNull { hours[it] }.map { it.start to it.end }.distinct()
        val windowText = if (windows.size == 1) {
            "${formatTime(windows.single().first)}–${formatTime(windows.single().second)}"
        } else {
            "varies by day"
        }
        val workingText = "${describeDays(workingDays)} $windowText"
        return if (offDays.isEmpty()) workingText
        else "$workingText · ${describeDays(offDays)} off"
    }

    /** Collapses a run of consecutive days into "Mon–Fri"; anything else is listed. */
    private fun describeDays(days: List<String>): String {
        if (days.isEmpty()) return ""
        if (days.size == 1) return SHORT_LABELS[days.single()].orEmpty()
        val indices = days.map { DAY_KEYS.indexOf(it) }.sorted()
        val isRun = indices.zipWithNext().all { (a, b) -> b == a + 1 }
        return if (isRun && days.size > 2) {
            "${SHORT_LABELS[DAY_KEYS[indices.first()]]}–${SHORT_LABELS[DAY_KEYS[indices.last()]]}"
        } else {
            indices.joinToString(", ") { SHORT_LABELS[DAY_KEYS[it]].orEmpty() }
        }
    }

    private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
}
