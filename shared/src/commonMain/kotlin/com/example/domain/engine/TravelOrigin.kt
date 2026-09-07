package com.example.domain.engine

import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity

/**
 * Where you are coming from, worked out rather than asked for.
 *
 * Nobody wants to type "travelling from" on every block. They already told the app where they were
 * an hour ago -- it was the last place they went. And a day starts at home, because almost
 * everybody's does.
 *
 * This mattered more than it looked: travel was only measured when *both* ends were filled in, so
 * a block with a location and no origin produced no journey at all. Anyone who entered only a
 * destination -- which is everyone -- saw the location feature do nothing.
 */
object TravelOrigin {

    /** The label the app treats as home when nothing else is known. */
    const val HOME_LABEL = "Home"

    /**
     * Where the user will be setting off from for a block starting at [startMinutes].
     *
     * In order: what they explicitly said, then the place the last block before this one left them,
     * then home. A day with nothing before it starts at home.
     *
     * @param dayBlocks every non-backlog block on the same day, in any order.
     * @param excludeId the block being edited, so it does not treat itself as its own predecessor.
     */
    fun forBlock(
        dayBlocks: List<TaskBlockEntity>,
        startMinutes: Int,
        explicitOrigin: String = "",
        excludeId: Long = 0L,
        homeLabel: String = HOME_LABEL
    ): String {
        val stated = explicitOrigin.trim()
        if (stated.isNotEmpty()) return stated

        val previous = dayBlocks
            .asSequence()
            .filter { !it.isBacklog && it.id != excludeId }
            .filter { it.startTimeMinutes < startMinutes }
            .filter { it.location.isNotBlank() }
            .maxByOrNull { it.startTimeMinutes }

        // A block that says the user goes home afterwards puts them back at home, not at its own
        // location -- that is the whole point of the flag.
        return when {
            previous == null -> homeLabel
            previous.returnsHomeAfter -> homeLabel
            else -> previous.location
        }
    }

    /**
     * A human-readable version of the same answer, for a field the user reads rather than fills.
     *
     * Says *why* as well as what, since "from Home" and "from the gym you were at at 7" are
     * different kinds of claim and the second is worth being able to check.
     */
    fun describe(
        dayBlocks: List<TaskBlockEntity>,
        startMinutes: Int,
        explicitOrigin: String = "",
        excludeId: Long = 0L,
        homeLabel: String = HOME_LABEL
    ): String {
        val stated = explicitOrigin.trim()
        if (stated.isNotEmpty()) return "From $stated"

        val previous = dayBlocks
            .asSequence()
            .filter { !it.isBacklog && it.id != excludeId }
            .filter { it.startTimeMinutes < startMinutes }
            .filter { it.location.isNotBlank() }
            .maxByOrNull { it.startTimeMinutes }

        return when {
            previous == null -> "From $homeLabel — your day starts there"
            previous.returnsHomeAfter -> "From $homeLabel, after ${previous.title}"
            else -> "From ${previous.location}, after ${previous.title}"
        }
    }

    /** The saved place the user calls home, if they have named one. */
    fun homePlace(places: List<SavedPlaceEntity>, homeLabel: String = HOME_LABEL): SavedPlaceEntity? =
        places.firstOrNull { it.label.equals(homeLabel, ignoreCase = true) }
}
