package com.example.domain.engine

import com.example.data.local.TaskBlockEntity
import com.example.data.remote.OpenStreetMapGeocodingService
import java.util.Locale

data class CommuteTrip(
    val origin: String,
    val destination: String,
    val travelTimeMinutes: Int,
    val travelMode: String,
    val departureMinutes: Int,
    val arrivalMinutes: Int,
    val targetTaskId: Long,
    val targetTaskTitle: String,
    val distanceKm: Double = 0.0,
    val formattedDistance: String = "",
    val isGeocoded: Boolean = false
)

/**
 * What we know about getting from one place to another.
 *
 * There is no third case that quietly guesses. Either the route was measured, or we say why it
 * wasn't and let the user enter the time themselves.
 */
sealed interface TravelEstimate {

    data class Routed(
        val distanceKm: Double,
        val formattedDistance: String,
        val durationMinutes: Int,
        /**
         * True when the router timed this exact mode of travel. False when only the road
         * *distance* was measured and the duration comes from a typical speed for the mode --
         * the UI says so rather than presenting it as measured.
         */
        val durationIsMeasured: Boolean,
        val destinationLatitude: Double,
        val destinationLongitude: Double,
        val destinationAddress: String
    ) : TravelEstimate

    data class Unavailable(val reason: String) : TravelEstimate
}

object TravelTimeManager {

    val TRAVEL_MODES = listOf(
        "DRIVING" to "Drive",
        "TRANSIT" to "Transit",
        "WALKING" to "Walk",
        "CYCLING" to "Bike"
    )

    /**
     * Typical door-to-door speeds in km/h, used only to convert a *measured* road distance into a
     * duration for the modes the router does not time. Deliberately conservative: they include
     * the stopping and waiting that a pure speed does not.
     */
    private const val WALKING_KMH = 4.8
    private const val CYCLING_KMH = 15.0

    fun getTravelModeEmoji(mode: String): String = when (mode.uppercase()) {
        "DRIVING" -> "🚗"
        "TRANSIT" -> "🚆"
        "WALKING" -> "🚶"
        "CYCLING" -> "🚴"
        else -> "🚗"
    }

    fun getTravelModeLabel(mode: String): String = when (mode.uppercase()) {
        "DRIVING" -> "Driving"
        "TRANSIT" -> "Public transit"
        "WALKING" -> "Walking"
        "CYCLING" -> "Cycling"
        else -> "Driving"
    }

    /**
     * Geocodes both ends, then measures the road route between them.
     *
     * Driving times come from the router. Walking and cycling times are derived from the measured
     * road distance, since the public router only serves the car network -- the distance is real,
     * the duration is a speed model, and [TravelEstimate.Routed.durationIsMeasured] marks the
     * difference. Transit cannot be answered at all without a journey planner, so it is refused
     * outright rather than approximated.
     */
    suspend fun estimateRoute(
        origin: String,
        destination: String,
        mode: String = "DRIVING"
    ): TravelEstimate {
        val from = origin.trim()
        val to = destination.trim()

        if (from.isEmpty() || to.isEmpty()) {
            return TravelEstimate.Unavailable("Set both ends of the journey and I'll measure it.")
        }
        if (from.equals(to, ignoreCase = true)) {
            return TravelEstimate.Unavailable("Same place — no travel needed.")
        }
        if (mode.uppercase() == "TRANSIT") {
            return TravelEstimate.Unavailable(
                "Timely can't look up transit times without a journey planner. Set the travel time yourself below."
            )
        }

        val originLocation = OpenStreetMapGeocodingService.resolveLocation(from)
            ?: return TravelEstimate.Unavailable("Couldn't find \"$from\" on the map.")
        val destinationLocation = OpenStreetMapGeocodingService.resolveLocation(to)
            ?: return TravelEstimate.Unavailable("Couldn't find \"$to\" on the map.")

        val route = OpenStreetMapGeocodingService.routeBetween(originLocation, destinationLocation)
            ?: return TravelEstimate.Unavailable(
                "Couldn't measure that route — check your connection, or set the travel time yourself below."
            )

        val measured = mode.uppercase() == "DRIVING"
        val minutes = when (mode.uppercase()) {
            "WALKING" -> (route.distanceKm / WALKING_KMH * 60).toInt().coerceAtLeast(1)
            "CYCLING" -> (route.distanceKm / CYCLING_KMH * 60).toInt().coerceAtLeast(1)
            else -> route.drivingMinutes.coerceAtLeast(1)
        }

        return TravelEstimate.Routed(
            distanceKm = route.distanceKm,
            formattedDistance = formatDistance(route.distanceKm),
            durationMinutes = minutes,
            durationIsMeasured = measured,
            destinationLatitude = destinationLocation.latitude,
            destinationLongitude = destinationLocation.longitude,
            destinationAddress = destinationLocation.formattedAddress
        )
    }

