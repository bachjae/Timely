package com.example.domain.schedule

import java.time.LocalDate

/** Habit streaks counted from the days a habit was done, not from how often it was tapped. */
object HabitStreaks {
    data class Streak(val current: Int, val best: Int)

    /**
     * [completedDatesCsv] holds ISO dates; junk, duplicates and future days are ignored.
     * [Streak.current] is the run of consecutive days ending today, or ending yesterday while
     * today is still open. [Streak.best] is the longest run ever.
     */
    fun of(completedDatesCsv: String, today: LocalDate = LocalDate.now()): Streak {
        val days = completedDatesCsv.split(",")
            .mapNotNull { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
            .filter { !it.isAfter(today) }
            .toSortedSet()
        var best = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in days) {
            run = if (previous?.plusDays(1) == day) run + 1 else 1
            best = maxOf(best, run)
            previous = day
        }
        val last = previous
        val current = if (last != null && !last.isBefore(today.minusDays(1))) run else 0
        return Streak(current, best)
    }
}
