package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.domain.location.BeaconDb
import com.example.domain.location.DeviceLocationSource
import com.example.domain.location.Fix
import com.example.domain.location.LocationStatus
import com.example.domain.location.Locations
import com.example.domain.location.PlatformSource
import com.example.domain.location.PositionSource
import com.example.domain.location.improvesOn
import com.example.domain.location.locationStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationChainTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val shadow = shadowOf(manager)

    private val gps = LocationManager.GPS_PROVIDER
    private val network = LocationManager.NETWORK_PROVIDER

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        shadow.setLocationEnabled(true)
        shadow.setProviderEnabled(gps, true)
        shadow.setProviderEnabled(network, true)
        Locations.forgetLastPoint()
    }

    @After
    fun tearDown() {
        Locations.sourcesOverride = null
        Locations.forgetLastPoint()
        BeaconDb.resetTransport()
    }

    private fun location(
        provider: String, lat: Double, lon: Double = 1.0, accuracy: Float = 10f, ageMs: Long = 0
    ) = Location(provider).apply {
        latitude = lat
        longitude = lon
        this.accuracy = accuracy
        time = System.currentTimeMillis() - ageMs
    }

    private class Fake(
        val fresh: suspend () -> Location? = { null },
        val known: suspend () -> Location? = { null },
        val stream: Flow<Location> = emptyFlow()
    ) : PositionSource {
        override suspend fun fresh() = fresh.invoke()
        override suspend fun lastKnown() = known.invoke()
        override fun updates() = stream
    }

    private val hung = Fake(
        fresh = { awaitCancellation() },
        known = { awaitCancellation() },
        stream = flow { awaitCancellation() }
    )

    private fun platform(vararg providers: String) = providers.map { PlatformSource(manager, it) }

    private fun use(vararg sources: PositionSource) {
        Locations.sourcesOverride = { sources.toList() }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun <T> waitFor(result: Deferred<T>, limitMs: Long = 8_000): T {
        val end = System.currentTimeMillis() + limitMs
        while (!result.isCompleted && System.currentTimeMillis() < end) {
            idle()
            Thread.sleep(10)
        }
        assertTrue("timed out waiting", result.isCompleted)
        return runBlocking { result.await() }
    }

    private fun asking(timeoutMs: Long): Deferred<Fix?> {
        val result = CoroutineScope(Dispatchers.Default).async { Locations.current(app, timeoutMs) }
        Thread.sleep(300) // let the providers register their one-shot listeners
        idle()
        return result
    }

    @Test
    fun `the real device chain takes a platform fix without waiting for fused`() {
        val started = System.currentTimeMillis()
        val result = asking(6_000)
        shadow.simulateLocation(location(network, 51.5, accuracy = 30f))
        val fix = waitFor(result)!!
        assertEquals(51.5, fix.point.latitude, 1e-9)
        assertTrue(System.currentTimeMillis() - started < 4_000)
        assertEquals(fix.point, Locations.lastKnownPoint())
    }

    @Test
    fun `a hung fused client does not block GPS`() {
        use(hung, *platform(gps).toTypedArray())
        val result = asking(6_000)
        shadow.simulateLocation(location(gps, 52.0))
        assertEquals(52.0, waitFor(result, 3_000)!!.point.latitude, 1e-9)
    }

    @Test
    fun `a poor first fix is held back for a good one`() {
        use(hung, *platform(network, gps).toTypedArray())
        val result = asking(6_000)
        shadow.simulateLocation(location(network, 40.0, accuracy = 1500f))
        idle()
        Thread.sleep(200)
        assertTrue("returned the poor fix at once", !result.isCompleted)
        shadow.simulateLocation(location(gps, 41.0, accuracy = 8f))
        assertEquals(41.0, waitFor(result)!!.point.latitude, 1e-9)
    }

    @Test
    fun `a poor fix is better than nothing when time runs out`() {
        use(hung, *platform(network, gps).toTypedArray())
        val result = asking(1_000)
        shadow.simulateLocation(location(network, 40.0, accuracy = 1500f))
        assertEquals(40.0, waitFor(result)!!.point.latitude, 1e-9)
    }

    @Test
    fun `falls back to the freshest last known position, even with fused hung`() {
        shadow.setLastKnownLocation(gps, location(gps, 10.0, ageMs = 3 * 3_600_000))
        shadow.setLastKnownLocation(network, location(network, 20.0, ageMs = 3_600_000))
        use(hung, *platform(gps, network).toTypedArray())
        val started = System.currentTimeMillis()
        val fix = waitFor(asking(500))!!
        assertEquals(20.0, fix.point.latitude, 1e-9)
        assertTrue("took ${System.currentTimeMillis() - started} ms", System.currentTimeMillis() - started < 3_500)
    }

    @Test
    fun `location switch off returns the last known position quickly`() {
        shadow.setLastKnownLocation(gps, location(gps, 11.0, ageMs = 3_600_000))
        shadow.setProviderEnabled(gps, false)
        shadow.setProviderEnabled(network, false)
        use(*platform(gps, network).toTypedArray())
        val last = shadow.run { runCatching { manager.getLastKnownLocation(gps) }.getOrNull() }
        val fix = waitFor(asking(6_000), 3_000)
        assertEquals(last?.latitude, fix?.point?.latitude)
    }

    @Test
    fun `a throwing source is ignored`() {
        val broken = Fake(
            fresh = { throw SecurityException("no") },
            known = { throw NoClassDefFoundError("no Play Services") },
            stream = flow { throw IllegalStateException("boom") }
        )
        val good = Fake(fresh = { location("x", 33.0) })
        use(broken, good)
        assertEquals(33.0, runBlocking { Locations.current(app, 1_000) }!!.point.latitude, 1e-9)
    }

    @Test
    fun `no permission gives null and nothing is asked`() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        use(Fake(fresh = { error("asked") }, known = { location("x", 1.0) }))
        runBlocking {
            assertNull(Locations.current(app, 500))
            assertTrue(Locations.updates(app).toList().isEmpty())
        }
    }

    @Test
    fun `nothing anywhere gives null`() {
        use(Fake(), hung)
        assertNull(runBlocking { Locations.current(app, 300) })
        assertNull(Locations.lastKnownPoint())
    }

    @Test
    fun `invalid and null island positions are ignored`() {
        use(Fake(fresh = { location("x", 0.0, 0.0) }), Fake(known = { location("x", 95.0) }))
        assertNull(runBlocking { Locations.current(app, 300) })
    }

    @Test
    fun `an old answer from a fresh request only counts as last known`() {
        use(
            Fake(fresh = { location("x", 5.0, ageMs = 3_600_000) }),
            Fake(known = { location("x", 6.0, ageMs = 600_000) })
        )
        assertEquals(6.0, runBlocking { Locations.current(app, 500) }!!.point.latitude, 1e-9)
    }

    @Test
    fun `updates deliver fixes and unregister when cancelled`() {
        use(hung, *platform(gps).toTypedArray())
        val seen = Channel<Fix>(Channel.UNLIMITED)
        val job = CoroutineScope(Dispatchers.Default).launch { Locations.updates(app).collect { seen.send(it) } }
        Thread.sleep(300)
        idle()
        assertEquals(1, shadow.getLegacyLocationRequests(gps).size)
        shadow.simulateLocation(location(gps, 12.0))
        val first = waitFor(CoroutineScope(Dispatchers.Default).async { seen.receive() })
        assertEquals(12.0, first.point.latitude, 1e-9)
        assertEquals(first.point, Locations.lastKnownPoint())
        runBlocking { job.cancelAndJoin() }
        idle()
        assertTrue(shadow.getLegacyLocationRequests(gps).isEmpty())
    }

    @Test
    fun `updates drop a sudden much worse fix but keep newer good ones`() {
        val good = location("gps", 1.0, accuracy = 10f, ageMs = 5_000)
        val coarse = location("network", 2.0, accuracy = 1500f, ageMs = 1_000)
        val older = location("gps", 3.0, accuracy = 10f, ageMs = 60_000)
        val next = location("gps", 4.0, accuracy = 12f)
        use(Fake(stream = flow { listOf(good, coarse, older, next).forEach { emit(it) } }))
        val seen = runBlocking { Locations.updates(app).toList() }
        assertEquals(listOf(1.0, 4.0), seen.map { it.point.latitude })
        // Once the good fix is old, a coarse one is news again.
        assertTrue(improvesOn(coarse, location("gps", 1.0, ageMs = 60_000)))
    }

    @Test
    fun `isEnabled follows the location switch`() {
        assertTrue(Locations.isEnabled(app))
        shadow.setLocationEnabled(false)
        assertEquals(false, Locations.isEnabled(app))
        assertEquals(false, DeviceLocationSource(app).isEnabled())
    }

    @Test
    fun `current never returns a BeaconDB position`() {
        var calls = 0
        BeaconDb.transport = { _, _ ->
            calls++
            """{"location":{"lat":48.8,"lng":2.3},"accuracy":25000,"fallback":"ipf"}"""
        }
        use(Fake())
        val source = DeviceLocationSource(app)
        runBlocking {
            assertNotNull(source.approximateArea())
            assertNull(source.current())
            assertNull(Locations.current(app, 300))
        }
        assertEquals(1, calls)
        assertNull(Locations.lastKnownPoint())
    }

    @Test
    fun `status precedence covers every state`() {
        fun status(
            permission: Boolean = true, precise: Boolean = true, forever: Boolean = false, on: Boolean = true,
            locating: Boolean = false, fix: Boolean = false, area: Boolean = false
        ) = locationStatus(permission, precise, forever, on, locating, fix, area)

        assertEquals(LocationStatus.NO_PERMISSION, status(permission = false, fix = true, on = false))
        assertEquals(LocationStatus.PERMANENTLY_DENIED, status(permission = false, forever = true, area = true))
        assertEquals(LocationStatus.LOCATION_OFF, status(on = false, fix = true, locating = true))
        assertEquals(LocationStatus.READY, status(fix = true, locating = true, area = true))
        assertEquals(LocationStatus.APPROXIMATE_ONLY, status(precise = false, fix = true))
        assertEquals(LocationStatus.LOCATING, status(locating = true, area = true))
        assertEquals(LocationStatus.APPROXIMATE_AREA, status(area = true))
        assertEquals(LocationStatus.TIMED_OUT, status())
    }
}
