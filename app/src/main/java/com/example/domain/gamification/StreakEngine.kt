package com.example.domain.gamification

import com.example.data.local.MascotProfileEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * How a streak advances, survives a bad day, or ends.
 *
 * Streaks are the strongest retention mechanic there is and also the most commonly botched one:
 * the standard version breaks on the first missed day, and a person who loses ninety days in one
 * bad evening does not start again, they uninstall. So a missed day spends a freeze if one is
 * banked, and only ends the streak when there is nothing left to spend.
 *
 * The other deliberate choice: a day with nothing planned neither advances nor breaks a streak.
 * Rest days are not failures, and an app that punishes them is telling people not to rest.
 */
object StreakEngine {

    /** A day counts as kept once this share of its blocks are done. */
    const val KEPT_THRESHOLD = 0.8f

    /** Seeds a freeze costs. Cheap enough to hold one, dear enough to be a real choice. */
    const val FREEZE_COST_SEEDS = 8

    /** Nobody needs a fortnight of insurance; hoarding freezes would defeat the point. */
    const val MAX_FREEZES = 3

    /** What happened when a day was rolled into the streak. */
    enum class Outcome {
        /** The day was kept and the streak grew. */
        EXTENDED,

        /** Nothing was planned, so nothing changed. */
        RESTED,

        /** The day was missed, and a banked freeze covered it. */
        FROZEN,

        /** The day was missed with nothing to spend. The streak is over. */
        BROKEN,

        /** This date was already counted. */
        ALREADY_COUNTED
    }

    data class Result(val profile: MascotProfileEntity, val outcome: Outcome)

    /**
     * Rolls one finished day into the streak.
     *
     * @param dateString the day being closed, `yyyy-MM-dd`.
     * @param plannedBlocks how many non-backlog blocks the day held.
     * @param completedBlocks how many of them were finished.
     */
    fun closeDay(
        profile: MascotProfileEntity,
        dateString: String,
        plannedBlocks: Int,
        completedBlocks: Int
    ): Result {
        if (dateString.isBlank() || dateString == profile.lastStreakDate) {
            return Result(profile, Outcome.ALREADY_COUNTED)
        }

        // Nothing planned is not a failure. It is also not an achievement, so the streak holds
        // where it is and the date is recorded so the day cannot be judged twice.
        if (plannedBlocks == 0) {
            return Result(profile.copy(lastStreakDate = dateString), Outcome.RESTED)
        }

        val kept = completedBlocks.toFloat() / plannedBlocks >= KEPT_THRESHOLD
        if (kept) {
            // A gap in the middle still ends a run, however good today was: a streak means
            // consecutive days, and quietly forgiving a gap makes the number a lie.
            val continues = isDayAfter(profile.lastStreakDate, dateString) || profile.lastStreakDate.isBlank()
            val newStreak = if (continues) profile.currentStreakDays + 1 else 1
            return Result(
                profile.copy(
                    currentStreakDays = newStreak,
                    bestStreakDays = maxOf(profile.bestStreakDays, newStreak),
                    lastStreakDate = dateString
                ),
                Outcome.EXTENDED
            )
        }

        if (profile.streakFreezes > 0) {
            return Result(
                profile.copy(
                    streakFreezes = profile.streakFreezes - 1,
                    lastStreakDate = dateString
                ),
                Outcome.FROZEN
            )
        }

        return Result(
            profile.copy(currentStreakDays = 0, lastStreakDate = dateString),
            Outcome.BROKEN
        )
    }

    /** Buys a freeze, if there are seeds for it and room to hold it. */
    fun buyFreeze(profile: MascotProfileEntity): MascotProfileEntity? {
        if (profile.streakFreezes >= MAX_FREEZES) return null
        if (profile.seedsAvailable < FREEZE_COST_SEEDS) return null
        return profile.copy(
            seedsAvailable = profile.seedsAvailable - FREEZE_COST_SEEDS,
            streakFreezes = profile.streakFreezes + 1
        )
    }

    /** True when [later] is the calendar day immediately after [earlier]. */
    fun isDayAfter(earlier: String, later: String): Boolean {
        val earlierDate = runCatching { FORMAT.parse(earlier) }.getOrNull() ?: return false
        val laterDate = runCatching { FORMAT.parse(later) }.getOrNull() ?: return false
        val cursor = Calendar.getInstance().apply {
            time = earlierDate
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return FORMAT.format(cursor.time) == FORMAT.format(laterDate)
    }

    /** Something to say about where the streak stands. */
    fun describe(profile: MascotProfileEntity): String = when {
        profile.currentStreakDays == 0 -> "No streak yet — finish today to start one."
        profile.currentStreakDays == 1 -> "Day one. Come back tomorrow and it's a streak."
        profile.streakFreezes > 0 ->
            "${profile.currentStreakDays} days · ${profile.streakFreezes} freeze${if (profile.streakFreezes == 1) "" else "s"} banked"
        else -> "${profile.currentStreakDays} days — no freeze banked, so today counts."
    }

    private val FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
}
