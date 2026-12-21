package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertFalse
import kotlinx.coroutines.test.runTest
import com.example.domain.schedule.WorkHours
import com.example.domain.ai.TextGenerator
import com.example.domain.ai.PlanVerifier
import com.example.domain.ai.PlanSlot
import com.example.domain.ai.AiPrompts
import com.example.domain.ai.AiAssistant
import com.example.data.local.HabitEntity

class WorkHoursScheduleTest {

    private val date = "2026-12-23"

    private fun block(
        id: Long, start: Int = 0, dur: Int = 60, backlog: Boolean = false, category: String = "Work",
        day: String = date, title: String = "t$id", travel: Int = 0, location: String = "",
        pref: String = "ANY", energy: String = "MEDIUM_COLLAB"
    ) = TaskBlockEntity(
        id = id, title = title, category = category, dateString = day, startTimeMinutes = start,
        durationMinutes = dur, isBacklog = backlog, travelTimeMinutes = travel, location = location,
        timeOfDayPreference = pref, energyLevel = energy
    )

    // ---- the six suspected engine bugs ----

    @Test fun `bug a - nothing is placed before now`() {
        val out = AutoSchedulerEngine.autoScheduleDay(
            date, emptyList(), listOf(block(1, backlog = true)),
            dayStartMinutes = 390, dayEndMinutes = 1320, earliestMinutes = 900
        )
        assertTrue("placed at ${out.single().startTimeMinutes}", out.single().startTimeMinutes >= 900)
    }

    @Test fun `bug b - a placed backlog block moves to the planned date`() {
        val out = AutoSchedulerEngine.autoScheduleDay(date, emptyList(), listOf(block(1, backlog = true, day = "2026-12-01")))
        assertEquals(date, out.single().dateString)
    }

    @Test fun `bug c - completed and imported blocks never move`() {
        val done = block(1, start = 1200).copy(isCompleted = true)
        val imported = block(2, start = 1100).copy(calendarSource = "ICS_IMPORT")
        val out = AutoSchedulerEngine.autoScheduleDay(date, listOf(done, imported), emptyList())
        assertEquals(1200, out.first { it.id == 1L }.startTimeMinutes)
        assertEquals(1100, out.first { it.id == 2L }.startTimeMinutes)
    }

    @Test fun `bug d - split halves do not share an id`() {
        val meeting = block(9, start = 660, dur = 60).copy(isMeeting = true)
        val out = AutoSchedulerEngine.autoScheduleDay(
            date, listOf(meeting), listOf(block(1, dur = 300, backlog = true)),
            dayStartMinutes = 480, dayEndMinutes = 900
        )
        val parts = out.filter { it.title.startsWith("t1") }
        assertEquals(2, parts.size)
        assertEquals(listOf(0L, 1L), parts.map { it.id }.sorted())
        assertEquals(1L, parts.first { it.id == 0L }.parentTaskId)
    }

    @Test fun `bug e - time of day preference is obeyed`() {
        val out = AutoSchedulerEngine.autoScheduleDay(
            date, emptyList(), listOf(block(1, backlog = true, pref = "EVENING", energy = "HIGH_DEEP"))
        )
        assertTrue("placed at ${out.single().startTimeMinutes}", out.single().startTimeMinutes >= 1020)
    }

    @Test fun `bug f - travel never pushes a block past midnight or onto the next one`() {
        val pastMidnight = AutoSchedulerEngine.insertTravelBuffers(
            listOf(
                block(1, start = 1320, dur = 60, location = "A"),
                block(2, start = 1380, dur = 60, location = "B", travel = 30)
            )
        )
        assertEquals(1380, pastMidnight.first { it.id == 2L }.startTimeMinutes)

        val onNext = AutoSchedulerEngine.insertTravelBuffers(
            listOf(
                block(1, start = 540, dur = 60, location = "A"),
                block(2, start = 610, dur = 30, location = "B", travel = 30),
                block(3, start = 660, dur = 60).copy(isPinned = true)
            )
        )
        assertEquals(610, onNext.first { it.id == 2L }.startTimeMinutes)
    }

