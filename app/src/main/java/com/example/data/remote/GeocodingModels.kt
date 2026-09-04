package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** One search hit from OpenStreetMap Nominatim. */
@JsonClass(generateAdapter = true)
data class NominatimPlace(
    @Json(name = "place_id") val placeId: Long? = null,
    @Json(name = "display_name") val displayName: String = "",
    val lat: String = "0.0",
    val lon: String = "0.0",
    val type: String? = null,
    val importance: Double? = null
)

/** OSRM's reply. [code] is "Ok" on success and names the problem otherwise ("NoRoute"). */
@JsonClass(generateAdapter = true)
data class OsrmRouteResponse(
    val code: String = "",
    val routes: List<OsrmRoute> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OsrmRoute(
    /** Metres along the road network. */
    val distance: Double = 0.0,
    /** Seconds, from OSRM's speed model for the routing profile. */
    val duration: Double = 0.0
)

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
    /** How long OSRM's car profile says the drive takes. */
    val drivingMinutes: Int
)
