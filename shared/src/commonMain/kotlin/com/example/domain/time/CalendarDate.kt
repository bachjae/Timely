package com.example.domain.time

import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Dates, the way this app has always stored them.
 *
 * Every date in Timely is a `yyyy-MM-dd` string, chosen years ago because string comparison on
 * that format is exact ordering and needs no parsing to answer "is this day before that one" --
 * which the settle pass, the streak and the weekly review all ask constantly.
 *
 * This exists because the arithmetic around those strings used to be done with
 * `SimpleDateFormat` and `Calendar`, scattered across eight files, and neither exists outside the
 * JVM. Gathering it here was the price of running the same rules on two platforms; it is also
 * simply better, because there was never a good reason for the streak and the recurrence engine to
 * each keep their own date parser.
 *
 * Everything is in the device's own time zone, deliberately. A planner is about the day the person
 * is living, not a day in UTC.
 */
object CalendarDate {

    /** Today, where the phone is. */
    fun today(zone: TimeZone = TimeZone.currentSystemDefault()): String =
        Clock.System.now().toLocalDateTime(zone).date.toString()

    /** Minutes since local midnight. */
    fun nowMinutesOfDay(zone: TimeZone = TimeZone.currentSystemDefault()): Int {
        val now = Clock.System.now().toLocalDateTime(zone)
        return now.hour * 60 + now.minute
    }

    fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

    /** Parses a stored date, or null when the string is not one. Never throws. */
    fun parse(dateString: String): LocalDate? =
        runCatching { LocalDate.parse(dateString.trim()) }.getOrNull()

    fun isValid(dateString: String): Boolean = parse(dateString) != null

    /** [dateString] shifted by [days], keeping the stored format. Unparseable input comes back unchanged. */
    fun offset(dateString: String, days: Int): String {
        val date = parse(dateString) ?: return dateString
        return date.plus(DatePeriod(days = days)).toString()
    }

    /** True when [later] is the calendar day immediately after [earlier]. */
    fun isDayAfter(earlier: String, later: String): Boolean {
        val from = parse(earlier) ?: return false
        val to = parse(later) ?: return false
        return from.plus(DatePeriod(days = 1)) == to
    }

    /** Whole days from [from] to [to]. Negative when [to] is earlier. */
    fun daysBetween(from: String, to: String): Int {
        val start = parse(from) ?: return 0
        val end = parse(to) ?: return 0
        return start.daysUntil(end)
    }

    fun dayOfWeek(dateString: String): DayOfWeek? = parse(dateString)?.dayOfWeek

    fun isWeekend(dateString: String): Boolean =
        dayOfWeek(dateString) in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /** The last day of the month [dateString] falls in -- 28, 29, 30 or 31. */
    fun lastDayOfMonth(dateString: String): Int {
        val date = parse(dateString) ?: return 31
        val firstOfNext = LocalDate(date.year, date.month, 1).plus(DatePeriod(months = 1))
        return firstOfNext.minus(DatePeriod(days = 1)).dayOfMonth
    }

    fun dayOfMonth(dateString: String): Int = parse(dateString)?.dayOfMonth ?: 1

    /** The seven days ending on [endDateString], oldest first. */
    fun window(endDateString: String, days: Int): List<String> {
        val end = parse(endDateString) ?: return listOf(endDateString)
        val start = end.minus(DatePeriod(days = days - 1))
        return (0 until days).map { start.plus(DatePeriod(days = it)).toString() }
    }

    /** "Mon", "Tue"... Short and English, because the app's own labels are. */
    fun shortWeekdayLabel(dateString: String): String = when (dayOfWeek(dateString)) {
        DayOfWeek.MONDAY -> "Mon"
        DayOfWeek.TUESDAY -> "Tue"
        DayOfWeek.WEDNESDAY -> "Wed"
        DayOfWeek.THURSDAY -> "Thu"
        DayOfWeek.FRIDAY -> "Fri"
        DayOfWeek.SATURDAY -> "Sat"
        DayOfWeek.SUNDAY -> "Sun"
        // kotlinx-datetime's DayOfWeek is an expect enum, so common code cannot prove it has
        // exactly seven members. It does; this branch is the compiler's price for the abstraction.
        else -> "?"
    }

    fun weekdayLabel(dateString: String): String = when (dayOfWeek(dateString)) {
        DayOfWeek.MONDAY -> "Monday"
        DayOfWeek.TUESDAY -> "Tuesday"
        DayOfWeek.WEDNESDAY -> "Wednesday"
        DayOfWeek.THURSDAY -> "Thursday"
        DayOfWeek.FRIDAY -> "Friday"
        DayOfWeek.SATURDAY -> "Saturday"
        DayOfWeek.SUNDAY -> "Sunday"
        else -> "day"
    }

    /** "Tue 8" -- the label the weekly review draws under each bar. */
    fun shortDayAndNumber(dateString: String): String {
        val date = parse(dateString) ?: return dateString
        return "${shortWeekdayLabel(dateString)} ${date.dayOfMonth}"
    }

    /** The next date on or after [fromDateString] that falls on [weekday]. */
    fun nextWeekday(fromDateString: String, weekday: DayOfWeek): String? {
        var cursor = parse(fromDateString) ?: return null
        repeat(8) {
            if (cursor.dayOfWeek == weekday) return cursor.toString()
            cursor = cursor.plus(DatePeriod(days = 1))
        }
        return null
    }

    /** Minutes of the day as "7:05 PM". Written out because there is no shared date formatter. */
    fun formatClock(minutesOfDay: Int): String {
        val hour24 = ((minutesOfDay / 60) % 24 + 24) % 24
        val minute = ((minutesOfDay % 60) + 60) % 60
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val suffix = if (hour24 < 12) "AM" else "PM"
        return "$hour12:${minute.toString().padStart(2, '0')} $suffix"
    }

    private fun LocalDate.daysUntil(other: LocalDate): Int =
        (other.toEpochDays() - this.toEpochDays()).toInt()
}
