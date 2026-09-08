package com.example.domain.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Whether you are already where you were going.
 *
 * The one piece of the app that needs a location permission, and it is off unless somebody turns
 * it on. What it buys: a "leave now" alert is silence when you are already standing in the gym,
 * and it is early when you are across town from where the journey was measured from. Both of those
 * are things a clock cannot know.
 *
 * Deliberately built on the platform's own [LocationManager] rather than Play Services. Adding a
 * Google dependency to an app that has gone to some trouble to need no account would be a strange
 * trade for a convenience API.
 *
 * Nothing is stored. The reading is used to decide one notification and then discarded — there is
 * no location history in this app and there is not going to be one.
 */
object WhereYouAre {

    private const val TAG = "WhereYouAre"

    /** Within this of the destination, you have arrived and do not need telling to leave. */
    const val ARRIVED_METRES = 250.0

    /**
     * How much further than expected counts as "further than the journey assumed".
     *
     * Generous on purpose: a last known fix can be minutes old and a few hundred metres out, and
     * an alert brought forward on the strength of noise is worse than one that simply follows the
     * clock.
     */
    const val NOTABLY_FURTHER_METRES = 2_000.0

    sealed interface Reading {
        /** Location is off, refused, or the device has no fix to offer. The clock decides alone. */
        data object Unknown : Reading

        /**
         * @param accuracyMetres how wide the fix's own error is. An approximate grant can be
         *   kilometres out, and concluding "you have arrived" from that would silence a departure
         *   alert for someone who has not left.
         */
        data class Known(
            val latitude: Double,
            val longitude: Double,
            val accuracyMetres: Double = 0.0
        ) : Reading
    }

    /**
     * The last fix the system already has, or [Reading.Unknown].
     *
     * Deliberately passive: it asks for no update and turns on no radio. A reminder is not worth a
     * GPS fix and the battery cost of one, and the last known position is almost always good
     * enough to answer "am I roughly there or not".
     *
     * The permission warning is suppressed because it is guarded twice: [hasPermission] returns
     * early above the call, and the call itself is wrapped so a SecurityException from a grant
     * revoked between the two becomes [Reading.Unknown] rather than a crash. Lint cannot see
     * through the helper.
     */
    @SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Reading {
        if (!hasPermission(context)) return Reading.Unknown

        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return Reading.Unknown

        val best = runCatching {
            listOfNotNull(
                manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER),
                manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ).maxByOrNull(Location::getTime)
        }.onFailure { Log.w(TAG, "Could not read a last known position: ${it.message}") }
            .getOrNull() ?: return Reading.Unknown

        return Reading.Known(best.latitude, best.longitude, accuracyMetres = best.accuracy.toDouble())
    }

    fun hasPermission(context: Context): Boolean {
        // Either grant is enough to be useful. From Android 12 a user can allow the approximate
        // one only, which still answers "am I much further out than planned" -- see [judge], which
        // declines to conclude arrival from a reading it cannot trust that finely.
        val located = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ).any { ActivityCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (!located) return false

        // From Android 10 a background read needs its own grant, and a reminder worker is very
        // much a background read. Without it the fix comes back null and this feature is simply
        // inert -- which is why it reports honestly rather than pretending to work.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        return ActivityCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Metres between two points on the earth. Haversine; good to a few metres at these distances. */
    fun distanceMetres(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double
    ): Double {
        val earthRadius = 6_371_000.0
        val dLat = Math.toRadians(toLat - fromLat)
        val dLon = Math.toRadians(toLon - fromLon)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(fromLat)) * cos(Math.toRadians(toLat)) * sin(dLon / 2) * sin(dLon / 2)
        return earthRadius * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /** What a reading means for one departure alert. */
    enum class Verdict {
        /** Nothing known, so the clock decides on its own. */
        NO_OPINION,

        /** Already there. The alert is pointless and is not posted. */
        ALREADY_THERE,

        /** Further out than the journey assumed. Worth saying so. */
        FURTHER_THAN_PLANNED,

        /** Roughly where the plan expected. The alert stands as written. */
        AS_EXPECTED
    }

    /**
     * Reads one departure against a destination.
     *
     * @param expectedMetres roughly how far the measured journey covered, or null when the block
     *   carries no routed distance. Without it, "further than planned" cannot be judged and only
     *   arrival is.
     */
    fun judge(
        reading: Reading,
        destinationLat: Double?,
        destinationLon: Double?,
        expectedMetres: Double? = null
    ): Verdict {
        if (reading !is Reading.Known) return Verdict.NO_OPINION
        if (destinationLat == null || destinationLon == null) return Verdict.NO_OPINION

        val away = distanceMetres(reading.latitude, reading.longitude, destinationLat, destinationLon)
        // A fix vaguer than the arrival radius cannot establish arrival: it would report someone
        // still at home as standing in the gym, and silence the one alert they needed.
        val canJudgeArrival = reading.accuracyMetres <= ARRIVED_METRES
        return when {
            canJudgeArrival && away <= ARRIVED_METRES -> Verdict.ALREADY_THERE
            expectedMetres != null && away > expectedMetres + NOTABLY_FURTHER_METRES ->
                Verdict.FURTHER_THAN_PLANNED
            else -> Verdict.AS_EXPECTED
        }
    }
}
