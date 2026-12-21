package com.example.data.remote

import com.example.domain.travel.TravelMode

/**
 * The fallback router. The project-osrm.org demo only knows cars, whatever profile the URL names,
 * so walking and cycling go to the FOSSGIS servers that run real foot and bike profiles.
 */
internal object OsrmClient {

    fun url(from: LatLng, to: LatLng, mode: TravelMode): String {
        val base = when (mode) {
            TravelMode.DRIVING -> "https://router.project-osrm.org"
            TravelMode.WALKING -> "https://routing.openstreetmap.de/routed-foot"
            TravelMode.CYCLING -> "https://routing.openstreetmap.de/routed-bike"
        }
        // Longitude first. The profile segment is "driving" on all three servers.
        return "$base/route/v1/driving/" +
            "${from.longitude},${from.latitude};${to.longitude},${to.latitude}?overview=false"
    }

    suspend fun route(from: LatLng, to: LatLng, mode: TravelMode): RouteSummary? {
        val body = RemoteHttp.get(HttpCall(url(from, to, mode), "Timely-Android/1.0")) ?: return null
        return parse(body, mode)
    }

    fun parse(json: String, mode: TravelMode): RouteSummary? {
        val root = parseJson(json) as? Map<*, *> ?: return null
        if (root["code"] != "Ok") return null
        val route = (root["routes"] as? List<*>)?.firstOrNull() as? Map<*, *> ?: return null
        val seconds = route["duration"] as? Double ?: return null
        val meters = route["distance"] as? Double ?: return null
        if (!(seconds > 0 && meters > 0)) return null
        return RouteSummary(seconds = seconds, meters = meters, mode = mode)
    }
}
