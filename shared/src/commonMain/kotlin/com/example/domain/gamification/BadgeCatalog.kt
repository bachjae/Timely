package com.example.domain.gamification

import com.example.data.local.TaskBlockEntity

/**
 * A lasting mark for a pattern the user actually showed, not a participation trophy.
 *
 * Every badge is derived from stored task data, so none of them can be awarded for something that
 * did not happen. They are deliberately about *how* someone works rather than how much: "Realist"
 * — planning close to what you actually do — is worth more here than any raw count, because a
 * badge for volume would just teach people to split one job into six blocks.
 */
data class Badge(
    val id: String,
    val title: String,
    val detail: String,
    val emoji: String,
    /** Golden seeds paid on first earning. The rare currency exists for exactly this. */
    val goldenSeeds: Int,
    val check: (BadgeContext) -> Boolean
)

/** The whole history a badge is allowed to look at. */
data class BadgeContext(
    val allTasks: List<TaskBlockEntity>,
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val totalSeedsHarvested: Int
) {
    val real: List<TaskBlockEntity> get() = allTasks.filter { !it.isBacklog }
    val completed: List<TaskBlockEntity> get() = real.filter { it.isCompleted }

    /** Days that had a plan and finished it, keyed by date. */
    val clearedDays: List<String>
        get() = real.groupBy { it.dateString }
            .filterValues { day -> day.isNotEmpty() && day.all { it.isCompleted } }
            .keys.toList()
}

object BadgeCatalog {

    val ALL: List<Badge> = listOf(
        Badge(
            id = "first_block",
            title = "First light",
            detail = "Finished your first block",
            emoji = "🌱",
            goldenSeeds = 1
        ) { it.completed.isNotEmpty() },

        Badge(
            id = "early_bird",
            title = "Early bird",
            detail = "Ten blocks finished before 8 AM",
            emoji = "🌅",
            goldenSeeds = 2
        ) { ctx -> ctx.completed.count { it.startTimeMinutes < 480 } >= 10 },

        Badge(
            id = "night_owl",
            title = "Night owl",
            detail = "Ten blocks finished after 8 PM",
            emoji = "🦉",
            goldenSeeds = 2
        ) { ctx -> ctx.completed.count { it.startTimeMinutes >= 1200 } >= 10 },

        Badge(
            id = "clean_week",
            title = "Clean week",
            detail = "Seven days running, everything planned was finished",
            emoji = "✨",
            goldenSeeds = 5
        ) { it.bestStreakDays >= 7 },

        Badge(
            id = "clean_month",
            title = "A month kept",
            detail = "Thirty days running",
            emoji = "🏔️",
            goldenSeeds = 15
        ) { it.bestStreakDays >= 30 },

        Badge(
            id = "realist",
            title = "Realist",
            detail = "A week where what you planned and what you did were within 10%",
            emoji = "🎯",
            goldenSeeds = 4
        ) { ctx ->
            val logged = ctx.completed.filter { it.actualMinutesSpent > 0 }
            if (logged.size < 5) return@Badge false
            val planned = logged.sumOf { it.durationMinutes }
            val actual = logged.sumOf { it.actualMinutesSpent }
            planned > 0 && kotlin.math.abs(actual - planned) * 100 / planned <= 10
        },

        Badge(
            id = "deep_diver",
            title = "Deep diver",
            detail = "Twenty hours of Deep Work finished",
            emoji = "🌊",
            goldenSeeds = 3
        ) { ctx ->
            ctx.completed.filter { it.category == "Deep Work" }.sumOf { it.durationMinutes } >= 20 * 60
        },

        Badge(
            id = "balanced",
            title = "Well rounded",
            detail = "Finished a block in five different categories",
            emoji = "⚖️",
            goldenSeeds = 3
        ) { ctx -> ctx.completed.map { it.category }.distinct().size >= 5 },

        Badge(
            id = "rested",
            title = "Knows when to stop",
            detail = "Ten rest blocks finished — Health or Relationship",
            emoji = "🍵",
            goldenSeeds = 2
        ) { ctx ->
            ctx.completed.count { it.category == "Health" || it.category == "Relationship" } >= 10
        },

        Badge(
            id = "commuter",
            title = "Allowed for the journey",
            detail = "Twenty blocks with travel time held open",
            emoji = "🚗",
            goldenSeeds = 2
        ) { ctx -> ctx.completed.count { it.travelTimeMinutes > 0 } >= 20 },

        Badge(
            id = "century",
            title = "A hundred blocks",
            detail = "One hundred blocks finished",
            emoji = "💯",
            goldenSeeds = 5
        ) { it.completed.size >= 100 },

        Badge(
            id = "perfect_day",
            title = "Spotless",
            detail = "A day of five or more blocks with nothing missed",
            emoji = "🔆",
            goldenSeeds = 2
        ) { ctx ->
            ctx.real.groupBy { it.dateString }
                .any { (_, day) -> day.size >= 5 && day.all { it.isCompleted } }
        }
    )

    fun byId(id: String): Badge? = ALL.find { it.id == id }

    /**
     * Badges newly earned, given what has already been earned.
     *
     * Returns only the newly-qualifying ones, so a caller can award and announce them without
     * having to work out what the user already had.
     */
    fun newlyEarned(context: BadgeContext, alreadyEarned: Set<String>): List<Badge> =
        ALL.filter { it.id !in alreadyEarned && runCatching { it.check(context) }.getOrDefault(false) }
}
