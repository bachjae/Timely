package com.example.data.remote

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One request to a map service. [body], when present, is POSTed as JSON. */
internal data class HttpCall(val url: String, val userAgent: String, val body: String? = null)

/** The single door to the network for geocoding and routing, so tests can feed fixtures. */
internal object RemoteHttp {

    private const val TAG = "RemoteHttp"
    private const val DEFAULT_TIMEOUT_MS = 6_000L

    /** How long one provider gets before the next one is asked. */
    var timeoutMs = DEFAULT_TIMEOUT_MS

    /** Returns the body of a successful reply and throws on anything else. */
    var fetch: suspend (HttpCall) -> String = ::network

    private val client by lazy {
        OkHttpClient.Builder().callTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
    }

    /** The reply body, or null when the request failed, was refused or took too long. */
    suspend fun get(call: HttpCall): String? = try {
        withTimeoutOrNull(timeoutMs) { fetch(call) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The URL carries what the user typed and where they are, so only the host is logged.
        Log.w(TAG, "${call.url.substringAfter("://").substringBefore('/')} failed: ${e.javaClass.simpleName}")
        null
    }

    fun reset() {
        timeoutMs = DEFAULT_TIMEOUT_MS
        fetch = ::network
    }

    private suspend fun network(call: HttpCall): String {
        val builder = Request.Builder().url(call.url).header("User-Agent", call.userAgent)
        call.body?.let { builder.post(it.toRequestBody("application/json".toMediaType())) }
        return suspendCancellableCoroutine { cont ->
            val pending = client.newCall(builder.build())
            cont.invokeOnCancellation { pending.cancel() }
            pending.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                            cont.resume(it.body.string())
                        }
                    } catch (e: Exception) {
                        cont.resumeWithException(e)
                    }
                }
            })
        }
    }
}
