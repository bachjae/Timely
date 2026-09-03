package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class NominatimPlace(
    @Json(name = "place_id") val placeId: Long? = null,
    @Json(name = "display_name") val displayName: String = "",
    val lat: String = "0.0",
    val lon: String = "0.0",
    val type: String? = null,
    val importance: Double? = null
)

@JsonClass(generateAdapter = true)
data class GeocodingResponse(
    val results: List<GeocodingResult> = emptyList(),
    val status: String = "UNKNOWN",
    @Json(name = "error_message") val errorMessage: String? = null
)

@JsonClass(generateAdapter = true)
data class GeocodingResult(
    @Json(name = "formatted_address") val formattedAddress: String = "",
    val geometry: Geometry,
    @Json(name = "place_id") val placeId: String? = null
)

@JsonClass(generateAdapter = true)
data class Geometry(
    val location: LatLngLiteral
)

@JsonClass(generateAdapter = true)
data class LatLngLiteral(
    val lat: Double,
    val lng: Double
)

data class ResolvedLocation(
    val query: String,
    val formattedAddress: String,
    val latitude: Double,
    val longitude: Double,
    val isGeocoded: Boolean = true
)

