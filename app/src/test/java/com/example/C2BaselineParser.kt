// Frozen copy of QuickAddParser at HEAD: the baseline for QuickAddClassifierTest / C2HeldOutTest.
package com.example

import com.example.domain.reminders.Repeat

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * Reads the date, time and repeat out of a one-line reminder, the way Samsung Reminder does:
 * "Call mom tomorrow 5pm" becomes "Call mom", due tomorrow at 17:00.
 *
 * Only phrases it is sure about are consumed. Anything ambiguous stays in the title, so the user
 * never loses words they typed. A time on its own means its next occurrence; a date on its own
 * means an all-day reminder.
 */
object C2BaselineParser {

    data class Result(
        /** The text with every accepted phrase removed. Never blank if the input wasn't. */
        val title: String,
        val dueAt: LocalDateTime?,
        val isAllDay: Boolean,
        val repeatRule: String,
        /** WEEKLY: ISO weekday numbers "1,3"; EVERY_N_DAYS: N. */
        val repeatDetail: String,
        /** Character ranges of the input that were interpreted, for highlighting. */
        val matched: List<IntRange>
    ) {
        val hasInterpretation: Boolean get() = dueAt != null || repeatRule != Repeat.NONE
    }

    private data class Hit(val range: IntRange, val apply: (Builder) -> Unit)

    private class Builder(val now: LocalDateTime) {
        var date: LocalDate? = null
        var time: LocalTime? = null
        var relative: LocalDateTime? = null
        var repeat: String = Repeat.NONE
        var repeatDetail: String = ""
    }

    private val WEEKDAYS = mapOf(
        "monday" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY, "tue" to DayOfWeek.TUESDAY, "tues" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY, "wed" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "thu" to DayOfWeek.THURSDAY, "thur" to DayOfWeek.THURSDAY, "thurs" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY, "fri" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY
    )

