package com.example.domain.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.data.remote.LatLng
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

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

    /** Whether the phone's Location switch is on. */
    fun isEnabled(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        LocationManagerCompat.isLocationEnabled(manager)
    }.getOrDefault(true)

    /** Tests replace the phone's providers here; reset to null afterwards. */
    @Volatile
    internal var sourcesOverride: ((Context) -> List<PositionSource>)? = null

    @Volatile
    private var lastPoint: LatLng? = null

    /** The last real position [current] or [updates] saw since the app started. */
    fun lastKnownPoint(): LatLng? = lastPoint

    internal fun forgetLastPoint() {
        lastPoint = null
    }

    private fun sources(context: Context) =
        sourcesOverride?.invoke(context) ?: deviceSources(context, hasPrecise(context))

    /**
     * A fresh fix if one arrives within [timeoutMs] (Google's and Android's own providers are asked
     * at once), otherwise the last known position (if any). Only real device positions: never a
     * guess from the network address. Returns null without permission -- callers fall back to an
     * estimate, never a made-up point.
     */
    suspend fun current(context: Context, timeoutMs: Long = 10_000): Fix? {
        if (!hasAny(context)) return null
        return bestPosition(sources(context), timeoutMs, hasPrecise(context))?.toFix()
    }

    /** Fixes as they arrive, until the collector is cancelled. Empty without permission. */
    fun updates(context: Context): Flow<Fix> = flow {
        if (hasAny(context)) emitAll(mergedUpdates(sources(context)).map { it.toFix() })
    }

    private fun Location.toFix(): Fix {
        val point = LatLng(latitude, longitude)
        lastPoint = point
        return Fix(point, time, accuracy)
    }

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
