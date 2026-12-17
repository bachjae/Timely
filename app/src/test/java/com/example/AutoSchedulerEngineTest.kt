package com.example

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CsvExportManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSchedulerEngineTest {

    @Test
    fun testAutoScheduleDayCircadianPlacement() {
        val testDate = "2026-08-20"

        val backlogTasks = listOf(
            TaskBlockEntity(
                id = 1,
                title = "Deep Architecture Spec",
                category = "Deep Work",
                energyLevel = "HIGH_DEEP",
                startTimeMinutes = 0,
                durationMinutes = 90,
                isBacklog = true,
                dateString = testDate
            ),
            TaskBlockEntity(
                id = 2,
                title = "Team Standup",
                category = "Work",
                energyLevel = "MEDIUM_COLLAB",
                startTimeMinutes = 0,
                durationMinutes = 30,
                isBacklog = true,
                dateString = testDate
            )
        )

        val scheduled = AutoSchedulerEngine.autoScheduleDay(
            dateString = testDate,
            currentScheduled = emptyList(),
            backlogTasks = backlogTasks,
            habits = emptyList(),
            allowSplitting = false
        )

        assertEquals(2, scheduled.size)
        val deepTask = scheduled.find { it.energyLevel == "HIGH_DEEP" }
        assertTrue(deepTask != null)
        assertTrue("Expected deep task in morning hours, got ${deepTask?.startTimeMinutes}", deepTask!!.startTimeMinutes >= 480)
        assertFalse(deepTask.isBacklog)
    }

    @Test
    fun testMeetingRanLongScheduleShift() {
        val testDate = "2026-08-20"
        val initialSchedule = listOf(
            TaskBlockEntity(
                id = 10,
                title = "Client Sync",
                dateString = testDate,
                startTimeMinutes = 600, // 10:00 AM
                durationMinutes = 60,   // Ends 11:00 AM (660 min)
                bufferMinutes = 10
            ),
            TaskBlockEntity(
                id = 11,
                title = "Code Review",
                dateString = testDate,
                startTimeMinutes = 670, // 11:10 AM
                durationMinutes = 45,
                isPinned = false
            ),
            TaskBlockEntity(
                id = 12,
                title = "Pinned Doctor Appointment",
                dateString = testDate,
                startTimeMinutes = 840, // 2:00 PM
                durationMinutes = 30,
                isPinned = true
            )
        )

        // Shift client sync by +30 minutes
        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(10L, 30, initialSchedule)

        val delayedTask = shifted.find { it.id == 10L }
        val codeReview = shifted.find { it.id == 11L }
        val pinnedAppt = shifted.find { it.id == 12L }

        assertEquals(90, delayedTask?.durationMinutes) // 60 + 30
        assertTrue("Subsequent unpinned task should shift after 11:30 AM (700 min)", codeReview!!.startTimeMinutes >= 700)
        assertEquals(840, pinnedAppt?.startTimeMinutes) // Pinned task remains intact
    }

    @Test
    fun testCsvExportFormat() {
        val tasks = listOf(
            TaskBlockEntity(
                id = 1,
                title = "Sprint Planning",
                category = "Work",
                dateString = "2026-08-20",
                startTimeMinutes = 540,
                durationMinutes = 60,
                actualMinutesSpent = 60,
                energyLevel = "MEDIUM_COLLAB",
                isCompleted = true
            )
        )

        val habits = listOf(
            HabitEntity(
                id = 1,
                title = "Morning Meditation",
                category = "Health",
                currentStreak = 7,
                frequencyPerWeek = 7,
                targetDurationMinutes = 15
            )
        )

        val csv = CsvExportManager.generateProductivityCsv(tasks, habits)

        assertTrue(csv.contains("--- SCHEDULED TIME BLOCKS & TASKS"))
        assertTrue(csv.contains("Sprint Planning"))
        assertTrue(csv.contains("--- HABIT TRACKING & STREAKS ---"))
        assertTrue(csv.contains("Morning Meditation"))
    }

    @Test
    fun splitPartsAreSeparateRowsThatKeepTheWholeDuration() {
        val date = "2026-08-20"
        val meeting = TaskBlockEntity(id = 1, title = "Meeting", dateString = date, startTimeMinutes = 600,
            durationMinutes = 40, isPinned = true, isMeeting = true)
        val long = TaskBlockEntity(id = 7, title = "Thesis", dateString = date, startTimeMinutes = 0, durationMinutes = 180, isBacklog = true)
        val result = AutoSchedulerEngine.autoScheduleDay(date, listOf(meeting), listOf(long),
            allowSplitting = true, dayStartMinutes = 480, dayEndMinutes = 780)
        val parts = result.filter { it.title.startsWith("Thesis") }
        assertEquals(2, parts.size)
        assertEquals(parts.size, parts.map { it.id }.distinct().size)
        assertTrue(parts.any { it.id == 7L })
        assertEquals(180, parts.sumOf { it.durationMinutes })
    }

    @Test
    fun `a block after working hours leaves the day free`() {
        val dinner = TaskBlockEntity(id = 1, title = "Dinner", dateString = "2026-01-08", startTimeMinutes = 1140, durationMinutes = 60, isPinned = true)
        val slots = AutoSchedulerEngine.findAvailableSlots(listOf(dinner), 480, 1020)
        assertEquals(listOf(480 to 1020), slots.map { it.start to it.end })
        val work = TaskBlockEntity(id = 2, title = "Report", dateString = "2026-01-08", startTimeMinutes = 0, durationMinutes = 60, isBacklog = true)
        val result = AutoSchedulerEngine.autoScheduleDay("2026-01-08", listOf(dinner), listOf(work), dayStartMinutes = 480, dayEndMinutes = 1020)
        assertFalse(result.first { it.id == 2L }.isBacklog)
    }

    @Test
    fun `an overnight window never plans into time already gone`() {
        val work = TaskBlockEntity(id = 2, title = "Shift notes", dateString = "2026-01-08", startTimeMinutes = 0, durationMinutes = 180, isBacklog = true)
        // At noon with 22:00-06:00 hours, only 22:00-24:00 is left today: three hours don't fit.
        val result = AutoSchedulerEngine.autoScheduleDay("2026-01-08", emptyList(), listOf(work), dayStartMinutes = 1320, dayEndMinutes = 360, notBeforeMinutes = 720)
        assertTrue(result.first { it.id == 2L }.isBacklog || result.none { !it.isBacklog && it.startTimeMinutes < 720 })
        assertTrue(result.filter { !it.isBacklog }.all { it.startTimeMinutes >= 720 })
    }
}
