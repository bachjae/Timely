package com.example.widget

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.domain.travel.TravelTargets
import java.time.format.DateTimeFormatter
import java.util.Locale

object WidgetRows {
    data class Row(
        val id: Long, val title: String, val time: String,
        val done: Boolean = false, val reminder: Boolean = false, val leave: Boolean = false
    )

    fun time(minutes: Int) = Dates.formatTime(minutes, Locale.US)
    fun clock(millis: Long) = Dates.formatTime(Dates.toLocalDateTime(millis).toLocalTime(), Locale.US)

    // Tasks arrive in DAO order by date and start time.
    internal fun next(tasks: List<TaskBlockEntity>, now: Long): TaskBlockEntity? =
        tasks.firstOrNull {
            !it.isBacklog && !it.isCompleted && Dates.parseOrNull(it.dateString) != null &&
                Dates.toMillis(it.dateString, it.startTimeMinutes + it.durationMinutes) > now
        }

    internal fun upcoming(task: TaskBlockEntity, now: Long): Boolean =
        Dates.toMillis(task.dateString, task.startTimeMinutes) > now

    internal fun range(task: TaskBlockEntity, now: Long): String {
        val today = Dates.toLocalDateTime(now).toLocalDate()
        val day = requireNotNull(Dates.parseOrNull(task.dateString))
        val prefix = when {
            day < today -> "Ongoing · "
            day > today -> Dates.relativeDay(day, today, Locale.US) + " · "
            else -> ""
        }
        return prefix + time(task.startTimeMinutes) + "–" + time(task.startTimeMinutes + task.durationMinutes)
    }

    fun build(
        tasks: List<TaskBlockEntity>,
        reminders: List<ReminderEntity>,
        departures: List<DepartureEstimateEntity>,
        now: Long,
        capacity: Int = 6
    ): List<Row> {
        val today = Dates.toLocalDateTime(now).toLocalDate()
        val limit = capacity.coerceIn(1, 6)
        val estimates = departures.associateBy { it.targetKey }
        val blocks = tasks.filter { !it.isBacklog && it.dateString == today.toString() }
            // Open work first, so a morning of ticked-off tasks can't push the rest out of a small widget.
            .sortedWith(compareBy({ it.isCompleted }, { it.startTimeMinutes })).take(limit).map { task ->
                val leave = estimates[TravelTargets.taskKey(task.id)]?.departureMillis
                    ?.takeIf { !task.isCompleted && it in now..(now + 10_800_000L) && upcoming(task, now) }
                val label = if (leave == null) time(task.startTimeMinutes)
                    else "Leave " + Dates.toLocalDateTime(leave).format(shortClock)
                Row(task.id, task.title, label, task.isCompleted, leave = leave != null)
            }
        val due = reminders.filter { item ->
            !item.isCompleted && item.dueAtMillis?.let { Dates.toLocalDateTime(it).toLocalDate() <= today } == true
        }.sortedBy { it.dueAtMillis }.take(limit - blocks.count { !it.done })
        // Preserve block order, dropping completed rows only when due reminders need room.
        return blocks.take(limit - due.size) + due.map {
            Row(it.id, it.title, when {
                Dates.toLocalDateTime(requireNotNull(it.dueAtMillis)).toLocalDate() < today -> "Overdue"
                it.isAllDay -> "All day"
                else -> clock(requireNotNull(it.dueAtMillis))
            }, reminder = true)
        }
    }

    private val shortClock = DateTimeFormatter.ofPattern("h:mm", Locale.US)
}
