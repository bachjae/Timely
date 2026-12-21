package com.example.domain.travel

/** How a travel time was obtained. Stored by name in TaskBlockEntity.travelSource. */
enum class TravelSource {
    /** A routing server timed this route by this mode. */
    MEASURED,
    /** A real road distance, timed with a typical speed for the mode. */
    ESTIMATED,
    /** Typed in by the user. */
    USER
}

/** One journey on a day's schedule, drawn as its own row before the block it leads to. */
data class TravelLeg(
    /** The block this journey arrives at; 0 for a block that isn't saved yet. */
    val targetTaskId: Long,
    val targetTitle: String,
    /** "Current location", "Home", or the previous block's place; empty when unknown. */
    val originName: String,
    val destinationName: String,
    /** DRIVING, WALKING, CYCLING or TRANSIT. */
    val travelMode: String,
    /** When the block starts, in minutes of the day. */
    val arriveMinutes: Int,
    /** Null when nobody has measured or entered it: show "Check travel time", never a guess. */
    val travelMinutes: Int?,
    /**
     * When to leave, in minutes of the day: the start less the travel time and the arrive-early
     * buffer (negative means the previous day). Null when unknown.
     */
    val leaveMinutes: Int?,
    val source: TravelSource?,
    /** Why there is no time, or why the journey doesn't fit. */
    val problem: String? = null
)
