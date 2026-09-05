package com.example.domain.gamification

import com.example.data.local.DailyRitualEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure functions that turn the real calendar state (tasks, rituals, mascot profile) into
 * Timmy's mood, the Daily Harmony Score, and the Daily Contract objectives. Nothing here
 * is decorative -- every number is computed from the user's actual schedule.
 */
object GamificationEngine {

    private const val OVERDUE_GRACE_MINUTES = 30
    private const val HUNGRY_AFTER_HOURS = 3
    private const val ENERGY_DECAY_PER_HOUR = 0.03f
    private const val FEED_ENERGY_GAIN = 0.22f
    private const val FEED_XP_GAIN = 25

    // --------------------------------------------------------------------------------
    // Mood
    // --------------------------------------------------------------------------------

    /** [todayTasks] must already be filtered to non-backlog blocks scheduled for *today*. */
    fun evaluateMood(
        todayTasks: List<TaskBlockEntity>,
        profile: MascotProfileEntity,
        nowMinutesOfDay: Int,
        nowMillis: Long
    ): HamsterMood {
        val overdue = todayTasks.firstOrNull {
            !it.isCompleted && (it.startTimeMinutes + it.durationMinutes) < nowMinutesOfDay - OVERDUE_GRACE_MINUTES
        }
        if (overdue != null) return HamsterMood.ANGRY_OVERDUE

        if (detectScheduleCollisions(todayTasks)) return HamsterMood.ANXIOUS_OVERLAP

        val hoursSinceFed = if (profile.lastFedTimestamp <= 0L) Long.MAX_VALUE
            else (nowMillis - profile.lastFedTimestamp) / (1000 * 60 * 60)
        if (profile.seedsAvailable > 0 && hoursSinceFed >= HUNGRY_AFTER_HOURS) return HamsterMood.HUNGRY

        val isWorkingNow = todayTasks.any {
            !it.isCompleted && it.startTimeMinutes <= nowMinutesOfDay && (it.startTimeMinutes + it.durationMinutes) >= nowMinutesOfDay
        }
        if (isWorkingNow) return HamsterMood.WORKING

        if (nowMinutesOfDay >= 21 * 60) return HamsterMood.RESTING

        return HamsterMood.FLOW_HAPPY
    }

    fun buildMoodContext(todayTasks: List<TaskBlockEntity>, nowMinutesOfDay: Int): MoodContext {
        val completed = todayTasks.count { it.isCompleted }
        val overdue = todayTasks.firstOrNull {
            !it.isCompleted && (it.startTimeMinutes + it.durationMinutes) < nowMinutesOfDay - OVERDUE_GRACE_MINUTES
        }
        val active = todayTasks.firstOrNull {
            !it.isCompleted && it.startTimeMinutes <= nowMinutesOfDay && (it.startTimeMinutes + it.durationMinutes) >= nowMinutesOfDay
        }
        return MoodContext(
            completedCount = completed,
            totalCount = todayTasks.size,
            overdueTaskTitle = overdue?.title,
            overdueMinutes = overdue?.let { nowMinutesOfDay - (it.startTimeMinutes + it.durationMinutes) } ?: 0,
            activeTaskTitle = active?.title
        )
    }

    /** True if any two non-buffer blocks scheduled for the day overlap in time. */
    fun detectScheduleCollisions(tasks: List<TaskBlockEntity>): Boolean {
        val real = tasks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        for (i in 0 until real.size - 1) {
            val a = real[i]
            val b = real[i + 1]
            if (b.startTimeMinutes < a.startTimeMinutes + a.durationMinutes) return true
        }
        return false
    }

    // --------------------------------------------------------------------------------
    // Autopilot Energy
    // --------------------------------------------------------------------------------

    /** Energy decays gently over time since the last feed -- computed on read, never persisted continuously. */
    fun currentEnergy(profile: MascotProfileEntity, nowMillis: Long): Float {
        if (profile.lastFedTimestamp <= 0L) return profile.autopilotEnergy.coerceIn(0f, 1f)
        val hoursSince = (nowMillis - profile.lastFedTimestamp) / (1000f * 60f * 60f)
        return (profile.autopilotEnergy - hoursSince * ENERGY_DECAY_PER_HOUR).coerceIn(0f, 1f)
    }

