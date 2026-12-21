package com.example.data.remote

import com.squareup.moshi.Moshi

/**
 * "Name, street, city", the shape every provider's hit is turned into: screens show the text
 * before the first comma as the place's name. With no name it reads "12 High Street, City".
 * Returns null when there is nothing at all to call the place.
 */
internal fun formatAddress(
    name: String?,
    houseNumber: String?,
    street: String?,
    city: String?,
    region: List<String?> = emptyList()
): String? {
    fun clean(s: String?) = s.orEmpty().replace(',', ' ').trim().replace(Regex("\\s+"), " ")
    val road = clean(street)
    val number = clean(houseNumber)
    val line = if (road.isEmpty()) "" else "$number $road".trim()
    // A "name" that only repeats the street or the house number would show as the place's name twice.
    val label = clean(name).takeUnless {
        it.equals(road, ignoreCase = true) || it.equals(number, ignoreCase = true)
    }.orEmpty()
    val parts = mutableListOf<String>()
    fun add(part: String) {
        if (part.isNotEmpty() && parts.none { it.equals(part, ignoreCase = true) }) parts.add(part)
    }
    add(label)
    add(line)
    add(clean(city))
    // A town or a country on its own needs something after it to tell it from its namesakes.
    if (parts.size < 2) region.forEach { add(clean(it)) }
    return parts.joinToString(", ").ifEmpty { null }
}

private val jsonAdapter = Moshi.Builder().build().adapter(Any::class.java)

/** Any JSON document as maps, lists and values; null when it is not JSON. */
internal fun parseJson(json: String): Any? = runCatching { jsonAdapter.fromJson(json) }.getOrNull()

internal fun Map<*, *>.text(key: String): String? = (this[key] as? String)?.takeIf { it.isNotBlank() }

/** True for a real position: in range, and not the 0,0 that stands for "unknown". */
internal fun isPlausiblePosition(lat: Double, lon: Double): Boolean =
    lat in -90.0..90.0 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)
