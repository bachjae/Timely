package com.example.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * OpenStreetMap's own geocoder. Its usage policy allows one request a second and asks for a
 * User-Agent that names the app, so search and reverse share one [limiter].
 */
internal object NominatimClient {

    private const val BASE = "https://nominatim.openstreetmap.org"
    const val USER_AGENT = "Timely-Android/1.0 (com.aistudio.autoplan.kpqz)"

    private val limiter = RateLimiter(1_000)

    suspend fun search(query: String, near: LatLng?, limit: Int): List<ResolvedLocation> {
        val url = "$BASE/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("limit", limit.toString())
        near?.let {
            // A viewbox without "bounded" prefers results inside it and still returns the others.
            url.addQueryParameter(
                "viewbox",
                "${it.longitude - 0.5},${it.latitude + 0.5},${it.longitude + 0.5},${it.latitude - 0.5}"
            )
        }
        limiter.await()
        val body = RemoteHttp.get(HttpCall(url.build().toString(), USER_AGENT)) ?: return emptyList()
        return parse(body, query)
    }

    suspend fun reverse(point: LatLng): ResolvedLocation? {
        val url = "$BASE/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("lat", point.latitude.toString())
            .addQueryParameter("lon", point.longitude.toString())
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("zoom", "18")
        limiter.await()
        val body = RemoteHttp.get(HttpCall(url.build().toString(), USER_AGENT)) ?: return null
        return parse(body, "").firstOrNull()
    }

    /** A search replies with a list, a reverse lookup with one object (or {"error": ...}). */
    fun parse(json: String, query: String): List<ResolvedLocation> {
        val root = parseJson(json)
        val places = root as? List<*> ?: listOfNotNull(root as? Map<*, *>)
        return places.mapNotNull { place ->
            val p = place as? Map<*, *> ?: return@mapNotNull null
            val lat = p.text("lat")?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = p.text("lon")?.toDoubleOrNull() ?: return@mapNotNull null
            if (!isPlausiblePosition(lat, lon)) return@mapNotNull null
            val a = p["address"] as? Map<*, *> ?: emptyMap<String, Any>()
            val address = formatAddress(
                name = p.text("name"),
                houseNumber = a.text("house_number"),
                street = a.text("road") ?: a.text("pedestrian") ?: a.text("footway"),
                city = a.text("city") ?: a.text("town") ?: a.text("village") ?: a.text("hamlet")
                    ?: a.text("suburb"),
                region = listOf(a.text("state"), a.text("country"))
            ) ?: p.text("display_name") ?: return@mapNotNull null
            ResolvedLocation(query.ifEmpty { address }, address, lat, lon)
        }
    }
}
