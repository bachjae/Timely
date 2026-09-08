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
    // The day, in plain numbers
    // --------------------------------------------------------------------------------

    /**
     * What is actually left of today.
     *
     * This replaces the Daily Harmony Score, which was a weighted percentage over four components
     * -- adherence, travel buffers, rituals and rest. Two problems, and the second is the fatal
     * one. It could not be read: "63%" tells you nothing about what to do, and it stuck at exactly
     * that figure for anyone who finished every block but skipped the rituals. And a quarter of it
     * hung on two ceremonies that only ever appeared behind a tap on the ring itself, so most of
     * the number measured something the user had never been shown.
     *
     * A count cannot have that problem. "3 of 7 done, 2h 15m left" is checkable against the
     * screen, needs no explanation, and every part of it is something the user did or planned.
     */
    data class DayProgress(
        val done: Int,
        val total: Int,
        /** Planned minutes still ahead of the user: blocks not yet done, ignoring time already gone. */
        val minutesLeft: Int,
        val overdue: Int
    ) {
        val hasPlan: Boolean get() = total > 0

        val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total

        val isCleared: Boolean get() = total > 0 && done == total

        /** The line under the greeting. Says the count first, because that is the useful half. */
        val headline: String
            get() = when {
                total == 0 -> "Nothing scheduled"
                isCleared -> "All $total done"
                else -> "$done of $total done · ${formatSpan(minutesLeft)} left"
            }

        /** The short form for the ring, which has room for about five characters. */
        val ringLabel: String get() = if (total == 0) "—" else "$done/$total"

        private fun formatSpan(minutes: Int): String {
            val hours = minutes / 60
            val rest = minutes % 60
            return when {
                minutes <= 0 -> "0m"
                hours == 0 -> "${rest}m"
                rest == 0 -> "${hours}h"
                else -> "${hours}h ${rest}m"
            }
        }
    }

    /**
     * Today's progress, counted rather than scored.
     *
     * Auto-settled blocks -- a passed day's leftovers marked done by the clock -- are not counted
     * as done, for the same reason the streak stopped counting them.
     */
    fun computeDayProgress(todayTasks: List<TaskBlockEntity>, nowMinutesOfDay: Int): DayProgress {
        val real = todayTasks.filter { !it.isBacklog }
        val done = real.count { it.isCompleted && !it.wasAutoSettled }
        val remaining = real.filter { !it.isCompleted }

        return DayProgress(
            done = done,
            total = real.size,
            minutesLeft = remaining.sumOf { it.durationMinutes + it.travelTimeMinutes },
            overdue = remaining.count {
                (it.startTimeMinutes + it.durationMinutes) < nowMinutesOfDay - OVERDUE_GRACE_MINUTES
            }
        )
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

    fun evaluateContract(todayTasks: List<TaskBlockEntity>): ContractProgress {
        val real = todayTasks.filter { !it.isBacklog }

        // Two of the three objectives are satisfied by absence -- no blocks means no collisions
        // and no afternoon left to triage. On a day with nothing scheduled that reported real
        // progress for having done nothing, so an empty day clears no objectives.
        if (real.isEmpty()) return ContractProgress(false, false, false)

        // Deliberately no longer satisfied by the morning kick-off ceremony. That dialogue only
        // ever appeared behind a tap on the score ring, so an objective it could tick was an
        // objective the user had no way of understanding.
        val morningAnchorDone = real.any { it.startTimeMinutes < 12 * 60 && it.isCompleted }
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
