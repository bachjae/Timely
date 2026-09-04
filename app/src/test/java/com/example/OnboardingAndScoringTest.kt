package com.example

import com.example.data.local.DailyRitualEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.gamification.GamificationEngine
import com.example.domain.onboarding.HabitChoice
import com.example.domain.onboarding.HabitPresets
import com.example.domain.onboarding.OnboardingStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingAndScoringTest {

    private fun task(
        startTimeMinutes: Int = 540,
        isCompleted: Boolean = false,
        isBacklog: Boolean = false,
        category: String = "Deep Work"
    ) = TaskBlockEntity(
        title = "Block",
        dateString = "2026-09-04",
        startTimeMinutes = startTimeMinutes,
        durationMinutes = 60,
        isCompleted = isCompleted,
        isBacklog = isBacklog,
        category = category
    )

    // --- Steps ---

    @Test
    fun `steps advance to summary and stop there`() {
        var step = OnboardingStep.WELCOME
        repeat(20) { step = step.next() }
        assertEquals(OnboardingStep.SUMMARY, step)
        assertTrue(step.isLast)
    }

    @Test
    fun `back from the first step stays put`() {
        assertEquals(OnboardingStep.WELCOME, OnboardingStep.WELCOME.previous())
    }

    @Test
    fun `summary is a result screen, not a counted step`() {
        assertEquals(OnboardingStep.entries.size - 1, OnboardingStep.workingStepCount)
    }

    // --- Habit presets ---

    @Test
    fun `only selected presets become habits`() {
        val choices = HabitPresets.defaultChoices().toMutableMap()
        choices["walk"] = choices.getValue("walk").copy(selected = true)
        choices["read"] = choices.getValue("read").copy(selected = true)

        val habits = HabitPresets.toHabitEntities(choices)

        assertEquals(listOf("Morning walk", "Read"), habits.map { it.title })
    }

    @Test
    fun `a habit created in setup starts with no streak`() {
        val choices = HabitPresets.defaultChoices().toMutableMap()
        choices["walk"] = choices.getValue("walk").copy(selected = true)

        val habit = HabitPresets.toHabitEntities(choices).single()

        assertEquals(0, habit.currentStreak)
        assertEquals(0, habit.bestStreak)
        assertEquals("", habit.completedDatesCsv)
    }

    @Test
    fun `edited frequency and duration reach the habit row`() {
        val choices = HabitPresets.defaultChoices().toMutableMap()
        choices["workout"] = HabitChoice(selected = true, frequencyPerWeek = 7, durationMinutes = 20)

        val habit = HabitPresets.toHabitEntities(choices).single()

        assertEquals(7, habit.frequencyPerWeek)
        assertEquals(20, habit.targetDurationMinutes)
    }

    @Test
    fun `presets carry a preferred window so the scheduler can place them`() {
        HabitPresets.all.forEach { preset ->
            assertTrue(
                "${preset.id} has an empty window",
                preset.preferredWindowEnd > preset.preferredWindowStart
            )
        }
    }

    @Test
    fun `weekly minutes counts only what was selected`() {
        val choices = HabitPresets.defaultChoices().toMutableMap()
        choices["walk"] = HabitChoice(selected = true, frequencyPerWeek = 5, durationMinutes = 30)
        choices["read"] = HabitChoice(selected = true, frequencyPerWeek = 2, durationMinutes = 45)
        choices["journal"] = HabitChoice(selected = false, frequencyPerWeek = 7, durationMinutes = 10)

        assertEquals(5 * 30 + 2 * 45, HabitPresets.weeklyMinutes(choices))
    }

    // --- Scoring on an empty day ---

    @Test
    fun `an empty day clears no contract objectives`() {
        val progress = GamificationEngine.evaluateContract(emptyList(), null)

        assertFalse(progress.morningAnchorDone)
        assertFalse(progress.zeroOverlapsDone)
        assertFalse(progress.afternoonTriageDone)
        assertEquals(0, progress.completedCount)
    }

    @Test
    fun `a backlog-only day is still an empty day`() {
        val progress = GamificationEngine.evaluateContract(listOf(task(isBacklog = true)), null)

        assertEquals(0, progress.completedCount)
    }

    @Test
    fun `a real day with no collisions still clears the overlap objective`() {
        val progress = GamificationEngine.evaluateContract(
            listOf(task(startTimeMinutes = 540), task(startTimeMinutes = 720)),
            null
        )

        assertTrue(progress.zeroOverlapsDone)
    }

    @Test
    fun `an empty day scores no harmony`() {
        val harmony = GamificationEngine.computeHarmonyScore(emptyList(), null)

        assertEquals(0, harmony.adherence)
        assertEquals(0, harmony.total)
    }

    @Test
    fun `rituals still count on a day with nothing scheduled`() {
        val ritual = DailyRitualEntity(
            dateString = "2026-09-04",
            morningKickoffCompleted = true,
            eveningWrapupCompleted = true
        )

        val harmony = GamificationEngine.computeHarmonyScore(emptyList(), ritual)

        assertEquals(100, harmony.rituals)
        assertEquals(0, harmony.adherence)
    }

    @Test
    fun `a fully completed day still scores full adherence`() {
        val harmony = GamificationEngine.computeHarmonyScore(
            listOf(task(isCompleted = true), task(startTimeMinutes = 720, isCompleted = true)),
            null
        )

        assertEquals(100, harmony.adherence)
    }
}
