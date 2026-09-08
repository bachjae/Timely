package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity

/**
 * Puts backlog tasks into the holes in a day.
 *
 * A backlog is where intentions go to die. Everything in it is something the user meant to do and
 * never gave a time to, and the app already knows where the day is empty — so asking them to open
 * a form and pick a slot is asking them to do arithmetic the app can do.
 *
 * Deliberately conservative about what it will do:
 *
 * - It never moves, shortens or overlaps anything already on the day. A plan the user made is not
 *   raw material.
 * - It only fills gaps inside the day's own working window, so nothing lands at 6am on a Sunday.
 * - It fits whole tasks. Splitting a two-hour task across three gaps produces three fragments
 *   nobody does, and quietly halving one is a lie about what was scheduled.
 * - A day off takes only personal blocks, matching what Auto-Schedule does.
 *
 * Longest task first, into the tightest gap that still holds it: the big awkward items are the
 * ones that never fit anywhere later, and spending a large gap on a ten-minute errand is what
 * leaves them stranded.
 */
object GapFiller {

    /** Below this a gap is not worth offering — it is the walk between two things. */
    const val MIN_USABLE_GAP_MINUTES = 15

    /** Breathing room kept either side of what is already scheduled. */
    const val EDGE_PADDING_MINUTES = 5

    data class Gap(val startMinutes: Int, val endMinutes: Int) {
        val lengthMinutes: Int get() = endMinutes - startMinutes
    }

    /**
     * What filling the day would do.
     *
     * [placed] are backlog rows rewritten onto the day; [unplaced] are the ones nothing fitted, so
     * the caller can say which rather than silently dropping them.
     */
    data class Plan(
        val placed: List<TaskBlockEntity>,
        val unplaced: List<TaskBlockEntity>,
        val remainingGapMinutes: Int
    ) {
        val isEmpty: Boolean get() = placed.isEmpty()

        fun describe(): String = when {
            placed.isEmpty() && unplaced.isEmpty() -> "Nothing in the backlog to place."
            placed.isEmpty() -> "No gap big enough for what's waiting."
            unplaced.isEmpty() -> "Placed ${placed.size} ${blocks(placed.size)} into today's gaps."
            else ->
                "Placed ${placed.size} ${blocks(placed.size)}; ${unplaced.size} still " +
                    "${if (unplaced.size == 1) "needs" else "need"} room."
        }

        private fun blocks(count: Int) = if (count == 1) "task" else "tasks"
    }

    /**
     * The free stretches of [hours] not taken by [dayBlocks].
     *
     * Padding is applied against neighbours only, never against the edges of the working window:
     * the window is already the boundary the user chose.
     */
    fun findGaps(dayBlocks: List<TaskBlockEntity>, hours: DayHours): List<Gap> {
        val occupied = dayBlocks
            .filter { !it.isBacklog }
            .map { it.startTimeMinutes to it.startTimeMinutes + it.durationMinutes }
            .sortedBy { it.first }

        val gaps = mutableListOf<Gap>()
        var cursor = hours.start

        for ((blockStart, blockEnd) in occupied) {
            val usableUntil = blockStart - EDGE_PADDING_MINUTES
            if (usableUntil - cursor >= MIN_USABLE_GAP_MINUTES) {
                gaps += Gap(cursor, usableUntil)
            }
            cursor = maxOf(cursor, blockEnd + EDGE_PADDING_MINUTES)
        }

        if (hours.end - cursor >= MIN_USABLE_GAP_MINUTES) {
            gaps += Gap(cursor, hours.end)
        }

        return gaps
    }

    /**
     * Works out where the backlog would go.
     *
     * @param notBefore the earliest minute anything may be placed at. Pass the current time when
     *   filling today, so nothing is scheduled into a moment that has already gone; pass -1 for a
     *   future day.
     */
    fun plan(
        dayBlocks: List<TaskBlockEntity>,
        backlog: List<TaskBlockEntity>,
        hours: DayHours,
        dateString: String,
        notBefore: Int = -1
    ): Plan {
        val candidates = backlog
            .filter { it.isBacklog }
            .filter { !hours.isDayOff || !WeeklyHours.isWorkCategory(it.category) }
            .sortedByDescending { it.durationMinutes }

        val gaps = findGaps(dayBlocks, hours)
            .mapNotNull { gap ->
                val start = maxOf(gap.startMinutes, notBefore)
                Gap(start, gap.endMinutes).takeIf { it.lengthMinutes >= MIN_USABLE_GAP_MINUTES }
            }
            .toMutableList()

        val placed = mutableListOf<TaskBlockEntity>()
        val unplaced = mutableListOf<TaskBlockEntity>()

        for (task in candidates) {
            val needed = task.durationMinutes.coerceAtLeast(MIN_USABLE_GAP_MINUTES)
            // The tightest gap that still holds it, so a long stretch is kept for something long.
            val index = gaps.withIndex()
                .filter { it.value.lengthMinutes >= needed }
                .minByOrNull { it.value.lengthMinutes }
                ?.index

            if (index == null) {
                unplaced += task
                continue
            }

            val gap = gaps[index]
            placed += task.copy(
                isBacklog = false,
                dateString = dateString,
                startTimeMinutes = gap.startMinutes,
                // Placed by the app, not chosen by the user: Auto-Schedule stays free to move it.
                hasFixedTime = false
            )

            val remainder = Gap(gap.startMinutes + needed + EDGE_PADDING_MINUTES, gap.endMinutes)
            if (remainder.lengthMinutes >= MIN_USABLE_GAP_MINUTES) gaps[index] = remainder else gaps.removeAt(index)
        }

        return Plan(
            placed = placed,
            unplaced = unplaced,
            remainingGapMinutes = gaps.sumOf { it.lengthMinutes }
        )
    }
}
