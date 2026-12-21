package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.ai.TravelAdvisor
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.travel.DepartureEngine
import com.example.domain.travel.LeaveAlertPlanner
import com.example.domain.travel.TravelPlanner
import com.example.domain.travel.TravelTargets
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LeaveAlertTest {

    private val zone = ZoneId.systemDefault()
    private val day = "2026-12-17"
    private val block = TaskBlockEntity(
        id = 4, title = "Class", dateString = day, startTimeMinutes = 540, durationMinutes = 60,
        location = "Studio", latitude = 52.5, longitude = 13.4, travelTimeMinutes = 20,
        originLocation = "Home", travelSource = "MEASURED", leaveAlertMinutes = 5
    )

    private fun millis(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    private suspend fun due(t: TaskBlockEntity): LeaveAlertPlanner.Due {
        val now = LocalDateTime.of(2026, 12, 17, 6, 0)
        val estimates = DepartureEngine(route = { _, _, _ -> null }, zone = zone)
            .refresh(TravelTargets.from(listOf(t), emptyList(), 10, now, zone = zone), emptyMap(), null, now, millis(now))
        return LeaveAlertPlanner.due(estimates, estimates.single().departureMillis, emptySet()).single()
    }

    @Test fun `the alert departs at the same time as the schedule row`() = runTest {
        val home = com.example.data.local.SavedPlaceEntity(name = "Home", address = "", latitude = 52.0, longitude = 13.0)
        val leg = TravelPlanner.legs(day, listOf(block), home, null, "2026-12-01", 0).single()
        val due = due(block)
        assertEquals(millis(LocalDateTime.of(2026, 12, 17, 0, 0).plusMinutes(leg.leaveMinutes!!.toLong())), due.estimate.departureMillis)
        val (title, body) = LeaveAlertWorker.alertText(due)
        assertEquals("Leave now", title)
        assertTrue(body, body.startsWith("Class · Studio · 25 min drive · Arrive by "))
        assertTrue(body.endsWith(" · Estimate"))
    }

    @Test fun `transit is never called a drive`() = runTest {
        val transit = block.copy(travelMode = "TRANSIT", travelSource = "USER")
        val body = LeaveAlertWorker.alertText(due(transit)).second
        assertTrue(body, body.contains("20 min transit"))
        val fact = TravelAdvisor.facts(listOf(transit), emptyMap(), 300, 10).single()
        assertEquals(TravelAdvisor.Fact.Leave("Class", 515, 20, "TRANSIT", false), fact)
        assertTrue(TravelAdvisor.describe(fact).contains("transit trip"))
    }
}
