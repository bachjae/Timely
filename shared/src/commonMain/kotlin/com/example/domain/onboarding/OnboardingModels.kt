package com.example.domain.onboarding

import com.example.data.local.HabitEntity

/** The steps of first-run setup, in order. */
enum class OnboardingStep {
    WELCOME,
    CALENDAR,
    HOURS,
    NOTIFICATIONS,
    FIRST_TASK,
    HABITS,
    SUMMARY;

    val isLast: Boolean get() = this == SUMMARY

    fun next(): OnboardingStep = entries.getOrElse(ordinal + 1) { SUMMARY }
    fun previous(): OnboardingStep = entries.getOrElse(ordinal - 1) { WELCOME }

    companion object {
        /** SUMMARY is a result screen, not a step the user works through. */
        val workingStepCount: Int = entries.size - 1
    }
}

/**
 * A starter habit offered during setup. The window bounds are what let the auto-scheduler place
 * it the same day it is created -- a habit with no preferred window lands anywhere.
 */
data class HabitPreset(
    val id: String,
    val title: String,
    val category: String,
    val iconName: String,
    val defaultFrequencyPerWeek: Int,
    val defaultDurationMinutes: Int,
    val preferredWindowStart: Int,
    val preferredWindowEnd: Int
)

/** The user's edits to a preset: whether it is selected, and at what frequency and length. */
data class HabitChoice(
    val selected: Boolean = false,
    val frequencyPerWeek: Int,
    val durationMinutes: Int
)

object HabitPresets {

    val all: List<HabitPreset> = listOf(
        HabitPreset(
            id = "walk",
            title = "Morning walk",
            category = "Exercise",
            iconName = "directions_walk",
            defaultFrequencyPerWeek = 5,
            defaultDurationMinutes = 30,
            preferredWindowStart = 420,  // 7:00 AM
            preferredWindowEnd = 540     // 9:00 AM
        ),
        HabitPreset(
            id = "workout",
            title = "Workout",
            category = "Exercise",
            iconName = "fitness_center",
            defaultFrequencyPerWeek = 3,
            defaultDurationMinutes = 45,
            preferredWindowStart = 960,  // 4:00 PM
            preferredWindowEnd = 1140    // 7:00 PM
        ),
        HabitPreset(
            id = "read",
            title = "Read",
            category = "Home",
            iconName = "menu_book",
            defaultFrequencyPerWeek = 5,
            defaultDurationMinutes = 30,
            preferredWindowStart = 1140, // 7:00 PM
            preferredWindowEnd = 1320    // 10:00 PM
        ),
        HabitPreset(
            id = "journal",
            title = "Journal",
            category = "Home",
            iconName = "edit_note",
            defaultFrequencyPerWeek = 7,
            defaultDurationMinutes = 10,
            preferredWindowStart = 1200, // 8:00 PM
            preferredWindowEnd = 1320    // 10:00 PM
        ),
        HabitPreset(
            id = "language",
            title = "Language practice",
            category = "Deep Work",
            iconName = "language",
            defaultFrequencyPerWeek = 4,
            defaultDurationMinutes = 20,
            preferredWindowStart = 1020, // 5:00 PM
            preferredWindowEnd = 1200    // 8:00 PM
        ),
        HabitPreset(
            id = "meditate",
            title = "Meditate",
            category = "Health",
            iconName = "self_improvement",
            defaultFrequencyPerWeek = 7,
            defaultDurationMinutes = 15,
            preferredWindowStart = 360,  // 6:00 AM
            preferredWindowEnd = 480     // 8:00 AM
        )
    )

    fun defaultChoices(): Map<String, HabitChoice> = all.associate { preset ->
        preset.id to HabitChoice(
            selected = false,
            frequencyPerWeek = preset.defaultFrequencyPerWeek,
            durationMinutes = preset.defaultDurationMinutes
        )
    }

    fun byId(id: String): HabitPreset? = all.find { it.id == id }

    /**
     * Builds the rows to insert for whatever the user selected. Streaks start at zero -- a habit
     * created today has no history, and claiming one would be a lie the rest of the app then
     * reports as fact.
     */
    fun toHabitEntities(choices: Map<String, HabitChoice>): List<HabitEntity> =
        all.mapNotNull { preset ->
            val choice = choices[preset.id] ?: return@mapNotNull null
            if (!choice.selected) return@mapNotNull null
            HabitEntity(
                title = preset.title,
                category = preset.category,
                frequencyPerWeek = choice.frequencyPerWeek,
                targetDurationMinutes = choice.durationMinutes,
                preferredWindowStart = preset.preferredWindowStart,
                preferredWindowEnd = preset.preferredWindowEnd,
                currentStreak = 0,
                bestStreak = 0,
                completedDatesCsv = "",
                iconName = preset.iconName,
                reminderMinutes = preset.preferredWindowStart
            )
        }

    /** Total minutes a week the selected habits commit the user to. */
    fun weeklyMinutes(choices: Map<String, HabitChoice>): Int =
        choices.values.filter { it.selected }.sumOf { it.frequencyPerWeek * it.durationMinutes }
}

/** Everything setup has collected so far. Held in memory; written once at the end. */
data class OnboardingDraft(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val calendarUrl: String = "",
    val dayStartMinutes: Int = 480,
    val dayEndMinutes: Int = 1290,
    val remindersEnabled: Boolean = true,
    val nudgesEnabled: Boolean = true,
    val reminderLeadMinutes: Int = 10,
    val firstTaskTitle: String = "",
    val firstTaskCategory: String = "Deep Work",
    val firstTaskDurationMinutes: Int = 60,
    val habitChoices: Map<String, HabitChoice> = HabitPresets.defaultChoices(),
    val isWorking: Boolean = false,
    val calendarError: String = "",
    /** Device calendars the user has ticked to import. */
    val selectedDeviceCalendarIds: Set<Long> = emptySet(),
    /** True once the user has opened the "paste a link instead" path, which is the rarer case. */
    val showLinkEntry: Boolean = false,
    /**
     * What the user decided to call their companion.
     *
     * Asked at the *end* of setup rather than the start: by then they have watched him react to
     * their first task, so the name lands on something they have met rather than on an icon.
     * Blank means they skipped it and he keeps the default.
     */
    val companionName: String = "",
    /** How many device calendars were actually connected, for the summary screen to report. */
    val connectedCalendarCount: Int = 0
) {
    val notificationsRequested: Boolean get() = remindersEnabled || nudgesEnabled
    val selectedHabitCount: Int get() = habitChoices.values.count { it.selected }
    val hasFirstTask: Boolean get() = firstTaskTitle.isNotBlank()
    val hasCalendarUrl: Boolean get() = calendarUrl.isNotBlank()
}
