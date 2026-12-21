package com.example.data.remote

import android.content.Context
import android.location.Address
import android.location.Geocoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The phone's own geocoder, the last resort. Many phones without Google services have none, and
 * its calls block with no timeout of their own, so they run apart and are abandoned when slow.
 */
internal object DeviceGeocoder {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var isPresent: () -> Boolean = { Geocoder.isPresent() }

    @Suppress("DEPRECATION")
    var byName: (Context, String, Int) -> List<Address>? =
        { context, query, limit -> Geocoder(context).getFromLocationName(query, limit) }

    @Suppress("DEPRECATION")
    var byPoint: (Context, LatLng) -> List<Address>? =
        { context, p -> Geocoder(context).getFromLocation(p.latitude, p.longitude, 1) }

    private val realPresent = isPresent
    private val realByName = byName
    private val realByPoint = byPoint

    fun reset() {
        isPresent = realPresent
        byName = realByName
        byPoint = realByPoint
    }

    suspend fun search(context: Context?, query: String, limit: Int): List<ResolvedLocation> =
        bounded(context) { byName(it, query, limit) }.mapNotNull { resolved(it, query) }

    suspend fun reverse(context: Context?, point: LatLng): ResolvedLocation? =
        bounded(context) { byPoint(it, point) }.firstNotNullOfOrNull { resolved(it, "") }

    private suspend fun bounded(context: Context?, lookup: (Context) -> List<Address>?): List<Address> {
        if (context == null || !isPresent()) return emptyList()
        val pending = scope.async { runCatching { lookup(context) }.getOrNull().orEmpty() }
        return withTimeoutOrNull(RemoteHttp.timeoutMs) { pending.await() }.orEmpty()
    }

    private fun resolved(a: Address, query: String): ResolvedLocation? {
        if (!a.hasLatitude() || !a.hasLongitude() || !isPlausiblePosition(a.latitude, a.longitude)) return null
        // featureName is often just the house number, which is no name.
        val name = a.featureName?.takeIf { f -> f.any { it.isLetter() } }
        val address = formatAddress(
            name = name,
            houseNumber = a.subThoroughfare,
            street = a.thoroughfare,
            city = a.locality ?: a.subAdminArea,
            region = listOf(a.adminArea, a.countryName)
        ) ?: a.getAddressLine(0)?.takeIf { it.isNotBlank() } ?: return null
        return ResolvedLocation(query.ifEmpty { address }, address, a.latitude, a.longitude)
    }
}
