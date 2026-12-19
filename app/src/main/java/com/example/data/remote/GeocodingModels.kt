package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** One search hit from OpenStreetMap Nominatim. */
@JsonClass(generateAdapter = true)
data class NominatimPlace(
    @Json(name = "place_id") val placeId: Long? = null,
    @Json(name = "display_name") val displayName: String = "",
    val lat: String = "",
    val lon: String = "",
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

@JsonClass(generateAdapter = true)
data class PhotonResponse(val features: List<PhotonHit>)

@JsonClass(generateAdapter = true)
data class PhotonHit(val geometry: PhotonPoint, val properties: Map<String, Any?>) {
    fun resolve(query: String): ResolvedLocation? {
        val lon = geometry.coordinates.getOrNull(0) ?: return null
        val lat = geometry.coordinates.getOrNull(1) ?: return null
        if (!validPoint(lat, lon)) return null
        fun field(key: String) = properties[key]?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val street = listOfNotNull(field("housenumber"), field("street")).joinToString(" ")
        val address = listOfNotNull(field("name"), street.takeIf { it.isNotBlank() }, field("district"),
            field("city"), field("state"), field("postcode"), field("country")).distinct().joinToString(", ")
        return ResolvedLocation(query, address.ifBlank { query }, lat, lon)
    }
}

@JsonClass(generateAdapter = true)
data class PhotonPoint(val coordinates: List<Double>)

internal fun validPoint(lat: Double, lon: Double) = lat in -90.0..90.0 && lon in -180.0..180.0

// JVM floating-point suffixes (e.g. apartment "12F") are not coordinate syntax.
private val coordinateNumber = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")

internal fun coordinateSearch(text: String): ResolvedLocation? {
    val parts = text.split(',').map { it.trim() }
    if (parts.size != 2 || !parts.all { coordinateNumber.matches(it) }) return null
    val lat = parts.first().toDoubleOrNull() ?: return null
    val lon = parts.last().toDoubleOrNull() ?: return null
    return if (validPoint(lat, lon)) ResolvedLocation(text, text, lat, lon) else null
}
