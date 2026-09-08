package com.example

import com.example.domain.companion.BusySpan
import com.example.domain.companion.CompanionAction
import com.example.domain.companion.DaySummary
import com.example.domain.companion.FreeBusy
import com.example.domain.companion.HeadToHead
import com.example.domain.companion.Memory
import com.example.domain.companion.MemoryShelf
import com.example.domain.companion.NudgeHistory
import com.example.domain.companion.Nudges
import com.example.domain.companion.PairingLink
import com.example.domain.companion.PartnerAvailability
import com.example.domain.companion.QuietHours
import com.example.domain.companion.SeedJar
import com.example.domain.companion.SharedCompanion
import com.example.domain.companion.SharedGrowth
import com.example.domain.companion.SharedStreak
import com.example.domain.companion.SharingLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A pet two people own, and the rules that stop it becoming a scoreboard.
 */
class SharedCompanionTest {

    private fun day(
        name: String,
        completed: Int,
        total: Int,
        overdue: Int = 0,
        date: String = "2026-09-08",
        offset: Int = 0,
        busy: List<BusySpan> = emptyList(),
        level: SharingLevel = SharingLevel.BUSY
    ) = DaySummary(
        displayName = name,
        dateString = date,
        completedCount = completed,
        totalCount = total,
        overdueCount = overdue,
        progressPercent = if (total == 0) 0 else completed * 100 / total,
        updatedAtMillis = 1_000L,
        utcOffsetMinutes = offset,
        sharingLevel = level,
        busy = busy
    )

    // ------------------------------------------------------------------------------------------
    // Carry, with limits
    // ------------------------------------------------------------------------------------------

    @Test
    fun `a good day lifts a bad one, but only part of the way`() {
        val state = SharedCompanion.evaluate(
            mine = day("Me", 1, 10),
            partner = day("Alex", 10, 10),
            nowMillis = 1_000L
        )

        // 10 up towards 100: half the gap, capped at 25.
        assertEquals(35, state.jointProgress)
        assertEquals("Me", state.carriedName)
        assertTrue(state.someoneWasCarried)
    }

    @Test
    fun `nobody can carry while they are also on the floor`() {
        val state = SharedCompanion.evaluate(
            mine = day("Me", 1, 10),
            partner = day("Alex", 5, 10),
            nowMillis = 1_000L
        )

        assertEquals(0, state.carryApplied)
        assertEquals(10, state.jointProgress)
        assertNull(state.carriedName)
    }

    @Test
    fun `the carry runs out after three days of it`() {
        val worse = day("Me", 0, 10)
        val better = day("Alex", 10, 10)

        val first = SharedCompanion.evaluate(worse, better, 1_000L, carriedDaysRunning = 0)
        val third = SharedCompanion.evaluate(worse, better, 1_000L, carriedDaysRunning = 2)
        val fourth = SharedCompanion.evaluate(worse, better, 1_000L, carriedDaysRunning = 3)

        assertTrue(first.carryApplied > third.carryApplied)
        assertEquals(0, fourth.carryApplied)
        assertEquals(0, fourth.jointProgress)
    }

    @Test
    fun `one day of your own restores the whole allowance`() {
        val carried = SharedCompanion.evaluate(day("Me", 0, 10), day("Alex", 10, 10), 1_000L, 2)
        assertEquals(3, SharedCompanion.nextCarriedDays(2, carried))

        // Nothing to lift, so nothing is spent: the allowance is whole again tomorrow.
        val evenDay = SharedCompanion.evaluate(day("Me", 10, 10), day("Alex", 10, 10), 1_000L, 2)
        assertEquals(0, evenDay.carryApplied)
        assertEquals(0, SharedCompanion.nextCarriedDays(2, evenDay))
    }

    @Test
    fun `being carried is said out loud, in both directions`() {
        val mineWorse = SharedCompanion.evaluate(day("Me", 1, 10), day("Alex", 10, 10), 1_000L)
        val theirsWorse = SharedCompanion.evaluate(day("Me", 10, 10), day("Alex", 1, 10), 1_000L)

        assertTrue(mineWorse.summary.contains("Alex is carrying you"), mineWorse.summary)
        assertTrue(theirsWorse.summary.contains("You're carrying Alex"), theirsWorse.summary)
    }

