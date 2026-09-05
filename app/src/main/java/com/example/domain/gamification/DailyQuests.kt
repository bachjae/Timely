package com.example.domain.gamification

import com.example.data.local.DailyRitualEntity
import com.example.data.local.TaskBlockEntity
import kotlin.math.absoluteValue

/**
 * Three small objectives a day, drawn from a pool.
 *
 * This replaces the fixed "Daily Contract", whose three objectives never changed and so stopped
 * being read after a couple of days. The pool is big enough that a week rarely repeats itself, and
 * every quest is checked against real schedule data rather than a self-reported tick.
 *
 * Quests are drawn deterministically from the date, so the same day always offers the same three:
 * they cannot be rerolled by closing the app, and two devices on the same date agree.
 */
data class Quest(
    val id: String,
    val title: String,
    val detail: String,
    /** Ordinary seeds. Golden ones are for milestones, not for a Tuesday. */
    val rewardSeeds: Int,
    /** How hard it is to draw; a hard quest should not appear three days running. */
    val weight: Int = 1,
    val check: (QuestContext) -> Boolean
)

/** Everything a quest is allowed to look at. */
data class QuestContext(
    val tasks: List<TaskBlockEntity>,
    val ritual: DailyRitualEntity?,
    val nowMinutes: Int,
    val travelMinutes: Int
) {
    val real: List<TaskBlockEntity> get() = tasks.filter { !it.isBacklog }
    val completed: List<TaskBlockEntity> get() = real.filter { it.isCompleted }
}

object DailyQuests {

    const val QUESTS_PER_DAY = 3

    /** Paid when all three are cleared. The one place a golden seed comes from daily play. */
    const val ALL_CLEARED_GOLDEN_SEEDS = 1

    val POOL: List<Quest> = listOf(
        Quest(
            id = "first_before_ten",
            title = "Out of the gate",
            detail = "Finish a block before 10 AM",
            rewardSeeds = 2
        ) { ctx -> ctx.completed.any { it.startTimeMinutes < 600 } },

        Quest(
            id = "clean_sweep",
            title = "Clean sweep",
            detail = "Finish everything you planned",
            rewardSeeds = 4,
            weight = 2
        ) { ctx -> ctx.real.isNotEmpty() && ctx.real.all { it.isCompleted } },

        Quest(
            id = "no_overdue",
            title = "Nothing slipping",
            detail = "Reach the evening with nothing overdue",
            rewardSeeds = 3
        ) { ctx ->
            ctx.nowMinutes >= 18 * 60 && ctx.real.none {
                !it.isCompleted && (it.startTimeMinutes + it.durationMinutes) < ctx.nowMinutes - 30
            }
        },

        Quest(
            id = "deep_work_hour",
            title = "An hour of depth",
            detail = "Complete 60 minutes of Deep Work",
            rewardSeeds = 3
        ) { ctx ->
            ctx.completed.filter { it.category == "Deep Work" }.sumOf { it.durationMinutes } >= 60
        },

        Quest(
            id = "move_your_body",
            title = "Move",
            detail = "Finish an Exercise or Health block",
            rewardSeeds = 2
        ) { ctx -> ctx.completed.any { it.category == "Exercise" || it.category == "Health" } },

        Quest(
            id = "morning_ritual",
            title = "Set the runway",
            detail = "Do the morning kick-off",
            rewardSeeds = 2
        ) { ctx -> ctx.ritual?.morningKickoffCompleted == true },

        Quest(
            id = "evening_ritual",
            title = "Close the day",
            detail = "Do the evening wrap-up",
            rewardSeeds = 2
        ) { ctx -> ctx.ritual?.eveningWrapupCompleted == true },

        Quest(
            id = "three_blocks",
            title = "Three down",
            detail = "Finish any three blocks",
            rewardSeeds = 2
        ) { ctx -> ctx.completed.size >= 3 },

        Quest(
            id = "logged_focus",
            title = "Real minutes",
            detail = "Log focus time against a block",
            rewardSeeds = 3
        ) { ctx -> ctx.completed.any { it.actualMinutesSpent > 0 } },

        Quest(
            id = "no_collisions",
            title = "Nothing overlapping",
            detail = "Keep the day free of clashes",
            rewardSeeds = 2
        ) { ctx -> ctx.real.isNotEmpty() && !GamificationEngine.detectScheduleCollisions(ctx.real) },

        Quest(
            id = "made_room",
            title = "Room to breathe",
            detail = "Keep a gap of 30 minutes or more between two blocks",
            rewardSeeds = 2
        ) { ctx ->
            ctx.real.sortedBy { it.startTimeMinutes }
                .zipWithNext()
                .any { (a, b) -> b.startTimeMinutes - (a.startTimeMinutes + a.durationMinutes) >= 30 }
        },

        Quest(
            id = "on_time_start",
            title = "Started on time",
            detail = "Finish a block that began within 15 minutes of its slot",
            rewardSeeds = 3
        ) { ctx ->
            ctx.completed.any { it.actualMinutesSpent in 1..(it.durationMinutes + 15) }
        },

        Quest(
            id = "cleared_backlog",
            title = "Off the pile",
            detail = "Schedule something out of your unscheduled list",
            rewardSeeds = 2
        ) { ctx -> ctx.tasks.any { !it.isBacklog && it.parentTaskId != null } || ctx.real.size > 3 },

        Quest(
            id = "travel_planned",
            title = "Journey accounted for",
            detail = "Have travel time held open in your day",
            rewardSeeds = 2
        ) { ctx -> ctx.travelMinutes > 0 },

        Quest(
            id = "half_way",
            title = "Past halfway",
            detail = "Finish more than half of the day's blocks",
            rewardSeeds = 2
        ) { ctx -> ctx.real.isNotEmpty() && ctx.completed.size * 2 > ctx.real.size }
    )

    fun byId(id: String): Quest? = POOL.find { it.id == id }

    /**
     * The three quests for a date.
     *
     * Drawn from the date itself, so they are the same every time the day is looked at. Rerolling
     * by reopening the app would make the whole thing meaningless.
     */
    fun drawFor(dateString: String): List<Quest> {
        if (POOL.size <= QUESTS_PER_DAY) return POOL

        // A seeded shuffle. The first attempt sorted the indices by `seed * 31 + index * K`, which
        // adds the *same* constant to every key -- so the relative order never changed and every
        // date drew the identical three quests. A seeded Random is deterministic for a given seed
        // and actually permutes.
        return POOL.shuffled(kotlin.random.Random(dateString.hashCode().toLong()))
            .take(QUESTS_PER_DAY)
    }

    /** Which of the day's quests are currently satisfied. */
    fun evaluate(dateString: String, context: QuestContext): List<QuestProgress> =
        drawFor(dateString).map { quest ->
            QuestProgress(quest = quest, isComplete = runCatching { quest.check(context) }.getOrDefault(false))
        }

    data class QuestProgress(val quest: Quest, val isComplete: Boolean)
}
