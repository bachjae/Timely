package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity

/**
 * What to do with the rest of the day when you are behind.
 *
 * The single most common thing that happens to a time-blocked day, and the app had no answer for
 * it. A block overruns by forty minutes and every later block is now a lie; the choice was to drag
 * each one by hand or watch the day report itself as failed. Neither is a plan.
 *
 * The honest version of "push everything back" has to admit that a day has an end. Shifting six
 * blocks by forty minutes does not create forty minutes — something comes off the day, and saying
 * which is the useful part. So the last thing that no longer fits goes back to the backlog, by
 * name, rather than being quietly squeezed or left overlapping midnight.
 */
object RunningLate {

    /** The offsets offered in the UI. Anything else is typed. */
    val PRESET_MINUTES = listOf(15, 30, 45, 60)

    /**
     * @param moved blocks whose start time changed, ready to write.
     * @param dropped blocks that no longer fit the day and are going back to the backlog.
     * @param heldFast blocks that did not move because they are pinned or a meeting — the day
     *   still has to fit around them, and pretending otherwise is how a plan stops being true.
     */
    data class Outcome(
        val moved: List<TaskBlockEntity>,
        val dropped: List<TaskBlockEntity>,
        val heldFast: List<TaskBlockEntity>
    ) {
        val changedAnything: Boolean get() = moved.isNotEmpty() || dropped.isNotEmpty()

        fun describe(): String = when {
            !changedAnything -> "Nothing left to move."
            dropped.isEmpty() && heldFast.isEmpty() ->
                "Pushed ${moved.size} ${blocks(moved.size)} back."
            dropped.isEmpty() ->
                "Pushed ${moved.size} ${blocks(moved.size)} back; ${heldFast.size} stayed put."
            dropped.size == 1 ->
                "Pushed ${moved.size} ${blocks(moved.size)} back. \"${dropped.first().title}\" no longer fits — it's in your unscheduled list."
            else ->
                "Pushed ${moved.size} ${blocks(moved.size)} back. ${dropped.size} no longer fit and are in your unscheduled list."
        }

        private fun blocks(count: Int) = if (count == 1) "block" else "blocks"
    }

    /**
     * Re-flows the day from [nowMinutes] onward, [lateMinutes] behind.
     *
     * What moves: anything not yet done that starts at or after now, and is neither pinned nor a
     * meeting. What does not: everything already finished, everything already in the past (moving
     * a block you have already missed does not un-miss it), and every fixed commitment.
     *
     * Blocks cascade — once one is pushed into the next, that one moves too — and a block that
     * would run past [dayEndMinutes] is dropped rather than scheduled into the night.
     */
    fun reflow(
        dayBlocks: List<TaskBlockEntity>,
        nowMinutes: Int,
        lateMinutes: Int,
        dayEndMinutes: Int
    ): Outcome {
        if (lateMinutes <= 0) return Outcome(emptyList(), emptyList(), emptyList())

        val scheduled = dayBlocks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        val moved = mutableListOf<TaskBlockEntity>()
        val dropped = mutableListOf<TaskBlockEntity>()
        val heldFast = mutableListOf<TaskBlockEntity>()

        // Every fixed commitment on the day, known up front.
        //
        // Walking the day in order is not enough on its own: a block being pushed back does not
        // yet know about the meeting an hour later, so it would be placed straight on top of one.
        // A pushed block has to step over the fixed things ahead of it, not through them.
        val immovable = scheduled
            .filter { !it.isCompleted && (it.isPinned || it.isMeeting) }
            .map { it.startTimeMinutes to it.startTimeMinutes + it.durationMinutes + it.bufferMinutes }

        // Where the day is free from, walking forward. Starts at the moment the overrun ends.
        var cursor = nowMinutes + lateMinutes

        for (block in scheduled) {
            if (block.isCompleted) continue
            // Already begun, or already gone: pushing it back does not undo having missed it.
            if (block.startTimeMinutes < nowMinutes) continue

            if (block.isPinned || block.isMeeting) {
                // A fixed commitment anchors the day rather than sliding with it. Everything after
                // it has to clear its end.
                heldFast += block
                cursor = maxOf(cursor, block.startTimeMinutes + block.durationMinutes + block.bufferMinutes)
                continue
            }

            // Already clear of the overrun: nothing to do, but it still occupies its own slot.
            if (block.startTimeMinutes >= cursor) {
                cursor = block.startTimeMinutes + block.durationMinutes + block.bufferMinutes
                continue
            }

            val travel = block.travelTimeMinutes.coerceAtLeast(0)
            val newStart = firstFreeStart(cursor + travel, block.durationMinutes, immovable)
            if (newStart + block.durationMinutes > dayEndMinutes) {
                dropped += block.copy(isBacklog = true)
                continue
            }

            moved += block.copy(startTimeMinutes = newStart)
            cursor = newStart + block.durationMinutes + block.bufferMinutes
        }

        return Outcome(moved, dropped, heldFast)
    }

    /**
     * The first minute at or after [from] where a block of [duration] clears every fixed
     * commitment.
     *
     * Loops because stepping over one meeting can land on the next. Bounded by the number of fixed
     * blocks on the day, which is small, and guarded anyway -- an unbounded loop inside a
     * scheduler is not worth the elegance.
     */
    private fun firstFreeStart(from: Int, duration: Int, immovable: List<Pair<Int, Int>>): Int {
        var start = from
        repeat(immovable.size + 1) {
            val clash = immovable.firstOrNull { (fixedStart, fixedEnd) ->
                start < fixedEnd && fixedStart < start + duration
            } ?: return start
            start = clash.second
        }
        return start
    }
}
