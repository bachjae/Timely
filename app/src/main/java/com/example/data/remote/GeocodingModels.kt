package com.example.data.remote

/** A place that was actually found on the map. */
data class ResolvedLocation(
    val query: String,
    val formattedAddress: String,
    val latitude: Double,
    val longitude: Double,
    val isGeocoded: Boolean = true
)

/** A measured path along real roads between two [ResolvedLocation]s. */
data class RoadRoute(
    val distanceKm: Double,
    /** How long the router's car profile says the drive takes. */
    val drivingMinutes: Int
)
