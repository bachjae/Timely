package com.example.domain.engine

import com.example.data.local.TaskBlockEntity
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.ResolvedLocation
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
        val destinationAddress: String,
        /**
         * True when the measured journey is implausibly long for a day's schedule.
         *
         * The UI shows both resolved addresses and makes the user confirm before this is held open
         * in the day, because the usual cause is one endpoint having resolved somewhere else
         * entirely -- and silently reserving six hours for it wrecks the schedule.
         */
        val needsConfirmation: Boolean = false,
        val originAddress: String = ""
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

    /**
     * Beyond this, a routed journey is almost certainly a geocoding accident rather than a commute.
     *
     * The failure this guards against is real and was reported: a 20-minute trip came back as 600
     * miles and 6h30m, and the scheduler dutifully held six and a half hours open. That happens
     * when one endpoint resolves to a same-named place in another country -- the router is right,
     * it is the pair of points that is wrong. A result this large is reported as needing
     * confirmation rather than applied silently.
     */
    const val IMPLAUSIBLE_MINUTES = 180
    const val IMPLAUSIBLE_KM = 200.0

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
        mode: String = "DRIVING",
        originPoint: GeoPoint? = null,
        destinationPoint: GeoPoint? = null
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

        // Coordinates the user actually chose beat the text they typed.
        //
        // This used to geocode both strings every time, even when the user had just picked an exact
        // address from the search list -- so a precise choice was thrown away and re-resolved, and
        // a name like "Gym" could land on a different continent. When a point is known, it is used.
        val originLocation = originPoint?.asResolved(from)
            ?: OpenStreetMapGeocodingService.resolveLocation(from)
            ?: return TravelEstimate.Unavailable("Couldn't find \"$from\" on the map.")
        val destinationLocation = destinationPoint?.asResolved(to)
            ?: OpenStreetMapGeocodingService.resolveLocation(to)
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
            destinationAddress = destinationLocation.formattedAddress,
            // A journey this size is far more likely to be the wrong pin than a real commute.
            needsConfirmation = minutes > IMPLAUSIBLE_MINUTES || route.distanceKm > IMPLAUSIBLE_KM,
            originAddress = originLocation.formattedAddress
        )
    }

    /** A point the user has already pinned, so it never needs looking up again. */
    data class GeoPoint(val latitude: Double, val longitude: Double, val label: String = "")

    private fun GeoPoint.asResolved(query: String) = ResolvedLocation(
        query = query,
        formattedAddress = label.ifBlank { query },
        latitude = latitude,
        longitude = longitude,
        isGeocoded = true
    )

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
