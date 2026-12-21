package com.example.domain.travel

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.domain.location.Locations
import com.example.domain.time.Dates
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/** Turns a day's blocks into the journeys between them. Pure: no I/O, and never a guessed time. */
object TravelPlanner {

    const val CURRENT = "Current location"
    const val HOME = "Home"
    const val SAME_PLACE_METERS = 150.0
    const val PROBLEM_UNKNOWN = "Check travel time"
    const val PROBLEM_NO_HOME = "Set Home to get travel time"
    private const val CONFLICT_PREFIX = "Doesn't fit: "

    /** Where a journey starts. [point] is null when the place has no coordinates. */
    data class Origin(val name: String, val point: LatLng?)

    fun isLocated(t: TaskBlockEntity): Boolean =
        t.location.isNotBlank() || (t.latitude != null && t.longitude != null)

    fun placeName(t: TaskBlockEntity): String =
        t.location.ifBlank { t.formattedAddress.orEmpty() }.substringBefore(',').trim()

    fun pointOf(t: TaskBlockEntity): LatLng? {
        val lat = t.latitude ?: return null
        val lon = t.longitude ?: return null
        return LatLng(lat, lon)
    }

    fun homeOf(places: List<SavedPlaceEntity>): SavedPlaceEntity? =
        places.firstOrNull { it.name.trim().equals(HOME, ignoreCase = true) }

    fun samePlace(aName: String, a: LatLng?, bName: String, b: LatLng?): Boolean =
        (a != null && b != null && Locations.distanceMeters(a, b) <= SAME_PLACE_METERS) ||
            (aName.isNotBlank() && aName.equals(bName, ignoreCase = true))

    /**
     * Where the journey to [t] starts: the [previous] located block; for the first one the current
     * position (today, block not started), else Home. Null when none of those is known.
     */
    fun originOf(
        previous: TaskBlockEntity?, t: TaskBlockEntity, date: String, today: String, nowMinutes: Int,
        home: SavedPlaceEntity?, current: LatLng?
    ): Origin? = when {
        previous != null -> Origin(placeName(previous), pointOf(previous))
        date == today && current != null && t.startTimeMinutes > nowMinutes -> Origin(CURRENT, current)
        // A block that has started keeps the journey that was measured to it from where the user was.
        date == today && t.startTimeMinutes <= nowMinutes && t.travelTimeMinutes > 0 &&
            t.originLocation.equals(CURRENT, ignoreCase = true) -> Origin(CURRENT, null)
        home != null -> Origin(HOME, LatLng(home.latitude, home.longitude))
        else -> null
    }

    fun legs(
        date: String,
        blocks: List<TaskBlockEntity>,
        home: SavedPlaceEntity?,
        current: LatLng?,
        today: String,
        nowMinutes: Int,
        defaultBufferMinutes: Int = 10
    ): List<TravelLeg> {
        val day = Dates.parseOrNull(date) ?: return emptyList()
        val ordered = blocks.filter { it.dateString == date && !it.isBacklog }.sortedBy { it.startTimeMinutes }
        val out = mutableListOf<TravelLeg>()
        var previous: TaskBlockEntity? = null
        for (t in ordered) {
            if (!isLocated(t)) continue
            val from = previous
            previous = t
            if (t.isCompleted) continue
            val origin = originOf(from, t, date, today, nowMinutes, home, current)
            val destination = placeName(t)
            if (origin != null && samePlace(origin.name, origin.point, destination, pointOf(t))) continue

            val source = storedSource(t, origin?.name)
            val mode = t.travelMode.uppercase().ifBlank { "DRIVING" }
            val base = TravelLeg(
                targetTaskId = t.id,
                targetTitle = t.title,
                originName = origin?.name.orEmpty(),
                destinationName = destination,
                travelMode = mode,
                arriveMinutes = t.startTimeMinutes,
                travelMinutes = null,
                leaveMinutes = null,
                source = null,
                problem = if (origin == null) PROBLEM_NO_HOME else PROBLEM_UNKNOWN
            )
            if (source == null) {
                out += base
                continue
            }
            val buffer = t.leaveAlertMinutes.takeIf { it >= 0 } ?: defaultBufferMinutes
            val plan = LeaveTimeCalculator.plan(
                day.atStartOfDay().plusMinutes(t.startTimeMinutes.toLong()),
                t.travelTimeMinutes * 60.0,
                TravelMode.from(mode),
                buffer,
                // Typed, transit and older untagged times already are what the journey takes.
                trafficAdjusted = mode == "TRANSIT" || t.travelSource.isBlank() || source == TravelSource.USER
            )
            val leave = t.startTimeMinutes - plan.travelMinutes - buffer
            val busyUntil = ordered
                .filter { it !== t && !it.isCompleted && it.startTimeMinutes < t.startTimeMinutes }
                .maxOfOrNull { it.startTimeMinutes + it.durationMinutes }
            out += base.copy(
                travelMinutes = plan.travelMinutes,
                leaveMinutes = leave,
                source = source,
                problem = busyUntil?.let { conflict(it - leave) }
            )
        }
        return out
    }

    /** The provenance of the block's stored time if it applies to a journey from [originName], else null. */
    private fun storedSource(t: TaskBlockEntity, originName: String?): TravelSource? {
        if (t.travelTimeMinutes <= 0) return null
        if (t.travelSource == TravelSource.USER.name) return TravelSource.USER
        val sameOrigin = originName != null && t.originLocation.equals(originName, ignoreCase = true)
        val legacy = t.travelSource.isBlank() && t.originLocation.isBlank()
        if (!sameOrigin && !legacy) return null
        return TravelSource.entries.firstOrNull { it.name == t.travelSource } ?: TravelSource.ESTIMATED
    }

    private fun conflict(shortBy: Int): String? =
        if (shortBy > 0) "$CONFLICT_PREFIX$shortBy min short" else null

    /** Replaces planned times with the live departure estimate where one applies. */
    fun withDepartures(
        date: String,
        legs: List<TravelLeg>,
        departures: Map<String, DepartureEstimateEntity>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TravelLeg> {
        val day = Dates.parseOrNull(date) ?: return legs
        val midnight: LocalDateTime = day.atStartOfDay()
        return legs.map { leg ->
            val estimate = departures[TravelTargets.taskKey(leg.targetTaskId)] ?: return@map leg
            val arrival = midnight.plusMinutes(leg.arriveMinutes.toLong()).atZone(zone).toInstant().toEpochMilli()
            if (!estimate.isLive || estimate.arrivalMillis != arrival) return@map leg
            val leave = Duration.between(midnight, Dates.toLocalDateTime(estimate.departureMillis, zone))
                .toMinutes().toInt()
            val oldConflict = leg.problem?.takeIf { it.startsWith(CONFLICT_PREFIX) }
            val oldShort = oldConflict?.removePrefix(CONFLICT_PREFIX)?.substringBefore(' ')?.toIntOrNull()
            leg.copy(
                originName = CURRENT,
                travelMinutes = estimate.travelMinutes,
                leaveMinutes = leave,
                source = TravelSource.MEASURED,
                problem = if (oldShort != null && leg.leaveMinutes != null) conflict(oldShort + leg.leaveMinutes - leave) else null
            )
        }
    }
}
