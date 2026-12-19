package com.example.data.remote

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import retrofit2.http.Query

interface PhotonApi {
    @Headers("User-Agent: Timely Android (github.com/bachjae/Timely)")
    @GET("api/")
    suspend fun suggest(
        @Query("q") query: String, @Query("limit") limit: Int,
        @Query("lat") lat: Double?, @Query("lon") lon: Double?
    ): PhotonResponse
}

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
        .build()

    private val photon by lazy {
        Retrofit.Builder().baseUrl("https://photon.komoot.io/")
            .client(okHttpClient.newBuilder().callTimeout(6, TimeUnit.SECONDS).build())
            .addConverterFactory(MoshiConverterFactory.create(moshi)).build().create(PhotonApi::class.java)
    }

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

    private val locationCache = ConcurrentHashMap<String, ResolvedLocation>()
    private val gate = Mutex()
    private var lastRequest = 0L

    // Public Nominatim is for submitted queries and pin lookups only, at most once per second.
    private suspend fun <T> limited(request: suspend () -> T): T = gate.withLock {
        delay(1050L - (System.nanoTime() / 1_000_000 - lastRequest))
        lastRequest = System.nanoTime() / 1_000_000
        request()
    }

    private suspend fun <T> attempt(request: suspend () -> T): T? = try {
        request()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }

    suspend fun resolveLocation(address: String): ResolvedLocation? {
        val key = address.trim().lowercase()
        locationCache[key]?.let { return it }
        val first = search(address, submit = true).matches.firstOrNull() ?: return null
        locationCache[key] = first
        return first
    }

    /**
     * A place typed by name ("Nopa", "starbucks"): the match closest to [near] (where you are, or
     * Home), and none at all if every match is over 100 km away, rather than a pin abroad.
     */
    suspend fun resolveNear(name: String, near: LatLng?): ResolvedLocation? {
        // Without a position, only a full address is safe to look up; "Nopa" could be anywhere.
        if (near == null) return if (name.any(Char::isDigit)) resolveLocation(name) else null
        fun km(it: ResolvedLocation) = com.example.domain.location.Locations.distanceMeters(near, LatLng(it.latitude, it.longitude)) / 1000
        return search(name, near, submit = true).matches.minByOrNull(::km)?.takeIf { km(it) <= 100 }
    }

    data class Results(val matches: List<ResolvedLocation>, val unavailable: Boolean = false)

    internal fun nearbyViewBox(point: LatLng): String {
        val west = (point.longitude - 0.5).coerceAtLeast(-180.0)
        val east = (point.longitude + 0.5).coerceAtMost(180.0)
        val north = (point.latitude + 0.5).coerceAtMost(90.0)
        val south = (point.latitude - 0.5).coerceAtLeast(-90.0)
        return "$west,$north,$east,$south"
    }

    suspend fun search(query: String, near: LatLng? = null, submit: Boolean = false): Results {
        val text = query.trim()
        if (text.length < 2) return Results(emptyList())
        coordinateSearch(text)?.let { return Results(listOf(it)) }
        val suggestions = attempt { photon.suggest(text, 8, near?.latitude, near?.longitude).features.mapNotNull { it.resolve(text) } }
        if (!submit) return Results(suggestions.orEmpty(), suggestions == null)
        val viewBox = near?.let { nearbyViewBox(it) }
        val hits = attempt {
            limited { geocodingApi.searchPlace(query = text, limit = 8, viewBox = viewBox) }.mapNotNull { p ->
                val lat = p.lat.toDoubleOrNull() ?: return@mapNotNull null
                val lon = p.lon.toDoubleOrNull() ?: return@mapNotNull null
                if (!validPoint(lat, lon)) return@mapNotNull null
                ResolvedLocation(text, p.displayName.ifBlank { text }, lat, lon)
            }
        }
        // Providers often format the same pin differently. Keep distinct businesses at one address.
        val all = (hits.orEmpty() + suggestions.orEmpty()).distinctBy {
            Triple(it.latitude, it.longitude, it.formattedAddress.substringBefore(',').trim().lowercase())
        }
        return Results(all, hits == null && suggestions == null)
    }

    suspend fun reverse(point: LatLng): ResolvedLocation? = attempt {
        val p = limited { geocodingApi.reverse(point.latitude, point.longitude) }
        ResolvedLocation(p.displayName, p.displayName, point.latitude, point.longitude)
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
                Log.w(TAG, "OSRM returned ${response.code}")
                return@withContext null
            }
            val route = response.routes.firstOrNull() ?: return@withContext null
            RoadRoute(
                distanceKm = route.distance / 1000.0,
                drivingMinutes = (route.duration / 60.0).toInt()
            )
        } catch (e: Exception) {
            Log.w(TAG, "OSRM routing failed: ${e.javaClass.simpleName}")
            null
        }
    }
}
