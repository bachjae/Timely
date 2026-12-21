package com.example.domain.schedule

import com.example.data.local.AppSettingsEntity
import java.time.LocalDate

/** The hours and ISO weekdays someone works. Empty [days] means no fixed work hours. */
data class WorkHours(val startMinutes: Int, val endMinutes: Int, val days: Set<Int>) {

    fun appliesOn(date: LocalDate): Boolean = date.dayOfWeek.value in days && startMinutes != endMinutes

    companion object {
        val NONE = WorkHours(0, 0, emptySet())

        /** Categories that belong inside work hours; every other one is personal. */
        val WORK_CATEGORIES = setOf("Work", "Deep Work")

        fun isWorkCategory(category: String): Boolean = category in WORK_CATEGORIES

        fun parseDays(csv: String): Set<Int> =
            csv.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSortedSet()

        fun formatDays(days: Set<Int>): String = days.sorted().joinToString(",")
    }
}

fun AppSettingsEntity.workHours(): WorkHours =
    WorkHours(workStartMinutes, workEndMinutes, WorkHours.parseDays(workDays))