    /** Formats a road distance as "3.2 mi (5.1 km)", or in feet when it is a short walk. */
    fun formatDistance(distanceKm: Double): String {
        if (distanceKm <= 0.0) return ""
        val miles = distanceKm * 0.621371
        return if (miles < 0.1) {
            String.format(Locale.getDefault(), "%.0f ft", miles * 5280)
        } else {
            String.format(Locale.getDefault(), "%.1f mi (%.1f km)", miles, distanceKm)
        }
    }

    /** Formats minutes from midnight (0..1440) as "8:35 AM". */
    fun formatMinutesToTime(totalMinutes: Int): String {
        val normalized = ((totalMinutes % 1440) + 1440) % 1440
        val hours = (normalized / 60) % 24
        val mins = normalized % 60
        val isPm = hours >= 12
        val displayHour = when {
            hours == 0 -> 12
            hours > 12 -> hours - 12
            else -> hours
        }
        return String.format(Locale.getDefault(), "%d:%02d %s", displayHour, mins, if (isPm) "PM" else "AM")
    }

    /** When to leave, given when you need to arrive. */
    fun calculateDepartureMinutes(taskStartMinutes: Int, travelTimeMinutes: Int): Int =
        (taskStartMinutes - travelTimeMinutes).coerceAtLeast(0)

    /**
     * Collects the journeys implied by a day's schedule.
     *
     * Only blocks that carry a travel time the user or the router actually established produce a
     * trip. Previously this synthesised a travel time from a keyword table -- "home" plus "work"
     * meant 25 minutes for everybody -- which put departure alerts on the schedule for journeys
     * nobody had measured.
     */
    fun extractCommuteTrips(tasks: List<TaskBlockEntity>): List<CommuteTrip> {
        val scheduled = tasks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        val trips = mutableListOf<CommuteTrip>()
        var previousLocation = ""

        for (task in scheduled) {
            val destination = task.location.trim()
            val specifiedOrigin = task.originLocation.trim()
            val effectiveOrigin = specifiedOrigin.ifBlank { previousLocation }

            if (task.travelTimeMinutes > 0 && destination.isNotBlank()) {
                val distKm = task.distanceKm ?: 0.0
                trips.add(
                    CommuteTrip(
                        origin = effectiveOrigin,
                        destination = destination,
                        travelTimeMinutes = task.travelTimeMinutes,
                        travelMode = task.travelMode,
                        departureMinutes = calculateDepartureMinutes(
                            task.startTimeMinutes,
                            task.travelTimeMinutes
                        ),
                        arrivalMinutes = task.startTimeMinutes,
                        targetTaskId = task.id,
                        targetTaskTitle = task.title,
                        distanceKm = distKm,
                        formattedDistance = if (distKm > 0) formatDistance(distKm) else "",
                        isGeocoded = task.latitude != null && task.longitude != null
                    )
                )
            }

            if (destination.isNotBlank()) {
                previousLocation = destination
            }
        }

        return trips
    }

    /** Total travel time the day's blocks have allocated. */
    fun getTotalTravelMinutes(tasks: List<TaskBlockEntity>): Int =
        extractCommuteTrips(tasks).sumOf { it.travelTimeMinutes }
}
