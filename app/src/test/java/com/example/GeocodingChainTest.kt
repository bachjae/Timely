package com.example

import android.location.Address
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.DeviceGeocoder
import com.example.data.remote.GeocoderContextProvider
import com.example.data.remote.HttpCall
import com.example.data.remote.LatLng
import com.example.data.remote.NominatimClient
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.PhotonClient
import com.example.data.remote.RateLimiter
import com.example.data.remote.RemoteHttp
import com.example.data.remote.formatAddress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.util.Locale
import kotlin.concurrent.thread

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeocodingChainTest {

    private val calls = mutableListOf<HttpCall>()
    private var photon: suspend (HttpCall) -> String = { NO_FEATURES }
    private var nominatim: suspend (HttpCall) -> String = { "[]" }
    private var realLastKnown = OpenStreetMapGeocodingService.lastKnownPoint
    private var realContext = OpenStreetMapGeocodingService.appContext

    @Before
    fun setUp() {
        RemoteHttp.reset()
        DeviceGeocoder.reset()
        OpenStreetMapGeocodingService.clearCache()
        realLastKnown = OpenStreetMapGeocodingService.lastKnownPoint
        realContext = OpenStreetMapGeocodingService.appContext
        OpenStreetMapGeocodingService.lastKnownPoint = { null }
        OpenStreetMapGeocodingService.appContext = ApplicationProvider.getApplicationContext()
        DeviceGeocoder.isPresent = { true }
        DeviceGeocoder.byName = { _, _, _ -> emptyList() }
        DeviceGeocoder.byPoint = { _, _ -> emptyList() }
        RemoteHttp.fetch = { call ->
            synchronized(calls) { calls.add(call) }
            if ("photon" in call.url) photon(call) else nominatim(call)
        }
    }

    @After
    fun tearDown() {
        RemoteHttp.reset()
        DeviceGeocoder.reset()
        OpenStreetMapGeocodingService.clearCache()
        OpenStreetMapGeocodingService.lastKnownPoint = realLastKnown
        OpenStreetMapGeocodingService.appContext = realContext
    }

    private fun hosts() = calls.map { if ("photon" in it.url) "photon" else "nominatim" }

    private fun device(name: String?, lat: Double = 51.5, lon: Double = -0.1) = Address(Locale.UK).apply {
        featureName = name
        subThoroughfare = "12"
        thoroughfare = "High Street"
        locality = "Leeds"
        latitude = lat
        longitude = lon
    }

    // Parsing

    @Test
    fun photonFixtureParses() {
        val found = PhotonClient.parse(PHOTON, "studio")
        assertEquals(listOf("North Studio, 4 Mill Lane, Leeds", "12 High Street, York"), found.map { it.formattedAddress })
        assertEquals(53.8, found[0].latitude, 1e-9)
        assertEquals(-1.55, found[0].longitude, 1e-9)
        assertEquals("studio", found[0].query)
        assertTrue(PhotonClient.parse("<html>", "x").isEmpty())
        assertTrue(PhotonClient.parse("""{"features":[{"geometry":{"coordinates":[0,0]},"properties":{"name":"N"}}]}""", "x").isEmpty())
    }

    @Test
    fun nominatimFixtureParses() {
        val found = NominatimClient.parse(NOMINATIM, "cafe")
        assertEquals("Blue Cafe, 7 Kirkgate, Leeds", found.single().formattedAddress)
        assertEquals(53.7, found.single().latitude, 1e-9)
        val reverse = NominatimClient.parse(NOMINATIM.trim().removePrefix("[").removeSuffix("]"), "")
        assertEquals("Blue Cafe, 7 Kirkgate, Leeds", reverse.single().formattedAddress)
        assertTrue(NominatimClient.parse("""{"error":"Unable to geocode"}""", "").isEmpty())
        assertTrue(NominatimClient.parse("nope", "").isEmpty())
    }

    @Test
    fun deviceFixtureParses() = runBlocking {
        DeviceGeocoder.byName = { _, _, _ -> listOf(device("Town Hall"), device("12", lat = 52.0)) }
        val found = OpenStreetMapGeocodingService.search("town hall")
        assertEquals(listOf("Town Hall, 12 High Street, Leeds", "12 High Street, Leeds"), found.map { it.formattedAddress })
    }

    @Test
    fun addressFormat() {
        assertEquals("12 High Street, York", formatAddress(null, "12", "High Street", "York"))
        assertEquals("12 High Street, York", formatAddress("High Street", "12", "High Street", "York"))
        assertEquals("Smith Sons, High Street, York", formatAddress("Smith, Sons", null, "High Street", "York"))
        assertEquals("York, England", formatAddress("York", null, null, "York", listOf("England")))
        assertEquals("Park, York", formatAddress("Park", "", " ", "York", listOf("England")))
        assertNull(formatAddress(" ", null, null, null))
    }

    // Fall-through

    @Test
    fun photonAnswerStopsTheChain() = runBlocking {
        photon = { PHOTON }
        assertEquals(2, OpenStreetMapGeocodingService.search("studio").size)
        assertEquals("North Studio, 4 Mill Lane, Leeds", OpenStreetMapGeocodingService.resolveLocation("studio")?.formattedAddress)
        val here = OpenStreetMapGeocodingService.reverse(LatLng(1.0, 2.0))!!
        assertEquals("North Studio, 4 Mill Lane, Leeds", here.formattedAddress)
        assertEquals(1.0, here.latitude, 0.0)
        assertTrue(hosts().all { it == "photon" })
    }

    @Test
    fun emptyErrorGarbageAndTimeoutAllMoveToNominatim() = runBlocking {
        nominatim = { NOMINATIM }
        RemoteHttp.timeoutMs = 200
        val failures: List<suspend (HttpCall) -> String> = listOf(
            { NO_FEATURES }, { throw java.io.IOException("HTTP 503") }, { "<html>" }, { awaitCancellation() }
        )
        failures.forEachIndexed { i, failure ->
            photon = failure
            calls.clear()
            OpenStreetMapGeocodingService.clearCache()
            assertEquals("case $i", "Blue Cafe, 7 Kirkgate, Leeds",
                OpenStreetMapGeocodingService.search("cafe").single().formattedAddress)
            assertEquals("case $i", listOf("photon", "nominatim"), hosts())
        }
    }

    @Test
    fun resolveAndReverseFallThroughToNominatimThenDevice() = runBlocking {
        photon = { throw java.io.IOException("down") }
        nominatim = { if ("/reverse" in it.url) """{"error":"Unable to geocode"}""" else "[]" }
        DeviceGeocoder.byName = { _, _, _ -> listOf(device("Town Hall")) }
        DeviceGeocoder.byPoint = { _, _ -> listOf(device(null)) }
        assertEquals("Town Hall, 12 High Street, Leeds", OpenStreetMapGeocodingService.resolveLocation("x")?.formattedAddress)
        assertEquals("12 High Street, Leeds", OpenStreetMapGeocodingService.reverse(LatLng(3.0, 4.0))?.formattedAddress)
        assertEquals(listOf("photon", "nominatim", "photon", "nominatim"), hosts())
    }

    @Test
    fun everythingFailingGivesNothingAndIsNotCached() = runBlocking {
        photon = { throw java.io.IOException("down") }
        nominatim = { throw IllegalStateException("boom") }
        DeviceGeocoder.byName = { _, _, _ -> throw java.io.IOException("no backend") }
        DeviceGeocoder.byPoint = { _, _ -> null }
        assertTrue(OpenStreetMapGeocodingService.search("cafe").isEmpty())
        assertNull(OpenStreetMapGeocodingService.resolveLocation("cafe"))
        assertNull(OpenStreetMapGeocodingService.reverse(LatLng(3.0, 4.0)))
        photon = { PHOTON }
        assertEquals(2, OpenStreetMapGeocodingService.search("cafe").size)
    }

    @Test
    fun noDeviceGeocoderOrContextIsSkipped() = runBlocking {
        DeviceGeocoder.byName = { _, _, _ -> listOf(device("Town Hall")) }
        DeviceGeocoder.isPresent = { false }
        assertTrue(OpenStreetMapGeocodingService.search("hall").isEmpty())
        DeviceGeocoder.isPresent = { true }
        OpenStreetMapGeocodingService.appContext = null
        assertTrue(OpenStreetMapGeocodingService.search("hall").isEmpty())
    }

    @Test
    fun hungDeviceGeocoderIsBounded() = runBlocking {
        RemoteHttp.timeoutMs = 200
        val release = java.util.concurrent.CountDownLatch(1)
        DeviceGeocoder.byName = { _, _, _ -> release.await(); emptyList() }
        val start = System.currentTimeMillis()
        assertTrue(OpenStreetMapGeocodingService.search("hall").isEmpty())
        release.countDown()
        assertTrue(System.currentTimeMillis() - start < 5_000)
    }

    @Test
    fun cancellationStopsTheChain() = runBlocking {
        val asked = CompletableDeferred<Unit>()
        photon = { asked.complete(Unit); awaitCancellation() }
        nominatim = { NOMINATIM }
        var finished = false
        val job = launch { OpenStreetMapGeocodingService.search("cafe"); finished = true }
        asked.await()
        job.cancel()
        job.join()
        assertTrue(!finished)
        assertEquals(listOf("photon"), hosts())

        photon = { throw CancellationException("stop") }
        calls.clear()
        val thrown = runCatching { OpenStreetMapGeocodingService.resolveLocation("cafe") }.exceptionOrNull()
        assertTrue(thrown is CancellationException)
        assertEquals(listOf("photon"), hosts())
    }

    // Shape of requests and answers

    @Test
    fun shortQueries() = runBlocking {
        photon = { PHOTON }
        assertTrue(OpenStreetMapGeocodingService.search(" a ").isEmpty())
        assertNull(OpenStreetMapGeocodingService.resolveLocation("  "))
        assertTrue(calls.isEmpty())
        assertNotNull(OpenStreetMapGeocodingService.resolveLocation("a"))
    }

    @Test
    fun biasUsesNearElseLastKnownAndKeysTheCache() = runBlocking {
        photon = { PHOTON }
        OpenStreetMapGeocodingService.search("studio")
        assertTrue("lat=" !in calls.last().url)
        OpenStreetMapGeocodingService.lastKnownPoint = { LatLng(53.8, -1.55) }
        OpenStreetMapGeocodingService.search("studio")
        assertTrue("lat=53.8&lon=-1.55" in calls.last().url)
        OpenStreetMapGeocodingService.search("studio", near = LatLng(40.0, -74.0))
        assertTrue("lat=40.0&lon=-74.0" in calls.last().url)
        assertEquals(3, calls.size)
        OpenStreetMapGeocodingService.search("Studio", near = LatLng(40.001, -74.001))
        assertEquals("same rounded bias is served from the cache", 3, calls.size)
    }

    @Test
    fun duplicatesDroppedAndLimitKept() = runBlocking {
        fun f(name: String, street: String, lat: Double) =
            """{"geometry":{"coordinates":[-1.5,$lat]},"properties":{"name":"$name","street":"$street"}}"""
        photon = {
            """{"features":[${f("Gym", "A Road", 53.0)},${f("GYM", "a road", 54.0)},${f("Gym", "B Road", 53.0002)},""" +
                """${f("Gym", "C Road", 53.01)},${f("Pool", "A Road", 53.0)}]}"""
        }
        assertEquals(listOf("Gym, A Road", "Gym, C Road", "Pool, A Road"),
            OpenStreetMapGeocodingService.search("gym").map { it.formattedAddress })
        assertEquals(2, OpenStreetMapGeocodingService.search("gym", limit = 2).size)
        assertTrue("limit=2" in calls.last().url)
    }

    @Test
    fun nominatimIsIdentifiedAndSharedBetweenSearchAndReverseAtOnePerSecond() = runBlocking {
        val times = mutableListOf<Long>()
        nominatim = { times.add(System.nanoTime()); "[]" }
        OpenStreetMapGeocodingService.search("cafe")
        OpenStreetMapGeocodingService.reverse(LatLng(3.0, 4.0))
        OpenStreetMapGeocodingService.search("pool")
        assertEquals(3, times.size)
        times.zipWithNext { a, b -> assertTrue("gap ${(b - a) / 1_000_000}", b - a >= 990_000_000) }
        val sent = calls.filter { "nominatim" in it.url }
        assertTrue(sent.all { it.userAgent == "Timely-Android/1.0 (com.aistudio.autoplan.kpqz)" })
        assertTrue(sent.all { "addressdetails=1" in it.url })
    }

    @Test
    fun aRequestCancelledInTheQueueIsNeverSent() = runTest {
        val limiter = RateLimiter(1_000) { currentTime }
        val sent = mutableListOf<Pair<String, Long>>()
        fun send(name: String) = launch { limiter.await(); sent.add(name to currentTime) }
        send("first")
        val second = send("second")
        send("third")
        delay(500)
        second.cancel()
        advanceUntilIdle()
        assertEquals(listOf("first" to 0L, "third" to 1_000L), sent)
    }

    // The real network hook, against a socket on this machine only.

    @Test
    fun realFetchReturnsTheBodyOnSuccessAndNullOtherwise() = runBlocking {
        RemoteHttp.reset()
        val server = ServerSocket(0)
        val replies = listOf("200 OK", "404 Not Found")
        val seen = mutableListOf<String>()
        val serving = thread {
            replies.forEach { status ->
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    val head = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    seen.add(head.joinToString("\n"))
                    socket.getOutputStream().write(
                        "HTTP/1.1 $status\r\nContent-Length: 2\r\nConnection: close\r\n\r\nhi".toByteArray()
                    )
                }
            }
        }
        val call = HttpCall("http://127.0.0.1:${server.localPort}/x", "Timely-Test")
        assertEquals("hi", RemoteHttp.get(call))
        assertNull(RemoteHttp.get(call))
        serving.join(5_000)
        server.close()
        assertTrue("User-Agent: Timely-Test" in seen.first())
        assertNull(RemoteHttp.get(HttpCall("not a url", "t")))
    }

    @Test
    fun contextProviderHandsOverTheAppContext() {
        OpenStreetMapGeocodingService.appContext = null
        val provider = GeocoderContextProvider()
        provider.attachInfo(ApplicationProvider.getApplicationContext(), null)
        assertNotNull(OpenStreetMapGeocodingService.appContext)
        assertNull(provider.getType(android.net.Uri.EMPTY))
    }

    private companion object {
        const val NO_FEATURES = """{"type":"FeatureCollection","features":[]}"""
        const val PHOTON = """{"type":"FeatureCollection","features":[
            {"type":"Feature","geometry":{"type":"Point","coordinates":[-1.55,53.8]},
             "properties":{"name":"North Studio","housenumber":"4","street":"Mill Lane","city":"Leeds","country":"UK"}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[-1.08,53.96]},
             "properties":{"housenumber":"12","street":"High Street","town":"York","state":"England"}}]}"""
        const val NOMINATIM = """[{"place_id":1,"lat":"53.7","lon":"-1.5","name":"Blue Cafe",
            "display_name":"Blue Cafe, 7, Kirkgate, Leeds, England",
            "address":{"house_number":"7","road":"Kirkgate","city":"Leeds","country":"UK"}}]"""
    }
}
