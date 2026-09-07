package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.ActivityMatcher
import kotlin.math.roundToInt

/**
 * Learns how long things actually take you.
 *
 * Everyone underestimates, and they underestimate consistently and by category: the person who
 * thinks a workout is 45 minutes has thought that for a year while spending 70. The app already
 * records both numbers — the estimate on the block and the minutes logged against it — and until
 * now did nothing with the pair beyond drawing them on a chart.
 *
 * This is the one piece of the app that gets better the longer it is used, and it is honest:
 * every number comes from blocks the user genuinely finished. Auto-settled leftovers are excluded
 * — they carry the planned duration by definition, so counting them would teach the app that its
 * own guesses were right.
 *
 * The median, not the mean. One three-hour "quick email" would otherwise drag every estimate up
 * for a month.
 */
object DurationLearner {

    /** Below this there is not enough evidence to correct anybody's guess. */
    const val MIN_SAMPLES = 4

    /** Ignore corrections smaller than this: nobody needs to be told to add four minutes. */
    const val MIN_MEANINGFUL_MINUTES = 5

    /** A ratio beyond this is a data-entry accident, not a pattern. */
    private const val MAX_PLAUSIBLE_RATIO = 4.0

    /**
     * What the history says about one kind of task.
     *
     * [ratio] above 1 means it reliably takes longer than planned.
     */
    data class Insight(
        val label: String,
        val sampleCount: Int,
        val ratio: Double,
        val medianPlannedMinutes: Int,
        val medianActualMinutes: Int
    ) {
        val isUnderestimated: Boolean get() = ratio > 1.0
        val driftMinutes: Int get() = medianActualMinutes - medianPlannedMinutes

        /** Whether this is worth showing a person, as opposed to being technically true. */
        val isWorthSaying: Boolean
            get() = sampleCount >= MIN_SAMPLES && kotlin.math.abs(driftMinutes) >= MIN_MEANINGFUL_MINUTES

        fun describe(): String {
            val minutes = kotlin.math.abs(driftMinutes)
            return if (isUnderestimated) {
                "$label runs about $minutes min longer than you plan for."
            } else {
                "$label takes about $minutes min less than you give it."
            }
        }

        /** [planned] corrected by what actually happens, rounded to the nearest five minutes. */
        fun adjust(planned: Int): Int {
            if (!isWorthSaying) return planned
            val corrected = (planned * ratio).roundToInt()
            return ((corrected + 2) / 5) * 5
        }
    }

    /**
     * Per-category insight from history.
     *
     * Category rather than title by default, because titles are too sparse to learn from: a person
     * has hundreds of "Work" blocks and three called "Draft the Henderson deck".
     */
    fun byCategory(history: List<TaskBlockEntity>): Map<String, Insight> =
        usable(history)
            .groupBy { it.category }
            .mapNotNull { (category, tasks) -> insightFor(category, tasks)?.let { category to it } }
            .toMap()

    /**
     * Insight for one recurring activity, when there is enough of it.
     *
     * Falls back to the category when a specific activity is too rare — a specific answer beats a
     * general one, and a general one beats nothing.
     */
    fun forTask(history: List<TaskBlockEntity>, title: String, category: String): Insight? {
        val key = ActivityMatcher.activityKey(title)
        val sameActivity = usable(history).filter { ActivityMatcher.activityKey(it.title) == key }
        val specific = insightFor(title.trim().ifBlank { category }, sameActivity)
        if (specific != null && specific.isWorthSaying) return specific
        return byCategory(history)[category]?.takeIf { it.isWorthSaying }
    }

    /** The insights worth telling somebody about, biggest drift first. */
    fun highlights(history: List<TaskBlockEntity>): List<Insight> =
        byCategory(history).values
            .filter { it.isWorthSaying }
            .sortedByDescending { kotlin.math.abs(it.driftMinutes) }

    /**
     * Blocks that can teach us anything.
     *
     * A block only counts when the user genuinely finished it and real minutes were logged against
     * it. Auto-settled days are excluded on principle: they record the plan, not the day.
     */
    private fun usable(history: List<TaskBlockEntity>): List<TaskBlockEntity> = history.filter {
        !it.isBacklog &&
            it.isCompleted &&
            !it.wasAutoSettled &&
            it.actualMinutesSpent > 0 &&
            it.durationMinutes > 0 &&
            it.actualMinutesSpent <= it.durationMinutes * MAX_PLAUSIBLE_RATIO
    }

    private fun insightFor(label: String, tasks: List<TaskBlockEntity>): Insight? {
        if (tasks.size < MIN_SAMPLES) return null
        val planned = median(tasks.map { it.durationMinutes })
        val actual = median(tasks.map { it.actualMinutesSpent })
        if (planned <= 0) return null
        return Insight(
            label = label,
            sampleCount = tasks.size,
            ratio = actual.toDouble() / planned,
            medianPlannedMinutes = planned,
            medianActualMinutes = actual
        )
    }

    private fun median(values: List<Int>): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else ((sorted[middle - 1] + sorted[middle]) / 2.0).roundToInt()
    }
}