    // ---- the user's week: day 6:30-22:00, work 9-17 Monday to Friday ----

    private val saturday = "2026-12-26"
    private val week = WorkHours(540, 1020, setOf(1, 2, 3, 4, 5))
    private val gym = HabitEntity(
        title = "Meditate", category = "Health", targetDurationMinutes = 30,
        preferredWindowStart = 600, preferredWindowEnd = 660
    )

    private fun plan(
        on: String, backlog: List<TaskBlockEntity>, current: List<TaskBlockEntity> = emptyList(),
        habits: List<HabitEntity> = emptyList(), earliest: Int = 390
    ) = AutoSchedulerEngine.autoScheduleDay(
        on, current, backlog, habits, dayStartMinutes = 390, dayEndMinutes = 1320,
        workHours = week, earliestMinutes = earliest
    )

    private fun mixed(on: String) = listOf(
        block(1, backlog = true, category = "Deep Work", energy = "HIGH_DEEP", dur = 120, day = on),
        block(2, backlog = true, category = "Work", dur = 60, day = on),
        block(3, backlog = true, category = "Exercise", energy = "EVENING_ROUTINE", dur = 45, day = on),
        block(4, backlog = true, category = "Home", energy = "LOW_SHALLOW", dur = 60, day = on),
        block(5, backlog = true, category = "Essential", energy = "LOW_SHALLOW", dur = 30, day = on, pref = "MORNING"),
        block(6, backlog = true, category = "Relationship", energy = "EVENING_ROUTINE", dur = 90, day = on)
    )

    private val TaskBlockEntity.end get() = startTimeMinutes + durationMinutes
    private val TaskBlockEntity.inWork get() = startTimeMinutes >= 540 && end <= 1020
    private val TaskBlockEntity.outsideWork get() = end <= 540 || startTimeMinutes >= 1020

    private fun assertNoOverlap(blocks: List<TaskBlockEntity>) {
        val placed = blocks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        placed.zipWithNext().forEach { (a, b) -> assertTrue("$a overlaps $b", a.end <= b.startTimeMinutes) }
        placed.forEach { assertTrue("outside the day: $it", it.startTimeMinutes >= 390 && it.end <= 1320) }
    }

    @Test fun `wednesday keeps work at work and life around it`() {
        val out = plan(date, mixed(date), habits = listOf(gym))
        assertEquals(7, out.size)
        assertTrue(out.none { it.isBacklog })
        assertNoOverlap(out)
        out.forEach {
            if (WorkHours.isWorkCategory(it.category)) assertTrue("$it", it.inWork)
            else assertTrue("$it", it.outsideWork)
        }
        // The habit's 10:00 window is work time, so it goes elsewhere.
        assertTrue(out.single { it.title == "Meditate" }.outsideWork)
        assertTrue(out.single { it.id == 5L }.startTimeMinutes < 720)
    }

    @Test fun `saturday may use the whole day`() {
        val out = plan(saturday, mixed(saturday), habits = listOf(gym))
        assertEquals(7, out.size)
        assertTrue(out.none { it.isBacklog })
        assertNoOverlap(out)
        // With nothing else to place, the habit takes its own window, work hours or not.
        assertEquals(600, plan(saturday, emptyList(), habits = listOf(gym)).single().startTimeMinutes)
        assertTrue("an errand may sit mid-day on a day off", out.any { !WorkHours.isWorkCategory(it.category) && it.inWork && it.id != 0L })
    }

    @Test fun `personal blocks use free work time only when nothing else is left`() {
        // 390-540 and 1020-1320 are full.
        val busy = listOf(
            block(20, start = 390, dur = 140, category = "Home").copy(isPinned = true),
            block(21, start = 1020, dur = 300, category = "Home").copy(isPinned = true)
        )
        val out = plan(date, listOf(block(1, backlog = true, category = "Exercise"), block(2, backlog = true, dur = 420)), busy)
        val exercise = out.single { it.id == 1L }
        val work = out.single { it.id == 2L }
        assertFalse(exercise.isBacklog)
        assertFalse(work.isBacklog)
        assertTrue("work was placed first: $work", work.inWork)
        assertTrue("fallback into free work time: $exercise", exercise.inWork)
    }

