package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * What the week actually was.
 *
 * A planner shows you tomorrow and hides last Tuesday, so the same mistake gets made every week
 * and nobody sees the shape of it. The day-level numbers already exist; the useful information is
 * only visible over seven of them — that Wednesdays collapse, that "Deep Work" is the category
 * that keeps getting dropped, that one task has now been pushed forward four times.
 *
 * Nothing here is invented. Auto-settled blocks — a passed day's leftovers, marked done by the
 * clock — are counted as *not* done, because that is what happened. A review that congratulates
 * you for days you did not turn up is worth less than no review.
 */
object WeeklyReview {

    /** A task pushed this many times is a task that is not going to happen as written. */
    const val REPEAT_SLIP_THRESHOLD = 3

    data class DaySummary(
        val dateString: String,
        val label: String,
        val planned: Int,
        val completed: Int,
        val plannedMinutes: Int,
        val actualMinutes: Int
    ) {
        val hasPlan: Boolean get() = planned > 0
        val completionFraction: Float get() = if (planned == 0) 0f else completed.toFloat() / planned
    }

    data class CategorySummary(
        val category: String,
        val plannedMinutes: Int,
        val actualMinutes: Int,
        val completed: Int,
        val planned: Int
    ) {
        val completionFraction: Float get() = if (planned == 0) 0f else completed.toFloat() / planned

        /** Positive when the category ran over the time set aside for it. */
        val driftMinutes: Int get() = actualMinutes - plannedMinutes
    }

    /** Something that kept being moved rather than done. */
    data class Slip(val title: String, val timesCarried: Int)

    data class Review(
        val startDate: String,
        val endDate: String,
        val days: List<DaySummary>,
        val categories: List<CategorySummary>,
        val slips: List<Slip>,
        val plannedBlocks: Int,
        val completedBlocks: Int,
        val loggedMinutes: Int
    ) {
        val hasData: Boolean get() = plannedBlocks > 0

        val completionFraction: Float
            get() = if (plannedBlocks == 0) 0f else completedBlocks.toFloat() / plannedBlocks

        /** The day that went best, among days that actually had a plan. */
        val bestDay: DaySummary? get() = days.filter { it.hasPlan }.maxByOrNull { it.completionFraction }

        val hardestDay: DaySummary? get() = days.filter { it.hasPlan }.minByOrNull { it.completionFraction }

        /**
         * One honest sentence about the week.
         *
         * Deliberately not congratulatory by default: a review that says "great week!" whatever
         * happened is the kind of thing people stop reading by the third Sunday.
         */
        fun headline(): String {
            if (!hasData) return "Nothing was scheduled this week."
            val percent = (completionFraction * 100).roundToInt()
            val hours = loggedMinutes / 60
            val minutes = loggedMinutes % 60
            val logged = when {
                loggedMinutes == 0 -> "nothing logged"
                hours == 0 -> "${minutes}m logged"
                else -> "${hours}h ${minutes}m logged"
            }
            return "$completedBlocks of $plannedBlocks blocks done — $percent%, $logged."
        }
    }

    private val DAY_FORMAT = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val LABEL_FORMAT = SimpleDateFormat("EEE d", Locale.getDefault())

    /**
     * Reviews the seven days ending on [endDateString] inclusive.
     *
     * A trailing window rather than a calendar week: someone opening this on a Thursday wants the
     * last seven days, not four days and a stub.
     */
    fun build(allTasks: List<TaskBlockEntity>, endDateString: String, days: Int = 7): Review {
        val dates = datesEndingAt(endDateString, days)
        val window = allTasks.filter { !it.isBacklog && it.dateString in dates }

        val daySummaries = dates.map { date ->
            val onDay = window.filter { it.dateString == date }
            DaySummary(
                dateString = date,
                label = labelFor(date),
                planned = onDay.size,
                completed = onDay.count { it.genuinelyDone },
                plannedMinutes = onDay.sumOf { it.durationMinutes },
                actualMinutes = onDay.sumOf { it.actualMinutesSpent }
            )
        }

        val categories = window
            .groupBy { it.category }
            .map { (category, tasks) ->
                CategorySummary(
                    category = category,
                    plannedMinutes = tasks.sumOf { it.durationMinutes },
                    actualMinutes = tasks.sumOf { it.actualMinutesSpent },
                    completed = tasks.count { it.genuinelyDone },
                    planned = tasks.size
                )
            }
            .sortedByDescending { it.plannedMinutes }

        return Review(
            startDate = dates.first(),
            endDate = dates.last(),
            days = daySummaries,
            categories = categories,
            slips = findSlips(window),
            plannedBlocks = window.size,
            completedBlocks = window.count { it.genuinelyDone },
            loggedMinutes = window.sumOf { it.actualMinutesSpent }
        )
    }

    /**
     * Tasks that appear on several days of the week without ever being finished.
     *
     * The app has no "carried forward" field, so this reads the pattern instead: the same title,
     * on three or more separate days, still not done. That is what being carried forward looks
     * like from the outside, and it is the single most useful thing a review can point at —
     * usually the task is too big, or it is not actually going to happen.
     */
    private fun findSlips(window: List<TaskBlockEntity>): List<Slip> = window
        .filter { !it.genuinelyDone }
        .groupBy { it.title.trim().lowercase(Locale.getDefault()) }
        .filter { (title, occurrences) ->
            title.isNotBlank() && occurrences.map { it.dateString }.distinct().size >= REPEAT_SLIP_THRESHOLD
        }
        .map { (_, occurrences) ->
            Slip(
                title = occurrences.first().title,
                timesCarried = occurrences.map { it.dateString }.distinct().size
            )
        }
        .sortedByDescending { it.timesCarried }

    /** Done because the user said so — not because the day ended. */
    private val TaskBlockEntity.genuinelyDone: Boolean get() = isCompleted && !wasAutoSettled

    private fun datesEndingAt(endDateString: String, days: Int): List<String> {
        val parsed = runCatching { DAY_FORMAT.parse(endDateString) }.getOrNull()
            ?: return listOf(endDateString)
        val cursor = Calendar.getInstance().apply {
            time = parsed
            add(Calendar.DAY_OF_YEAR, -(days - 1))
        }
        return (0 until days).map {
            DAY_FORMAT.format(cursor.time).also { _ -> cursor.add(Calendar.DAY_OF_YEAR, 1) }
        }
    }

    private fun labelFor(dateString: String): String =
        runCatching { LABEL_FORMAT.format(DAY_FORMAT.parse(dateString)!!) }.getOrDefault(dateString)
}
