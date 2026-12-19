package com.example

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.RouteSummary
import com.example.domain.location.Fix
import com.example.domain.travel.DepartureEngine
import com.example.domain.travel.LeaveAlertPlanner
import com.example.domain.travel.LeaveTimeCalculator
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelTargets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class LeaveTimeTest {

    @Test fun staleRoutesAreIgnored() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val target = TravelTargets.from(listOf(task), emptyList(), 10, now, zone = zone).single()
        val engine = DepartureEngine({ _, _, _ -> null }, zone)
        val prior = engine.refresh(listOf(target.copy(knownTravelMinutes = 30)), emptyMap(), null, now, millis(now)).single()
        val changed = listOf(target.copy(destination = LatLng(51.0, 13.4)), target.copy(mode = TravelMode.WALKING))
        assertTrue(engine.refresh(changed, mapOf(target.key to prior), null, now, millis(now)).isEmpty())
    }

    @Test fun dstTransitionsUseElapsedMinutes() {
        val ny = java.time.ZoneId.of("America/New_York")
        for (arrival in listOf(LocalDateTime.of(2026, 3, 8, 3, 15), LocalDateTime.of(2026, 11, 1, 2, 15))) {
            val plan = LeaveTimeCalculator.plan(arrival, 1800.0, TravelMode.WALKING, 0, zone = ny)
            assertEquals(arrival.atZone(ny).toInstant().minusSeconds(1800), plan.departureInstant)
            assertEquals(1, plan.departure.hour)
            assertEquals(45, plan.departure.minute)
            val alert = com.example.domain.time.Dates.toMillis(arrival.toLocalDate().toString(), 540, ny)
            assertEquals(9, java.time.Instant.ofEpochMilli(alert).atZone(ny).hour)
        }
    }


    private val zone = ZoneOffset.UTC
    // Thursday
    private val arrival = LocalDateTime.of(2026, 12, 17, 9, 0)

    @Test fun `spec example - weekday peak drive`() {
        val plan = LeaveTimeCalculator.plan(arrival, 20 * 60.0, TravelMode.DRIVING, bufferMinutes = 10)
        assertTrue(plan.rushHourApplied)
        assertEquals(25, plan.travelMinutes)
        assertEquals(LocalDateTime.of(2026, 12, 17, 8, 25), plan.departure)
        assertEquals(LocalDateTime.of(2026, 12, 17, 8, 10), plan.firstAlert)
    }

    @Test fun `no rush hour factor off peak, weekends or on foot`() {
        assertFalse(LeaveTimeCalculator.plan(LocalDateTime.of(2026, 12, 17, 13, 0), 1200.0, TravelMode.DRIVING, 10).rushHourApplied)
        assertFalse(LeaveTimeCalculator.plan(LocalDateTime.of(2026, 12, 19, 9, 0), 1200.0, TravelMode.DRIVING, 10).rushHourApplied)
        assertFalse(LeaveTimeCalculator.plan(arrival, 1200.0, TravelMode.WALKING, 10).rushHourApplied)
        assertFalse(LeaveTimeCalculator.plan(arrival, 1200.0, TravelMode.DRIVING, 10, trafficAdjusted = true).rushHourApplied)
    }

    @Test fun `peak window end is exclusive`() {
        assertTrue(LeaveTimeCalculator.isRushHour(LocalDateTime.of(2026, 12, 17, 7, 0)))
        assertFalse(LeaveTimeCalculator.isRushHour(LocalDateTime.of(2026, 12, 17, 9, 0)))
        assertTrue(LeaveTimeCalculator.isRushHour(LocalDateTime.of(2026, 12, 17, 18, 59)))
        assertFalse(LeaveTimeCalculator.isRushHour(LocalDateTime.of(2026, 12, 17, 19, 0)))
    }

    @Test fun `stages count down in whole minutes`() {
        val plan = LeaveTimeCalculator.plan(arrival, 1200.0, TravelMode.DRIVING, 10) // leave 8:25
        assertEquals(LeaveTimeCalculator.Stage.UPCOMING, LeaveTimeCalculator.stage(plan, LocalDateTime.of(2026, 12, 17, 8, 9)))
        assertEquals(LeaveTimeCalculator.Stage.LEAVE_SOON, LeaveTimeCalculator.stage(plan, LocalDateTime.of(2026, 12, 17, 8, 10)))
        assertEquals(1, LeaveTimeCalculator.minutesUntilDeparture(plan, LocalDateTime.of(2026, 12, 17, 8, 24, 1)))
        assertEquals(LeaveTimeCalculator.Stage.LEAVE_NOW, LeaveTimeCalculator.stage(plan, LocalDateTime.of(2026, 12, 17, 8, 25)))
        assertEquals(LeaveTimeCalculator.Stage.LATE, LeaveTimeCalculator.stage(plan, arrival))
    }

    @Test fun `check cadence tightens near departure`() {
        assertEquals(5L, LeaveTimeCalculator.nextCheckDelayMinutes(40))
        assertEquals(15L, LeaveTimeCalculator.nextCheckDelayMinutes(90))
        assertEquals(180L, LeaveTimeCalculator.nextCheckDelayMinutes(300))
    }

    private fun millis(t: LocalDateTime) = t.toInstant(zone).toEpochMilli()

    private val task = TaskBlockEntity(
        id = 7, title = "Studio", dateString = "2026-12-17", startTimeMinutes = 9 * 60, durationMinutes = 60,
        location = "Studio", latitude = 52.5, longitude = 13.4, leaveAlertMinutes = 10
    )

    @Test fun `engine measures from a live fix`() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val targets = TravelTargets.from(listOf(task), emptyList(), 10, now, zone = zone)
        assertEquals(1, targets.size)
        val engine = DepartureEngine(route = { _, _, mode -> RouteSummary(20 * 60.0, 8000.0, mode) }, zone = zone)
        val fix = Fix(LatLng(52.4, 13.3), millis(now), 5f)
        val out = engine.refresh(targets, emptyMap(), fix, now, millis(now)).single()
        assertTrue(out.isLive)
        assertEquals(25, out.travelMinutes)
        assertEquals(millis(LocalDateTime.of(2026, 12, 17, 8, 25)), out.departureMillis)
    }

    @Test fun `engine never invents a time without a fix or a known travel time`() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val targets = TravelTargets.from(listOf(task), emptyList(), 10, now, zone = zone)
        val engine = DepartureEngine(route = { _, _, _ -> error("must not route without a fix") }, zone = zone)
        assertTrue(engine.refresh(targets, emptyMap(), null, now, millis(now)).isEmpty())

        val known = TravelTargets.from(listOf(task.copy(travelTimeMinutes = 30)), emptyList(), 10, now, zone = zone)
        val est = engine.refresh(known, emptyMap(), null, now, millis(now)).single()
        assertFalse(est.isLive)
        assertEquals(millis(LocalDateTime.of(2026, 12, 17, 8, 20)), est.departureMillis)
    }

    @Test fun `completed and backlog blocks are not travel targets`() {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        assertTrue(TravelTargets.from(listOf(task.copy(isCompleted = true), task.copy(isBacklog = true)), emptyList(), 10, now, zone = zone).isEmpty())
    }

    private fun estimate(departure: LocalDateTime) = DepartureEstimateEntity(
        targetKey = "task:7", title = "Studio", destinationName = "Studio", destinationLatitude = 0.0,
        destinationLongitude = 0.0, travelMode = "DRIVING", arrivalMillis = millis(arrival),
        departureMillis = millis(departure), travelMinutes = 25, bufferMinutes = 10,
        rushHourApplied = true, isLive = true, computedAtMillis = 0
    )

    @Test fun `alerts fire once per stage and never step back`() {
        val e = estimate(LocalDateTime.of(2026, 12, 17, 8, 25))
        assertTrue(LeaveAlertPlanner.due(listOf(e), millis(LocalDateTime.of(2026, 12, 17, 8, 0)), emptySet()).isEmpty())

        val soon = LeaveAlertPlanner.due(listOf(e), millis(LocalDateTime.of(2026, 12, 17, 8, 12)), emptySet()).single()
        assertEquals(LeaveAlertPlanner.Alert.LEAVE_SOON, soon.alert)
        assertEquals(13, soon.minutesLeft)
        assertTrue(LeaveAlertPlanner.due(listOf(e), millis(LocalDateTime.of(2026, 12, 17, 8, 15)), setOf(soon.dedupeKey)).isEmpty())

        // App was asleep through the "soon" window: only "Leave now" is sent.
        val now = LeaveAlertPlanner.due(listOf(e), millis(LocalDateTime.of(2026, 12, 17, 8, 26)), emptySet()).single()
        assertEquals(LeaveAlertPlanner.Alert.LEAVE_NOW, now.alert)
        assertTrue(LeaveAlertPlanner.due(listOf(e), millis(LocalDateTime.of(2026, 12, 17, 8, 27)), setOf(now.dedupeKey)).isEmpty())

        // Departure moved later after a re-measure: no "Leave in" after "Leave now".
        val later = estimate(LocalDateTime.of(2026, 12, 17, 8, 35))
        assertTrue(LeaveAlertPlanner.due(listOf(later), millis(LocalDateTime.of(2026, 12, 17, 8, 27)), setOf(now.dedupeKey)).isEmpty())

        // Nothing once you should already be there.
        assertTrue(LeaveAlertPlanner.due(listOf(e), millis(arrival), emptySet()).isEmpty())
    }

    @Test fun `return leg uses its measured time and never routes from the phone`() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val leg = task.copy(id = 8, title = com.example.domain.RETURN_TITLE, parentTaskId = 7, travelTimeMinutes = 15)
        val target = TravelTargets.from(listOf(leg), emptyList(), 10, now, zone = zone).single()
        assertTrue(target.fixedOrigin)
        val engine = DepartureEngine(route = { _, _, _ -> error("return leg must not route") }, zone = zone)
        val out = engine.refresh(listOf(target), emptyMap(), Fix(LatLng(1.0, 1.0), millis(now), 5f), now, millis(now)).single()
        assertFalse(out.isLive)
        assertEquals(millis(LocalDateTime.of(2026, 12, 17, 8, 35)), out.departureMillis)
    }

    @Test fun `without a fix the trip is measured from Home`() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val targets = TravelTargets.from(listOf(task), emptyList(), 10, now, zone = zone)
        val home = LatLng(52.4, 13.3)
        var from: LatLng? = null
        val engine = DepartureEngine(route = { a, _, mode -> from = a; RouteSummary(20 * 60.0, 8000.0, mode) }, zone = zone)
        val out = engine.refresh(targets, emptyMap(), null, now, millis(now), home = home).single()
        assertEquals(home, from)
        assertFalse(out.isLive)
    }

    @Test fun `trips beyond the live window share a routing budget`() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val later = (1..10).map { task.copy(id = 100L + it, dateString = "2026-12-${18 + it}") }
        val targets = TravelTargets.from(later, emptyList(), 10, now, horizonHours = 24 * 14, zone = zone)
        var calls = 0
        val engine = DepartureEngine(route = { _, _, mode -> calls++; RouteSummary(600.0, 1000.0, mode) }, zone = zone)
        engine.refresh(targets, emptyMap(), Fix(LatLng(52.4, 13.3), millis(now), 5f), now, millis(now))
        assertEquals(DepartureEngine.MAX_ADVANCE_ROUTES, calls)
    }

    @Test fun `an old phone position is not treated as where you are`() = runTest {
        val now = LocalDateTime.of(2026, 12, 17, 7, 30)
        val targets = TravelTargets.from(listOf(task), emptyList(), 10, now, zone = zone)
        val home = LatLng(52.4, 13.3)
        var from: LatLng? = null
        val engine = DepartureEngine(route = { a, _, mode -> from = a; RouteSummary(600.0, 1000.0, mode) }, zone = zone)
        val stale = Fix(LatLng(48.0, 2.0), millis(now) - DepartureEngine.MAX_FIX_AGE_MS - 1, 5f)
        engine.refresh(targets, emptyMap(), stale, now, millis(now), home = home)
        assertEquals(home, from)
    }
}
