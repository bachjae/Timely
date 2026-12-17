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
            MONTHLY -> current.plusMonths(1)
            YEARLY -> current.plusYears(1)
            EVERY_N_DAYS -> current.plusDays((detail.toLongOrNull() ?: 1L).coerceAtLeast(1L))
            else -> return null
        }
        return if (until != null && next.isAfter(until)) null else next
    }

    fun label(rule: String, detail: String): String = when (rule) {
        DAILY -> "Daily"
        WEEKLY -> {
            val days = detail.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }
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
        EVERY_N_DAYS -> "Every ${detail.toIntOrNull() ?: 1} days"
        else -> "Never"
    }
}
