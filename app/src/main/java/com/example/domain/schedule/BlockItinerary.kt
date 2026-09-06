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
 * Two jobs here, both pure:
 *
 * - **Lay them out.** Walk the items in order, adding the journey between any two that are in
 *   different places, and say where each one falls and whether the block is long enough to hold
 *   them. Travel is only ever taken from what has been measured — the same rule blocks follow, for
 *   the same reason: a number nobody measured is a number that will be wrong.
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
        var cursor = parent.startTimeMinutes
        var here = startingAt.trim()
        var travelTotal = 0
        val placements = mutableListOf<Placement>()
        val untimed = mutableListOf<BlockItemEntity>()

        for (item in items.sortedBy { it.orderIndex }) {
            if (item.durationMinutes <= 0) {
                untimed += item
                continue
            }

            val destination = item.location.trim()
            // Only when it is actually a different place, and only when somebody measured it.
            val travel = if (destination.isNotEmpty() && !destination.equals(here, ignoreCase = true)) {
                item.travelTimeMinutes.coerceAtLeast(0)
            } else {
                0
            }

            cursor += travel
            travelTotal += travel
            placements += Placement(item, cursor, travel)
            cursor += item.durationMinutes
            if (destination.isNotEmpty()) here = destination
        }

        val blockEnd = parent.startTimeMinutes + parent.durationMinutes
        return Itinerary(
            placements = placements,
            untimed = untimed,
            overflowMinutes = (cursor - blockEnd).coerceAtLeast(0),
            travelMinutes = travelTotal
        )
    }

    /**
     * Reorders [items] so that everything in one place happens together.
     *
     * Rules, in order of importance:
     *
     * - Finished items never move. They already happened; reordering history is a lie.
     * - Groups appear in the order they were first mentioned, and items keep their order inside a
     *   group. Someone who wrote the list in a sensible order still sees a list they recognise —
     *   the only change is that the three errands in town are now adjacent.
     * - Items with no place form their own group and stay where their first member was, rather
     *   than being swept to the end. A checklist is not less important for having no address.
     */
    fun groupByPlace(items: List<BlockItemEntity>): List<BlockItemEntity> {
        val sorted = items.sortedBy { it.orderIndex }

        val groups = LinkedHashMap<String, MutableList<BlockItemEntity>>()
        for (item in sorted) {
            if (item.isDone) continue
            groups.getOrPut(item.location.trim().lowercase()) { mutableListOf() }.add(item)
        }
        val regrouped = groups.values.flatten().iterator()

        // Finished items keep the positions they finished in; the pending ones are dealt back into
        // the gaps between them. Sweeping the done ones to the front would have been simpler and
        // would also have rewritten what happened, which is not a rearrangement.
        return sorted
            .map { if (it.isDone) it else regrouped.next() }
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