    /** Applies one feed action: +seed spent, +XP, energy topped up, level-up handled. Returns the updated profile. */
    fun applyFeed(profile: MascotProfileEntity, nowMillis: Long): MascotProfileEntity {
        if (profile.seedsAvailable <= 0) return profile
        val energyNow = currentEnergy(profile, nowMillis)
        var xp = profile.currentXp + FEED_XP_GAIN
        var level = profile.level
        var xpToNext = profile.xpToNextLevel
        while (xp >= xpToNext) {
            xp -= xpToNext
            level += 1
            xpToNext = xpRequiredForLevel(level)
        }
        return profile.copy(
            seedsAvailable = profile.seedsAvailable - 1,
            currentXp = xp,
            level = level,
            xpToNextLevel = xpToNext,
            autopilotEnergy = (energyNow + FEED_ENERGY_GAIN).coerceIn(0f, 1f),
            lastFedTimestamp = nowMillis
        )
    }

    fun xpRequiredForLevel(level: Int): Int = 100 + (level - 1) * 40

    /**
     * How well Timmy knows you, not how senior he is. He is a companion who keeps an eye on the
     * day and speaks up -- the ladder measures the relationship, not a rank in service.
     */
    fun rankTitleForLevel(level: Int): String = when {
        level >= 10 -> "Constant Companion"
        level >= 7 -> "Trusted Companion"
        level >= 4 -> "Sidekick"
        level >= 2 -> "Buddy"
        else -> "New Friend"
    }

    // --------------------------------------------------------------------------------
    // Harmony score
    // --------------------------------------------------------------------------------

    data class HarmonyBreakdown(
        val adherence: Int,
        val buffers: Int,
        val rituals: Int,
        val breaks: Int
    ) {
        val total: Int get() = ((adherence * 0.30) + (buffers * 0.25) + (rituals * 0.25) + (breaks * 0.20)).roundToInt()

        /**
         * The single most valuable thing the user could do next, and what it would take the score to.
         *
         * A bare percentage is close to useless: someone who finishes every block but never does a
         * ritual and never schedules rest sits at exactly 63% forever (30 + 25 + 0 + 8) with no
         * indication that the other two levers exist. This names the biggest gap and prices it, so
         * the number becomes an instruction instead of a verdict.
         *
         * Returns null when there is nothing worth suggesting -- a full score, or a day with
         * nothing on it at all.
         */
        val nextStep: NextStep?
            get() {
                val gaps = listOf(
                    NextStep(
                        "Do your day's rituals",
                        RITUAL_WEIGHT,
                        gain(rituals, RITUAL_WEIGHT),
                        Kind.RITUAL
                    ).takeIf { rituals < 100 },
                    NextStep(
                        "Schedule something restful — a walk, a meal, someone you like",
                        BREAK_WEIGHT,
                        gain(breaks, BREAK_WEIGHT),
                        Kind.REST
                    ).takeIf { breaks < 100 },
                    NextStep(
                        "Finish what's left on the day",
                        ADHERENCE_WEIGHT,
                        gain(adherence, ADHERENCE_WEIGHT),
                        Kind.FINISH
                    ).takeIf { adherence < 100 },
                    NextStep(
                        "Give the blocks with a location some travel time",
                        BUFFER_WEIGHT,
                        gain(buffers, BUFFER_WEIGHT),
                        Kind.TRAVEL
                    ).takeIf { buffers < 100 }
                ).filterNotNull()

                return gaps.maxByOrNull { it.pointsAvailable }
            }

        private fun gain(component: Int, weight: Double): Int =
            ((100 - component) * weight).roundToInt()
    }

    /**
     * A suggestion the score can make about itself.
     *
     * [kind] is what makes it more than a sentence: the UI routes a tap to the screen or dialog
     * that actually does the thing. Telling someone to do their evening wrap-up while offering no
     * way to reach it -- which is exactly what shipped -- is worse than saying nothing.
     */
    data class NextStep(
        val action: String,
        val weight: Double,
        /** How many points of the total this would be worth. */
        val pointsAvailable: Int,
        val kind: Kind
    )

    /** What a [NextStep] wants the app to open. */
    enum class Kind { RITUAL, REST, FINISH, TRAVEL }

