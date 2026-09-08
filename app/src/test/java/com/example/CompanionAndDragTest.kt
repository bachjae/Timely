package com.example

import com.example.domain.companion.DaySummary
import com.example.domain.companion.PairingCode
import com.example.domain.companion.SharedCompanion
import com.example.domain.engine.ActivityMatcher
import com.example.domain.gamification.HamsterMood
import com.example.ui.schedule.DragReschedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The shared companion's rules, the drag-to-move arithmetic, and the inference applied to imported
 * calendar events.
 */
class CompanionAndDragTest {

    private val now = 1_800_000_000_000L

    private fun day(
        name: String = "You",
        completed: Int = 0,
        total: Int = 0,
        overdue: Int = 0,
        harmony: Int = 0,
        updatedAt: Long = now
    ) = DaySummary(
        displayName = name,
        dateString = "2026-09-05",
        completedCount = completed,
        totalCount = total,
        overdueCount = overdue,
        progressPercent = harmony,
        updatedAtMillis = updatedAt
    )

    // --- A good day lifts a bad one, part of the way and not for ever ---

    @Test
    fun `a good day carries a bad one, without erasing it`() {
        val mine = day(completed = 5, total = 5, harmony = 95)
        val theirs = day(name = "Sam", completed = 0, total = 4, harmony = 20)

        val state = SharedCompanion.evaluate(mine, theirs, now)

        // Half the gap of 75 would be 37, but the ceiling is 25: Sam's 20 becomes 45, not the
        // average of 57 and not the bare 20. Sam is still the one the day is about.
        assertEquals(45, state.jointProgress)
        assertEquals(25, state.carryApplied)
        assertEquals("Sam", state.carriedName)
        assertEquals("Sam", state.needsAttentionFrom)
    }

    @Test
    fun `the carry is spent after three days, so it cannot become the arrangement`() {
        val mine = day(completed = 5, total = 5, harmony = 95)
        val theirs = day(name = "Sam", completed = 0, total = 4, harmony = 20)

        val fourthDay = SharedCompanion.evaluate(mine, theirs, now, carriedDaysRunning = 3)

        assertEquals(0, fourthDay.carryApplied)
        // Back to the worse day on its own, which is what the pair actually did.
        assertEquals(20, fourthDay.jointProgress)
    }

    @Test
    fun `an overdue block on either side makes Timmy cross`() {
        val mine = day(completed = 3, total = 3, harmony = 90)
        val theirs = day(name = "Sam", completed = 1, total = 3, overdue = 2, harmony = 60)

        assertEquals(HamsterMood.ANGRY_OVERDUE, SharedCompanion.evaluate(mine, theirs, now).mood)
    }

    @Test
    fun `two good days make a happy Timmy`() {
        val mine = day(completed = 4, total = 4, harmony = 88)
        val theirs = day(name = "Sam", completed = 3, total = 3, harmony = 80)

        val state = SharedCompanion.evaluate(mine, theirs, now)

        assertEquals(HamsterMood.FLOW_HAPPY, state.mood)
        assertNull(state.needsAttentionFrom)
    }

    @Test
    fun `the report names me when I am the one falling behind`() {
        val mine = day(completed = 1, total = 5, harmony = 30)
        val theirs = day(name = "Sam", completed = 4, total = 4, harmony = 90)

        val state = SharedCompanion.evaluate(mine, theirs, now)

        assertEquals("You", state.needsAttentionFrom)
        // Being carried is the headline when it happens, and it names both sides of it: whose day
        // covered for whose is the thing worth saying out loud.
        assertTrue("got: ${state.summary}", state.summary.contains("Sam is carrying you"))
    }

    @Test
    fun `a partner who stopped checking in is reported as stale, not as failing`() {
        val mine = day(completed = 2, total = 4, harmony = 55)
        val stale = day(
            name = "Sam",
            harmony = 90,
            updatedAt = now - SharedCompanion.STALE_AFTER_MILLIS - 1
        )

        val state = SharedCompanion.evaluate(mine, stale, now)

        assertTrue("got: ${state.summary}", state.summary.contains("hasn't checked in"))
    }

