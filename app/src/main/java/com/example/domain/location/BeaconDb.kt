package com.example.domain.location

import com.example.data.remote.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * A rough guess of where the phone is, from its network address. Deliberately not a [Fix] and
 * not convertible to one: it can be tens of kilometres out.
 */
data class ApproximateArea(val point: LatLng, val radiusMeters: Float)

/**
 * Last-resort position from BeaconDB (https://beacondb.net), the open successor to Mozilla
 * Location Service. Only the request's IP address is used: no Wi-Fi or cell data is sent.
 */
object BeaconDb {
    const val URL = "https://api.beacondb.net/v1/geolocate"

    fun requestBody(): String = """{"considerIp":true}"""

    /** Null for an error reply, garbage, or missing or impossible values. */
    fun parse(json: String): ApproximateArea? = runCatching {
        val root = JSONObject(json)
        if (root.has("error")) return null
        val location = root.getJSONObject("location")
        val lat = (location.get("lat") as Number).toDouble()
        val lon = (location.get("lng") as Number).toDouble()
        val radius = (root.get("accuracy") as Number).toDouble()
        if (!validCoordinates(lat, lon) || !(radius > 0 && radius <= MAX_RADIUS_METERS)) return null
        ApproximateArea(LatLng(lat, lon), radius.toFloat())
    }.getOrNull()

    suspend fun locate(): ApproximateArea? = try {
        transport(URL, requestBody())?.let(::parse)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private const val MAX_RADIUS_METERS = 20_000_000.0

    private val client by lazy { OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build() }

    /** POSTs the body and returns the reply of a successful response. Tests replace it. */
    internal var transport: suspend (url: String, body: String) -> String? = ::post

    internal fun resetTransport() {
        transport = ::post
    }

    internal fun request(url: String, body: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", "Timely-Android/1.0")
        // Bytes, so OkHttp sends exactly this content type and body.
        .post(body.toByteArray().toRequestBody("application/json".toMediaType()))
        .build()

    private suspend fun post(url: String, body: String): String? = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request(url, body))
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resume(null)

            override fun onResponse(call: Call, response: Response) {
                val text = runCatching {
                    response.use { if (it.isSuccessful) it.body.string() else null }
                }.getOrNull()
                cont.resume(text)
            }
        })
    }
}
