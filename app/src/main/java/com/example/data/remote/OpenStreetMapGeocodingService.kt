package com.example.data.remote

import android.content.Context
import com.example.data.local.AppSettingsEntity
import com.example.domain.location.Locations
import com.example.domain.travel.TravelMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * The front door to address lookup and road routing over open data. No key and no account, which
 * is what keeps this compatible with the app's no-auth, no-cloud-account rule.
 *
 * Lookups ask Photon, then Nominatim, then the phone's own geocoder: an empty answer, an error or
 * a timeout moves on to the next. When all three fail the failure is reported as a failure. An
 * earlier version of this file invented coordinates from `address.hashCode()` and shipped a table
 * of San Francisco lat/lngs labelled "Home" and "Work", so the app confidently displayed distances
 * between places the user had never been.
 */
object OpenStreetMapGeocodingService {

    private const val CACHE_SIZE = 200
    private const val SAME_PLACE_METRES = 50.0

    /** Set by [GeocoderContextProvider]; the phone's geocoder is skipped while it is null. */
    @Volatile
    internal var appContext: Context? = null

    /** Where to look first when the caller does not say. */
    internal var lastKnownPoint: () -> LatLng? = { Locations.lastKnownPoint() }

    /** Successful answers only, so a lookup that failed offline is tried again. */
    private val cache: MutableMap<String, List<ResolvedLocation>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<ResolvedLocation>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ResolvedLocation>>) =
                size > CACHE_SIZE
        }
    )

    internal fun clearCache() = cache.clear()

    /** Looks up a place. Returns null when it cannot be found — never a stand-in coordinate. */
    suspend fun resolveLocation(address: String): ResolvedLocation? {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) return null
        return lookUp(trimmed, lastKnownPoint(), 1).firstOrNull()
    }

    /**
     * Up to [limit] matches for a search box, biased towards [near] or else the last place the
     * phone was seen. Matches elsewhere are still returned.
     */
    suspend fun search(query: String, near: LatLng? = null, limit: Int = 6): List<ResolvedLocation> {
        val trimmed = query.trim()
        if (trimmed.length < 2 || limit < 1) return emptyList()
        return lookUp(trimmed, near ?: lastKnownPoint(), limit)
    }

    /** The address at a point, for a long-press on the map. The result keeps the point asked about. */
    suspend fun reverse(point: LatLng): ResolvedLocation? = withContext(Dispatchers.IO) {
        val key = "reverse|${point.latitude},${point.longitude}"
        cache[key]?.let { return@withContext it.first() }
        val found = guarded { PhotonClient.reverse(point) }
            ?: guarded { NominatimClient.reverse(point) }
            ?: guarded { DeviceGeocoder.reverse(appContext, point) }
            ?: return@withContext null
        val here = found.copy(latitude = point.latitude, longitude = point.longitude)
        cache[key] = listOf(here)
        here
    }

    private suspend fun lookUp(query: String, near: LatLng?, limit: Int): List<ResolvedLocation> =
        withContext(Dispatchers.IO) {
            val bias = near?.let { "${Math.round(it.latitude * 100)},${Math.round(it.longitude * 100)}" }.orEmpty()
            val key = "search|$limit|$bias|${query.lowercase()}"
            cache[key]?.let { return@withContext it }
            val found = guarded { PhotonClient.search(query, near, limit).ifEmpty { null } }
                ?: guarded { NominatimClient.search(query, near, limit).ifEmpty { null } }
                ?: guarded { DeviceGeocoder.search(appContext, query, limit).ifEmpty { null } }
                ?: return@withContext emptyList()
            val unique = distinctPlaces(found).take(limit)
            cache[key] = unique
            unique
        }

    /** One provider blowing up must not stop the next being asked. */
    private suspend fun <T : Any> guarded(provider: suspend () -> T?): T? = try {
        provider()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun distinctPlaces(found: List<ResolvedLocation>): List<ResolvedLocation> {
        val kept = mutableListOf<ResolvedLocation>()
        found.forEach { place ->
            val duplicate = kept.any {
                it.formattedAddress.equals(place.formattedAddress, ignoreCase = true) ||
                    it.formattedAddress.substringBefore(',')
                        .equals(place.formattedAddress.substringBefore(','), ignoreCase = true) &&
                    Locations.distanceMeters(
                        LatLng(it.latitude, it.longitude), LatLng(place.latitude, place.longitude)
                    ) <= SAME_PLACE_METRES
            }
            if (!duplicate) kept.add(place)
        }
        return kept
    }

    /**
     * Measures the drive between two resolved points along real roads: the default Valhalla server,
     * then OSRM. Returns null if neither answers or finds a route (an island, a mistyped address on
     * another continent).
     */
    suspend fun routeBetween(origin: ResolvedLocation, destination: ResolvedLocation): RoadRoute? =
        ValhallaClient.route(
            AppSettingsEntity.DEFAULT_ROUTING_URL,
            LatLng(origin.latitude, origin.longitude),
            LatLng(destination.latitude, destination.longitude),
            TravelMode.DRIVING
        )?.let { RoadRoute(distanceKm = it.meters / 1000.0, drivingMinutes = (it.seconds / 60.0).toInt()) }
}
