package com.example

import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.RouteSummary
import com.example.domain.location.Fix
import com.example.domain.travel.*
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CodexF8ReturnTest {
    @Test fun measuredTripAcrossMidnight() = runTest {
        val now = LocalDateTime.of(2027, 1, 4, 23, 0)
        val ms = now.toInstant(ZoneOffset.UTC).toEpochMilli()
        val leg = TaskBlockEntity(id = 9, title = "Back home", parentTaskId = 8, dateString = "2027-01-05",
            startTimeMinutes = 12, durationMinutes = 15, travelTimeMinutes = 22, leaveAlertMinutes = 0,
            latitude = 51.0, longitude = 1.0)
        val targets = TravelTargets.from(listOf(leg), emptyList(), 10, now, zone = ZoneOffset.UTC)
        var calls = 0
        val engine = DepartureEngine({ _, _, mode -> calls++; RouteSummary(60.0, 500.0, mode) }, ZoneOffset.UTC)
        val result = engine.refresh(targets, emptyMap(), Fix(LatLng(50.0, 2.0), ms, 5f), now, ms,
            home = LatLng(51.0, 1.0)).single()
        assertEquals(0, calls)
        assertEquals(ms + 50 * 60000L, result.departureMillis)
        assertEquals(22, result.travelMinutes)
    }
}
