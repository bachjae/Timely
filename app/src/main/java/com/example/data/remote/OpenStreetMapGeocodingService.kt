package com.example.data.remote

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

interface OpenStreetMapNominatimApi {
    @Headers("User-Agent: Timely-Android-App/1.0 (offline-first planner; OpenStreetMap Nominatim)")
    @GET("search")
    suspend fun searchPlace(
        @Query("q") query: String,
        @Query("format") format: String = "json",
        @Query("addressdetails") addressDetails: Int = 1,
        @Query("limit") limit: Int = 1,
        @Query("viewbox") viewBox: String? = null,
        @Query("bounded") bounded: Int? = null
    ): List<NominatimPlace>

    @Headers("User-Agent: Timely-Android-App/1.0 (offline-first planner; OpenStreetMap Nominatim)")
    @GET("reverse")
    suspend fun reverse(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("format") format: String = "json",
        @Query("zoom") zoom: Int = 18
    ): NominatimPlace
}

interface OsrmRoutingApi {
    /**
     * @param coordinates "lon,lat;lon,lat" — OSRM takes longitude first, which is the opposite
     *   order from Nominatim's response and an easy thing to get backwards.
     */
    @Headers("User-Agent: Timely-Android-App/1.0 (offline-first planner; OSRM)")
    @GET("route/v1/{profile}/{coordinates}")
    suspend fun route(
        @Path("profile") profile: String,
        @Path("coordinates", encoded = true) coordinates: String,
        @Query("overview") overview: String = "false",
        @Query("alternatives") alternatives: Boolean = false
    ): OsrmRouteResponse
}

/**
 * Address lookup and road routing over open data — OpenStreetMap Nominatim for geocoding, the
 * public OSRM router for the road network. Neither needs an API key or an account, which is what
 * keeps this compatible with the app's no-auth, no-cloud-account rule.
 *
 * Both can fail (no network, an address nobody has mapped, a rate limit). Every failure here is
 * reported as a failure. An earlier version of this file invented coordinates from
 * `address.hashCode()` and shipped a table of San Francisco lat/lngs labelled "Home" and "Work",
 * so the app confidently displayed distances between places the user had never been.
 */
object OpenStreetMapGeocodingService {

    private const val TAG = "OSMGeocoding"
    private const val NOMINATIM_URL = "https://nominatim.openstreetmap.org/"
    private const val OSRM_URL = "https://router.project-osrm.org/"

    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val geocodingApi: OpenStreetMapNominatimApi by lazy {
        Retrofit.Builder()
            .baseUrl(NOMINATIM_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OpenStreetMapNominatimApi::class.java)
    }

    private val routingApi: OsrmRoutingApi by lazy {
        Retrofit.Builder()
            .baseUrl(OSRM_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OsrmRoutingApi::class.java)
    }

    /**
     * Resolved addresses are cached for the process lifetime. Nominatim asks for at most one
     * request per second, and the task editor re-resolves on every keystroke pause.
     */
    private val locationCache = ConcurrentHashMap<String, ResolvedLocation>()

    /** Looks up a place. Returns null when it cannot be found — never a stand-in coordinate. */
    suspend fun resolveLocation(address: String): ResolvedLocation? = withContext(Dispatchers.IO) {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return@withContext null

        val cacheKey = trimmed.lowercase()
        locationCache[cacheKey]?.let { return@withContext it }

        try {
            val results = geocodingApi.searchPlace(query = trimmed)
            val first = results.firstOrNull() ?: return@withContext null
            val lat = first.lat.toDoubleOrNull() ?: return@withContext null
            val lon = first.lon.toDoubleOrNull() ?: return@withContext null
            val resolved = ResolvedLocation(
                query = trimmed,
                formattedAddress = first.displayName.ifBlank { trimmed },
                latitude = lat,
                longitude = lon,
                isGeocoded = true
            )
            locationCache[cacheKey] = resolved
            resolved
        } catch (e: Exception) {
            Log.w(TAG, "Nominatim lookup failed for '$trimmed': ${e.message}")
            null
        }
    }

    /**
     * Up to [limit] matches for a search box, nearest-first when a position is known (Nominatim
     * biases to the viewbox without excluding results outside it).
     */
    suspend fun search(query: String, near: LatLng? = null, limit: Int = 6): List<ResolvedLocation> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.length < 2) return@withContext emptyList()
            val viewBox = near?.let {
                "${it.longitude - 0.5},${it.latitude + 0.5},${it.longitude + 0.5},${it.latitude - 0.5}"
            }
            try {
                geocodingApi.searchPlace(query = trimmed, limit = limit, viewBox = viewBox).mapNotNull { p ->
                    val lat = p.lat.toDoubleOrNull() ?: return@mapNotNull null
                    val lon = p.lon.toDoubleOrNull() ?: return@mapNotNull null
                    ResolvedLocation(trimmed, p.displayName.ifBlank { trimmed }, lat, lon)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Nominatim search failed for '$trimmed': ${e.message}")
                emptyList()
            }
        }

    /** The address at a point, for a long-press on the map. */
    suspend fun reverse(point: LatLng): ResolvedLocation? = withContext(Dispatchers.IO) {
        try {
            val p = geocodingApi.reverse(point.latitude, point.longitude)
            ResolvedLocation(p.displayName, p.displayName, point.latitude, point.longitude)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Measures the road route between two resolved points.
     *
     * The public OSRM instance serves the car network, so [RoadRoute.distanceKm] is a real
     * driving distance rather than a straight line. Returns null if the router is unreachable or
     * finds no route (an island, a mistyped address on another continent).
     */
    suspend fun routeBetween(
        origin: ResolvedLocation,
        destination: ResolvedLocation
    ): RoadRoute? = withContext(Dispatchers.IO) {
        val coordinates = "${origin.longitude},${origin.latitude};" +
            "${destination.longitude},${destination.latitude}"
        try {
            val response = routingApi.route(profile = "driving", coordinates = coordinates)
            if (!response.code.equals("Ok", ignoreCase = true)) {
                Log.w(TAG, "OSRM returned ${response.code} for $coordinates")
                return@withContext null
            }
            val route = response.routes.firstOrNull() ?: return@withContext null
            RoadRoute(
                distanceKm = route.distance / 1000.0,
                drivingMinutes = (route.duration / 60.0).toInt()
            )
        } catch (e: Exception) {
            Log.w(TAG, "OSRM routing failed: ${e.message}")
            null
        }
    }
}
