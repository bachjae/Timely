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

    fun build(
        tasks: List<TaskBlockEntity>,
        reminders: List<ReminderEntity>,
        departures: List<DepartureEstimateEntity>,
        now: Long
    ): List<Row> {
        val today = Dates.toLocalDateTime(now).toLocalDate()
        val estimates = departures.associateBy { it.targetKey }
        val blocks = tasks.filter { !it.isBacklog && it.dateString == today.toString() }
            // Open work first, so a morning of ticked-off tasks can't push the rest out of a small widget.
            .sortedWith(compareBy({ it.isCompleted }, { it.startTimeMinutes })).take(6).map { task ->
                val leave = estimates[TravelTargets.taskKey(task.id)]?.departureMillis
                    ?.takeIf { !task.isCompleted && it in now..(now + 10_800_000L) }
                val label = if (leave == null) time(task.startTimeMinutes)
                    else "Leave " + Dates.toLocalDateTime(leave).format(shortClock)
                Row(task.id, task.title, label, task.isCompleted, leave = leave != null)
            }
        return blocks + reminders.filter { item ->
            !item.isCompleted && item.dueAtMillis?.let { Dates.toLocalDateTime(it).toLocalDate() <= today } == true
        }.sortedBy { it.dueAtMillis }.take(6 - blocks.size).map {
            Row(it.id, it.title, if (it.isAllDay) "All day" else clock(requireNotNull(it.dueAtMillis)), reminder = true)
        }
    }

    private val shortClock = DateTimeFormatter.ofPattern("h:mm", Locale.US)
}
