package com.example.domain.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.os.SystemClock
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import kotlin.coroutines.resume

/** One way of asking the phone where it is. Any of these may throw, return null or never answer. */
internal interface PositionSource {
    suspend fun fresh(): Location?
    suspend fun lastKnown(): Location?
    fun updates(): Flow<Location>
}

private const val UPDATE_INTERVAL_MS = 2_000L
private const val RECENT_MS = 2 * 60_000L
private const val GOOD_ACCURACY_METERS = 100f
private const val LAST_KNOWN_TIMEOUT_MS = 1_000L

/** Runs callbacks on whatever thread delivers them, so a busy main thread cannot stall a fix. */
private val direct = Executor { it.run() }

/** Google's fused client. Missing or hung on phones without working Play Services. */
@SuppressLint("MissingPermission")
internal class FusedSource(private val context: Context, private val precise: Boolean) : PositionSource {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(context) }
    private val priority =
        if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY

    override suspend fun fresh(): Location? {
        val request = CurrentLocationRequest.Builder()
            .setPriority(priority)
            .setMaxUpdateAgeMillis(RECENT_MS)
            .build()
        val cancel = CancellationTokenSource()
        return client.getCurrentLocation(request, cancel.token).awaitOrNull { cancel.cancel() }
    }

    override suspend fun lastKnown(): Location? = client.lastLocation.awaitOrNull()

    override fun updates(): Flow<Location> = callbackFlow {
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { trySend(it) }
            }
        }
        val request = LocationRequest.Builder(priority, UPDATE_INTERVAL_MS).build()
        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { runCatching { client.removeLocationUpdates(callback) } }
    }

    private suspend fun <T> Task<T>.awaitOrNull(onCancel: () -> Unit = {}): T? =
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { onCancel() }
            addOnCompleteListener(direct) { cont.resume(if (it.isSuccessful) it.result else null) }
        }
}

/** One of Android's own providers (GPS, network, or the platform "fused" one). */
@SuppressLint("MissingPermission")
internal class PlatformSource(private val manager: LocationManager, private val provider: String) : PositionSource {

    override suspend fun fresh(): Location? {
        if (!manager.isProviderEnabled(provider)) return null
        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, direct) { location: Location? ->
                if (cont.isActive) cont.resume(location)
            }
        }
    }

    override suspend fun lastKnown(): Location? = manager.getLastKnownLocation(provider)

    /** Registers even while the provider is off, so fixes start when the user switches it on. */
    override fun updates(): Flow<Location> = callbackFlow {
        val listener = LocationListenerCompat { trySend(it) }
        manager.requestLocationUpdates(provider, UPDATE_INTERVAL_MS, 0f, listener, Looper.getMainLooper())
        awaitClose { runCatching { manager.removeUpdates(listener) } }
    }
}

/** Fused plus every platform provider that exists and that the granted permission allows. */
internal fun deviceSources(context: Context, precise: Boolean): List<PositionSource> {
    val app = context.applicationContext
    val manager = app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val existing = runCatching { manager?.allProviders }.getOrNull().orEmpty()
    val wanted = buildList {
        // LocationManager.FUSED_PROVIDER, API 31.
        if (Build.VERSION.SDK_INT >= 31) add("fused")
        add(LocationManager.NETWORK_PROVIDER)
        // Before Android 12, asking GPS with only approximate permission throws.
        if (precise || Build.VERSION.SDK_INT >= 31) add(LocationManager.GPS_PROVIDER)
    }
    val platform = wanted.filter { it in existing }.map { PlatformSource(manager!!, it) }
    return listOf(FusedSource(app, precise)) + platform
}

internal fun validCoordinates(latitude: Double, longitude: Double): Boolean =
    latitude in -90.0..90.0 && longitude in -180.0..180.0 && !(latitude == 0.0 && longitude == 0.0)

private fun Location.usable() = validCoordinates(latitude, longitude)

private fun Location.ageMillis(): Long =
    if (elapsedRealtimeNanos > 0) (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000
    else System.currentTimeMillis() - time

/** An unknown accuracy counts as the worst, not as a perfect 0. */
private fun Location.error(): Float = if (hasAccuracy()) accuracy else Float.MAX_VALUE

/** A source failing (missing Play Services, revoked permission...) is just "no answer". */
private suspend fun <T> guarded(block: suspend () -> T?): T? = try {
    block()
} catch (e: CancellationException) {
    currentCoroutineContext().ensureActive()
    null
} catch (e: Throwable) {
    null
}

/**
 * Asks every source at once. The first good fix wins; failing that, the most accurate recent one
 * once all have answered or [timeoutMs] is up; failing that, the newest last-known position.
 */
internal suspend fun bestPosition(sources: List<PositionSource>, timeoutMs: Long, precise: Boolean): Location? =
    coroutineScope {
        val answers = Channel<Location?>(Channel.UNLIMITED)
        val asking = sources.map { source -> launch { answers.send(guarded { source.fresh() }) } }
        var recent: Location? = null
        var stale: Location? = null
        val good = withTimeoutOrNull(timeoutMs) {
            var waiting = sources.size
            while (waiting-- > 0) {
                val location = answers.receive()?.takeIf { it.usable() } ?: continue
                if (location.ageMillis() > RECENT_MS) {
                    if (stale.let { it == null || location.time > it.time }) stale = location
                } else if (!precise || location.error() <= GOOD_ACCURACY_METERS) {
                    return@withTimeoutOrNull location
                } else if (recent.let { it == null || location.error() < it.error() }) {
                    recent = location
                }
            }
            null
        }
        asking.forEach { it.cancel() }
        good ?: recent ?: run {
            val known = sources.map { source ->
                val answer = Channel<Location?>(1)
                launch {
                    answer.send(withTimeoutOrNull(LAST_KNOWN_TIMEOUT_MS) { guarded { source.lastKnown() } })
                }
                answer
            }.map { it.receive() }
            (known + stale).filterNotNull().filter { it.usable() }.maxByOrNull { it.time }
        }
    }

/** Whether [next] should replace [last] on screen: not older, and not a sudden much worse guess. */
internal fun improvesOn(next: Location, last: Location): Boolean {
    val later = next.time - last.time
    val soon = 10_000L
    return when {
        next.error() < last.error() -> later > -soon
        later < 0 -> false
        later > soon -> true
        else -> next.error() <= maxOf(last.error() * 2, last.error() + 50f)
    }
}

/** Every source's updates in one stream, filtered by [improvesOn]. */
internal fun mergedUpdates(sources: List<PositionSource>): Flow<Location> =
    if (sources.isEmpty()) emptyFlow() else channelFlow {
        var last: Location? = null
        val all = Channel<Location>(Channel.UNLIMITED)
        val feeders = sources.map { source ->
            launch {
                guarded { source.updates().catch { }.collect { all.send(it) } }
            }
        }
        // End the stream once every source has ended, instead of waiting on the channel for ever.
        launch {
            feeders.joinAll()
            all.close()
        }
        for (next in all) {
            if (!next.usable() || last?.let { improvesOn(next, it) } == false) continue
            last = next
            send(next)
        }
    }
