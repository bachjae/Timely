package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Blocks that happen again.
 *
 * The gap this fills: a standing Tuesday call could only get into the app by importing a calendar
 * that already had it, or by being typed in every week. Saved days cover a whole shape of a day;
 * they do not cover one thing that recurs inside otherwise different days.
 *
 * The model is deliberately the dull one. A recurring block is an ordinary block carrying a rule,
 * and its future occurrences are ordinary blocks too, materialised ahead of time and stored like
 * anything else. That means every other part of the app — the scheduler, the streak, travel, the
 * widget — needs to know nothing about recurrence at all, which is the whole reason for choosing
 * it over computing occurrences on read.
 *
 * The cost of materialising is that a deleted occurrence must not come back. It cannot simply be
 * absent, because absence is exactly what "not generated yet" looks like. So a deletion is
 * recorded against the series as an exception date, and generation skips it forever.
 */
object Recurrence {

    /** How far ahead occurrences are written. Beyond this the calendar is speculation. */
    const val HORIZON_DAYS = 60

    /** Rules the app understands. Stored as text so a future rule cannot break an old row. */
    const val DAILY = "DAILY"
    const val WEEKDAYS = "WEEKDAYS"
    const val WEEKLY = "WEEKLY"
    const val FORTNIGHTLY = "FORTNIGHTLY"
    const val MONTHLY = "MONTHLY"

    val OFFERED = listOf(DAILY, WEEKDAYS, WEEKLY, FORTNIGHTLY, MONTHLY)

    fun label(rule: String): String = when (rule.trim().uppercase(Locale.US)) {
        DAILY -> "Every day"
        WEEKDAYS -> "Weekdays"
        WEEKLY -> "Every week"
        FORTNIGHTLY -> "Every two weeks"
        MONTHLY -> "Every month"
        else -> "Does not repeat"
    }

    private val FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /**
     * The dates a series falls on, between [fromDate] and [toDate] inclusive.
     *
     * Anchored on the series' own first date, so "every two weeks" means every two weeks from when
     * it started rather than from whenever the app happened to generate.
     */
    fun datesFor(
        rule: String,
        seedDate: String,
        fromDate: String,
        toDate: String,
        exceptions: Set<String> = emptySet()
    ): List<String> {
        val normalised = rule.trim().uppercase(Locale.US)
        if (normalised !in OFFERED) return emptyList()

        val seed = calendarAt(seedDate) ?: return emptyList()
        val end = calendarAt(toDate) ?: return emptyList()
        val dates = mutableListOf<String>()

        val cursor = calendarAt(seedDate) ?: return emptyList()
        var guard = 0
        while (!cursor.after(end) && guard < HORIZON_DAYS * 2 + 400) {
            guard++
            val dateString = FORMAT.format(cursor.time)
            if (dateString >= fromDate && dateString !in exceptions && matches(normalised, seed, cursor)) {
                dates += dateString
            }
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        return dates
    }

    private fun matches(rule: String, seed: Calendar, day: Calendar): Boolean = when (rule) {
        DAILY -> true
        WEEKDAYS -> day.get(Calendar.DAY_OF_WEEK) !in setOf(Calendar.SATURDAY, Calendar.SUNDAY)
        WEEKLY -> day.get(Calendar.DAY_OF_WEEK) == seed.get(Calendar.DAY_OF_WEEK)
        FORTNIGHTLY ->
            day.get(Calendar.DAY_OF_WEEK) == seed.get(Calendar.DAY_OF_WEEK) &&
                (daysBetween(seed, day) / 7) % 2 == 0L
        // Falls back to the last day of a short month rather than skipping it: someone who pays
        // rent on the 31st still pays it in February.
        MONTHLY -> {
            val wanted = seed.get(Calendar.DAY_OF_MONTH)
            val lastOfMonth = day.getActualMaximum(Calendar.DAY_OF_MONTH)
            day.get(Calendar.DAY_OF_MONTH) == minOf(wanted, lastOfMonth)
        }
        else -> false
    }

    private fun daysBetween(from: Calendar, to: Calendar): Long =
        ((to.timeInMillis - from.timeInMillis) / (1000L * 60 * 60 * 24))

    /**
     * The occurrences that are missing and should be written.
     *
     * @param seed the block carrying the rule — the first of the series.
     * @param existing every block already stored for this series, the seed included.
     */
    fun missingOccurrences(
        seed: TaskBlockEntity,
        existing: List<TaskBlockEntity>,
        fromDate: String,
        toDate: String
    ): List<TaskBlockEntity> {
        if (seed.recurrenceRule.isBlank()) return emptyList()

        val stopAt = seed.recurrenceEndDate.takeIf { it.isNotBlank() }?.let { minOf(it, toDate) } ?: toDate
        if (stopAt < fromDate) return emptyList()

        val exceptions = seed.recurrenceExceptionsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        val alreadyThere = existing.map { it.dateString }.toSet()

        return datesFor(seed.recurrenceRule, seed.dateString, fromDate, stopAt, exceptions)
            .filter { it !in alreadyThere }
            .map { date ->
                seed.copy(
                    id = 0,
                    dateString = date,
                    // An occurrence is not the series. It carries no rule of its own, so nothing
                    // generates from it, and it points home so a later edit can find its siblings.
                    recurrenceRule = "",
                    recurrenceExceptionsCsv = "",
                    recurrenceParentId = seed.id,
                    isCompleted = false,
                    wasAutoSettled = false,
                    actualMinutesSpent = 0
                )
            }
    }

    /** Adds a skipped date to a series, so a deleted occurrence stays deleted. */
    fun withException(seed: TaskBlockEntity, dateString: String): TaskBlockEntity {
        val existing = seed.recurrenceExceptionsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (dateString in existing) return seed
        return seed.copy(recurrenceExceptionsCsv = (existing + dateString).joinToString(","))
    }

    /** The series a block belongs to: itself when it is the seed, otherwise its parent. */
    fun seriesIdOf(block: TaskBlockEntity): Long =
        if (block.recurrenceParentId != 0L) block.recurrenceParentId else block.id

    fun isPartOfSeries(block: TaskBlockEntity): Boolean =
        block.recurrenceRule.isNotBlank() || block.recurrenceParentId != 0L

    private fun calendarAt(dateString: String): Calendar? {
        val parsed = runCatching { FORMAT.parse(dateString) }.getOrNull() ?: return null
        return Calendar.getInstance().apply {
            time = parsed
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun dateOffset(dateString: String, days: Int): String {
        val cursor = calendarAt(dateString) ?: return dateString
        cursor.add(Calendar.DAY_OF_YEAR, days)
        return FORMAT.format(cursor.time)
    }
}
