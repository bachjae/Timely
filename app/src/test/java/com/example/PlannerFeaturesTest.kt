package com.example

import com.example.data.local.DayTemplateBlockEntity
import com.example.data.local.DayWagerEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.gamification.DayWager
import com.example.domain.gamification.StreakEngine
import com.example.domain.schedule.DayHours
import com.example.domain.schedule.DayTemplates
import com.example.domain.schedule.DurationLearner
import com.example.domain.schedule.GapFiller
import com.example.domain.schedule.PastDayReconciler
import com.example.domain.schedule.WeeklyReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The features added this round, and the four defects found while reading for them.
 *
 * The settling tests are the important ones. Marking a passed day's leftovers done is a courtesy
 * to the user; counting that courtesy as effort turned the streak into a number that could only
 * ever go up and the wager into an infinite seed press.
 */
class PlannerFeaturesTest {

    private fun task(
        id: Long = 0,
        title: String = "Block",
        category: String = "Work",
        date: String = "2026-09-05",
        start: Int = 540,
        duration: Int = 60,
        completed: Boolean = false,
        autoSettled: Boolean = false,
        actualMinutes: Int = 0,
        backlog: Boolean = false,
        location: String = ""
    ) = TaskBlockEntity(
        id = id,
        title = title,
        category = category,
        dateString = date,
        startTimeMinutes = start,
        durationMinutes = duration,
        isCompleted = completed,
        wasAutoSettled = autoSettled,
        actualMinutesSpent = actualMinutes,
        isBacklog = backlog,
        location = location
    )

    // ----------------------------------------------------------------------------
    // The settled-day defect
    // ----------------------------------------------------------------------------

    @Test
    fun `settling a passed day flags what it touched`() {
        val yesterday = listOf(task(id = 1, date = "2026-09-04"), task(id = 2, date = "2026-09-04"))

        val settled = PastDayReconciler.settle(yesterday, "2026-09-05")

        assertEquals(2, settled.size)
        assertTrue(settled.all { it.isCompleted })
        assertTrue("without the flag nothing can tell this apart from real work",
            settled.all { it.wasAutoSettled })
    }

    @Test
    fun `a day nobody turned up for breaks the streak, settled or not`() {
        val profile = MascotProfileEntity(id = 0, currentStreakDays = 12, lastStreakDate = "2026-09-03")
        val day = List(5) { task(id = it.toLong(), date = "2026-09-04") }
        val settled = PastDayReconciler.settle(day, "2026-09-05")

        // What the repository counts: completions the user is actually responsible for.
        val genuine = settled.count { it.isCompleted && !it.wasAutoSettled }
        val result = StreakEngine.closeDay(profile, "2026-09-04", settled.size, genuine)

        assertEquals(0, genuine)
        assertEquals(StreakEngine.Outcome.BROKEN, result.outcome)
        assertEquals(0, result.profile.currentStreakDays)
    }

    @Test
    fun `a wager on a day you did nothing on is lost`() {
        val wager = DayWagerEntity(dateString = "2026-09-04", stakedSeeds = 10, blocksAtStake = 4)
        val day = PastDayReconciler.settle(List(4) { task(id = it.toLong(), date = "2026-09-04") }, "2026-09-05")

        val settlement = DayWager.settle(wager, day)

        assertFalse("a wager that always pays is not a wager", settlement.won)
        assertEquals(0, settlement.seedsReturned)
    }

    @Test
    fun `a wager on a day you actually cleared still pays`() {
        val wager = DayWagerEntity(dateString = "2026-09-04", stakedSeeds = 5, blocksAtStake = 4)
        val day = List(4) { task(id = it.toLong(), date = "2026-09-04", completed = true, actualMinutes = 60) }

        val settlement = DayWager.settle(wager, day)

        assertTrue(settlement.won)
        assertEquals(10, settlement.seedsReturned)
    }

    @Test
    fun `ticking a settled block yourself makes it count again`() {
        val settled = PastDayReconciler.settle(listOf(task(id = 1, date = "2026-09-04")), "2026-09-05").first()

        // What the ViewModel writes when the user ticks it deliberately.
        val ticked = settled.copy(isCompleted = true, wasAutoSettled = false)

        assertTrue(PastDayReconciler.genuinelyCompleted(listOf(ticked)).isNotEmpty())
    }

    // ----------------------------------------------------------------------------
    // Filling gaps
    // ----------------------------------------------------------------------------

    private val workingDay = DayHours.Working(9 * 60, 17 * 60)

    @Test
    fun `gaps are found between what is already there`() {
        val day = listOf(
            task(id = 1, start = 9 * 60, duration = 60),
            task(id = 2, start = 14 * 60, duration = 60)
        )

        val gaps = GapFiller.findGaps(day, workingDay)

        assertEquals(2, gaps.size)
        assertEquals(10 * 60 + GapFiller.EDGE_PADDING_MINUTES, gaps[0].startMinutes)
        assertEquals(15 * 60 + GapFiller.EDGE_PADDING_MINUTES, gaps[1].startMinutes)
        assertEquals(17 * 60, gaps[1].endMinutes)
    }

