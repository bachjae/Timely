package com.example

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.domain.travel.TravelTargets
import com.example.widget.WidgetRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRowsTest {
    private val date = "2026-12-19"
    private val now = Dates.toMillis(date, 540)
    private val task = TaskBlockEntity(id = 1L, title = "First", dateString = date,
        startTimeMinutes = 600, durationMinutes = 30)
    private val due = ReminderEntity(id = 1L, title = "Later", dueAtMillis = Dates.toMillis(date, 1380))

    @Test fun blocksThenOpenDueReminders() {
        val rows = WidgetRows.build(
            listOf(task.copy(id = 2L, title = "Second", startTimeMinutes = 750, isCompleted = true),
                task.copy(isBacklog = true), task.copy(dateString = "2026-12-18"), task),
            listOf(due, due.copy(isCompleted = true), due.copy(dueAtMillis = null),
                due.copy(dueAtMillis = Dates.toMillis("2026-12-20", 0)),
                due.copy(id = 2L, title = "Overdue", dueAtMillis = now - 86_400_000L)),
            emptyList(), now
        )
        assertEquals(listOf("First", "Second", "Overdue", "Later"), rows.map { it.title })
        assertFalse(rows.first().done)
        assertTrue(rows[1].done)
        assertTrue(rows[2].reminder)
    }

    @Test fun limitsCombinedRowsToSix() {
        val tasks = (1L..7L).map { task.copy(id = it) }
        assertEquals(6, WidgetRows.build(tasks, listOf(due), emptyList(), now).size)
        val rows = WidgetRows.build(tasks.take(5), listOf(due, due.copy(id = 2L)), emptyList(), now)
        assertEquals(6, rows.size)
        assertTrue(rows.last().reminder)
    }

    @Test fun leaveWindowIncludesExactlyThreeHours() {
        fun row(offset: Long): WidgetRows.Row {
            val estimate = DepartureEstimateEntity(
                targetKey = TravelTargets.taskKey(task.id), title = task.title, destinationName = "Work",
                destinationLatitude = 0.0, destinationLongitude = 0.0, travelMode = "DRIVING",
                arrivalMillis = now + 14_400_000L, departureMillis = now + offset, travelMinutes = 60,
                bufferMinutes = 0, rushHourApplied = false, isLive = false, computedAtMillis = now
            )
            return WidgetRows.build(listOf(task), emptyList(), listOf(estimate), now).single()
        }
        assertFalse(row(-1L).leave)
        assertTrue(row(0L).leave)
        assertEquals("Leave 12:00", row(10_800_000L).time)
        assertFalse(row(10_800_001L).leave)
    }
}
