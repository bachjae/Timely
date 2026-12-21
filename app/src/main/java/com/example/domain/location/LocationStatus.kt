package com.example.domain.location

import android.content.Context
import kotlinx.coroutines.flow.Flow

/** What the map can say about "where am I?". Every state but [READY] has a message and a fix. */
enum class LocationStatus {
    READY, LOCATING, NO_PERMISSION, PERMANENTLY_DENIED, APPROXIMATE_ONLY, LOCATION_OFF, TIMED_OUT, APPROXIMATE_AREA
}

/**
 * The first thing standing between the user and a fix wins: permission, then the Location switch,
 * then what we actually have. A real fix always beats an approximate area.
 */
fun locationStatus(
    hasPermission: Boolean,
    hasPrecise: Boolean,
    permanentlyDenied: Boolean,
    locationOn: Boolean,
    locating: Boolean,
    hasFix: Boolean,
    hasArea: Boolean
): LocationStatus = when {
    !hasPermission -> if (permanentlyDenied) LocationStatus.PERMANENTLY_DENIED else LocationStatus.NO_PERMISSION
    !locationOn -> LocationStatus.LOCATION_OFF
    hasFix -> if (hasPrecise) LocationStatus.READY else LocationStatus.APPROXIMATE_ONLY
    locating -> LocationStatus.LOCATING
    hasArea -> LocationStatus.APPROXIMATE_AREA
    else -> LocationStatus.TIMED_OUT
}

/** The phone's location as the map sees it, so tests can swap in a fake. */
interface LocationSource {
    fun hasAny(): Boolean
    fun hasPrecise(): Boolean
    fun isEnabled(): Boolean
    suspend fun current(): Fix?
    fun updates(): Flow<Fix>
    /** A coarse guess from the network address. For drawing only, never for alerts or navigation. */
    suspend fun approximateArea(): ApproximateArea?
}

class DeviceLocationSource(context: Context) : LocationSource {
    private val app = context.applicationContext
    override fun hasAny(): Boolean = Locations.hasAny(app)
    override fun hasPrecise(): Boolean = Locations.hasPrecise(app)
    override fun isEnabled(): Boolean = Locations.isEnabled(app)
    override suspend fun current(): Fix? = Locations.current(app)
    override fun updates(): Flow<Fix> = Locations.updates(app)
    override suspend fun approximateArea(): ApproximateArea? = BeaconDb.locate()
}