    private val MONTHS = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3,
        "april" to 4, "apr" to 4, "may" to 5, "june" to 6, "jun" to 6, "july" to 7, "jul" to 7,
        "august" to 8, "aug" to 8, "september" to 9, "sep" to 9, "sept" to 9, "october" to 10,
        "oct" to 10, "november" to 11, "nov" to 11, "december" to 12, "dec" to 12
    )

    private val WEEKDAY_ALT = WEEKDAYS.keys.sortedByDescending { it.length }.joinToString("|")
    private val MONTH_ALT = MONTHS.keys.sortedByDescending { it.length }.joinToString("|")
    private const val B = "(?<![\\p{L}\\d])"   // word start
    private const val E = "(?![\\p{L}\\d])"    // word end
    private const val LEAD = "(?:(?:at|on|by|due|this|until)\\s+)?"

    private val RULES: List<Pair<Regex, (MatchResult, Builder) -> Unit>> = listOf(
        // Repeats first, so "every monday" is not also read as "monday".
        Regex("${B}(?:every\\s*day|daily)$E") to { _, b -> b.repeat = Repeat.DAILY },
        Regex("${B}(?:every\\s+weekday|weekdays)$E") to { _, b ->
            b.repeat = Repeat.WEEKLY; b.repeatDetail = "1,2,3,4,5"
        },
        Regex("${B}every\\s+($WEEKDAY_ALT)(?:\\s*(?:,|and|&)\\s*($WEEKDAY_ALT))*$E") to { m, b ->
            val days = Regex(WEEKDAY_ALT).findAll(m.value.removePrefix("every"))
                .mapNotNull { WEEKDAYS[it.value] }.map { it.value }.distinct().sorted()
            b.repeat = Repeat.WEEKLY
            b.repeatDetail = days.joinToString(",")
            if (b.date == null) {
                val today = b.now.toLocalDate()
                b.date = days.map { today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(it))) }.minOrNull()
            }
        },
        Regex("${B}(?:every\\s+week|weekly)$E") to { _, b -> b.repeat = Repeat.WEEKLY },
        Regex("${B}(?:every\\s+month|monthly)$E") to { _, b -> b.repeat = Repeat.MONTHLY },
        Regex("${B}(?:every\\s+year|yearly|annually)$E") to { _, b -> b.repeat = Repeat.YEARLY },
        Regex("${B}every\\s+(\\d{1,3})\\s+days?$E") to { m, b ->
            b.repeat = Repeat.EVERY_N_DAYS; b.repeatDetail = m.groupValues[1]
        },

        // Relative offsets: "in 20 min", "in 2 hours", "in 3 days", "in a week".
        Regex("${B}in\\s+(an?|\\d{1,3})\\s*(minutes?|mins?|m|hours?|hrs?|h|days?|weeks?)$E") to { m, b ->
            val n = m.groupValues[1].let { if (it.startsWith("a")) 1L else it.toLong() }
            val unit = m.groupValues[2]
            b.relative = when {
                unit.startsWith("m") -> b.now.plusMinutes(n)
                unit.startsWith("h") -> b.now.plusHours(n)
                unit.startsWith("d") -> { b.date = b.now.toLocalDate().plusDays(n); null }
                else -> { b.date = b.now.toLocalDate().plusWeeks(n); null }
            }
        },

        Regex("${B}${LEAD}(?:the\\s+)?day\\s+after\\s+tomorrow$E") to { _, b -> b.date = b.now.toLocalDate().plusDays(2) },
        Regex("${B}${LEAD}(?:tomorrow|tmrw?|tmw)$E") to { _, b -> b.date = b.now.toLocalDate().plusDays(1) },
        Regex("${B}${LEAD}today$E") to { _, b -> b.date = b.now.toLocalDate() },
        Regex("${B}tonight$E") to { _, b ->
            b.date = b.now.toLocalDate(); if (b.time == null) b.time = LocalTime.of(20, 0)
        },
        Regex("${B}next\\s+week$E") to { _, b ->
            b.date = b.now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        },
        Regex("${B}${LEAD}(next\\s+)?($WEEKDAY_ALT)$E") to { m, b ->
            val day = WEEKDAYS.getValue(m.groupValues[2])
            val today = b.now.toLocalDate()
            val upcoming = today.with(TemporalAdjusters.next(day))
            // "next friday" means the Friday of next week, not the one in three days.
            val sameWeek = upcoming.with(DayOfWeek.MONDAY) == today.with(DayOfWeek.MONDAY)
            b.date = if (m.groupValues[1].isNotEmpty() && sameWeek) upcoming.plusWeeks(1) else upcoming
        },
        // "jan 5", "january 5th", "5 jan", "5th of january"
        Regex("${B}${LEAD}($MONTH_ALT)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?(?![\\p{L}\\d:.])") to { m, b ->
            b.date = futureDate(b.now.toLocalDate(), MONTHS.getValue(m.groupValues[1]), m.groupValues[2].toInt())
        },
        Regex("${B}${LEAD}(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_ALT)$E") to { m, b ->
            b.date = futureDate(b.now.toLocalDate(), MONTHS.getValue(m.groupValues[2]), m.groupValues[1].toInt())
        },
        // "on the 5th"
        Regex("${B}on\\s+the\\s+(\\d{1,2})(?:st|nd|rd|th)$E") to { m, b ->
            val today = b.now.toLocalDate()
            val d = m.groupValues[1].toInt()
            b.date = futureDate(today, today.monthValue, d, rollByMonth = true)
        },
        // "12/25" (month/day)
        Regex("${B}${LEAD}(\\d{1,2})/(\\d{1,2})$E") to { m, b ->
            b.date = futureDate(b.now.toLocalDate(), m.groupValues[1].toInt(), m.groupValues[2].toInt())
        },

        // Times. "5pm", "5:30 pm", "17:30", "at 9", "noon", "midnight".
        Regex("${B}(?:at\\s+|by\\s+|@\\s*)?(\\d{1,2})(?::(\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)(?![\\p{L}])") to { m, b ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            val pm = m.groupValues[3].startsWith("p")
            if (h == 12) h = 0
            if (pm) h += 12
            if (h in 0..23 && min in 0..59) b.time = LocalTime.of(h, min)
        },
        Regex("${B}(?:at\\s+|by\\s+|@\\s*)?([01]?\\d|2[0-3]):([0-5]\\d)$E") to { m, b ->
            b.time = LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        },
        Regex("${B}(?:at\\s+|by\\s+|@\\s*)(\\d{1,2})$E") to { m, b ->
            // "at 5": the next 5 o'clock, morning or evening, that hasn't passed.
            val h = m.groupValues[1].toInt()
            if (h in 1..12) {
                val am = LocalTime.of(h % 12, 0)
                val pm = LocalTime.of(h % 12 + 12, 0)
                val nowT = b.now.toLocalTime()
                b.time = when {
                    h == 12 -> LocalTime.NOON
                    am.isAfter(nowT) && h >= 7 -> am
                    pm.isAfter(nowT) -> pm
                    else -> am
                }
            }
        },
        Regex("${B}(?:at\\s+)?noon$E") to { _, b -> b.time = LocalTime.NOON },
        Regex("${B}(?:at\\s+)?midnight$E") to { _, b -> b.time = LocalTime.of(23, 59) },
        Regex("${B}(?:in\\s+the\\s+|this\\s+)?morning$E") to { _, b -> if (b.time == null) b.time = LocalTime.of(9, 0) },
        Regex("${B}(?:in\\s+the\\s+|this\\s+)?afternoon$E") to { _, b -> if (b.time == null) b.time = LocalTime.of(14, 0) },
        Regex("${B}(?:in\\s+the\\s+|this\\s+)?evening$E") to { _, b -> if (b.time == null) b.time = LocalTime.of(18, 0) }
    )

    private fun futureDate(today: LocalDate, month: Int, day: Int, rollByMonth: Boolean = false): LocalDate? {
        if (month !in 1..12 || day !in 1..31) return null
        val candidate = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
        if (!candidate.isBefore(today)) return candidate
        return if (rollByMonth) {
            runCatching { candidate.plusMonths(1).withDayOfMonth(day) }.getOrNull()
        } else {
            runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull()
        }
    }

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): Result {
        val lower = input.lowercase()
        val builder = Builder(now)
        val taken = BooleanArray(input.length)
        val matched = mutableListOf<IntRange>()

        for ((regex, apply) in RULES) {
            for (m in regex.findAll(lower)) {
                if (m.range.any { taken[it] }) continue
                val before = Triple(builder.date, builder.time, builder.relative)
                val repeatBefore = builder.repeat
                apply(m, builder)
                val changed = before != Triple(builder.date, builder.time, builder.relative) ||
                    repeatBefore != builder.repeat
                if (!changed) continue
                m.range.forEach { taken[it] = true }
                matched += m.range
            }
        }

        val title = buildString {
            input.forEachIndexed { i, c -> append(if (taken[i]) ' ' else c) }
        }.replace(Regex("\\s+"), " ").trim()
            .replace(Regex("(?i)\\s+(at|on|by|due|this|until|in)$"), "")
            .trim(' ', ',', '-', '–')
            .ifBlank { input.trim() }

        val dueAt: LocalDateTime?
        val allDay: Boolean
        when {
            builder.relative != null -> { dueAt = builder.relative; allDay = false }
            builder.date != null && builder.time != null -> { dueAt = builder.date!!.atTime(builder.time); allDay = false }
            builder.date != null -> { dueAt = builder.date!!.atStartOfDay(); allDay = true }
            builder.time != null -> {
                val todayAt = now.toLocalDate().atTime(builder.time)
                dueAt = if (todayAt.isAfter(now)) todayAt else todayAt.plusDays(1)
                allDay = false
            }
            builder.repeat != Repeat.NONE -> { dueAt = now.toLocalDate().atStartOfDay(); allDay = true }
            else -> { dueAt = null; allDay = false }
        }

        return Result(
            title = title,
            dueAt = dueAt,
            isAllDay = allDay,
            repeatRule = builder.repeat,
            repeatDetail = builder.repeatDetail,
            matched = matched.sortedBy { it.first }
        )
    }
}
