package com.example.domain.schedule

import com.example.data.local.BlockItemEntity
import com.example.data.local.TaskBlockEntity

/**
 * The running order of the things inside one block.
 *
 * A block like "Work, 9 to 5" is not one activity. It is a dozen, two of which are at the bank and
 * the post office, and the whole reason they were never recorded properly is that making each one
 * its own block wrecks the schedule and the counting alike.
 *
 * Items are real tasks, not a checklist. Each can carry its own start time, its own length and
 * its own journey, because the case they exist for demands it: a dentist appointment inside an
 * "Errands" afternoon is at 2:15 whatever else happens, and the trip to it is twenty minutes that
 * have to come out of the same afternoon.
 *
 * Two jobs here, both pure:
 *
 * - **Lay them out.** Pinned items anchor where they were put; everything flexible flows around
 *   them, with the journey between any two in different places counted once. Travel is only ever
 *   taken from what has been measured — the same rule blocks follow, for the same reason: a number
 *   nobody measured is a number that will be wrong.
 * - **Group them by place.** Auto-Schedule may reorder items, but only within their own block: a
 *   block is a promise about a span of the day, and moving something out of it is not a
 *   rearrangement, it is a different plan. Grouping is the whole win — three separate trips into
 *   town becomes one.
 */
object BlockItinerary {

    /** Where one item falls inside its block. */
    data class Placement(
        val item: BlockItemEntity,
        val startMinutes: Int,
        val travelBeforeMinutes: Int
    ) {
        val endMinutes: Int get() = startMinutes + item.durationMinutes
    }

    /**
     * The laid-out block.
     *
     * [overflowMinutes] is how far past the block's end the last item runs. It is reported rather
     * than fixed: silently shrinking someone's items to fit would be inventing a plan they did not
     * make, and silently extending the block would move everything after it.
     */
    data class Itinerary(
        val placements: List<Placement>,
        val untimed: List<BlockItemEntity>,
        val overflowMinutes: Int,
        val travelMinutes: Int
    ) {
        val fits: Boolean get() = overflowMinutes <= 0

        fun describe(): String = when {
            placements.isEmpty() && untimed.isEmpty() -> "Nothing in this block yet."
            !fits -> "${overflowMinutes}m more than this block holds."
            travelMinutes > 0 -> "${travelMinutes}m of that is travel."
            else -> "Fits with ${untimed.size} untimed."
        }
    }

    /**
     * Lays [items] out inside [parent], in the order given.
     *
     * Items with no duration are untimed — a thing to remember rather than a slot to fill — and
     * are returned separately rather than being given a made-up length.
     *
     * @param startingAt where the person is when the block begins. The parent's own origin, so the
     *   first item at a different place gets its journey counted like any other.
     */
    fun layOut(
        parent: TaskBlockEntity,
        items: List<BlockItemEntity>,
        startingAt: String = parent.location
    ): Itinerary {
        val ordered = items.sortedBy { it.orderIndex }
        val timed = ordered.filter { it.durationMinutes > 0 }
        val untimed = ordered.filter { it.durationMinutes <= 0 }

        // Pinned items are laid down first, at the minute they were given, and the flexible ones
        // fill in around them. Doing it the other way -- flowing everything and then trying to
        // honour the pins -- means a pinned item either moves or lands on top of something.
        val anchored = timed.filter { it.hasFixedTime && it.startTimeMinutes >= 0 }
            .sortedBy { it.startTimeMinutes }
        val flexible = timed.filter { !it.hasFixedTime || it.startTimeMinutes < 0 }

        val placements = mutableListOf<Placement>()
        var travelTotal = 0
        var cursor = parent.startTimeMinutes
        var here = startingAt.trim()

        /** Where the user is once [placement] is done, for the next journey's origin. */
        fun settle(placement: Placement) {
            placements += placement
            travelTotal += placement.travelBeforeMinutes
            cursor = placement.endMinutes
            val destination = placement.item.location.trim()
            if (destination.isNotEmpty()) here = destination
        }

        /** The journey to [item] from wherever the user currently is. Zero when already there. */
        fun travelTo(item: BlockItemEntity): Int {
            val destination = item.location.trim()
            if (destination.isEmpty() || destination.equals(here, ignoreCase = true)) return 0
            return item.travelTimeMinutes.coerceAtLeast(0)
        }

        val remaining = flexible.toMutableList()
        for (pinned in anchored) {
            // Anything flexible that genuinely fits before this anchor -- including the journey to
            // it and the journey on to the anchor -- goes in the gap rather than being pushed past.
            var index = 0
            while (index < remaining.size) {
                val candidate = remaining[index]
                val travel = travelTo(candidate)
                val start = cursor + travel
                val end = start + candidate.durationMinutes
                val onwardTravel = if (candidate.location.trim().isNotEmpty() &&
                    !candidate.location.trim().equals(pinned.location.trim(), ignoreCase = true)
                ) pinned.travelTimeMinutes.coerceAtLeast(0) else 0

                if (end + onwardTravel <= pinned.startTimeMinutes) {
                    settle(Placement(candidate, start, travel))
                    remaining.removeAt(index)
                } else {
                    index++
                }
            }

            val travel = travelTo(pinned)
            // A pinned item keeps its minute even when the journey to it does not fit -- that is
            // the overrun the caller is told about, not something to paper over by moving it.
            settle(Placement(pinned, pinned.startTimeMinutes, travel))
        }

        for (item in remaining) {
            val travel = travelTo(item)
            settle(Placement(item, cursor + travel, travel))
        }

        val blockEnd = parent.startTimeMinutes + parent.durationMinutes
        val lastEnd = placements.maxOfOrNull { it.endMinutes } ?: parent.startTimeMinutes

        return Itinerary(
            placements = placements.sortedBy { it.startMinutes },
            untimed = untimed,
            overflowMinutes = (lastEnd - blockEnd).coerceAtLeast(0),
            travelMinutes = travelTotal
        )
    }