    private const val ADHERENCE_WEIGHT = 0.30
    private const val BUFFER_WEIGHT = 0.25
    private const val RITUAL_WEIGHT = 0.25
    private const val BREAK_WEIGHT = 0.20

    fun computeHarmonyScore(todayTasks: List<TaskBlockEntity>, ritual: DailyRitualEntity?): HarmonyBreakdown {
        val real = todayTasks.filter { !it.isBacklog }

        // Rituals stand on their own; the rest of the score describes how a planned day held
        // together, so a day with nothing planned scores nothing rather than scoring well by
        // default. Awarding full adherence for an empty schedule reported doing nothing as
        // perfect execution.
        if (real.isEmpty()) {
            return HarmonyBreakdown(adherence = 0, buffers = 0, rituals = ritualScore(ritual), breaks = 0)
        }

        // Adherence: share of scheduled blocks actually completed.
        val adherence = ((real.count { it.isCompleted }.toDouble() / real.size) * 100).roundToInt()

        // Buffers: share of location-change blocks that have a positive travel buffer, penalized by any collisions.
        val locationChanges = real.filter { it.location.isNotBlank() }
        val bufferedShare = if (locationChanges.isEmpty()) 100
            else ((locationChanges.count { it.travelTimeMinutes > 0 }.toDouble() / locationChanges.size) * 100).roundToInt()
        val buffers = if (detectScheduleCollisions(real)) (bufferedShare - 30).coerceAtLeast(0) else bufferedShare

        val rituals = ritualScore(ritual)

        // Breaks: rest-oriented categories (Health / Relationship) present & completed today.
        val restBlocks = real.filter { it.category == "Health" || it.category == "Relationship" }
        val breaks = when {
            restBlocks.isEmpty() -> 40 // neutral -- no rest block planned at all
            restBlocks.any { it.isCompleted } -> 100
            else -> 60 // planned but not yet completed
        }

        return HarmonyBreakdown(adherence = adherence, buffers = buffers, rituals = rituals, breaks = breaks)
    }

    /** Morning kickoff + evening wrap-up completion, independent of what was scheduled. */
    private fun ritualScore(ritual: DailyRitualEntity?): Int = when {
        ritual == null -> 0
        ritual.morningKickoffCompleted && ritual.eveningWrapupCompleted -> 100
        ritual.morningKickoffCompleted || ritual.eveningWrapupCompleted -> 50
        else -> 0
    }

    // --------------------------------------------------------------------------------
    // Daily Contract ("The Heist")
    // --------------------------------------------------------------------------------

    data class ContractProgress(
        val morningAnchorDone: Boolean,
        val zeroOverlapsDone: Boolean,
        val afternoonTriageDone: Boolean
    ) {
        val completedCount: Int get() = listOf(morningAnchorDone, zeroOverlapsDone, afternoonTriageDone).count { it }
        val allDone: Boolean get() = completedCount == 3
    }

    fun evaluateContract(todayTasks: List<TaskBlockEntity>, ritual: DailyRitualEntity?): ContractProgress {
        val real = todayTasks.filter { !it.isBacklog }

        // Two of the three objectives are satisfied by absence -- no blocks means no collisions
        // and no afternoon left to triage. On a day with nothing scheduled that reported real
        // progress for having done nothing, so an empty day clears no objectives.
        if (real.isEmpty()) return ContractProgress(false, false, false)

        val morningAnchorDone = real.any { it.startTimeMinutes < 12 * 60 && it.isCompleted } ||
            (ritual?.morningKickoffCompleted == true && real.none { it.startTimeMinutes < 12 * 60 })
        val zeroOverlapsDone = !detectScheduleCollisions(real)
        val afternoonTasks = real.filter { it.startTimeMinutes >= 12 * 60 }
        val afternoonTriageDone = afternoonTasks.isEmpty() || afternoonTasks.all { it.isCompleted }
        return ContractProgress(morningAnchorDone, zeroOverlapsDone, afternoonTriageDone)
    }

    // --------------------------------------------------------------------------------
    // Seed economy hooks (called by the ViewModel on real user actions)
    // --------------------------------------------------------------------------------

    fun grantSeeds(profile: MascotProfileEntity, count: Int = 1): MascotProfileEntity = profile.copy(
        seedsAvailable = profile.seedsAvailable + count,
        totalSeedsHarvested = profile.totalSeedsHarvested + max(0, count)
    )
}
