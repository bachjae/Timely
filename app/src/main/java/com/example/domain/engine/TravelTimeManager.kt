package com.example.domain.engine

import com.example.data.local.TaskBlockEntity
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.ResolvedLocation
import java.util.Locale

data class LocationPreset(
    val name: String,
    val emoji: String,
    val isDefaultHome: Boolean = false,
    val isDefaultWork: Boolean = false,
    val defaultAddress: String = ""
)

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

object TravelTimeManager {

    val PRESET_LOCATIONS = listOf(
        LocationPreset("Home", "🏠", isDefaultHome = true, defaultAddress = "Home"),
        LocationPreset("Work Office", "🏢", isDefaultWork = true, defaultAddress = "100 Market St, San Francisco, CA"),
        LocationPreset("Fitness / Gym", "🏋️", defaultAddress = "Equinox Sports Club, 757 Market St"),
        LocationPreset("Client Site", "💼", defaultAddress = "Salesforce Tower, 415 Mission St"),
        LocationPreset("Coffee Shop", "☕", defaultAddress = "Blue Bottle Coffee, Mint Plaza"),
        LocationPreset("Library / Coworking", "📚", defaultAddress = "SF Public Library, 100 Larkin St"),
        LocationPreset("Doctor / Clinic", "🏥", defaultAddress = "UCSF Medical Center, 505 Parnassus Ave")
    )

    val TRAVEL_MODES = listOf(
        "DRIVING" to "🚗 Drive",
        "TRANSIT" to "🚆 Transit",
        "WALKING" to "🚶 Walk",
        "CYCLING" to "🚴 Bike"
    )

    fun getTravelModeEmoji(mode: String): String {
        return when (mode.uppercase()) {
            "DRIVING" -> "🚗"
            "TRANSIT" -> "🚆"
            "WALKING" -> "🚶"
            "CYCLING" -> "🚴"
            else -> "🚗"
        }
    }

    fun getTravelModeLabel(mode: String): String {
        return when (mode.uppercase()) {
            "DRIVING" -> "Driving"
            "TRANSIT" -> "Public Transit"
            "WALKING" -> "Walking"
            "CYCLING" -> "Cycling"
            else -> "Driving"
        }
    }

    /**
     * Resolves origin and destination via OpenStreetMap Nominatim Geocoding, then computes
     * precise distance in km and exact travel duration in minutes based on coordinate geography.
     */
    suspend fun resolveAndEstimateTravel(
        origin: String,
        destination: String,
        mode: String = "DRIVING"
    ): Triple<Int, Double, ResolvedLocation> {
        val o = origin.trim()
        val d = destination.trim()

        if (o.isEmpty() || d.isEmpty() || o.equals(d, ignoreCase = true)) {
            val resolvedDest = OpenStreetMapGeocodingService.resolveLocation(d.ifEmpty { "Home" })
            return Triple(0, 0.0, resolvedDest)
        }

        val originLoc = OpenStreetMapGeocodingService.resolveLocation(o)
        val destLoc = OpenStreetMapGeocodingService.resolveLocation(d)

        val distanceKm = OpenStreetMapGeocodingService.calculateDistanceKm(
            originLoc.latitude, originLoc.longitude,
            destLoc.latitude, destLoc.longitude
        )

        val durationMinutes = OpenStreetMapGeocodingService.calculateDurationMinutes(originLoc, destLoc, mode)

        return Triple(durationMinutes, distanceKm, destLoc)
    }

    /**
     * Estimates travel duration between origin and destination based on standard commute matrices
     * or resolved coordinates fallback.
     */
    fun estimateTravelTime(
        origin: String,
        destination: String,
        mode: String = "DRIVING"
    ): Int {
        val o = origin.trim().lowercase()
        val d = destination.trim().lowercase()

        if (o.isEmpty() || d.isEmpty() || o == d) {
            return 0
        }

        val isHomeWork = (o.contains("home") && d.contains("work")) || (o.contains("work") && d.contains("home"))
        val isHomeGym = (o.contains("home") && d.contains("gym")) || (o.contains("gym") && d.contains("home"))
        val isWorkGym = (o.contains("work") && d.contains("gym")) || (o.contains("gym") && d.contains("work"))
        val isWorkClient = (o.contains("work") && d.contains("client")) || (o.contains("client") && d.contains("work"))
        val isCafe = o.contains("coffee") || d.contains("coffee") || o.contains("cafe") || d.contains("cafe")

        val baseDrivingMinutes = when {
            isHomeWork -> 25
            isHomeGym -> 15
            isWorkGym -> 15
            isWorkClient -> 20
            isCafe -> 10
            else -> 20
        }

        return when (mode.uppercase()) {
            "DRIVING" -> baseDrivingMinutes
            "TRANSIT" -> (baseDrivingMinutes * 1.4).toInt() + 5
            "CYCLING" -> (baseDrivingMinutes * 2.0).toInt()
            "WALKING" -> (baseDrivingMinutes * 4.0).toInt().coerceAtMost(90)
            else -> baseDrivingMinutes
        }
    }

    /**
     * Formats distance in imperial (miles) with metric (km) indication: "3.2 mi (5.1 km)".
     */
    fun formatDistance(distanceKm: Double): String {
        if (distanceKm <= 0.0) return ""
        val miles = distanceKm * 0.621371
        return if (miles < 0.1) {
            String.format(Locale.getDefault(), "%.0f ft", miles * 5280)
        } else {
            String.format(Locale.getDefault(), "%.1f mi (%.1f km)", miles, distanceKm)
        }
    }

    /**
     * Formats minutes from midnight (0..1440) into a readable 12-hour time string like "8:35 AM".
     */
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

    /**
     * Calculates the required departure time given the arrival time (task start) and travel duration.
     */
    fun calculateDepartureMinutes(taskStartMinutes: Int, travelTimeMinutes: Int): Int {
        return (taskStartMinutes - travelTimeMinutes).coerceAtLeast(0)
    }

    /**
     * Extracts and calculates all commute and travel segments for a list of scheduled tasks.
     */
    fun extractCommuteTrips(tasks: List<TaskBlockEntity>): List<CommuteTrip> {
        val scheduled = tasks.filter { !it.isBacklog }.sortedBy { it.startTimeMinutes }
        val trips = mutableListOf<CommuteTrip>()
        var previousLocation = "Home"

        for (task in scheduled) {
            val destination = task.location.trim()
            val specifiedOrigin = task.originLocation.trim()
            val effectiveOrigin = if (specifiedOrigin.isNotBlank()) specifiedOrigin else previousLocation

            val travelTime = if (task.travelTimeMinutes > 0) {
                task.travelTimeMinutes
            } else if (destination.isNotBlank() && destination.lowercase() != effectiveOrigin.lowercase()) {
                estimateTravelTime(effectiveOrigin, destination, task.travelMode)
            } else {
                0
            }

            if (travelTime > 0 && destination.isNotBlank()) {
                val departure = calculateDepartureMinutes(task.startTimeMinutes, travelTime)
                val distKm = task.distanceKm ?: 0.0
                trips.add(
                    CommuteTrip(
                        origin = effectiveOrigin,
                        destination = destination,
                        travelTimeMinutes = travelTime,
                        travelMode = task.travelMode,
                        departureMinutes = departure,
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

    /**
     * Computes the total allocated travel time in minutes for the given tasks.
     */
    fun getTotalTravelMinutes(tasks: List<TaskBlockEntity>): Int {
        return extractCommuteTrips(tasks).sumOf { it.travelTimeMinutes }
    }
}