    /**
     * How long the block would have to be to hold everything in it.
     *
     * The number the editor offers as a one-tap fix. Includes travel, because travel inside a
     * block is time out of that block -- twenty minutes to the bank is twenty minutes of the
     * afternoon, and a block sized as though it were free is a block that will overrun.
     */
    fun fittedDuration(parent: TaskBlockEntity, items: List<BlockItemEntity>): Int {
        val laid = layOut(parent, items)
        val lastEnd = laid.placements.maxOfOrNull { it.endMinutes } ?: return parent.durationMinutes
        return (lastEnd - parent.startTimeMinutes).coerceAtLeast(1)
    }

    /**
     * Reorders [items] so that everything in one place happens together.
     *
     * Rules, in order of importance:
     *
     * - Finished items never move. They already happened; reordering history is a lie.
     * - Items pinned to a time never move either. A time the user set is the one thing in a block
     *   that grouping is not allowed to trade away.
     * - Groups appear in the order they were first mentioned, and items keep their order inside a
     *   group. Someone who wrote the list in a sensible order still sees a list they recognise —
     *   the only change is that the three errands in town are now adjacent.
     * - Items with no place form their own group and stay where their first member was, rather
     *   than being swept to the end. A checklist is not less important for having no address.
     */
    fun groupByPlace(items: List<BlockItemEntity>): List<BlockItemEntity> {
        val sorted = items.sortedBy { it.orderIndex }

        fun immovable(item: BlockItemEntity) =
            item.isDone || (item.hasFixedTime && item.startTimeMinutes >= 0)

        val groups = LinkedHashMap<String, MutableList<BlockItemEntity>>()
        for (item in sorted) {
            if (immovable(item)) continue
            groups.getOrPut(item.location.trim().lowercase()) { mutableListOf() }.add(item)
        }
        val regrouped = groups.values.flatten().iterator()

        // Finished and pinned items keep their positions; the movable ones are dealt back into the
        // gaps between them. Sweeping the done ones to the front would have been simpler and would
        // also have rewritten what happened, which is not a rearrangement.
        return sorted
            .map { if (immovable(it)) it else regrouped.next() }
            .mapIndexed { index, item -> item.copy(orderIndex = index) }
    }

    /**
     * How much time [items] actually need, travel included.
     *
     * Not a plain sum of durations and travel: two items in the same place have no journey between
     * them, and counting one for each would tell the user their block is short when it is not.
     */
    fun requiredMinutes(items: List<BlockItemEntity>, startingAt: String = ""): Int {
        var here = startingAt.trim()
        var total = 0
        for (item in items.sortedBy { it.orderIndex }) {
            if (item.durationMinutes <= 0) continue
            val destination = item.location.trim()
            if (destination.isNotEmpty() && !destination.equals(here, ignoreCase = true)) {
                total += item.travelTimeMinutes.coerceAtLeast(0)
                here = destination
            }
            total += item.durationMinutes
        }
        return total
    }

    /** How many of a block's items are done, for the "3/5" on its card. */
    fun progressOf(items: List<BlockItemEntity>): Pair<Int, Int> =
        items.count { it.isDone } to items.size

    /**
     * Whether ticking the last item should offer to finish the block.
     *
     * Only an offer. Completing the parent automatically would take the decision away, and a block
     * with a checklist is not always finished when the checklist is — there is usually the thing
     * the list was in service of.
     */
    fun allItemsDone(items: List<BlockItemEntity>): Boolean =
        items.isNotEmpty() && items.all { it.isDone }
}