    @Test
    fun `backlog tasks land in the gaps and nothing already there moves`() {
        val day = listOf(task(id = 1, start = 9 * 60, duration = 60))
        val backlog = listOf(
            task(id = 2, title = "Invoices", duration = 30, backlog = true),
            task(id = 3, title = "Reading", duration = 45, backlog = true)
        )

        val plan = GapFiller.plan(day, backlog, workingDay, "2026-09-05")

        assertEquals(2, plan.placed.size)
        assertTrue(plan.unplaced.isEmpty())
        assertTrue(plan.placed.none { it.isBacklog })
        assertTrue(plan.placed.all { it.startTimeMinutes >= 10 * 60 })
    }

    @Test
    fun `placed blocks never overlap each other`() {
        val backlog = (1..5).map { task(id = it.toLong(), title = "T$it", duration = 60, backlog = true) }

        val plan = GapFiller.plan(emptyList(), backlog, workingDay, "2026-09-05")

        val spans = plan.placed.map { it.startTimeMinutes to it.startTimeMinutes + it.durationMinutes }
            .sortedBy { it.first }
        spans.zipWithNext().forEach { (earlier, later) ->
            assertTrue("placed blocks collide: $earlier and $later", later.first >= earlier.second)
        }
    }

    @Test
    fun `nothing is placed into a time that has already gone`() {
        val plan = GapFiller.plan(
            dayBlocks = emptyList(),
            backlog = listOf(task(id = 1, duration = 30, backlog = true)),
            hours = workingDay,
            dateString = "2026-09-05",
            notBefore = 15 * 60
        )

        assertTrue(plan.placed.all { it.startTimeMinutes >= 15 * 60 })
    }

    @Test
    fun `a day off takes personal blocks and leaves work alone`() {
        val backlog = listOf(
            task(id = 1, title = "Quarterly report", category = "Deep Work", duration = 60, backlog = true),
            task(id = 2, title = "Swim", category = "Exercise", duration = 60, backlog = true)
        )

        val plan = GapFiller.plan(emptyList(), backlog, DayHours.Off(10 * 60, 18 * 60), "2026-09-06")

        assertEquals(1, plan.placed.size)
        assertEquals("Swim", plan.placed.first().title)
    }

    @Test
    fun `what does not fit is reported rather than dropped`() {
        val day = listOf(task(id = 1, start = 9 * 60, duration = 7 * 60))
        val backlog = listOf(task(id = 2, title = "Big thing", duration = 180, backlog = true))

        val plan = GapFiller.plan(day, backlog, workingDay, "2026-09-05")

        assertTrue(plan.placed.isEmpty())
        assertEquals(1, plan.unplaced.size)
    }

    // ----------------------------------------------------------------------------
    // Saved days
    // ----------------------------------------------------------------------------

    @Test
    fun `capturing a day keeps its shape and drops its state`() {
        val day = listOf(
            task(id = 1, title = "Gym", start = 7 * 60, duration = 60, completed = true, actualMinutes = 75),
            task(id = 2, title = "Standup", start = 9 * 60, duration = 15)
        )

        val captured = DayTemplates.capture(day)

        assertEquals(2, captured.size)
        assertEquals("Gym", captured.first().title)
        assertEquals(7 * 60, captured.first().startTimeMinutes)
        assertEquals(60, captured.first().durationMinutes)
    }

    @Test
    fun `a captured day keeps the journeys it was measured with`() {
        // The app never invents a journey, so a template that dropped travel would apply a
        // commuting day with no commute and nothing would ever put it back.
        val day = listOf(
            task(id = 1, title = "Gym", start = 7 * 60, duration = 60, location = "The gym")
                .copy(travelTimeMinutes = 22, travelMode = "CYCLING")
        )

        val captured = DayTemplates.capture(day)
        assertEquals(22, captured.first().travelTimeMinutes)
        assertEquals("CYCLING", captured.first().travelMode)

        val applied = DayTemplates.apply(captured, emptyList(), "2026-09-12")
        assertEquals(22, applied.placed.first().travelTimeMinutes)
        assertEquals("CYCLING", applied.placed.first().travelMode)
    }

    @Test
    fun `backlog rows are not part of a day's shape`() {
        val captured = DayTemplates.capture(listOf(task(id = 1, backlog = true)))

        assertTrue(captured.isEmpty())
    }

    @Test
    fun `applying a template never overwrites what is already on the day`() {
        val existing = listOf(task(id = 1, title = "Standing call", start = 10 * 60, duration = 60))
        val blocks = listOf(
            DayTemplateBlockEntity(templateId = 1, title = "Gym", startTimeMinutes = 7 * 60, durationMinutes = 60),
            DayTemplateBlockEntity(templateId = 1, title = "Deep work", startTimeMinutes = 10 * 60, durationMinutes = 90)
        )

        val applied = DayTemplates.apply(blocks, existing, "2026-09-08")

        assertEquals(1, applied.placed.size)
        assertEquals("Gym", applied.placed.first().title)
        assertEquals(1, applied.skipped.size)
        assertEquals("2026-09-08", applied.placed.first().dateString)
    }