    // ------------------------------------------------------------------------------------------
    // Long distance
    // ------------------------------------------------------------------------------------------

    @Test
    fun `their evening lands on my yesterday when they are far enough ahead`() {
        // Them: UTC+11. Me: UTC+0. A 9am block of theirs is 10pm the previous day for me.
        val translated = FreeBusy.translate(
            spans = listOf(BusySpan(9 * 60, 10 * 60)),
            theirUtcOffsetMinutes = 11 * 60,
            myUtcOffsetMinutes = 0
        )

        assertEquals(1, translated.size)
        assertEquals(-1, translated[0].dayOffset)
        assertEquals(22 * 60, translated[0].startMinutes)
    }

    @Test
    fun `a span crossing my midnight is split, not clipped`() {
        // Their 10pm to 11:30pm, read one hour further east: 11pm to 12:30am, over my midnight.
        val translated = FreeBusy.translate(
            spans = listOf(BusySpan(22 * 60, 23 * 60 + 30)),
            theirUtcOffsetMinutes = 0,
            myUtcOffsetMinutes = 60
        )

        assertEquals(2, translated.size)
        assertEquals(0, translated[0].dayOffset)
        assertEquals(1, translated[1].dayOffset)
        assertEquals(30, translated[1].endMinutes)
        // Nothing is lost in the split: 90 minutes in, 90 minutes out.
        assertEquals(90, translated.sumOf { it.endMinutes - it.startMinutes })
    }

    @Test
    fun `half-hour offsets are described as they are, not rounded`() {
        val line = FreeBusy.describeDifference(
            theirUtcOffsetMinutes = 5 * 60 + 30,
            myUtcOffsetMinutes = 0,
            theirName = "Alex"
        )
        assertEquals("Alex is 5h 30m ahead of you.", line)
    }

    @Test
    fun `the pair are only offered times they are both actually free`() {
        val mine = listOf(BusySpan(9 * 60, 11 * 60))
        val theirs = FreeBusy.translate(listOf(BusySpan(12 * 60, 13 * 60)), 0, 0)

        val together = FreeBusy.bothFree(mine, theirs, 9 * 60, 17 * 60, minimumMinutes = 60)

        assertTrue(together.none { it.startMinutes < 11 * 60 })
        assertTrue(together.none { it.startMinutes in (12 * 60) until (13 * 60) })
        assertTrue(together.any { it.startMinutes == 13 * 60 })
    }

    @Test
    fun `a gap shorter than asked for is not offered`() {
        val mine = listOf(BusySpan(9 * 60, 12 * 60), BusySpan(12 * 60 + 20, 17 * 60))
        val free = FreeBusy.bothFree(mine, emptyList(), 9 * 60, 17 * 60, minimumMinutes = 30)
        assertTrue(free.isEmpty())
    }

    // ------------------------------------------------------------------------------------------
    // Not interrupting people
    // ------------------------------------------------------------------------------------------

    @Test
    fun `a nudge is refused when it is the middle of their night`() {
        // 3pm for me at UTC+0 is 2am for them at UTC+11.
        val verdict = Nudges.verdict(
            action = CompanionAction.Nudge("Still with me?"),
            partnerName = "Alex",
            availability = PartnerAvailability(QuietHours(), utcOffsetMinutes = 11 * 60),
            history = NudgeHistory(),
            nowMillis = 0L,
            myMinutesOfDay = 15 * 60,
            myUtcOffsetMinutes = 0
        )

        val blocked = verdict as? Nudges.Verdict.Blocked
        assertNotNull(blocked)
        assertTrue(blocked.reason.contains("2:00am"), blocked.reason)
    }

