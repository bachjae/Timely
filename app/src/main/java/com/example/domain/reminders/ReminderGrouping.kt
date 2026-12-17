package com.example.domain.reminders

import com.example.data.local.ReminderEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The four reminder groups, each open reminder in the first group whose rule it matches. */
object ReminderGrouping {

    enum class Group(val label: String) { TODAY("Today"), SCHEDULED("Scheduled"), PLACES("Places"), COMPLETED("Completed") }

    data class Grouped(val group: Group, val items: List<ReminderEntity>)

    fun group(
        reminders: List<ReminderEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Grouped> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val (done, open) = reminders.partition { it.isCompleted }
        val todayItems = mutableListOf<ReminderEntity>()
        val scheduled = mutableListOf<ReminderEntity>()
        val places = mutableListOf<ReminderEntity>()

        for (r in open) {
            val due = r.dueAtMillis
            val hasPlace = r.placeTrigger != ReminderEntity.TRIGGER_NONE && r.placeName.isNotBlank()
            when {
                due != null && due < endOfToday -> todayItems += r
                due == null && !hasPlace -> todayItems += r
                due != null -> scheduled += r
                else -> places += r
            }
        }

        todayItems.sortWith(
            compareBy<ReminderEntity>(
                { if (it.dueAtMillis != null && isOverdue(it, nowMillis, today, zone)) 0 else 1 },
                { if (it.dueAtMillis == null) 1 else 0 },
                { it.dueAtMillis ?: Long.MAX_VALUE },
                { -it.createdAtMillis }
            )
        )
        scheduled.sortBy { it.dueAtMillis }
        places.sortBy { it.placeName.lowercase() }
        val completed = done.sortedByDescending { it.completedAtMillis ?: it.createdAtMillis }

        return listOf(
            Grouped(Group.TODAY, todayItems),
            Grouped(Group.SCHEDULED, scheduled),
            Grouped(Group.PLACES, places),
            Grouped(Group.COMPLETED, completed)
        ).filter { it.items.isNotEmpty() }
    }

    /** All-day reminders are overdue only once their day has passed; timed ones once their minute has. */
    fun isOverdue(r: ReminderEntity, nowMillis: Long, today: LocalDate, zone: ZoneId): Boolean {
        val due = r.dueAtMillis ?: return false
        if (r.isCompleted) return false
        return if (r.isAllDay) Instant.ofEpochMilli(due).atZone(zone).toLocalDate().isBefore(today)
        else due < nowMillis
    }
}
