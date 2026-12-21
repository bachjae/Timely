package com.example.data.remote

import com.example.domain.travel.TravelMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LatLng(val latitude: Double, val longitude: Double)

/** A measured route between two points: how long and how far, by one mode of travel. */
data class RouteSummary(val seconds: Double, val meters: Double, val mode: TravelMode)

/**
 * Travel times from a Valhalla routing server (the public FOSSGIS instance by default, or the
 * user's own). Used for departure times in the background; live navigation fetches its own
 * route with turn-by-turn and lane data through Ferrostar.
 */
object ValhallaClient {

    private const val USER_AGENT = "Timely-Android/1.0"

    private val mapAdapter = Moshi.Builder().build().adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    fun routeUrl(baseUrl: String): String = baseUrl.trim().trimEnd('/').let {
        if (it.endsWith("/route")) it else "$it/route"
    }

    fun requestBody(from: LatLng, to: LatLng, mode: TravelMode): String =
        """{"locations":[{"lat":${from.latitude},"lon":${from.longitude}},""" +
            """{"lat":${to.latitude},"lon":${to.longitude}}],""" +
            """"costing":"${mode.valhallaCosting}","directions_type":"none","units":"kilometers"}"""

    /** Parses a Valhalla /route reply; null when it reports an error or has no summary. */
    fun parseSummary(json: String, mode: TravelMode): RouteSummary? {
        val root = runCatching { mapAdapter.fromJson(json) }.getOrNull() ?: return null
        val trip = root["trip"] as? Map<*, *> ?: return null
        val summary = trip["summary"] as? Map<*, *> ?: return null
        val seconds = (summary["time"] as? Number)?.toDouble() ?: return null
        val km = (summary["length"] as? Number)?.toDouble() ?: return null
        return RouteSummary(seconds = seconds, meters = km * 1000.0, mode = mode)
    }

    /**
     * Asks the Valhalla server at [baseUrl], then OSRM ([OsrmClient]) when that fails or the URL
     * is unusable. Null means the journey could not be measured.
     */
    suspend fun route(baseUrl: String, from: LatLng, to: LatLng, mode: TravelMode): RouteSummary? =
        withContext(Dispatchers.IO) {
            RemoteHttp.get(HttpCall(routeUrl(baseUrl), USER_AGENT, requestBody(from, to, mode)))
                ?.let { parseSummary(it, mode) }
                ?: OsrmClient.route(from, to, mode)
        }

    /** True when [baseUrl] answers like a Valhalla server. Used by Settings → Test connection. */
    suspend fun testServer(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val url = baseUrl.trim().trimEnd('/').removeSuffix("/route") + "/status"
        url.startsWith("https://") && RemoteHttp.get(HttpCall(url, USER_AGENT)) != null
    }
}
