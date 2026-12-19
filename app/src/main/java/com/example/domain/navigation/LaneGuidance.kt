package com.example.domain.navigation

/**
 * Lane guidance for the approaching maneuver: one entry per lane, left to right as the driver
 * sees them, with the directions painted on the road and whether Timely recommends it.
 *
 * Built from the lane components of the routing response (Valhalla, via Ferrostar). Lane counts
 * are never guessed from the turn arrow: no lane data means no lane bar.
 */
data class Lane(
    val directions: List<LaneDirection>,
    val recommended: Boolean,
    /** The direction to take from this lane when it is recommended. */
    val activeDirection: LaneDirection?
)

enum class LaneDirection {
    STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT,
    UTURN, MERGE_LEFT, MERGE_RIGHT, UNKNOWN;

    companion object {
        fun parse(value: String?): LaneDirection = when (value?.trim()?.lowercase()?.replace('_', ' ')) {
            "straight", "through" -> STRAIGHT
            "slight left", "slightleft" -> SLIGHT_LEFT
            "left" -> LEFT
            "sharp left", "sharpleft" -> SHARP_LEFT
            "slight right", "slightright" -> SLIGHT_RIGHT
            "right" -> RIGHT
            "sharp right", "sharpright" -> SHARP_RIGHT
            "uturn", "u-turn", "u turn", "reverse" -> UTURN
            "merge to left", "merge left", "mergetoleft", "mergeleft" -> MERGE_LEFT
            "merge to right", "merge right", "mergetoright", "mergeright" -> MERGE_RIGHT
            else -> UNKNOWN
        }
    }
}

object LaneGuidance {

    /** Converts raw lane components. Returns empty when there is nothing trustworthy to show. */
    fun fromComponents(components: List<Triple<Boolean, List<String>, String?>>): List<Lane> {
        if (components.isEmpty()) return emptyList()
        val lanes = components.map { (active, directions, activeDirection) ->
            val activeTurn = activeDirection?.let(LaneDirection::parse)?.takeIf { active && it != LaneDirection.UNKNOWN }
            val parsed = (directions.map(LaneDirection::parse) + listOfNotNull(activeTurn)).distinct()
            Lane(
                directions = parsed,
                recommended = active,
                activeDirection = if (active) {
                    activeTurn
                        ?: parsed.filterNot { it == LaneDirection.UNKNOWN }.singleOrNull()
                } else null
            )
        }
        // Lane data with no recommended lane gives the driver nothing to act on.
        return if (lanes.none { it.recommended }) emptyList() else lanes
    }

    /** "Use the left lane", "Use the two right lanes", "Use lanes 2–3 of 5 from the left". */
    fun summary(lanes: List<Lane>): String {
        val indices = lanes.mapIndexedNotNull { i, l -> if (l.recommended) i else null }
        if (indices.isEmpty()) return ""
        val n = lanes.size
        val count = indices.size
        val contiguous = indices.last() - indices.first() + 1 == count
        val words = listOf("", "", "two", "three", "four", "five")
        return when {
            count == n -> "Use any lane"
            contiguous && indices.first() == 0 ->
                if (count == 1) "Use the left lane" else "Use the ${words.getOrElse(count) { "$count" }} left lanes"
            contiguous && indices.last() == n - 1 ->
                if (count == 1) "Use the right lane" else "Use the ${words.getOrElse(count) { "$count" }} right lanes"
            count == 1 -> "Use lane ${indices.first() + 1} of $n from the left"
            contiguous -> "Use lanes ${indices.first() + 1}–${indices.last() + 1} of $n from the left"
            else -> "Use lanes ${indices.joinToString(", ") { "${it + 1}" }} of $n from the left"
        }
    }
}
