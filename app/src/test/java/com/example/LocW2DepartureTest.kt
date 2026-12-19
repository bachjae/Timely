package com.example

import com.example.data.remote.LatLng
import com.example.data.remote.ValhallaClient
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.travel.DepartureEngine
import com.example.domain.travel.LeaveAlertPlanner
import com.example.domain.travel.LeaveTimeCalculator
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelTarget
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class LocW2DepartureTest {
    private val now = LocalDateTime.of(2026, 12, 17, 9, 0)
    private val ms = now.toInstant(ZoneOffset.UTC).toEpochMilli()
    private val point = LatLng(51.0, 1.0)
    private val target = TravelTarget("task:1", "Visit", "Clinic", point, TravelMode.WALKING,
        now.plusMinutes(3), bufferMinutes = 0, knownTravelMinutes = 1)
    private val engine = DepartureEngine({ _, _, _ -> null }, ZoneOffset.UTC)

    @Test fun checksBothAlertBoundariesBetweenPolls() = runTest {
        val trip = engine.refresh(listOf(target), emptyMap(), null, now, ms).single()
        val later = trip.copy(targetKey = "task:2", arrivalMillis = ms + 1_050_000L,
            departureMillis = ms + 990_000L)
        assertEquals(90_000L, LeaveAlertPlanner.nextAlertCheckMillis(listOf(trip, later), ms))
        assertEquals(30_000L, LeaveAlertPlanner.nextAlertCheckMillis(listOf(trip, later), ms + 90_000L))
        assertEquals(300_000L, LeaveAlertPlanner.nextAlertCheckMillis(listOf(trip), ms + 120_000L))
    }

    @Test fun offlineRenameKeepsTravelAndUpdatesBuffer() = runTest {
        val prior = engine.refresh(listOf(target), emptyMap(), null, now, ms).single()
        val edited = target.copy(destinationName = "West entrance", bufferMinutes = 1)
        val result = engine.refresh(listOf(edited), mapOf(target.key to prior), null, now, ms).single()
        assertEquals("West entrance", result.destinationName)
        assertEquals(ms + 60_000L, result.departureMillis)
    }

    @Test fun fractionalSecondsCountAtPeakBoundary() {
        val plan = LeaveTimeCalculator.plan(now.plusMinutes(25), 1200.5, TravelMode.DRIVING, 5,
            zone = ZoneOffset.UTC)
        assertEquals(26, plan.travelMinutes)
    }

    @Test fun countdownRoundsUpPartialSeconds() {
        val plan = LeaveTimeCalculator.plan(now, 60.0, TravelMode.WALKING, 0, zone = ZoneOffset.UTC)
        assertEquals(1, LeaveTimeCalculator.minutesUntilDeparture(plan, plan.departure.minusNanos(500_000_000L)))
        assertEquals(16, LeaveTimeCalculator.minutesUntilDeparture(plan,
            plan.firstAlert.minusNanos(500_000_000L)))
    }

    @Test fun rejectsInvalidSummaries() {
        for (json in listOf(
            """{"trip":{"status":1,"summary":{"time":60,"length":1}}}""",
            """{"trip":{"summary":{"time":-1,"length":1}}}""",
            """{"trip":{"summary":{"time":60,"length":-1}}}"""
        )) assertNull(ValhallaClient.parseSummary(json, TravelMode.WALKING))
    }

    @Test fun malformedServerReturnsUnavailable() = runTest {
        assertNull(ValhallaClient.route("bad url", point, point, TravelMode.WALKING))
    }

    @Test fun headingAvoidsRepeatedTitle() {
        assertEquals("Clinic", LeaveAlertWorker.alertHeading("Clinic", ""))
        assertEquals("Clinic", LeaveAlertWorker.alertHeading("Clinic", "Clinic"))
        assertEquals("Visit · Clinic", LeaveAlertWorker.alertHeading("Visit", "Clinic"))
    }
}
