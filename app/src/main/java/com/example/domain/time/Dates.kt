package com.example.domain.time

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Date helpers shared by the schedule, reminders and travel code. Dates are "YYYY-MM-DD". */
object Dates {

    private val ISO: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun today(): String = LocalDate.now().format(ISO)

    /** Minutes since local midnight, e.g. 9:30 AM -> 570. */
    fun nowMinutesOfDay(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

    fun offset(daysOffset: Int, fromDate: String? = null): String {
        val base = fromDate?.let { parseOrNull(it) } ?: LocalDate.now()
        return base.plusDays(daysOffset.toLong()).format(ISO)
    }

    fun parseOrNull(date: String): LocalDate? =
        runCatching { LocalDate.parse(date, ISO) }.getOrNull()

    fun format(date: LocalDate): String = date.format(ISO)

    /**
     * Epoch millis for a schedule date plus minute-of-day, in the device time zone. The minute is a
     * wall-clock time (540 is 9:00 even on a day the clocks change); past 1440 rolls into later days.
     */
    fun toMillis(date: String, minuteOfDay: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val day = parseOrNull(date) ?: LocalDate.now()
        return day.atStartOfDay().plusMinutes(minuteOfDay.toLong()).atZone(zone).toInstant().toEpochMilli()
    }

    fun toLocalDateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime =
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), zone)

    /** "8:35 AM" (or "08:35" in 24-hour locales). */
    fun formatTime(minuteOfDay: Int, locale: Locale = Locale.getDefault()): String {
        val normalized = ((minuteOfDay % 1440) + 1440) % 1440
        return LocalTime.of(normalized / 60, normalized % 60)
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    }

    fun formatTime(time: LocalTime, locale: Locale = Locale.getDefault()): String =
        time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))

    /** "Today", "Tomorrow", "Yesterday", weekday within the coming week, otherwise "Mar 4". */
    fun relativeDay(date: LocalDate, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String {
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, date)
        return when {
            days == 0L -> "Today"
            days == 1L -> "Tomorrow"
            days == -1L -> "Yesterday"
            days in 2..6 -> date.format(DateTimeFormatter.ofPattern("EEEE", locale))
            date.year == today.year -> date.format(DateTimeFormatter.ofPattern("MMM d", locale))
            else -> date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))
        }
    }

    /** "1 h 25 min", "40 min". */
    fun formatDuration(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }
}
