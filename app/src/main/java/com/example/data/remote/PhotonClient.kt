package com.example.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl

/** Komoot's Photon geocoder over OpenStreetMap data: typo-tolerant, no key, no account. */
internal object PhotonClient {

    private const val BASE = "https://photon.komoot.io"
    private const val USER_AGENT = "Timely-Android/1.0"

    suspend fun search(query: String, near: LatLng?, limit: Int): List<ResolvedLocation> {
        val url = "$BASE/api/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("limit", limit.toString())
        near?.let {
            url.addQueryParameter("lat", it.latitude.toString())
            url.addQueryParameter("lon", it.longitude.toString())
        }
        val body = RemoteHttp.get(HttpCall(url.build().toString(), USER_AGENT)) ?: return emptyList()
        return parse(body, query)
    }

    suspend fun reverse(point: LatLng): ResolvedLocation? {
        val url = "$BASE/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("lat", point.latitude.toString())
            .addQueryParameter("lon", point.longitude.toString())
        val body = RemoteHttp.get(HttpCall(url.build().toString(), USER_AGENT)) ?: return null
        return parse(body, "").firstOrNull()
    }

    /** GeoJSON features; their coordinates are longitude first. */
    fun parse(json: String, query: String): List<ResolvedLocation> {
        val features = (parseJson(json) as? Map<*, *>)?.get("features") as? List<*> ?: return emptyList()
        return features.mapNotNull { feature ->
            val f = feature as? Map<*, *> ?: return@mapNotNull null
            val at = (f["geometry"] as? Map<*, *>)?.get("coordinates") as? List<*> ?: return@mapNotNull null
            val lon = at.getOrNull(0) as? Double ?: return@mapNotNull null
            val lat = at.getOrNull(1) as? Double ?: return@mapNotNull null
            val p = f["properties"] as? Map<*, *> ?: return@mapNotNull null
            if (!isPlausiblePosition(lat, lon)) return@mapNotNull null
            val address = formatAddress(
                name = p.text("name"),
                houseNumber = p.text("housenumber"),
                street = p.text("street"),
                city = p.text("city") ?: p.text("town") ?: p.text("village") ?: p.text("district"),
                region = listOf(p.text("state"), p.text("country"))
            ) ?: return@mapNotNull null
            ResolvedLocation(query.ifEmpty { address }, address, lat, lon)
        }
    }
}
