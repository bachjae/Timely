package com.example.data.remote

import android.util.Log
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * One candidate place, ready to show in a picker.
 *
 * [label] is what the user reads; [detail] is the disambiguating line beneath it. Two gyms in the
 * same town have the same name and different streets, and picking between them is the entire
 * point of showing a list rather than silently taking the first hit.
 */
data class PlaceSuggestion(
    val label: String,
    val detail: String,
    val latitude: Double,
    val longitude: Double
) {
    /** The full text stored on a block, so a saved place round-trips to something re-searchable. */
    val fullAddress: String get() = if (detail.isBlank()) label else "$label, $detail"
}

private interface PhotonApi {
    @Headers("User-Agent: Timely/0.3 (Android planner; https://github.com/bachjae/Timely)")
    @GET("api/")
    suspend fun search(
        @Query("q") query: String,
        @Query("limit") limit: Int = 6,
        @Query("lang") lang: String = "en"
    ): PhotonResponse
}

private data class PhotonResponse(val features: List<PhotonFeature> = emptyList())

private data class PhotonFeature(
    val geometry: PhotonGeometry?,
    val properties: PhotonProperties?
)

/** GeoJSON order: longitude first, then latitude. Getting this backwards puts London in Sudan. */
private data class PhotonGeometry(val coordinates: List<Double> = emptyList())

private data class PhotonProperties(
    val name: String? = null,
    val street: String? = null,
    @Json(name = "housenumber") val houseNumber: String? = null,
    val postcode: String? = null,
    val city: String? = null,
    val district: String? = null,
    val state: String? = null,
    val country: String? = null,
    val type: String? = null
)

/**
 * Finds real places for text the user types.
 *
 * Two open services, in order of preference:
 *
 * - **Photon** (`photon.komoot.io`) is built for as-you-type search. It tolerates partial input,
 *   returns several ranked candidates, and has no rate limit strict enough to matter here.
 * - **Nominatim** is the fallback. It is excellent at whole, well-formed addresses and poor at
 *   fragments, and its usage policy caps callers at one request a second — which is why it was
 *   the wrong thing to be calling on every keystroke pause in the first place.
 *
 * Neither needs an API key, an account, or a login, so this keeps the app's no-auth rule intact.
 *
 * The previous design had no picker at all: it geocoded whatever free text was in the field and
 * silently used the first result. Typing "Gym" therefore resolved to *somebody's* gym, anywhere
 * on earth, with no way for the user to see that it had gone wrong. Search returns candidates;
 * the user chooses.
 */
object PlaceSearchService {

    private const val TAG = "PlaceSearch"
    private const val PHOTON_URL = "https://photon.komoot.io/"

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val photon: PhotonApi by lazy {
        Retrofit.Builder()
            .baseUrl(PHOTON_URL)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(PhotonApi::class.java)
    }

    /** Nothing shorter is worth a network round trip, and Photon ranks it poorly anyway. */
    private const val MIN_QUERY_LENGTH = 3

    /**
     * Candidate places for [query], best first. Empty when nothing matched or the network is
     * unavailable — never a fabricated result.
     */
    suspend fun search(query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < MIN_QUERY_LENGTH) return@withContext emptyList()

        val fromPhoton = runCatching { photon.search(trimmed).toSuggestions() }
            .onFailure { Log.w(TAG, "Photon failed for '$trimmed': ${it.message}") }
            .getOrDefault(emptyList())
        if (fromPhoton.isNotEmpty()) return@withContext fromPhoton

        // Photon is down or knows nothing. Nominatim is stricter but sometimes has the answer.
        OpenStreetMapGeocodingService.resolveLocation(trimmed)
            ?.let {
                listOf(
                    PlaceSuggestion(
                        label = it.formattedAddress.substringBefore(","),
                        detail = it.formattedAddress.substringAfter(",", "").trim(),
                        latitude = it.latitude,
                        longitude = it.longitude
                    )
                )
            }
            .orEmpty()
    }

    /**
     * The single best match for a complete address, for callers with no user to ask — saving a
     * place, or re-resolving one stored earlier.
     */
    suspend fun resolveBest(address: String): PlaceSuggestion? = search(address).firstOrNull()

    private fun PhotonResponse.toSuggestions(): List<PlaceSuggestion> = features.mapNotNull { feature ->
        val coordinates = feature.geometry?.coordinates ?: return@mapNotNull null
        if (coordinates.size < 2) return@mapNotNull null
        val properties = feature.properties ?: return@mapNotNull null

        // A named place ("Vauxhall Leisure Centre") reads better than its street line; an address
        // with no name falls back to the street it is on.
        val streetLine = listOfNotNull(
            properties.houseNumber?.takeIf { it.isNotBlank() },
            properties.street?.takeIf { it.isNotBlank() }
        ).joinToString(" ")

        val label = properties.name?.takeIf { it.isNotBlank() }
            ?: streetLine.takeIf { it.isNotBlank() }
            ?: properties.city?.takeIf { it.isNotBlank() }
            ?: return@mapNotNull null

        val detail = listOfNotNull(
            streetLine.takeIf { it.isNotBlank() && it != label },
            properties.city?.takeIf { it.isNotBlank() },
            properties.postcode?.takeIf { it.isNotBlank() },
            properties.country?.takeIf { it.isNotBlank() }
        ).distinct().joinToString(", ")

        PlaceSuggestion(
            label = label,
            detail = detail,
            longitude = coordinates[0],
            latitude = coordinates[1]
        )
    }
}
