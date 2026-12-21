package com.example

import com.example.domain.location.BeaconDb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeaconDbTest {

    private val reply = """{"location":{"lat":51.5,"lng":-0.12},"accuracy":25000,"fallback":"ipf"}"""

    @After
    fun tearDown() = BeaconDb.resetTransport()

    @Test
    fun `request asks for the IP position only`() {
        assertEquals("""{"considerIp":true}""", BeaconDb.requestBody())
        val request = BeaconDb.request(BeaconDb.URL, BeaconDb.requestBody())
        assertEquals("POST", request.method)
        assertEquals("https://api.beacondb.net/v1/geolocate", request.url.toString())
        assertEquals("Timely-Android/1.0", request.header("User-Agent"))
        assertEquals("application/json", request.body!!.contentType().toString())
        val sent = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        assertEquals("""{"considerIp":true}""", sent)
    }

    @Test
    fun `parses a reply`() {
        val area = BeaconDb.parse(reply)!!
        assertEquals(51.5, area.point.latitude, 1e-9)
        assertEquals(-0.12, area.point.longitude, 1e-9)
        assertEquals(25_000f, area.radiusMeters, 0.1f)
    }

    @Test
    fun `rejects errors, garbage and impossible values`() {
        listOf(
            """{"error":{"errors":[{"reason":"notFound"}],"code":404,"message":"Not found"}}""",
            "<html>502</html>",
            "",
            "{}",
            """{"location":{"lat":51.5},"accuracy":10}""",
            """{"location":{"lat":51.5,"lng":1.0}}""",
            """{"location":{"lat":"x","lng":1.0},"accuracy":10}""",
            """{"location":{"lat":91.0,"lng":1.0},"accuracy":10}""",
            """{"location":{"lat":1.0,"lng":181.0},"accuracy":10}""",
            """{"location":{"lat":0,"lng":0},"accuracy":10}""",
            """{"location":{"lat":1.0,"lng":1.0},"accuracy":-5}"""
        ).forEach { assertNull(it, BeaconDb.parse(it)) }
    }

    @Test
    fun `locate uses the fixed address and body and survives failures`() = runBlocking {
        val sent = mutableListOf<Pair<String, String>>()
        BeaconDb.transport = { url, body -> sent += url to body; reply }
        assertEquals(51.5, BeaconDb.locate()!!.point.latitude, 1e-9)
        assertEquals(listOf(BeaconDb.URL to """{"considerIp":true}"""), sent)

        BeaconDb.transport = { _, _ -> null } // non-2xx
        assertNull(BeaconDb.locate())
        BeaconDb.transport = { _, _ -> throw IOException("offline") }
        assertNull(BeaconDb.locate())
        BeaconDb.transport = { _, _ -> throw CancellationException("stop") }
        assertTrue(runCatching { BeaconDb.locate() }.exceptionOrNull() is CancellationException)
    }
}
