package com.example

import com.example.data.local.AppSettingsEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.ActivityMatcher
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.gamification.SeedEconomy
import com.example.domain.schedule.DayHours
import com.example.domain.schedule.PastDayReconciler
import com.example.domain.schedule.WeeklyHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cover for the defects found in real use on a device: the seed economy paying per tap, the
 * scheduler moving blocks the user had locked and re-placing them into hours that had passed,
 * habits duplicating events already on the calendar, and a working week that assumed everyone
 * works all seven days.
 */
class DefectRegressionTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        category: String = "Work",
        date: String = "2026-09-04",
        start: Int = 540,
        duration: Int = 60,
        isBacklog: Boolean = false,
        isPinned: Boolean = false,
        isCompleted: Boolean = false,
        isDefensiveLocked: Boolean = false,
        hasFixedTime: Boolean = true
    ) = TaskBlockEntity(
        id = id,
        title = title,
        category = category,
        dateString = date,
        startTimeMinutes = start,
        durationMinutes = duration,
        bufferMinutes = 0,
        isBacklog = isBacklog,
        isPinned = isPinned,
        isCompleted = isCompleted,
        isDefensiveLocked = isDefensiveLocked,
        hasFixedTime = hasFixedTime
    )

    // --- A locked block stays put (defect 6) ---

    @Test
    fun `a hard-locked block is not moved by auto-schedule`() {
        val locked = task(id = 1, title = "Dentist", start = 600, isDefensiveLocked = true)
        val filler = task(id = 2, title = "Admin", start = 660, duration = 120, isBacklog = true)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = listOf(locked),
            backlogTasks = listOf(filler)
        )

        assertEquals(600, result.single { it.id == 1L }.startTimeMinutes)
    }

    @Test
    fun `work already finished is not reshuffled into the future`() {
        val done = task(id = 1, title = "Morning run", start = 420, isCompleted = true)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = listOf(done),
            backlogTasks = emptyList()
        )

        assertEquals(420, result.single { it.id == 1L }.startTimeMinutes)
    }

    // --- Nothing is scheduled into an hour that has gone (defect 17) ---

    @Test
    fun `a missed morning block is re-placed later, never back into the morning`() {
        // It is 12:30. A 07:00 workout was never done and is flexible.
        val missed = task(id = 1, title = "Workout", start = 420, duration = 45)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = listOf(missed),
            backlogTasks = emptyList(),
            dayStartMinutes = 480,
            dayEndMinutes = 1290,
            earliestStartMinutes = 750
        )

        val placed = result.single { it.title == "Workout" }
        assertTrue(
            "re-placed at ${placed.startTimeMinutes}, which is in the past",
            placed.isBacklog || placed.startTimeMinutes >= 750
        )
    }

    @Test
    fun `a slot half spent still offers the half that remains`() {
        val slots = AutoSchedulerEngine.findAvailableSlots(
            emptyList(), dayStartMinutes = 480, dayEndMinutes = 1290, earliestStart = 750
        )

        assertEquals(1, slots.size)
        assertEquals(750, slots.single().start)
        assertEquals(1290, slots.single().end)
    }

    @Test
    fun `a day already over offers nothing`() {
        val slots = AutoSchedulerEngine.findAvailableSlots(
            emptyList(), dayStartMinutes = 480, dayEndMinutes = 1020, earliestStart = 1100
        )

        assertTrue("got $slots", slots.isEmpty())
    }

    // --- Gym and Workout are the same thing (defect 14) ---

    @Test
    fun `a workout habit is not added to a day that already has the gym on it`() {
        val gym = task(id = 1, title = "Gym", start = 1080, duration = 60)
        val habit = HabitEntity(
            title = "Workout",
            category = "Exercise",
            targetDurationMinutes = 45,
            preferredWindowStart = 960,
            preferredWindowEnd = 1200
        )

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = listOf(gym),
            backlogTasks = emptyList(),
            habits = listOf(habit)
        )

        assertEquals("a second exercise block was invented", 1, result.count { !it.isBacklog })
    }

    @Test
    fun `everyday synonyms collapse to the same activity`() {
        assertTrue(ActivityMatcher.sameActivity("Gym", "Workout"))
        assertTrue(ActivityMatcher.sameActivity("Morning run", "Jog"))
        assertTrue(ActivityMatcher.sameActivity("Reading", "Read"))
        assertTrue(ActivityMatcher.sameActivity("Work out", "gym session"))
    }

    @Test
    fun `unrelated blocks are left alone`() {
        assertFalse(ActivityMatcher.sameActivity("Review Q3", "Q3 planning"))
        assertFalse(ActivityMatcher.sameActivity("Gym", "Dentist"))
        assertFalse(ActivityMatcher.sameActivity("Team lunch", "Team retro"))
    }

    @Test
    fun `a blank title is not the same activity as another blank one`() {
        assertFalse(ActivityMatcher.sameActivity("   ", ""))
        assertFalse(ActivityMatcher.sameActivity("the", "a"))
    }

    @Test
    fun `two gym sessions on the same day at different times are both real`() {
        val morning = task(id = 1, title = "Gym", start = 420, duration = 60)
        val evening = task(id = 2, title = "Workout", start = 1080, duration = 60)

        assertFalse(ActivityMatcher.isDuplicateOf(evening, morning))
    }

    @Test
    fun `the same meeting from two calendars is one meeting`() {
        val fromWork = task(id = 1, title = "Sprint standup", start = 540, duration = 15)
        val fromPersonal = task(id = 2, title = "Sprint standup", start = 540, duration = 15)

        assertTrue(ActivityMatcher.isDuplicateOf(fromPersonal, fromWork))
    }

    // --- The working week (defect 15) ---

    @Test
    fun `an unset week keeps the same hours every day`() {
        val settings = AppSettingsEntity(dayStartMinutes = 540, dayEndMinutes = 1020)

        val week = WeeklyHours.parse(settings)

        assertEquals(7, week.size)
        assertTrue(week.values.none { it.isDayOff })
        assertTrue(week.values.all { it.start == 540 && it.end == 1020 })
    }

    @Test
    fun `a day off survives a round trip through storage`() {
        val settings = AppSettingsEntity(dayStartMinutes = 540, dayEndMinutes = 1020)
        val edited = WeeklyHours.parse(settings) + ("SAT" to DayHours.Off(540, 1020))

        val reparsed = WeeklyHours.parse(settings.copy(weeklyHoursCsv = WeeklyHours.format(edited)))

        assertTrue(reparsed.getValue("SAT").isDayOff)
        assertFalse(reparsed.getValue("MON").isDayOff)
    }

    @Test
    fun `each day can keep its own hours`() {
        val settings = AppSettingsEntity(dayStartMinutes = 540, dayEndMinutes = 1020)
        val edited = WeeklyHours.parse(settings) + ("TUE" to DayHours.Working(360, 840))

        val reparsed = WeeklyHours.parse(settings.copy(weeklyHoursCsv = WeeklyHours.format(edited)))

        assertEquals(360, reparsed.getValue("TUE").start)
        assertEquals(540, reparsed.getValue("WED").start)
    }

    @Test
    fun `a day off still takes personal blocks but no work`() {
        val work = task(id = 1, title = "Quarterly review", category = "Work", start = 600, isBacklog = true)
        val gym = task(id = 2, title = "Gym", category = "Exercise", start = 600, isBacklog = true)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-05",
            currentScheduled = emptyList(),
            backlogTasks = listOf(work, gym),
            dayOff = true
        )

        assertTrue("the gym block should still be placed", result.any { it.id == 2L && !it.isBacklog })
        assertTrue("work was scheduled on a day off", result.none { it.id == 1L && !it.isBacklog })
    }

    @Test
    fun `a malformed hours string falls back rather than throwing`() {
        val settings = AppSettingsEntity(
            dayStartMinutes = 540,
            dayEndMinutes = 1020,
            weeklyHoursCsv = "MON=nonsense;;XYZ=1-2;TUE="
        )

        val week = WeeklyHours.parse(settings)

        assertEquals(7, week.size)
        assertEquals(540, week.getValue("MON").start)
    }

    @Test
    fun `weekday keys are derived from the date`() {
        // 2026-09-04 is a Friday; 2026-09-05 a Saturday.
        assertEquals("FRI", WeeklyHours.dayKeyFor("2026-09-04"))
        assertEquals("SAT", WeeklyHours.dayKeyFor("2026-09-05"))
        assertNull(WeeklyHours.dayKeyFor("not-a-date"))
    }

    // --- Days that have finished (defect 19) ---

    @Test
    fun `an unticked block on a day that has passed is settled`() {
        val yesterday = task(id = 1, date = "2026-09-03")

        val settled = PastDayReconciler.settle(listOf(yesterday), "2026-09-04")

        assertEquals(1, settled.size)
        assertTrue(settled.single().isCompleted)
    }

    @Test
    fun `settling logs no minutes, so it cannot inflate the analytics`() {
        val yesterday = task(id = 1, date = "2026-09-03", duration = 120)

        assertEquals(0, PastDayReconciler.settle(listOf(yesterday), "2026-09-04").single().actualMinutesSpent)
    }

    @Test
    fun `today and the future are left alone`() {
        val today = task(id = 1, date = "2026-09-04")
        val tomorrow = task(id = 2, date = "2026-09-05")

        assertTrue(PastDayReconciler.settle(listOf(today, tomorrow), "2026-09-04").isEmpty())
    }

    @Test
    fun `an unscheduled task has no day to have passed`() {
        val parked = task(id = 1, date = "2026-01-01", isBacklog = true)

        assertTrue(PastDayReconciler.settle(listOf(parked), "2026-09-04").isEmpty())
    }

    // --- The seed economy (defects 1 and 20) ---

    @Test
    fun `auto-scheduling the same day twice names one event`() {
        assertEquals(
            SeedEconomy.dayAutoScheduled("2026-09-04"),
            SeedEconomy.dayAutoScheduled("2026-09-04")
        )
        assertNotEquals(
            SeedEconomy.dayAutoScheduled("2026-09-04"),
            SeedEconomy.dayAutoScheduled("2026-09-05")
        )
    }

    @Test
    fun `completing the same task twice names one event`() {
        assertEquals(SeedEconomy.taskCompleted(42), SeedEconomy.taskCompleted(42))
        assertNotEquals(SeedEconomy.taskCompleted(42), SeedEconomy.taskCompleted(43))
    }

    @Test
    fun `pushing a task to two different days is two decisions`() {
        assertNotEquals(
            SeedEconomy.taskRescheduled(7, "2026-09-05"),
            SeedEconomy.taskRescheduled(7, "2026-09-06")
        )
    }

    // --- A block with no chosen time (defect 7) ---

    @Test
    fun `a block with no chosen time is placed somewhere that works`() {
        val meeting = task(id = 1, title = "Standup", start = 540, duration = 30, isPinned = true)
        val flexible = task(id = 2, title = "Write the brief", duration = 60, hasFixedTime = false)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = listOf(meeting, flexible),
            backlogTasks = emptyList()
        )

        val placed = result.single { it.id == 2L }
        assertFalse("it should have found a slot", placed.isBacklog)
        assertTrue(
            "it was placed on top of the standup",
            placed.startTimeMinutes >= 570 || placed.startTimeMinutes + placed.durationMinutes <= 540
        )
    }

    @Test
    fun `a block the user timed keeps priority over one Timely places`() {
        val chosen = task(id = 1, title = "Client call", start = 600, duration = 60, hasFixedTime = true)
        val flexible = task(id = 2, title = "Inbox", start = 600, duration = 60, hasFixedTime = false)

        val result = AutoSchedulerEngine.autoScheduleDay(
            dateString = "2026-09-04",
            currentScheduled = listOf(chosen, flexible),
            backlogTasks = emptyList()
        )

        assertEquals(600, result.single { it.id == 1L }.startTimeMinutes)
        assertNotEquals(600, result.single { it.id == 2L }.startTimeMinutes)
    }
}