    @Test
    fun `the daily cap stops a nudge becoming a nagging`() {
        val verdict = Nudges.verdict(
            action = CompanionAction.Nudge("Again"),
            partnerName = "Alex",
            availability = PartnerAvailability(QuietHours(enabled = false)),
            history = NudgeHistory(sentToday = Nudges.MAX_NUDGES_PER_DAY, lastSentAtMillis = 0L),
            nowMillis = 10L * 60 * 60 * 1000,
            myMinutesOfDay = 12 * 60,
            myUtcOffsetMinutes = 0
        )
        assertTrue(verdict is Nudges.Verdict.Blocked)
    }

    @Test
    fun `a rescue is never held back`() {
        val verdict = Nudges.verdict(
            action = CompanionAction.Rescue,
            partnerName = "Alex",
            availability = PartnerAvailability(QuietHours(), utcOffsetMinutes = 11 * 60),
            history = NudgeHistory(sentToday = 99, lastSentAtMillis = 0L),
            nowMillis = 0L,
            myMinutesOfDay = 15 * 60,
            myUtcOffsetMinutes = 0
        )
        assertTrue(verdict is Nudges.Verdict.Allowed)
    }

    // ------------------------------------------------------------------------------------------
    // The joint streak
    // ------------------------------------------------------------------------------------------

    @Test
    fun `the joint streak grows only when both of them kept the day`() {
        val start = SharedStreak.State(days = 4)
        val bothKept = SharedStreak.closeDay(start, "2026-09-08", day("Me", 5, 5), day("Alex", 4, 5))
        assertEquals(SharedStreak.Outcome.EXTENDED, bothKept.outcome)
        assertEquals(5, bothKept.state.days)
    }

    @Test
    fun `one missed day ends it, and the shared freeze is what saves it`() {
        val start = SharedStreak.State(days = 9)
        val broken = SharedStreak.closeDay(start, "2026-09-08", day("Me", 5, 5), day("Alex", 1, 5))
        assertEquals(SharedStreak.Outcome.BROKEN, broken.outcome)
        assertEquals(0, broken.state.days)

        val saved = SharedStreak.closeDay(start.copy(freezes = 1), "2026-09-08", day("Me", 5, 5), day("Alex", 1, 5))
        assertEquals(SharedStreak.Outcome.FROZEN, saved.outcome)
        assertEquals(9, saved.state.days)
        assertEquals(0, saved.state.freezes)
    }

    @Test
    fun `a partner who has not published yet is waited for, not blamed`() {
        val result = SharedStreak.closeDay(SharedStreak.State(days = 12), "2026-09-08", day("Me", 5, 5), null)
        assertEquals(SharedStreak.Outcome.WAITING, result.outcome)
        assertEquals(12, result.state.days)
    }

    @Test
    fun `a day nobody planned neither grows nor breaks it`() {
        val result = SharedStreak.closeDay(
            SharedStreak.State(days = 3), "2026-09-08", day("Me", 0, 0), day("Alex", 0, 0)
        )
        assertEquals(SharedStreak.Outcome.RESTED, result.outcome)
        assertEquals(3, result.state.days)
    }

    // ------------------------------------------------------------------------------------------
    // The jar, the pet's growth, and the bet
    // ------------------------------------------------------------------------------------------

    @Test
    fun `the jar can never be overdrawn`() {
        val jar = SeedJar().contribute(10, byMe = true).contribute(5, byMe = false)
        assertEquals(15, jar.total)
        assertNull(jar.spend(16))
        assertEquals(5, jar.spend(10)?.total)
    }

    @Test
    fun `the jar's line never says who put in more`() {
        val lopsided = SeedJar().contribute(90, byMe = true).contribute(1, byMe = false)
        val line = lopsided.describe("Alex")
        assertFalse(line.contains("90"))
        assertTrue(line.contains("both"), line)
    }

    @Test
    fun `the pet levels on shared days and nothing else`() {
        assertEquals(1, SharedGrowth.levelFor(0))
        assertEquals(2, SharedGrowth.levelFor(3))
        assertEquals(3, SharedGrowth.levelFor(8))
        assertEquals(3, SharedGrowth.daysToNextLevel(0))
    }