    @Test
    fun `a template applied to an empty day lands whole`() {
        val blocks = (1..3).map {
            DayTemplateBlockEntity(
                templateId = 1,
                title = "Block $it",
                startTimeMinutes = (8 + it) * 60,
                durationMinutes = 45
            )
        }

        val applied = DayTemplates.apply(blocks, emptyList(), "2026-09-08")

        assertEquals(3, applied.placed.size)
        assertTrue(applied.skipped.isEmpty())
    }

    // ----------------------------------------------------------------------------
    // Learned durations
    // ----------------------------------------------------------------------------

    private fun logged(category: String, planned: Int, actual: Int, count: Int, date: String = "2026-09-01") =
        (1..count).map {
            task(
                id = it.toLong(),
                title = "$category task",
                category = category,
                date = date,
                duration = planned,
                completed = true,
                actualMinutes = actual
            )
        }

    @Test
    fun `a consistent overrun is learned`() {
        val insight = DurationLearner.byCategory(logged("Exercise", planned = 45, actual = 70, count = 6))["Exercise"]

        assertNotNull(insight)
        assertTrue(insight!!.isUnderestimated)
        assertEquals(25, insight.driftMinutes)
        assertTrue(insight.isWorthSaying)
    }

    @Test
    fun `too little evidence teaches nothing`() {
        assertTrue(DurationLearner.byCategory(logged("Work", 30, 60, count = 2)).isEmpty())
    }

    @Test
    fun `auto-settled days teach nothing, since they only record the plan`() {
        val settled = PastDayReconciler.settle(
            List(8) { task(id = it.toLong(), category = "Work", date = "2026-09-01", duration = 60) },
            "2026-09-05"
        )

        assertTrue(DurationLearner.byCategory(settled).isEmpty())
    }

    @Test
    fun `one absurd outlier does not move the estimate`() {
        val history = logged("Work", planned = 60, actual = 60, count = 8) +
            task(id = 99, category = "Work", duration = 60, completed = true, actualMinutes = 200)

        val insight = DurationLearner.byCategory(history)["Work"]

        assertNotNull(insight)
        assertEquals(60, insight!!.medianActualMinutes)
        assertFalse("a single wild entry must not become a rule", insight.isWorthSaying)
    }

    @Test
    fun `an adjustment rounds to something a person would type`() {
        val insight = DurationLearner.byCategory(logged("Health", planned = 30, actual = 45, count = 5))["Health"]

        assertEquals(45, insight!!.adjust(30))
    }

    // ----------------------------------------------------------------------------
    // The weekly review
    // ----------------------------------------------------------------------------

    @Test
    fun `the review counts only days you actually turned up for`() {
        val real = List(2) { task(id = it.toLong(), date = "2026-09-04", completed = true, actualMinutes = 60) }
        val settled = PastDayReconciler.settle(
            List(2) { task(id = (10 + it).toLong(), date = "2026-09-03") },
            "2026-09-05"
        )

        val review = WeeklyReview.build(real + settled, "2026-09-05")

        assertEquals(4, review.plannedBlocks)
        assertEquals(2, review.completedBlocks)
    }

    @Test
    fun `a task carried across several days is named`() {
        val carried = (2..4).map { day ->
            task(id = day.toLong(), title = "Call the accountant", date = "2026-09-0$day")
        }

        val review = WeeklyReview.build(carried, "2026-09-05")

        assertEquals(1, review.slips.size)
        assertEquals("Call the accountant", review.slips.first().title)
        assertEquals(3, review.slips.first().timesCarried)
    }

    @Test
    fun `something done once is not a slip`() {
        val review = WeeklyReview.build(
            listOf(task(id = 1, title = "Call the accountant", date = "2026-09-04")),
            "2026-09-05"
        )

        assertTrue(review.slips.isEmpty())
    }

    @Test
    fun `the window is seven days ending today`() {
        val review = WeeklyReview.build(emptyList(), "2026-09-05")

        assertEquals(7, review.days.size)
        assertEquals("2026-08-30", review.startDate)
        assertEquals("2026-09-05", review.endDate)
    }

    @Test
    fun `an empty week says so rather than claiming a perfect one`() {
        val review = WeeklyReview.build(emptyList(), "2026-09-05")

        assertFalse(review.hasData)
        assertEquals(0f, review.completionFraction, 0.001f)
        assertTrue(review.headline().contains("Nothing"))
    }

    @Test
    fun `a rest day is not counted as the worst day`() {
        val tasks = List(2) { task(id = it.toLong(), date = "2026-09-04", completed = true, actualMinutes = 30) }

        val review = WeeklyReview.build(tasks, "2026-09-05")

        assertEquals("2026-09-04", review.hardestDay?.dateString)
        assertEquals("2026-09-04", review.bestDay?.dateString)
    }
}
