package com.example.data.remote

import android.util.Log
import com.example.domain.travel.TravelMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class LatLng(val latitude: Double, val longitude: Double)

/** A measured route between two points: how long and how far, by one mode of travel. */
data class RouteSummary(val seconds: Double, val meters: Double, val mode: TravelMode)

/**
 * Travel times from a Valhalla routing server (the public FOSSGIS instance by default, or the
 * user's own). Used for departure times in the background; live navigation fetches its own
 * route with turn-by-turn and lane data through Ferrostar.
 */
object ValhallaClient {

    private const val TAG = "Valhalla"

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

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
        if (root["error"] != null || (trip["status"] as? Number)?.toDouble()?.let { it != 0.0 } == true) return null
        val summary = trip["summary"] as? Map<*, *> ?: return null
        val seconds = (summary["time"] as? Number)?.toDouble() ?: return null
        val km = (summary["length"] as? Number)?.toDouble() ?: return null
        if (seconds < 0 || km < 0) return null
        return RouteSummary(seconds = seconds, meters = km * 1000.0, mode = mode)
    }

    suspend fun route(baseUrl: String, from: LatLng, to: LatLng, mode: TravelMode): RouteSummary? =
        withContext(Dispatchers.IO) {
            val url = routeUrl(baseUrl).toHttpUrlOrNull() ?: return@withContext null
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Timely-Android/1.0")
                .post(requestBody(from, to, mode).toRequestBody("application/json".toMediaType()))
                .build()
            try {
                http.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Valhalla ${response.code}: ${body.take(200)}")
                        null
                    } else parseSummary(body, mode)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Valhalla request failed: ${e.message}")
                null
            }
        }

    /** True when [baseUrl] answers like a Valhalla server. Used by Settings → Test connection. */
    suspend fun testServer(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        val url = baseUrl.trim().trimEnd('/').removeSuffix("/route") + "/status"
        if (!url.startsWith("https://")) return@withContext false
        try {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Timely-Android/1.0").build())
                .execute().use { it.isSuccessful }
        } catch (e: Exception) {
            false
        }
    }
}