    @Test
    fun `a bet neither of them kept goes to the jar rather than to anyone`() {
        val bet = HeadToHead.Bet("2026-09-08", stakeEach = 5, myName = "Me", partnerName = "Alex")
        val outcome = HeadToHead.settle(bet, day("Me", 0, 5), day("Alex", 1, 5))
        assertEquals(HeadToHead.Settlement.BothLost(10), outcome)
    }

    @Test
    fun `a bet is never settled on a day one of them never published`() {
        val bet = HeadToHead.Bet("2026-09-08", stakeEach = 5, myName = "Me", partnerName = "Alex")
        assertEquals(HeadToHead.Settlement.Unsettled, HeadToHead.settle(bet, day("Me", 5, 5), null))
    }

    // ------------------------------------------------------------------------------------------
    // Memories and pairing
    // ------------------------------------------------------------------------------------------

    @Test
    fun `a milestone is kept once`() {
        val state = SharedCompanion.evaluate(day("Me", 5, 5), day("Alex", 5, 5), 1_000L)
        val first = MemoryShelf.detect(emptySet(), "2026-09-08", day("Me", 5, 5), day("Alex", 5, 5), 7, state)
        assertTrue(first.any { it.kind == Memory.Kind.BOTH_CLEARED })
        assertTrue(first.any { it.kind == Memory.Kind.JOINT_STREAK_7 })

        val again = MemoryShelf.detect(
            first.map { it.kind }.toSet(), "2026-09-09", day("Me", 5, 5), day("Alex", 5, 5), 7, state
        )
        assertTrue(again.isEmpty())
    }

    @Test
    fun `nothing is remembered about a partner who is not there`() {
        val state = SharedCompanion.evaluate(day("Me", 5, 5), null, 1_000L)
        assertTrue(MemoryShelf.detect(emptySet(), "2026-09-08", day("Me", 5, 5), null, 0, state).isEmpty())
    }

    @Test
    fun `a pairing link survives being pasted, scanned or typed`() {
        assertEquals("HUZVZ8", PairingLink.decode("timely://pair/HUZVZ8"))
        assertEquals("HUZVZ8", PairingLink.decode("timely://pair/HUZVZ8/"))
        assertEquals("HUZVZ8", PairingLink.decode(" huzvz8 "))
        assertNull(PairingLink.decode("timely://pair/NOPE"))
    }

    // ------------------------------------------------------------------------------------------
    // What crosses, and what does not
    // ------------------------------------------------------------------------------------------

    @Test
    fun `busy is the default, and it carries no titles`() {
        assertTrue(SharingLevel.BUSY.showsShape)
        assertFalse(SharingLevel.BUSY.showsTitles)
        assertFalse(SharingLevel.COUNTS.showsShape)
        assertTrue(SharingLevel.TITLES.showsTitles)
    }

    @Test
    fun `two blocks that touch read as one busy stretch`() {
        val merged = FreeBusy.merge(
            listOf(BusySpan(9 * 60, 10 * 60, "Standup"), BusySpan(10 * 60, 11 * 60, "Email"))
        )

        assertEquals(1, merged.size)
        assertEquals(9 * 60, merged[0].startMinutes)
        assertEquals(11 * 60, merged[0].endMinutes)
        // Two different things merged into one stretch have no single name, so it loses the label
        // rather than claiming to be one of them.
        assertNull(merged[0].label)
    }

    @Test
    fun `quiet hours wrap past midnight, because that is what a night is`() {
        val night = QuietHours(enabled = true, startMinutes = 22 * 60, endMinutes = 7 * 60)

        assertTrue(night.contains(23 * 60))
        assertTrue(night.contains(3 * 60))
        assertFalse(night.contains(12 * 60))
        assertFalse(QuietHours(enabled = false).contains(3 * 60))
    }

    @Test
    fun `a hand-over describes itself without deciding anything for the other person`() {
        val offer = com.example.domain.companion.Handoff(
            id = "1",
            fromName = "Alex",
            title = "Pick up the shopping",
            category = "Home",
            durationMinutes = 30,
            dateString = "2026-09-08"
        )

        assertEquals(com.example.domain.companion.Handoff.State.OFFERED, offer.state)
        assertTrue(offer.describe().contains("Alex asked"), offer.describe())
    }
}
