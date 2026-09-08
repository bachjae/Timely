package com.example

import com.example.data.local.AppSettingsEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.local.sanitized
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CsvExportManager
import com.example.ui.schedule.VisibleHourRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression cover for the audit fixes: boundary handling in the slot finder, identity and dating
 * of split blocks, the delayed-event cascade, input normalisation, the derived hour range, and
 * CSV escaping.
 */
class SchedulerHardeningTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        date: String = "2026-09-04",
        start: Int = 540,
        duration: Int = 60,
        buffer: Int = 0,
        isBacklog: Boolean = false,
        isPinned: Boolean = false,
        isCompleted: Boolean = false,
        travel: Int = 0
    ) = TaskBlockEntity(
        id = id,
        title = title,
        dateString = date,
        startTimeMinutes = start,
        durationMinutes = duration,
        bufferMinutes = buffer,
        isBacklog = isBacklog,
        isPinned = isPinned,
        isCompleted = isCompleted,
        travelTimeMinutes = travel
    )

    // --- Slot finding across window boundaries ---

    @Test
    fun `an evening block does not consume the early-morning half of a night shift`() {
        // 22:00-23:00 block, working window 22:00 -> 06:00.
        val evening = task(id = 1, start = 1320, duration = 60)

        val slots = AutoSchedulerEngine.findAvailableSlots(listOf(evening), 1320, 360)
        val morning = slots.filter { it.start < 360 }

        assertTrue(
            "the 00:00-06:00 stretch should still be open, got $slots",
            morning.isNotEmpty()
        )
    }

    @Test
    fun `a block outside the window leaves the window untouched`() {
        // A 23:00 block cannot occupy any of a 09:00-17:00 working day.
        val lateBlock = task(id = 1, start = 1380, duration = 60)

        val slots = AutoSchedulerEngine.findAvailableSlots(listOf(lateBlock), 540, 1020)

        assertEquals(1, slots.size)
        assertEquals(540, slots.single().start)
        assertEquals(1020, slots.single().end)
    }

    @Test
    fun `slots never extend past the window they belong to`() {
        val overrun = task(id = 1, start = 960, duration = 240) // 16:00-20:00

        val slots = AutoSchedulerEngine.findAvailableSlots(listOf(overrun), 540, 1020)

        assertTrue("got $slots", slots.all { it.start >= 540 && it.end <= 1020 })
    }

    @Test
    fun `a corrupt negative duration cannot swallow the day`() {
        val corrupt = task(id = 1, start = 600, duration = -600)

        val slots = AutoSchedulerEngine.findAvailableSlots(listOf(corrupt), 540, 1020)

        assertTrue("the day should still have open time, got $slots", slots.isNotEmpty())
    }

    // --- Split blocks ---

    @Test
    fun `split halves are new rows, not copies sharing the original key`() {
        val long = task(id = 7, title = "Migration", duration = 300, isBacklog = true)
        val blocker = task(id = 1, start = 600, duration = 240) // squeezes the day

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-10",
            currentScheduled = listOf(blocker),
            backlogTasks = listOf(long),
            dayStartMinutes = 480,
            dayEndMinutes = 1200
        )

        val parts = result.filter { it.isSplitSubtask }
        if (parts.size == 2) {
            assertTrue("both halves reused id 7 and would overwrite each other",
                parts.all { it.id == 0L })
            assertNotEquals(parts[0].title, parts[1].title)
        }
    }

    @Test
    fun `a backlog block is stamped with the day it is scheduled onto`() {
        val stale = task(id = 3, date = "2026-01-01", isBacklog = true, duration = 45)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-10",
            currentScheduled = emptyList(),
            backlogTasks = listOf(stale)
        )

        val placed = result.single { it.id == 3L }
        assertFalse(placed.isBacklog)
        assertEquals("2026-09-10", placed.dateString)
    }

    // --- Delayed-event cascade ---

    @Test
    fun `a delayed block pushes the rest of the day apart, not onto one time`() {
        val delayed = task(id = 1, start = 540, duration = 60)   // 09:00-10:00
        val second = task(id = 2, start = 600, duration = 60)    // 10:00-11:00
        val third = task(id = 3, start = 660, duration = 60)     // 11:00-12:00

        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(
            delayedEventId = 1,
            extendedMinutes = 60,
            currentSchedule = listOf(delayed, second, third)
        )

        val starts = shifted.filter { !it.isBacklog }.map { it.startTimeMinutes }
        assertEquals("blocks were stacked on the same start time: $starts", starts.distinct(), starts)
        assertTrue(shifted.single { it.id == 2L }.startTimeMinutes >= 660)
        assertTrue(shifted.single { it.id == 3L }.startTimeMinutes >= 720)
    }

    @Test
    fun `a pinned block is not dragged along by a delay`() {
        val delayed = task(id = 1, start = 540, duration = 60)
        val pinned = task(id = 2, start = 600, duration = 60, isPinned = true)

        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(1, 60, listOf(delayed, pinned))

        assertEquals(600, shifted.single { it.id == 2L }.startTimeMinutes)
    }

    @Test
    fun `a zero-minute delay changes nothing`() {
        val schedule = listOf(task(id = 1, start = 540), task(id = 2, start = 660))

        assertEquals(schedule, AutoSchedulerEngine.shiftScheduleForDelayedEvent(1, 0, schedule))
    }

    // --- Defensive locks ---

    @Test
    fun `finished and unscheduled blocks are never defensively locked`() {
        val done = task(id = 1, start = 600, isCompleted = true)
        val parked = task(id = 2, start = 600, isBacklog = true)

        val evaluated = AutoSchedulerEngine.evaluateDefensiveLocks(listOf(done, parked), 570)

        assertTrue(evaluated.none { it.isDefensiveLocked })
    }

    // --- Input normalisation ---

    @Test
    fun `a zero duration becomes the shortest real block`() {
        assertEquals(5, task(duration = 0).sanitized().durationMinutes)
    }

    @Test
    fun `a start beyond midnight is pulled back inside the day`() {
        assertEquals(1439, task(start = 5000).sanitized().startTimeMinutes)
    }

    @Test
    fun `negative travel and buffer are floored at zero`() {
        val cleaned = task(travel = -30).copy(bufferMinutes = -10).sanitized()

        assertEquals(0, cleaned.travelTimeMinutes)
        assertEquals(0, cleaned.bufferMinutes)
    }

    @Test
    fun `a blank title does not produce a nameless block`() {
        assertEquals("Untitled block", task(title = "   ").sanitized().title)
    }

    @Test
    fun `an unbounded title is capped`() {
        assertEquals(200, task(title = "x".repeat(5_000)).sanitized().title.length)
    }

    // --- Visible hour range ---

    @Test
    fun `the visible range covers a block outside working hours`() {
        val settings = AppSettingsEntity(dayStartMinutes = 540, dayEndMinutes = 1020)
        val earlyGym = task(start = 330, duration = 60) // 05:30

        val range = VisibleHourRange.forDay(listOf(earlyGym), settings)

        assertTrue("05:30 block must be drawable, range was $range", 5 in range)
    }

    @Test
    fun `a late block extends the range rather than being hidden`() {
        val settings = AppSettingsEntity(dayStartMinutes = 540, dayEndMinutes = 1020)
        val lateBlock = task(start = 1380, duration = 30) // 23:00

        val range = VisibleHourRange.forDay(listOf(lateBlock), settings)

        assertTrue("23:00 block must be drawable, range was $range", 23 in range)
    }

    @Test
    fun `an empty day still shows a usable span`() {
        val settings = AppSettingsEntity(dayStartMinutes = 540, dayEndMinutes = 600)

        val range = VisibleHourRange.forDay(emptyList(), settings)

        assertTrue("range was $range", range.last - range.first + 1 >= 6)
    }

    @Test
    fun `an overnight window is drawable`() {
        val settings = AppSettingsEntity(dayStartMinutes = 1320, dayEndMinutes = 360)
        val nightBlock = task(start = 1380, duration = 60)

        val range = VisibleHourRange.forDay(listOf(nightBlock), settings)

        assertTrue(23 in range)
        assertTrue(range.first >= 0 && range.last <= 23)
    }

    // --- Habits ---

    @Test
    fun `a habit is not skipped because an unrelated block shares a word`() {
        val habit = HabitEntity(
            title = "Read",
            category = "Home",
            targetDurationMinutes = 30,
            preferredWindowStart = 1200,
            preferredWindowEnd = 1380
        )
        val unrelated = task(id = 1, title = "Read the migration spec", start = 540)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-10",
            currentScheduled = listOf(unrelated),
            backlogTasks = emptyList(),
            habits = listOf(habit)
        )

        assertTrue(
            "the habit was treated as already scheduled",
            result.any { it.title == "Read" }
        )
    }

    // --- CSV export ---

    @Test
    fun `a title that looks like a formula is neutralised`() {
        val csv = CsvExportManager.generateProductivityCsv(
            listOf(task(title = "=HYPERLINK(\"http://x\",\"click\")")),
            emptyList()
        )

        assertFalse("a raw =formula survived into the export", csv.contains("\"=HYPERLINK"))
        assertTrue(csv.contains("\"'=HYPERLINK"))
    }

    @Test
    fun `a multi-line title cannot break the row structure`() {
        val csv = CsvExportManager.generateProductivityCsv(
            listOf(task(title = "Line one\nLine two")),
            emptyList()
        )

        assertFalse(csv.contains("Line one\nLine two"))
        assertTrue(csv.contains("Line one Line two"))
    }
}
