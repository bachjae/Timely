package com.example.domain.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.data.remote.LatLng
import com.example.data.remote.validPoint
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A position fix and when it was taken. */
data class Fix(val point: LatLng, val timeMillis: Long, val accuracyMeters: Float)

object Locations {

    fun hasPrecise(context: Context): Boolean = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasAny(context: Context): Boolean =
        hasPrecise(context) || granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    /** Needed for place reminders and leave alerts while Timely is closed (API 29+). */
    fun hasBackground(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 || granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * A fresh fix if one arrives within [timeoutMs], otherwise the last known position (if any).
     * Returns null without permission -- callers fall back to an estimate, never a made-up point.
     */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context, timeoutMs: Long = 10_000): Fix? {
        if (!hasAny(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val request = CurrentLocationRequest.Builder()
            .setPriority(if (hasPrecise(context)) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setMaxUpdateAgeMillis(2 * 60_000)
            .build()
        val fresh = runCatching {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Location?> { cont ->
                    client.getCurrentLocation(request, null)
                        .addOnSuccessListener { cont.resume(it) }
                        .addOnFailureListener { cont.resume(null) }
                }
            }
        }.getOrNull()
        val location = fresh?.takeIf { it.usable() } ?: runCatching {
            suspendCancellableCoroutine<Location?> { cont ->
                client.lastLocation
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }.getOrNull()?.takeIf { it.usable() }
            ?: platformFix(context, timeoutMs)?.takeIf { it.usable() } ?: return null
        if (!hasAny(context)) return null
        return Fix(LatLng(location.latitude, location.longitude), location.time, location.accuracy)
    }

    /** A real point no older than 5 min; GPS clocks may run slightly ahead, so allow 1 min of skew. */
    internal fun usableFix(point: LatLng, timeMillis: Long, nowMillis: Long): Boolean =
        validPoint(point.latitude, point.longitude) && nowMillis - timeMillis in -MAX_CLOCK_SKEW_MS..MAX_FIX_AGE_MS

    private fun Location.usable() =
        usableFix(LatLng(latitude, longitude), time, System.currentTimeMillis())

    /**
     * The phone's own location service, for when Google Play location is missing, disabled or
     * returns nothing (common on de-Googled phones and right after a reboot). Newest of the
     * providers' last fixes, else one fresh fix.
     */
    @SuppressLint("MissingPermission")
    private suspend fun platformFix(context: Context, timeoutMs: Long): Location? {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = runCatching { manager.getProviders(true) }.getOrDefault(emptyList())
        if (providers.isEmpty()) return null
        val last = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .filter { it.usable() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < PLATFORM_MAX_AGE_MS) return last
        val provider = listOfNotNull(
            LocationManager.FUSED_PROVIDER.takeIf { Build.VERSION.SDK_INT >= 31 },
            LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER
        ).firstOrNull { it in providers } ?: return null
        // A fresh fix or nothing: an old position would be presented as where you are now.
        return runCatching {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = androidx.core.os.CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) { cont.resume(it) }
                }
            }
        }.getOrNull()
    }

    /** How old a platform "last known" position may be before it no longer counts as current. */
    private const val PLATFORM_MAX_AGE_MS = 2 * 60_000L
    private const val MAX_FIX_AGE_MS = 5 * 60_000L
    private const val MAX_CLOCK_SKEW_MS = 60_000L

    /** True when the phone's location setting is on at all. */
    fun isEnabled(context: Context): Boolean =
        context.getSystemService(LocationManager::class.java)?.let {
            runCatching { LocationManagerCompat.isLocationEnabled(it) }.getOrDefault(true)
        } ?: false

    /** Straight-line distance in metres (haversine). */
    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(a.latitude)) * Math.cos(Math.toRadians(b.latitude)) *
            Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(h))
    }
}
