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
    }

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
