package com.example

import com.example.data.local.DailyRitualEntity
import com.example.data.local.DayWagerEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.gamification.BadgeCatalog
import com.example.domain.gamification.BadgeContext
import com.example.domain.gamification.DailyQuests
import com.example.domain.gamification.DayWager
import com.example.domain.gamification.Encouragement
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.HabitatCatalog
import com.example.domain.gamification.HamsterMood
import com.example.domain.gamification.MoodContext
import com.example.domain.gamification.QuestContext
import com.example.domain.gamification.StreakEngine
import com.example.domain.gamification.dialogueFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The progression systems: streaks and their freezes, rotating quests, badges, the wager, the
 * habitat, and the score's ability to explain itself.
 */
class ProgressionTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        category: String = "Work",
        date: String = "2026-09-05",
        start: Int = 540,
        duration: Int = 60,
        completed: Boolean = false,
        actualMinutes: Int = 0,
        travel: Int = 0,
        location: String = ""
    ) = TaskBlockEntity(
        id = id,
        title = title,
        category = category,
        dateString = date,
        startTimeMinutes = start,
        durationMinutes = duration,
        isCompleted = completed,
        actualMinutesSpent = actualMinutes,
        travelTimeMinutes = travel,
        location = location
    )

    private val profile = MascotProfileEntity(id = 0)

    // --- Streaks ---

    @Test
    fun `a kept day extends the streak`() {
        val result = StreakEngine.closeDay(profile, "2026-09-05", plannedBlocks = 5, completedBlocks = 5)

        assertEquals(StreakEngine.Outcome.EXTENDED, result.outcome)
        assertEquals(1, result.profile.currentStreakDays)
    }

    @Test
    fun `consecutive kept days build a run`() {
        var p = profile
        p = StreakEngine.closeDay(p, "2026-09-04", 4, 4).profile
        p = StreakEngine.closeDay(p, "2026-09-05", 4, 4).profile

        assertEquals(2, p.currentStreakDays)
        assertEquals(2, p.bestStreakDays)
    }

    @Test
    fun `a gap in the middle ends the run however good today was`() {
        var p = StreakEngine.closeDay(profile, "2026-09-01", 4, 4).profile
        p = StreakEngine.closeDay(p, "2026-09-05", 4, 4).profile

        assertEquals("a four-day gap was forgiven", 1, p.currentStreakDays)
    }

    @Test
    fun `a day with nothing planned neither breaks nor extends`() {
        val started = StreakEngine.closeDay(profile, "2026-09-04", 3, 3).profile
        val result = StreakEngine.closeDay(started, "2026-09-05", plannedBlocks = 0, completedBlocks = 0)

        assertEquals(StreakEngine.Outcome.RESTED, result.outcome)
        assertEquals("resting cost the user their streak", 1, result.profile.currentStreakDays)
    }

    @Test
    fun `a freeze covers a missed day instead of ending the run`() {
        val armed = profile.copy(currentStreakDays = 12, streakFreezes = 1, lastStreakDate = "2026-09-04")

        val result = StreakEngine.closeDay(armed, "2026-09-05", plannedBlocks = 5, completedBlocks = 1)

        assertEquals(StreakEngine.Outcome.FROZEN, result.outcome)
        assertEquals(12, result.profile.currentStreakDays)
        assertEquals(0, result.profile.streakFreezes)
    }

    @Test
    fun `with nothing banked a missed day ends the run`() {
        val armed = profile.copy(currentStreakDays = 12, lastStreakDate = "2026-09-04")

        val result = StreakEngine.closeDay(armed, "2026-09-05", plannedBlocks = 5, completedBlocks = 1)

        assertEquals(StreakEngine.Outcome.BROKEN, result.outcome)
        assertEquals(0, result.profile.currentStreakDays)
    }

    @Test
    fun `the same day is never counted twice`() {
        val counted = profile.copy(lastStreakDate = "2026-09-05", currentStreakDays = 3)

        val result = StreakEngine.closeDay(counted, "2026-09-05", 5, 5)

        assertEquals(StreakEngine.Outcome.ALREADY_COUNTED, result.outcome)
        assertEquals(3, result.profile.currentStreakDays)
    }

    @Test
    fun `a freeze costs seeds and cannot be hoarded`() {
        val rich = profile.copy(seedsAvailable = 100, streakFreezes = StreakEngine.MAX_FREEZES)
        assertNull("freezes could be stockpiled past the cap", StreakEngine.buyFreeze(rich))

        val poor = profile.copy(seedsAvailable = 1)
        assertNull(StreakEngine.buyFreeze(poor))

        val bought = StreakEngine.buyFreeze(profile.copy(seedsAvailable = 50))
        assertNotNull(bought)
        assertEquals(1, bought!!.streakFreezes)
        assertEquals(50 - StreakEngine.FREEZE_COST_SEEDS, bought.seedsAvailable)
    }

    // --- Quests ---

    @Test
    fun `a day always draws the same three quests`() {
        assertEquals(DailyQuests.drawFor("2026-09-05"), DailyQuests.drawFor("2026-09-05"))
        assertEquals(DailyQuests.QUESTS_PER_DAY, DailyQuests.drawFor("2026-09-05").size)
    }

    @Test
    fun `different days draw different quests`() {
        val week = (1..7).map { DailyQuests.drawFor("2026-09-0$it").map { q -> q.id } }

        assertTrue("every day drew the same three", week.distinct().size > 1)
    }

    @Test
    fun `a quest is only complete when the day actually satisfies it`() {
        val ctx = QuestContext(
            tasks = listOf(task(completed = true, start = 540)),
            ritual = null,
            nowMinutes = 700,
            travelMinutes = 0
        )
        val earlyQuest = DailyQuests.byId("first_before_ten")!!

        assertTrue(earlyQuest.check(ctx))
        assertFalse(
            earlyQuest.check(ctx.copy(tasks = listOf(task(completed = true, start = 700))))
        )
    }

    @Test
    fun `a clean sweep needs something to have been planned`() {
        val sweep = DailyQuests.byId("clean_sweep")!!
        val empty = QuestContext(emptyList(), null, 700, 0)

        assertFalse("an empty day counted as sweeping it", sweep.check(empty))
    }

    @Test
    fun `every quest survives being handed an empty day`() {
        val empty = QuestContext(emptyList(), null, 0, 0)

        DailyQuests.POOL.forEach { quest ->
            runCatching { quest.check(empty) }
                .onFailure { throw AssertionError("${quest.id} threw on an empty day", it) }
        }
    }

    @Test
    fun `a ritual quest reads the ritual`() {
        val quest = DailyQuests.byId("evening_ritual")!!
        val ctx = QuestContext(
            tasks = emptyList(),
            ritual = DailyRitualEntity(dateString = "2026-09-05", eveningWrapupCompleted = true),
            nowMinutes = 1300,
            travelMinutes = 0
        )

        assertTrue(quest.check(ctx))
    }

    // --- Badges ---

    @Test
    fun `the first finished block earns the first badge`() {
        val earned = BadgeCatalog.newlyEarned(
            BadgeContext(listOf(task(completed = true)), 0, 0, 0),
            emptySet()
        )

        assertTrue(earned.any { it.id == "first_block" })
    }

    @Test
    fun `a badge already held is not offered again`() {
        val ctx = BadgeContext(listOf(task(completed = true)), 0, 0, 0)

        assertTrue(BadgeCatalog.newlyEarned(ctx, setOf("first_block")).none { it.id == "first_block" })
    }

    @Test
    fun `no badge is earned on an empty history`() {
        assertTrue(BadgeCatalog.newlyEarned(BadgeContext(emptyList(), 0, 0, 0), emptySet()).isEmpty())
    }

    @Test
    fun `the realist badge needs planned and actual to genuinely agree`() {
        val realist = BadgeCatalog.byId("realist")!!
        val honest = (1..6).map {
            task(id = it.toLong(), completed = true, duration = 60, actualMinutes = 60)
        }
        val wishful = (1..6).map {
            task(id = it.toLong(), completed = true, duration = 60, actualMinutes = 20)
        }

        assertTrue(realist.check(BadgeContext(honest, 0, 0, 0)))
        assertFalse(realist.check(BadgeContext(wishful, 0, 0, 0)))
    }

    @Test
    fun `every badge survives an empty history without throwing`() {
        val empty = BadgeContext(emptyList(), 0, 0, 0)

        BadgeCatalog.ALL.forEach { badge ->
            runCatching { badge.check(empty) }
                .onFailure { throw AssertionError("${badge.id} threw on an empty history", it) }
        }
    }

    // --- The wager ---

    @Test
    fun `a stake is taken when the bet is placed`() {
        val result = DayWager.place("2026-09-06", 5, seedsAvailable = 20, blocksOnDay = 6, existing = null, nowMillis = 1L)

        assertTrue(result is DayWager.PlaceResult.Placed)
        assertEquals(15, (result as DayWager.PlaceResult.Placed).seedsRemaining)
        assertEquals(6, result.wager.blocksAtStake)
    }

    @Test
    fun `a thin day cannot be bet on`() {
        val result = DayWager.place("2026-09-06", 5, 20, blocksOnDay = 1, existing = null, nowMillis = 1L)

        assertTrue(result is DayWager.PlaceResult.Refused)
    }

    @Test
    fun `you cannot stake seeds you do not have`() {
        val result = DayWager.place("2026-09-06", 10, seedsAvailable = 3, blocksOnDay = 5, existing = null, nowMillis = 1L)

        assertTrue(result is DayWager.PlaceResult.Refused)
    }

    @Test
    fun `a day cannot be staked twice`() {
        val existing = DayWagerEntity("2026-09-06", 5, 6)
        val result = DayWager.place("2026-09-06", 5, 20, 6, existing, 1L)

        assertTrue(result is DayWager.PlaceResult.Refused)
    }

    @Test
    fun `clearing the day pays double`() {
        val wager = DayWagerEntity("2026-09-06", stakedSeeds = 5, blocksAtStake = 4)
        val day = (1..4).map { task(id = it.toLong(), completed = true) }

        val settled = DayWager.settle(wager, day)

        assertTrue(settled.won)
        assertEquals(10, settled.seedsReturned)
    }

    @Test
    fun `padding the day afterwards does not help`() {
        // Staked on four blocks, then twenty easy ones added and finished. Judged on the four.
        val wager = DayWagerEntity("2026-09-06", stakedSeeds = 5, blocksAtStake = 20)
        val day = (1..4).map { task(id = it.toLong(), completed = true) }

        assertFalse(DayWager.settle(wager, day).won)
    }

    @Test
    fun `a lost wager returns nothing`() {
        val wager = DayWagerEntity("2026-09-06", stakedSeeds = 5, blocksAtStake = 10)
        val settled = DayWager.settle(wager, listOf(task(completed = true)))

        assertFalse(settled.won)
        assertEquals(0, settled.seedsReturned)
        assertTrue(settled.wager.isSettled)
    }

    // --- The habitat ---

    @Test
    fun `an empty room says so`() {
        assertTrue(HabitatCatalog.describeProgress(emptySet()).contains("bare"))
        assertEquals(0f, HabitatCatalog.completionFraction(emptySet()), 0.001f)
    }

    @Test
    fun `unknown item ids do not inflate the room`() {
        assertEquals(0f, HabitatCatalog.completionFraction(setOf("not_a_real_item")), 0.001f)
    }

    @Test
    fun `every habitat item is uniquely identified`() {
        assertEquals(HabitatCatalog.ALL.size, HabitatCatalog.ALL.map { it.id }.distinct().size)
    }

    // --- The score explains itself ---

    @Test
    fun `the score names the biggest thing missing`() {
        // The exact shape reported: everything finished, no rituals, no rest block. 63%.
        val breakdown = GamificationEngine.HarmonyBreakdown(
            adherence = 100, buffers = 100, rituals = 0, breaks = 40
        )

        assertEquals(63, breakdown.total)
        val step = breakdown.nextStep
        assertNotNull("a stuck score offered no way forward", step)
        assertEquals("wrap-up is worth 25 points and should have been picked", 25, step!!.pointsAvailable)
    }

    @Test
    fun `a full score has nothing left to suggest`() {
        val perfect = GamificationEngine.HarmonyBreakdown(100, 100, 100, 100)

        assertEquals(100, perfect.total)
        assertNull(perfect.nextStep)
    }

    // --- Timmy repeats himself far less ---

    @Test
    fun `each mood has several things to say`() {
        HamsterMood.entries.forEach { mood ->
            val lines = (0..40).map { i ->
                mood.dialogueFor(MoodContext(completedCount = i, totalCount = i + 3, activeTaskTitle = "Block $i"))
            }.distinct()
            assertTrue("${mood.name} only ever said ${lines.size} thing(s)", lines.size >= 4)
        }
    }

    @Test
    fun `the same situation always gets the same line`() {
        val context = MoodContext(completedCount = 2, totalCount = 5)

        assertEquals(
            HamsterMood.FLOW_HAPPY.dialogueFor(context),
            HamsterMood.FLOW_HAPPY.dialogueFor(context)
        )
    }

    @Test
    fun `no line is ever blank`() {
        HamsterMood.entries.forEach { mood ->
            assertTrue(mood.name, mood.dialogueFor(MoodContext()).isNotBlank())
        }
    }

    @Test
    fun `encouragement is stable within a day and moves between days`() {
        assertEquals(Encouragement.forDate("2026-09-05"), Encouragement.forDate("2026-09-05"))
        val week = (1..7).map { Encouragement.forDate("2026-09-0$it") }
        assertTrue("every day showed the same line", week.distinct().size > 1)
    }

    @Test
    fun `there are enough lines to not feel repetitive`() {
        assertTrue(Encouragement.LINES.size >= 25)
        assertEquals(Encouragement.LINES.size, Encouragement.LINES.distinct().size)
    }
}