    @Test fun `habits never enter work time and work never leaves it`() {
        val busy = listOf(
            block(20, start = 390, dur = 140, category = "Home").copy(isPinned = true),
            block(21, start = 1020, dur = 300, category = "Home").copy(isPinned = true)
        )
        val out = plan(date, emptyList(), busy, listOf(gym))
        assertTrue(out.none { it.title == "Meditate" })

        val tooMuch = plan(
            date,
            listOf(block(1, backlog = true, dur = 480, day = "2026-12-01"), block(2, backlog = true, dur = 100, day = "2026-12-01")),
            habits = listOf(gym)
        )
        val left = tooMuch.single { it.isBacklog }
        assertEquals(2L, left.id)
        assertEquals("2026-12-01", left.dateString)
        assertNoOverlap(tooMuch)
    }

    @Test fun `a habit already on the schedule but now inside work is moved out`() {
        val row = block(7, start = 600, dur = 30, category = "Health", title = "Meditate")
        val out = plan(date, emptyList(), listOf(row), listOf(gym))
        assertTrue(out.single().outsideWork)
        assertEquals(7L, out.single().id)
    }

    @Test fun `a done habit is not planned again`() {
        assertTrue(plan(date, emptyList(), habits = listOf(gym.copy(completedDatesCsv = "2026-12-22,$date"))).isEmpty())
    }

    @Test fun `planning at three in the afternoon leaves the morning and the running block alone`() {
        val running = block(30, start = 870, dur = 60)
        val out = plan(date, mixed(date), listOf(running), listOf(gym), earliest = 900)
        assertEquals(870, out.single { it.id == 30L }.startTimeMinutes)
        out.filter { !it.isBacklog && it.id != 30L }.forEach { assertTrue("$it", it.startTimeMinutes >= 900) }
        assertEquals(8, out.size)
    }

    @Test fun `split parts stay inside work hours or the block stays whole`() {
        val meeting = block(9, start = 720, dur = 60).copy(isMeeting = true)
        val split = plan(date, listOf(block(1, backlog = true, dur = 360)), listOf(meeting))
        val parts = split.filter { it.title.startsWith("t1 ") }
        assertEquals(2, parts.size)
        assertEquals(360, parts.sumOf { it.durationMinutes })
        parts.forEach { assertTrue("$it", it.inWork && it.durationMinutes >= 30) }

        val whole = plan(date, listOf(block(1, backlog = true, dur = 600)), listOf(meeting))
        val kept = whole.single { it.id == 1L }
        assertTrue(kept.isBacklog)
        assertEquals("t1", kept.title)
        assertEquals(2, whole.size)
    }

    @Test fun `an all day import takes no time and comes back unchanged`() {
        val holiday = block(40, start = 0, dur = 1440).copy(calendarSource = "ICS_IMPORT")
        val out = plan(date, listOf(block(1, backlog = true)), listOf(holiday))
        assertFalse(out.single { it.id == 1L }.isBacklog)
        assertEquals(holiday, out.single { it.id == 40L })
        assertEquals(listOf(390), AutoSchedulerEngine.findAvailableSlots(listOf(holiday), 390, 1320).map { it.start })
    }

    @Test fun `a completed backlog row is never placed`() {
        val done = block(1, backlog = true, day = "2026-12-01").copy(isCompleted = true)
        assertEquals(done, plan(date, listOf(done)).single())
    }

    @Test fun `a fixed block after the day ends does not swallow the evening`() {
        val late = block(50, start = 1380, dur = 30).copy(isPinned = true)
        val slots = AutoSchedulerEngine.findAvailableSlots(listOf(late), 390, 1320)
        assertEquals(listOf(AutoSchedulerEngine.TimeSlot(390, 1320)), slots)
    }

