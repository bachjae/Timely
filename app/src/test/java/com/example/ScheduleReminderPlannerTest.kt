package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.notifications.ScheduleReminderPlanner
import com.example.domain.notifications.ScheduleReminderPlanner.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleReminderPlannerTest {

    private fun task(
        id: Long = 1,
        startTimeMinutes: Int = 600,
        isCompleted: Boolean = false,
        isBacklog: Boolean = false,
        travelTimeMinutes: Int = 0,
        leaveAlertMinutes: Int = 10
    ) = TaskBlockEntity(
        id = id,
        title = "Block $id",
        dateString = "2026-09-03",
        startTimeMinutes = startTimeMinutes,
        durationMinutes = 60,
        isCompleted = isCompleted,
        isBacklog = isBacklog,
        travelTimeMinutes = travelTimeMinutes,
        leaveAlertMinutes = leaveAlertMinutes
    )

    @Test
    fun `fires a starting-soon reminder inside the lead window`() {
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(task(startTimeMinutes = 600)),
            nowMinutes = 592,
            leadMinutes = 10,
            alreadyNotified = emptySet()
        )

        assertEquals(1, due.size)
        assertEquals(Kind.STARTING_SOON, due.first().kind)
        assertEquals(8, due.first().minutesUntil)
    }

    @Test
    fun `does not fire before the widened wake window opens`() {
        // Lead 10 + 15 min cadence slack means the window opens at 575; 560 is still too early.
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(task(startTimeMinutes = 600)),
            nowMinutes = 560,
            leadMinutes = 10,
            alreadyNotified = emptySet()
        )

        assertTrue(due.isEmpty())
    }

    @Test
    fun `a lead time that falls between wake-ups still fires on the next one`() {
        // The worker can only run every 15 min. A 5-minute lead would be missed by an exact-match
        // rule if the wake lands at :00 for a block at :10 -- the widened window catches it.
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(task(startTimeMinutes = 610)),
            nowMinutes = 600,
            leadMinutes = 5,
            alreadyNotified = emptySet()
        )

        assertEquals(listOf(Kind.STARTING_SOON), due.map { it.kind })
    }

    @Test
    fun `does not fire once the block has already started`() {
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(task(startTimeMinutes = 600)),
            nowMinutes = 600,
            leadMinutes = 10,
            alreadyNotified = emptySet()
        )

        assertTrue(due.none { it.kind == Kind.STARTING_SOON })
    }

    @Test
    fun `skips completed and backlog blocks`() {
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(
                task(id = 1, isCompleted = true),
                task(id = 2, isBacklog = true)
            ),
            nowMinutes = 592,
            leadMinutes = 10,
            alreadyNotified = emptySet()
        )

        assertTrue(due.isEmpty())
    }

    @Test
    fun `fires a leave-now reminder ahead of the travel departure`() {
        // Starts 600, 30 min travel => leave at 570, alert 10 min earlier => window opens at 545.
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(task(startTimeMinutes = 600, travelTimeMinutes = 30)),
            nowMinutes = 562,
            leadMinutes = 10,
            alreadyNotified = emptySet()
        )

        assertEquals(listOf(Kind.LEAVE_NOW), due.map { it.kind })
        assertEquals(8, due.first().minutesUntil)
    }

    @Test
    fun `never repeats a reminder that already fired`() {
        val tasks = listOf(task(startTimeMinutes = 600))
        val first = ScheduleReminderPlanner.dueReminders(tasks, 592, 10, emptySet())
        assertEquals(1, first.size)

        val second = ScheduleReminderPlanner.dueReminders(
            tasks = tasks,
            nowMinutes = 595,
            leadMinutes = 10,
            alreadyNotified = setOf(first.first().dedupeKey)
        )

        assertTrue(second.isEmpty())
    }

    @Test
    fun `dedupe key is scoped to the date so tomorrow's copy still fires`() {
        val today = task(startTimeMinutes = 600)
        val tomorrow = today.copy(dateString = "2026-09-04")

        val todayKey = ScheduleReminderPlanner
            .dueReminders(listOf(today), 592, 10, emptySet()).first().dedupeKey
        val tomorrowDue = ScheduleReminderPlanner
            .dueReminders(listOf(tomorrow), 592, 10, setOf(todayKey))

        assertEquals(1, tomorrowDue.size)
    }

    @Test
    fun `soonest reminder comes first`() {
        val due = ScheduleReminderPlanner.dueReminders(
            tasks = listOf(
                task(id = 1, startTimeMinutes = 600),
                task(id = 2, startTimeMinutes = 594)
            ),
            nowMinutes = 592,
            leadMinutes = 10,
            alreadyNotified = emptySet()
        )

        assertEquals(listOf(2L, 1L), due.map { it.task.id })
    }
}