    @Test
    fun `with no partner yet the state describes only me`() {
        val state = SharedCompanion.evaluate(day(completed = 2, total = 2, harmony = 80), null, now)

        assertEquals(80, state.jointProgress)
        assertNull(state.needsAttentionFrom)
    }

    @Test
    fun `a day with nothing planned is not a finished day`() {
        assertEquals(0f, day(total = 0).completionFraction, 0.001f)
        assertFalse(day(total = 0).hasPlan)
    }

    // --- Pairing codes ---

    @Test
    fun `a code is readable aloud without ambiguous characters`() {
        val code = PairingCode.generate(Random(7))

        assertEquals(PairingCode.LENGTH, code.length)
        assertTrue("got $code", code.none { it in "OI01" })
    }

    @Test
    fun `case and spacing never decide whether pairing works`() {
        assertEquals("ABC234", PairingCode.normalise(" abc 234 "))
        assertTrue(PairingCode.isValid("abc-234"))
        assertFalse(PairingCode.isValid("ABC"))
    }

    // --- Dragging a block to a new time ---

    @Test
    fun `dragging down by one hour of travel moves the block an hour later`() {
        val start = DragReschedule.startForDrag(
            originalStartMinutes = 540, dragPx = 100f, pxPerHour = 100f, durationMinutes = 60
        )

        assertEquals(600, start)
    }

    @Test
    fun `dragging up moves the block earlier`() {
        val start = DragReschedule.startForDrag(540, -50f, 100f, 60)

        assertEquals(510, start)
    }

    @Test
    fun `blocks land on quarter hours`() {
        // 7 minutes' worth of drag rounds to the nearest quarter, not to 9:07.
        val start = DragReschedule.startForDrag(540, 12f, 100f, 60)

        assertEquals(0, start % DragReschedule.SNAP_MINUTES)
    }

    @Test
    fun `a block cannot be dragged off the end of the day`() {
        val start = DragReschedule.startForDrag(1380, 5000f, 100f, 60)

        assertTrue("got $start", start + 60 <= 1440)
    }

    @Test
    fun `a block cannot be dragged above midnight`() {
        assertEquals(0, DragReschedule.startForDrag(60, -5000f, 100f, 60))
    }

    @Test
    fun `a drag too small to change the time is not a move`() {
        val start = DragReschedule.startForDrag(540, 2f, 100f, 60)

        assertFalse(DragReschedule.isRealMove(540, start))
    }

    // --- Imported events get a category and a remembered series ---

    @Test
    fun `an imported gym event is exercise, not work`() {
        assertEquals("Exercise", ActivityMatcher.inferCategory("Gym"))
        assertEquals("Exercise", ActivityMatcher.inferCategory("Morning run"))
    }

    @Test
    fun `an appointment is health and a sprint review is work`() {
        assertEquals("Health", ActivityMatcher.inferCategory("Dentist appointment"))
        assertEquals("Work", ActivityMatcher.inferCategory("Sprint review"))
    }

    @Test
    fun `a title that says nothing yields no category rather than a guess`() {
        assertNull(ActivityMatcher.inferCategory("Q3"))
        assertNull(ActivityMatcher.inferCategory(""))
    }

    @Test
    fun `every occurrence of a device event shares one series key`() {
        val monday = ActivityMatcher.seriesKeyOf("device:42:1700000000000", "Gym")
        val tuesday = ActivityMatcher.seriesKeyOf("device:42:1700600000000", "Gym")

        assertEquals(monday, tuesday)
        assertEquals("device:42", monday)
    }

    @Test
    fun `two different device events do not share a series`() {
        assertNotEquals(
            ActivityMatcher.seriesKeyOf("device:42:1700000000000", "Gym"),
            ActivityMatcher.seriesKeyOf("device:43:1700000000000", "Gym")
        )
    }

    @Test
    fun `a locally created block falls back to its activity`() {
        assertEquals("activity:gym", ActivityMatcher.seriesKeyOf("", "Workout"))
    }

    @Test
    fun `an untitled one-off has no series to remember a place against`() {
        assertNull(ActivityMatcher.seriesKeyOf("", "  "))
    }
}