    @Test fun `an overnight day and a night shift do not crash`() {
        val night = WorkHours(1380, 300, setOf(1, 2, 3, 4, 5))
        val out = AutoSchedulerEngine.autoScheduleDay(
            date, emptyList(),
            listOf(block(1, backlog = true), block(2, backlog = true, category = "Home")),
            listOf(gym), dayStartMinutes = 1320, dayEndMinutes = 420, workHours = night
        )
        val work = out.single { it.id == 1L }
        assertTrue("$work", work.startTimeMinutes >= 1380 || work.end <= 300)
        val home = out.single { it.id == 2L }
        assertTrue("$home", (home.startTimeMinutes >= 300 && home.end <= 420) || (home.startTimeMinutes >= 1320 && home.end <= 1380))
        assertTrue(out.all { it.isBacklog || it.end <= 1440 })

        // At 22:30 the early hours of this date are over, so only the evening is left.
        val late = AutoSchedulerEngine.autoScheduleDay(
            date, emptyList(), listOf(block(1, backlog = true)),
            dayStartMinutes = 1320, dayEndMinutes = 420, earliestMinutes = 1350
        ).single()
        assertTrue("$late", late.startTimeMinutes >= 1350 && late.end <= 1440)
    }

    @Test fun `travel time is kept free inside the day`() {
        val out = plan(date, listOf(block(1, backlog = true, category = "Exercise", travel = 30, location = "Gym")))
        val gymBlock = out.single()
        assertTrue(gymBlock.startTimeMinutes - 30 >= 390)
        assertTrue(gymBlock.outsideWork)
    }

    // ---- the checks on a model's plan, and the AI path ----

    private fun verify(start: Int, category: String) = PlanVerifier.verify(
        listOf(PlanSlot(1, start)), emptyList(), listOf(block(1, backlog = true, category = category)),
        390, 1320, workHours = week
    ).accepted.size

    @Test fun `verifier applies work hours`() {
        assertEquals(1, verify(540, "Work"))
        assertEquals(0, verify(480, "Work"))
        assertEquals(0, verify(990, "Deep Work"))
        assertEquals(1, verify(1020, "Home"))
        assertEquals(0, verify(600, "Home"))
    }

    @Test fun `verifier accepts an overnight day but nothing past midnight`() {
        fun at(start: Int) = PlanVerifier.verify(
            listOf(PlanSlot(1, start)), emptyList(), listOf(block(1, backlog = true)), 1320, 420
        ).accepted.size
        assertEquals(1, at(1350))
        assertEquals(1, at(120))
        assertEquals(0, at(1410))
        assertEquals(0, at(720))
    }

    @Test fun `ai plan obeys work hours and dates what it places`() = runTest {
        var prompt = ""
        val model = TextGenerator { p ->
            prompt = p
            // Model puts the gym in the middle of the working day: rejected, the engine decides.
            """{"plan":[{"id":1,"start":"09:00"},{"id":3,"start":"11:00"}]}"""
        }
        val plan = AiAssistant(model).planDay(
            date, emptyList(), mixed("2026-12-01"), listOf(gym), 390, 1320, 390, week
        )!!
        assertEquals(1, plan.aiPlaced)
        assertEquals(1, plan.rejected)
        assertEquals(540, plan.result.single { it.id == 1L }.startTimeMinutes)
        assertEquals(date, plan.result.single { it.id == 1L }.dateString)
        assertTrue(plan.result.single { it.id == 3L }.outsideWork)
        assertTrue(plan.result.none { it.isPinned })
        assertTrue(prompt, prompt.contains("Work hours 09:00-17:00") && prompt.contains("(Exercise)"))
        assertFalse(prompt, prompt.contains("Working hours"))
    }

    @Test fun `the prompt leaves work hours out on a day off`() {
        val prompt = AiPrompts.planDay(saturday, emptyList(), mixed(saturday), 390, 1320, 390, week)
        assertFalse(prompt.contains("Work hours"))
    }
}
