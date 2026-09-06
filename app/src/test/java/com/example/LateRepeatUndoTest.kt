package com.example

import com.example.data.local.DayTemplateBlockEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.notifications.WhereYouAre
import com.example.domain.schedule.DayTemplates
import com.example.domain.schedule.Recurrence
import com.example.domain.schedule.RunningLate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Running late, repeating blocks, part-day templates and the location verdict.
 */
class LateRepeatUndoTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        date: String = "2026-09-08",
        start: Int = 9 * 60,
        duration: Int = 60,
        completed: Boolean = false,
        pinned: Boolean = false,
        meeting: Boolean = false,
        travel: Int = 0,
        buffer: Int = 0,
        rule: String = "",
        parentId: Long = 0
    ) = TaskBlockEntity(
        id = id,
        title = title,
        dateString = date,
        startTimeMinutes = start,
        durationMinutes = duration,
        isCompleted = completed,
        isPinned = pinned,
        isMeeting = meeting,
        travelTimeMinutes = travel,
        bufferMinutes = buffer,
        recurrenceRule = rule,
        recurrenceParentId = parentId
    )

    // ----------------------------------------------------------------------------
    // Running late
    // ----------------------------------------------------------------------------

    private val dayEnd = 21 * 60

    @Test
    fun `everything still ahead moves back together`() {
        val day = listOf(
            task(id = 1, start = 10 * 60, duration = 60),
            task(id = 2, start = 11 * 60, duration = 60)
        )

        val outcome = RunningLate.reflow(day, nowMinutes = 10 * 60, lateMinutes = 30, dayEndMinutes = dayEnd)

        assertEquals(2, outcome.moved.size)
        assertEquals(10 * 60 + 30, outcome.moved[0].startTimeMinutes)
        assertEquals(11 * 60 + 30, outcome.moved[1].startTimeMinutes)
    }

    @Test
    fun `a block already clear of the overrun is left alone`() {
        val day = listOf(
            task(id = 1, start = 10 * 60, duration = 30),
            task(id = 2, start = 15 * 60, duration = 60)
        )

        val outcome = RunningLate.reflow(day, nowMinutes = 10 * 60, lateMinutes = 20, dayEndMinutes = dayEnd)

        assertEquals(1, outcome.moved.size)
        assertEquals(1L, outcome.moved.single().id)
    }

    @Test
    fun `a block you have already missed is not dragged forward`() {
        val day = listOf(task(id = 1, start = 8 * 60, duration = 60))

        val outcome = RunningLate.reflow(day, nowMinutes = 14 * 60, lateMinutes = 30, dayEndMinutes = dayEnd)

        assertTrue("moving a missed block does not un-miss it", outcome.moved.isEmpty())
    }

    @Test
    fun `finished blocks are never touched`() {
        val day = listOf(task(id = 1, start = 10 * 60, completed = true))

        assertTrue(RunningLate.reflow(day, 9 * 60, 30, dayEnd).moved.isEmpty())
    }

    @Test
    fun `a meeting anchors the day rather than sliding with it`() {
        val day = listOf(
            task(id = 1, start = 10 * 60, duration = 60),
            task(id = 2, title = "Standing call", start = 11 * 60, duration = 60, meeting = true),
            task(id = 3, start = 12 * 60, duration = 30)
        )

        val outcome = RunningLate.reflow(day, nowMinutes = 10 * 60, lateMinutes = 45, dayEndMinutes = dayEnd)

        assertEquals(1, outcome.heldFast.size)
        assertEquals("Standing call", outcome.heldFast.single().title)

        // The invariant that matters: nothing the reflow moved may overlap the meeting. The
        // 10:00 block would otherwise have landed at 10:45 and run straight through it.
        val meetingStart = 11 * 60
        val meetingEnd = 12 * 60
        outcome.moved.forEach { block ->
            val end = block.startTimeMinutes + block.durationMinutes
            assertFalse(
                "'${block.title}' at ${block.startTimeMinutes} runs through the meeting",
                block.startTimeMinutes < meetingEnd && meetingStart < end
            )
        }
        assertEquals(12 * 60, outcome.moved.single { it.id == 1L }.startTimeMinutes)
        // And the 12:00 block gives way in turn, because the pushed one now occupies its slot.
        assertEquals(13 * 60, outcome.moved.single { it.id == 3L }.startTimeMinutes)
    }

    @Test
    fun `what no longer fits the day is named, not squeezed`() {
        val day = listOf(
            task(id = 1, start = 19 * 60, duration = 30),
            task(id = 2, title = "Reading", start = 19 * 60 + 45, duration = 60)
        )

        val outcome = RunningLate.reflow(day, nowMinutes = 19 * 60, lateMinutes = 60, dayEndMinutes = dayEnd)

        assertEquals(1, outcome.dropped.size)
        assertEquals("Reading", outcome.dropped.single().title)
        assertTrue(outcome.dropped.single().isBacklog)
        assertTrue(outcome.describe().contains("Reading"))
    }

    @Test
    fun `travel is respected when a block is pushed`() {
        val day = listOf(
            task(id = 1, start = 10 * 60, duration = 60),
            task(id = 2, start = 11 * 60, duration = 30, travel = 20)
        )

        val outcome = RunningLate.reflow(day, nowMinutes = 10 * 60, lateMinutes = 30, dayEndMinutes = dayEnd)

        // 10:30 overrun ends, first block runs to 11:30, then twenty minutes of travel.
        assertEquals(11 * 60 + 50, outcome.moved.single { it.id == 2L }.startTimeMinutes)
    }

    @Test
    fun `being on time changes nothing`() {
        val outcome = RunningLate.reflow(listOf(task(id = 1, start = 10 * 60)), 9 * 60, 0, dayEnd)

        assertFalse(outcome.changedAnything)
    }

    // ----------------------------------------------------------------------------
    // Repeating blocks
    // ----------------------------------------------------------------------------

    @Test
    fun `a weekly block falls on the same weekday`() {
        // 2026-09-08 is a Tuesday.
        val dates = Recurrence.datesFor(Recurrence.WEEKLY, "2026-09-08", "2026-09-08", "2026-09-30")

        assertEquals(listOf("2026-09-08", "2026-09-15", "2026-09-22", "2026-09-29"), dates)
    }

    @Test
    fun `weekdays skips the weekend`() {
        val dates = Recurrence.datesFor(Recurrence.WEEKDAYS, "2026-09-08", "2026-09-11", "2026-09-14")

        assertEquals(listOf("2026-09-11", "2026-09-14"), dates)
    }

    @Test
    fun `every two weeks counts from the series' own start`() {
        val dates = Recurrence.datesFor(Recurrence.FORTNIGHTLY, "2026-09-08", "2026-09-08", "2026-10-10")

        assertEquals(listOf("2026-09-08", "2026-09-22", "2026-10-06"), dates)
    }

    @Test
    fun `a monthly block on the 31st still happens in a short month`() {
        val dates = Recurrence.datesFor(Recurrence.MONTHLY, "2026-01-31", "2026-02-01", "2026-02-28")

        assertEquals("rent does not skip February", listOf("2026-02-28"), dates)
    }

    @Test
    fun `a deleted occurrence does not come back`() {
        val seed = task(id = 5, rule = Recurrence.DAILY)
        val skipped = Recurrence.withException(seed, "2026-09-10")

        val missing = Recurrence.missingOccurrences(skipped, listOf(seed), "2026-09-08", "2026-09-11")

        assertEquals(listOf("2026-09-09", "2026-09-11"), missing.map { it.dateString })
    }

    @Test
    fun `occurrences carry no rule of their own`() {
        val seed = task(id = 5, rule = Recurrence.DAILY)

        val missing = Recurrence.missingOccurrences(seed, listOf(seed), "2026-09-08", "2026-09-10")

        assertTrue("an occurrence that generates is a runaway", missing.all { it.recurrenceRule.isEmpty() })
        assertTrue(missing.all { it.recurrenceParentId == 5L })
        assertTrue(missing.all { !it.isCompleted })
    }

    @Test
    fun `an occurrence already on the calendar is not written twice`() {
        val seed = task(id = 5, rule = Recurrence.DAILY)
        val existing = listOf(seed, task(id = 6, date = "2026-09-09", parentId = 5))

        val missing = Recurrence.missingOccurrences(seed, existing, "2026-09-08", "2026-09-10")

        assertEquals(listOf("2026-09-10"), missing.map { it.dateString })
    }

    @Test
    fun `an ended series stops`() {
        val seed = task(id = 5, rule = Recurrence.DAILY).copy(recurrenceEndDate = "2026-09-09")

        val missing = Recurrence.missingOccurrences(seed, listOf(seed), "2026-09-08", "2026-09-20")

        assertEquals(listOf("2026-09-09"), missing.map { it.dateString })
    }

    @Test
    fun `a block with no rule generates nothing`() {
        assertTrue(Recurrence.missingOccurrences(task(id = 5), emptyList(), "2026-09-08", "2026-10-08").isEmpty())
    }

    @Test
    fun `series membership is readable from either end`() {
        val seed = task(id = 5, rule = Recurrence.WEEKLY)
        val occurrence = task(id = 9, parentId = 5)

        assertEquals(5L, Recurrence.seriesIdOf(seed))
        assertEquals(5L, Recurrence.seriesIdOf(occurrence))
        assertTrue(Recurrence.isPartOfSeries(seed))
        assertTrue(Recurrence.isPartOfSeries(occurrence))
        assertFalse(Recurrence.isPartOfSeries(task(id = 1)))
    }

    // ----------------------------------------------------------------------------
    // Part-day templates
    // ----------------------------------------------------------------------------

    @Test
    fun `a morning capture takes only the morning`() {
        val day = listOf(
            task(id = 1, title = "Gym", start = 7 * 60),
            task(id = 2, title = "Work", start = 13 * 60)
        )

        val captured = DayTemplates.capture(day, fromMinutes = 0, toMinutes = 12 * 60)

        assertEquals(listOf("Gym"), captured.map { it.title })
    }

    @Test
    fun `an anchored template keeps the gaps between its blocks`() {
        val blocks = listOf(
            DayTemplateBlockEntity(templateId = 1, title = "Shower", startTimeMinutes = 7 * 60, durationMinutes = 20),
            DayTemplateBlockEntity(templateId = 1, title = "Breakfast", startTimeMinutes = 8 * 60, durationMinutes = 30)
        )

        val applied = DayTemplates.apply(blocks, emptyList(), "2026-09-12", anchorMinutes = 9 * 60)

        assertEquals(9 * 60, applied.placed[0].startTimeMinutes)
        assertEquals("the hour between them survives the move", 10 * 60, applied.placed[1].startTimeMinutes)
    }

    @Test
    fun `no anchor keeps the hours it was saved with`() {
        val blocks = listOf(
            DayTemplateBlockEntity(templateId = 1, title = "Gym", startTimeMinutes = 7 * 60, durationMinutes = 60)
        )

        val applied = DayTemplates.apply(blocks, emptyList(), "2026-09-12")

        assertEquals(7 * 60, applied.placed.single().startTimeMinutes)
    }

    // ----------------------------------------------------------------------------
    // Where you are
    // ----------------------------------------------------------------------------

    @Test
    fun `no reading means the clock decides alone`() {
        assertEquals(
            WhereYouAre.Verdict.NO_OPINION,
            WhereYouAre.judge(WhereYouAre.Reading.Unknown, 51.5, -0.12)
        )
    }

    @Test
    fun `a block with no coordinates gets no opinion either`() {
        assertEquals(
            WhereYouAre.Verdict.NO_OPINION,
            WhereYouAre.judge(WhereYouAre.Reading.Known(51.5, -0.12), null, null)
        )
    }

    @Test
    fun `standing at the destination silences the departure alert`() {
        val verdict = WhereYouAre.judge(
            WhereYouAre.Reading.Known(51.5007, -0.1246),
            destinationLat = 51.5008,
            destinationLon = -0.1247
        )

        assertEquals(WhereYouAre.Verdict.ALREADY_THERE, verdict)
    }

    @Test
    fun `being much further out than the journey assumed is worth saying`() {
        // Measured journey covered about 1km; the phone is roughly 11km away.
        val verdict = WhereYouAre.judge(
            WhereYouAre.Reading.Known(51.6, -0.12),
            destinationLat = 51.5,
            destinationLon = -0.12,
            expectedMetres = 1_000.0
        )

        assertEquals(WhereYouAre.Verdict.FURTHER_THAN_PLANNED, verdict)
    }

    @Test
    fun `roughly where the plan expected leaves the alert as written`() {
        val verdict = WhereYouAre.judge(
            WhereYouAre.Reading.Known(51.51, -0.12),
            destinationLat = 51.5,
            destinationLon = -0.12,
            expectedMetres = 1_500.0
        )

        assertEquals(WhereYouAre.Verdict.AS_EXPECTED, verdict)
    }

    @Test
    fun `the distance maths is right to within a few metres`() {
        // King's Cross to Waterloo, about 3.2 km as the crow flies.
        val metres = WhereYouAre.distanceMetres(51.5308, -0.1238, 51.5031, -0.1132)

        assertTrue("was $metres", metres in 3_000.0..3_500.0)
    }
}
