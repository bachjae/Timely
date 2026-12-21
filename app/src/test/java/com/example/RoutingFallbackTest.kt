package com.example

import com.example.data.remote.HttpCall
import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.OsrmClient
import com.example.data.remote.RemoteHttp
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.ValhallaClient
import com.example.domain.travel.TravelMode
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoutingFallbackTest {

    private val from = LatLng(53.8, -1.55)
    private val to = LatLng(53.96, -1.08)
    private val calls = mutableListOf<HttpCall>()
    private var valhalla: suspend (HttpCall) -> String = { VALHALLA }
    private var osrm: suspend (HttpCall) -> String = { OSRM }

    @Before
    fun setUp() {
        RemoteHttp.reset()
        RemoteHttp.fetch = { call ->
            synchronized(calls) { calls.add(call) }
            if ("/route/v1/" in call.url) osrm(call) else {
                require(call.url.startsWith("https://"))
                valhalla(call)
            }
        }
    }

    @After
    fun tearDown() = RemoteHttp.reset()

    private fun route(mode: TravelMode, base: String = "https://valhalla.example") =
        runBlocking { ValhallaClient.route(base, from, to, mode) }

    @Test
    fun valhallaAnswerIsUsed() {
        val found = route(TravelMode.WALKING)!!
        assertEquals(600.0, found.seconds, 0.0)
        assertEquals(5300.0, found.meters, 0.001)
        assertEquals(TravelMode.WALKING, found.mode)
        assertEquals("https://valhalla.example/route", calls.single().url)
        assertTrue("\"costing\":\"pedestrian\"" in calls.single().body!!)
    }

    @Test
    fun eachModeFallsBackToItsOwnOsrmProfile() {
        valhalla = { throw java.io.IOException("HTTP 500") }
        val expected = mapOf(
            TravelMode.DRIVING to "https://router.project-osrm.org/route/v1/driving/",
            TravelMode.WALKING to "https://routing.openstreetmap.de/routed-foot/route/v1/driving/",
            TravelMode.CYCLING to "https://routing.openstreetmap.de/routed-bike/route/v1/driving/"
        )
        expected.forEach { (mode, prefix) ->
            calls.clear()
            val found = route(mode)!!
            assertEquals(720.5, found.seconds, 0.0)
            assertEquals(8100.0, found.meters, 0.0)
            assertEquals(mode, found.mode)
            assertEquals("$prefix-1.55,53.8;-1.08,53.96?overview=false", calls.last().url)
            assertEquals(2, calls.size)
        }
    }

    @Test
    fun walkAndCycleNeverAskTheCarRouter() {
        valhalla = { "{}" }
        osrm = { throw java.io.IOException("down") }
        assertNull(route(TravelMode.WALKING))
        assertNull(route(TravelMode.CYCLING))
        assertFalse(calls.any { "router.project-osrm.org" in it.url })
    }

    @Test
    fun errorGarbageAndTimeoutFallThrough() {
        RemoteHttp.timeoutMs = 200
        val failures: List<suspend (HttpCall) -> String> = listOf(
            { """{"error":"No path","error_code":442}""" }, { "<html>" }, { awaitCancellation() }
        )
        failures.forEach {
            valhalla = it
            assertEquals(720.5, route(TravelMode.DRIVING)!!.seconds, 0.0)
        }
    }

    @Test
    fun badServerUrlStillFallsBack() {
        listOf("", "not a url", "ftp:/x").forEach {
            assertEquals(720.5, route(TravelMode.DRIVING, it)!!.seconds, 0.0)
        }
    }

    @Test
    fun badOsrmRepliesAreUnmeasured() {
        listOf(
            """{"code":"NoRoute","routes":[]}""",
            """{"code":"Ok","routes":[]}""",
            """{"code":"Ok","routes":[{"duration":0,"distance":10}]}""",
            """{"code":"Ok","routes":[{"duration":10,"distance":-1}]}""",
            """{"code":"Ok","routes":[{"duration":"10","distance":10}]}""",
            "garbage"
        ).forEach { assertNull(it, OsrmClient.parse(it, TravelMode.DRIVING)) }
    }

    @Test
    fun routeBetweenUsesTheDefaultServerThenOsrm() = runBlocking {
        val a = ResolvedLocation("a", "a", from.latitude, from.longitude)
        val b = ResolvedLocation("b", "b", to.latitude, to.longitude)
        val first = OpenStreetMapGeocodingService.routeBetween(a, b)!!
        assertEquals(10, first.drivingMinutes)
        assertEquals("https://valhalla1.openstreetmap.de/route", calls.single().url)
        assertTrue("\"costing\":\"auto\"" in calls.single().body!!)
        valhalla = { throw java.io.IOException("down") }
        val second = OpenStreetMapGeocodingService.routeBetween(a, b)!!
        assertEquals(12, second.drivingMinutes)
        assertEquals(8.1, second.distanceKm, 1e-9)
        osrm = { throw java.io.IOException("down") }
        assertNull(OpenStreetMapGeocodingService.routeBetween(a, b))
    }

    @Test
    fun testConnectionNeedsHttpsAndAReply() = runBlocking {
        valhalla = { "{}" }
        assertTrue(ValhallaClient.testServer("https://valhalla.example/route/"))
        assertEquals("https://valhalla.example/status", calls.single().url)
        assertFalse(ValhallaClient.testServer("http://valhalla.example"))
        valhalla = { throw java.io.IOException("404") }
        assertFalse(ValhallaClient.testServer("https://valhalla.example"))
    }

    private companion object {
        const val VALHALLA = """{"trip":{"summary":{"time":600,"length":5.3},"status":0}}"""
        const val OSRM = """{"code":"Ok","routes":[{"duration":720.5,"distance":8100}]}"""
    }
}
