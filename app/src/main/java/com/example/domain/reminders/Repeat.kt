package com.example.domain.reminders

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/** Repeat rules and their next occurrence. */
object Repeat {
    const val NONE = "NONE"
    const val DAILY = "DAILY"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val YEARLY = "YEARLY"
    const val EVERY_N_DAYS = "EVERY_N_DAYS"
    /** Detail "N", or "N:1,3" for every N weeks on Monday and Wednesday. */
    const val EVERY_N_WEEKS = "EVERY_N_WEEKS"
    /** Detail "N", or "N:31" to keep the 31st (the last day in shorter months). */
    const val EVERY_N_MONTHS = "EVERY_N_MONTHS"

    /** Interval and ISO weekdays of an [EVERY_N_WEEKS] detail. */
    fun weeksDetail(detail: String): Pair<Long, List<DayOfWeek>> {
        val n = detail.substringBefore(':').toLongOrNull()?.coerceAtLeast(1L) ?: 2L
        val days = detail.substringAfter(':', "").split(',').mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }.distinct().sorted().map { DayOfWeek.of(it) }
        return n to days
    }

    /**
     * The detail to store for [rule] starting at [due]: monthly and yearly repeats (and every N
     * months) on the 29th-31st remember that day, others keep [detail] as it is.
     */
    fun anchoredDetail(rule: String, detail: String, due: LocalDateTime?): String {
        val day = due?.dayOfMonth ?: return detail
        return when (rule) {
            MONTHLY, YEARLY -> if (day > 28) day.toString() else ""
            EVERY_N_MONTHS -> monthsOf(detail).toString() + if (day > 28) ":$day" else ""
            else -> detail
        }
    }

    private fun anchorDay(detail: String, later: LocalDateTime, current: LocalDateTime) =
        (detail.toIntOrNull() ?: current.dayOfMonth).coerceIn(1, later.toLocalDate().lengthOfMonth())

    private fun monthsOf(detail: String) = (detail.substringBefore(':').toLongOrNull() ?: 1L).coerceAtLeast(1L)

    private fun every(n: Long, one: String, many: String) = when (n) { 1L -> "Every $one"; 2L -> "Every other $one"; else -> "Every $n $many" }

    /**
     * The occurrence after [current], or null when the rule doesn't repeat or has ended.
     * Monthly repeats on the 31st land on the last day of shorter months.
     */
    fun next(current: LocalDateTime, rule: String, detail: String, until: LocalDateTime? = null): LocalDateTime? {
        val next = when (rule) {
            DAILY -> current.plusDays(1)
            WEEKLY -> {
                val days = detail.split(',').mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 1..7 }.map { DayOfWeek.of(it) }.sorted()
                if (days.isEmpty()) current.plusWeeks(1)
                else {
                    val today = current.dayOfWeek
                    val later = days.firstOrNull { it > today }
                    if (later != null) current.with(TemporalAdjusters.next(later))
                    else current.with(TemporalAdjusters.next(days.first()))
                }
            }
            // Detail may hold the day of month to keep ("31"), so Feb 28 goes back to Mar 31.
            MONTHLY -> current.plusMonths(1).let { it.withDayOfMonth(anchorDay(detail, it, current)) }
            YEARLY -> current.plusYears(1).let { it.withDayOfMonth(anchorDay(detail, it, current)) }
            EVERY_N_DAYS -> current.plusDays((detail.toLongOrNull() ?: 1L).coerceAtLeast(1L))
            EVERY_N_WEEKS -> {
                val (n, days) = weeksDetail(detail)
                // A later chosen day this week, else the first chosen day N weeks on.
                days.firstOrNull { it > current.dayOfWeek }?.let { current.with(TemporalAdjusters.next(it)) }
                    ?: current.plusWeeks(n).let { later ->
                        if (days.isEmpty()) later else later.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(days.first()))
                    }
            }
            EVERY_N_MONTHS -> {
                val later = current.plusMonths(monthsOf(detail))
                val day = detail.substringAfter(':', "").toIntOrNull() ?: current.dayOfMonth
                later.withDayOfMonth(day.coerceIn(1, later.toLocalDate().lengthOfMonth()))
            }
            else -> return null
        }
        return if (until != null && next.isAfter(until)) null else next
    }

    fun label(rule: String, detail: String): String = when (rule) {
        DAILY -> "Daily"
        WEEKLY -> {
            val days = detail.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.distinct().sorted()
            when {
                days.isEmpty() -> "Weekly"
                days == listOf(1, 2, 3, 4, 5) -> "Weekdays"
                else -> "Every " + days.joinToString(", ") {
                    DayOfWeek.of(it).name.lowercase().replaceFirstChar(Char::titlecase).take(3)
                }
            }
        }
        MONTHLY -> "Monthly"
        YEARLY -> "Yearly"
        EVERY_N_DAYS -> every((detail.toLongOrNull() ?: 1L).coerceAtLeast(1L), "day", "days")
        EVERY_N_WEEKS -> {
            val (n, days) = weeksDetail(detail)
            if (days.isEmpty()) every(n, "week", "weeks")
            else every(n, "week", "weeks") + " on " + days.joinToString(", ") { it.name.lowercase().replaceFirstChar(Char::titlecase).take(3) }
        }
        EVERY_N_MONTHS -> monthsOf(detail).let { if (it % 12 == 0L) every(it / 12, "year", "years") else every(it, "month", "months") }
        else -> "Never"
    }
}
