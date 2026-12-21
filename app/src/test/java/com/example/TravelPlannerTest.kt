package com.example

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.RouteSummary
import com.example.domain.location.Fix
import com.example.domain.travel.DepartureEngine
import com.example.domain.travel.TravelPlanner
import com.example.domain.travel.TravelSource
import com.example.domain.travel.TravelTargets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TravelPlannerTest {

    private val day = "2026-12-17" // Thursday
    private val zone = ZoneId.of("UTC")
    private val home = SavedPlaceEntity(name = "home", address = "Home St", latitude = 52.0, longitude = 13.0)

    private fun block(
        id: Long, start: Int, location: String = "Studio", lat: Double? = 52.5, lon: Double? = 13.4,
        travel: Int = 0, origin: String = "", source: String = "", mode: String = "DRIVING",
        duration: Int = 60, date: String = day, done: Boolean = false
    ) = TaskBlockEntity(
        id = id, title = "Block $id", dateString = date, startTimeMinutes = start, durationMinutes = duration,
        location = location, latitude = lat, longitude = lon, travelTimeMinutes = travel,
        originLocation = origin, travelSource = source, travelMode = mode, isCompleted = done
    )

    private fun legs(vararg b: TaskBlockEntity, current: LatLng? = null, today: String = "2026-12-01", now: Int = 0,
                     home: SavedPlaceEntity? = this.home, date: String = day) =
        TravelPlanner.legs(date, b.toList(), home, current, today, now)

    @Test fun `first leg starts from current position today, else Home, else nowhere`() {
        val t = block(1, 780)
        val here = LatLng(52.3, 13.2)
        assertEquals(TravelPlanner.CURRENT, legs(t, current = here, today = day, now = 600).single().originName)
        assertEquals("Home", legs(t, current = here, today = day, now = 800).single().originName)
        assertEquals("Home", legs(t, current = here).single().originName)
        val nowhere = legs(t, home = null).single()
        assertEquals("", nowhere.originName)
        assertEquals(TravelPlanner.PROBLEM_NO_HOME, nowhere.problem)
        assertNull(nowhere.travelMinutes)
        assertNull(nowhere.leaveMinutes)
    }

    @Test fun `measured legs chain between located blocks and skip the same place`() {
        val a = block(1, 780, travel = 20, origin = "Home", source = "MEASURED")
        val desk = block(2, 860, location = "", lat = null, lon = null)
        val same = block(3, 940, location = "studio", lat = null, lon = null)
        val gym = block(4, 1140, location = "Gym, Main St", lat = 52.6, travel = 10, origin = "studio", source = "MEASURED")
        val out = legs(gym, a, desk, same)
        assertEquals(listOf(1L, 4L), out.map { it.targetTaskId })
        assertEquals(20, out[0].travelMinutes)
        assertEquals(780 - 20 - 10, out[0].leaveMinutes)
        assertEquals("Gym", out[1].destinationName)
        assertEquals(TravelSource.MEASURED, out[1].source)
        assertNull(out[1].problem)
    }

    @Test fun `a completed block moves you but has no leg of its own`() {
        val a = block(1, 600, done = true)
        val b = block(2, 780, location = "Gym", lat = 52.6, travel = 10, origin = "Studio", source = "MEASURED")
        assertEquals(listOf(2L), legs(a, b).map { it.targetTaskId })
    }

    @Test fun `a time from another origin or an unmeasured text place is never shown`() {
        val stale = block(1, 780, travel = 20, origin = "Work", source = "MEASURED")
        assertEquals(TravelPlanner.PROBLEM_UNKNOWN, legs(stale).single().problem)
        val text = block(1, 780, location = "Somewhere", lat = null, lon = null)
        assertNull(legs(text).single().travelMinutes)
    }

    @Test fun `typed, older and transit times`() {
        // 9:00 on a weekday is rush hour: a router's time is padded, a typed one is not.
        val typed = legs(block(1, 540, travel = 20, origin = "Work", source = "USER")).single()
        assertEquals(TravelSource.USER, typed.source)
        assertEquals(20, typed.travelMinutes)
        val old = legs(block(1, 540, travel = 20)).single()
        assertEquals(TravelSource.ESTIMATED, old.source)
        assertEquals(510, old.leaveMinutes)
        val measured = legs(block(1, 540, travel = 20, origin = "Home", source = "MEASURED")).single()
        assertEquals(25, measured.travelMinutes)
        val transit = legs(block(1, 540, travel = 30, source = "USER", mode = "TRANSIT")).single()
        assertEquals("TRANSIT", transit.travelMode)
        assertEquals(500, transit.leaveMinutes)
    }

    @Test fun `leaving the day before is negative and overlap is a conflict`() {
        val early = legs(block(1, 15, travel = 30, source = "USER")).single()
        assertEquals(-25, early.leaveMinutes)
        val meeting = block(1, 600, location = "", lat = null, lon = null, duration = 60)
        val next = legs(meeting, block(2, 665, travel = 20, source = "USER")).single()
        assertEquals("Doesn't fit: 25 min short", next.problem)
    }

    @Test fun `a clock change day keeps wall-clock times`() {
        val t = block(1, 540, date = "2027-03-28", travel = 20, source = "USER")
        assertEquals(510, legs(t, date = "2027-03-28").single().leaveMinutes)
    }

    @Test fun `a live estimate replaces the planned time`() {
        val t = block(1, 780, travel = 20, source = "USER")
        val arrival = LocalDateTime.of(2026, 12, 17, 13, 0).atZone(zone).toInstant().toEpochMilli()
        val estimate = DepartureEstimateEntity(
            targetKey = "task:1", title = "t", destinationName = "Studio", destinationLatitude = 52.5,
            destinationLongitude = 13.4, travelMode = "DRIVING", arrivalMillis = arrival,
            departureMillis = arrival - 45 * 60_000, travelMinutes = 35, bufferMinutes = 10,
            rushHourApplied = false, isLive = true, computedAtMillis = 0
        )
        val out = TravelPlanner.withDepartures(day, legs(t), mapOf("task:1" to estimate), zone).single()
        assertEquals(35, out.travelMinutes)
        assertEquals(735, out.leaveMinutes)
        assertEquals(TravelSource.MEASURED, out.source)
        val stored = TravelPlanner.withDepartures(day, legs(t), mapOf("task:1" to estimate.copy(isLive = false)), zone)
        assertEquals(20, stored.single().travelMinutes)
    }

    // --- The departure engine must agree with the schedule ---

    private val now = LocalDateTime.of(2026, 12, 17, 8, 0)
    private fun millis(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private val fix = Fix(LatLng(52.3, 13.2), millis(now), 5f)

    @Test fun `transit and typed times are never routed`() = runTest {
        val engine = DepartureEngine(route = { _, _, _ -> error("must not route") }, zone = zone)
        for (t in listOf(
            block(1, 540, travel = 30, source = "USER"),
            block(1, 540, travel = 30, source = "USER", mode = "TRANSIT")
        )) {
            val out = engine.refresh(TravelTargets.from(listOf(t), emptyList(), 10, now, zone = zone), emptyMap(), fix, now, millis(now)).single()
            assertEquals(30, out.travelMinutes)
            assertEquals(t.travelMode, out.travelMode)
        }
        val unknown = TravelTargets.from(listOf(block(1, 540, mode = "TRANSIT")), emptyList(), 10, now, zone = zone)
        assertTrue(engine.refresh(unknown, emptyMap(), fix, now, millis(now)).isEmpty())
    }

    @Test fun `a later journey is not routed from where you are now`() = runTest {
        val engine = DepartureEngine(route = { _, _, m -> RouteSummary(3000.0, 1.0, m) }, zone = zone)
        val first = block(1, 540, location = "Office", lat = 52.1)
        val second = block(2, 660, travel = 20, origin = "Office", source = "MEASURED")
        val targets = TravelTargets.from(listOf(first, second), emptyList(), 10, now, zone = zone)
        assertEquals(listOf(true, false), targets.map { it.useFix })
        val out = engine.refresh(targets, emptyMap(), fix, now, millis(now)).first { it.targetKey == "task:2" }
        val leg = TravelPlanner.legs(day, listOf(first, second), home, null, day, 480).last()
        assertEquals(leg.travelMinutes, out.travelMinutes)
        assertEquals(millis(LocalDateTime.of(2026, 12, 17, 0, 0).plusMinutes(leg.leaveMinutes!!.toLong())), out.departureMillis)
    }
}
