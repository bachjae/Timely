package com.example.data.remote

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

interface OpenStreetMapNominatimApi {
    @Headers("User-Agent: Timely-Android-App/1.0 (TaskScheduler; OpenStreetMap Nominatim)")
    @GET("search")
    suspend fun searchPlace(
        @Query("q") query: String,
        @Query("format") format: String = "json",
        @Query("addressdetails") addressDetails: Int = 1,
        @Query("limit") limit: Int = 1
    ): List<NominatimPlace>
}

/**
 * Open-Source Geocoding Service powered by OpenStreetMap (OSM Nominatim).
 * Completely open source, free to use, and requires no proprietary API keys.
 */
object OpenStreetMapGeocodingService {

    private const val TAG = "OSMGeocoding"
    private const val BASE_URL = "https://nominatim.openstreetmap.org/"

    private val moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val api: OpenStreetMapNominatimApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(OpenStreetMapNominatimApi::class.java)
    }

    // In-memory cache for resolved addresses to prevent redundant API queries
    private val locationCache = ConcurrentHashMap<String, ResolvedLocation>()

    // Default geographic anchors
    private val PRESET_COORDINATES = mapOf(
        "home" to ResolvedLocation("Home", "Home (Residential Base)", 37.7749, -122.4194, false),
        "work" to ResolvedLocation("Work Office", "Work Headquarters", 37.7892, -122.4014, false),
        "work office" to ResolvedLocation("Work Office", "Work Headquarters", 37.7892, -122.4014, false),
        "office" to ResolvedLocation("Office", "Main Office", 37.7892, -122.4014, false),
        "fitness / gym" to ResolvedLocation("Fitness / Gym", "Metro Fitness & Wellness Center", 37.7680, -122.4280, false),
        "gym" to ResolvedLocation("Gym", "Metro Fitness & Wellness Center", 37.7680, -122.4280, false),
        "client site" to ResolvedLocation("Client Site", "Client Executive Center", 37.7930, -122.3980, false),
        "coffee shop" to ResolvedLocation("Coffee Shop", "Artisan Roasters Cafe", 37.7760, -122.4230, false),
        "cafe" to ResolvedLocation("Cafe", "Artisan Roasters Cafe", 37.7760, -122.4230, false),
        "library / coworking" to ResolvedLocation("Library / Coworking", "Downtown Central Library", 37.7790, -122.4160, false),
        "doctor / clinic" to ResolvedLocation("Doctor / Clinic", "UCSF Health Medical Plaza", 37.7630, -122.4580, false),
        "airport" to ResolvedLocation("Airport", "San Francisco International Airport (SFO)", 37.6213, -122.3790, false)
    )

    init {
        // Pre-populate cache with common preset anchors
        PRESET_COORDINATES.forEach { (key, loc) ->
            locationCache[key] = loc
        }
    }

    /**
     * Resolves a location name or address into geographic coordinates using OpenStreetMap Nominatim.
     */
    suspend fun resolveLocation(address: String): ResolvedLocation = withContext(Dispatchers.IO) {
        val trimmed = address.trim()
        if (trimmed.isEmpty()) {
            return@withContext ResolvedLocation("", "", 37.7749, -122.4194, false)
        }

        val cacheKey = trimmed.lowercase()
        locationCache[cacheKey]?.let { return@withContext it }

        try {
            val results = api.searchPlace(query = trimmed)
            if (results.isNotEmpty()) {
                val first = results.first()
                val lat = first.lat.toDoubleOrNull() ?: 37.7749
                val lon = first.lon.toDoubleOrNull() ?: -122.4194
                val resolved = ResolvedLocation(
                    query = trimmed,
                    formattedAddress = first.displayName.ifBlank { trimmed },
                    latitude = lat,
                    longitude = lon,
                    isGeocoded = true
                )
                locationCache[cacheKey] = resolved
                Log.d(TAG, "OSM geocoded '$trimmed' -> ($lat, $lon)")
                return@withContext resolved
            }
        } catch (e: Exception) {
            Log.w(TAG, "OpenStreetMap Nominatim query failed: ${e.message}, using fallback anchors")
        }

        // Fallback to closest preset or synthetic anchor based on text matching
        val matchedPreset = PRESET_COORDINATES.entries.firstOrNull { cacheKey.contains(it.key) }?.value
        val fallback = if (matchedPreset != null) {
            matchedPreset.copy(query = trimmed)
        } else {
            val hashOffset = (trimmed.hashCode() % 100).toDouble() / 1000.0
            ResolvedLocation(
                query = trimmed,
                formattedAddress = trimmed,
                latitude = 37.7749 + hashOffset,
                longitude = -122.4194 - (hashOffset * 0.8),
                isGeocoded = false
            )
        }

        locationCache[cacheKey] = fallback
        return@withContext fallback
    }

    /**
     * Calculates the great-circle distance between two coordinate pairs using the Haversine formula.
     * @return Distance in kilometers
     */
    fun calculateDistanceKm(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    /**
     * Calculates distance in miles.
     */
    fun calculateDistanceMiles(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        return calculateDistanceKm(lat1, lon1, lat2, lon2) * 0.621371
    }

    /**
     * Calculates travel duration in minutes based on open-source transit models.
     */
    fun calculateDurationMinutes(
        origin: ResolvedLocation,
        destination: ResolvedLocation,
        mode: String = "DRIVING"
    ): Int {
        val distKm = calculateDistanceKm(origin.latitude, origin.longitude, destination.latitude, destination.longitude)
        if (distKm < 0.1) return 0

        return when (mode.uppercase()) {
            "DRIVING" -> {
                val travelMinutes = (distKm / 35.0) * 60.0
                (travelMinutes + 3).toInt().coerceAtLeast(5)
            }
            "TRANSIT" -> {
                val transitMinutes = (distKm / 25.0) * 60.0
                (transitMinutes + 7).toInt().coerceAtLeast(8)
            }
            "CYCLING" -> {
                val cyclingMinutes = (distKm / 15.0) * 60.0
                cyclingMinutes.toInt().coerceAtLeast(3)
            }
            "WALKING" -> {
                val walkMinutes = (distKm / 4.8) * 60.0
                walkMinutes.toInt().coerceAtLeast(2).coerceAtMost(120)
            }
            else -> {
                val travelMinutes = (distKm / 35.0) * 60.0
                (travelMinutes + 3).toInt().coerceAtLeast(5)
            }
        }
    }
}
