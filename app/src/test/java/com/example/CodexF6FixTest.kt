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

class CodexF6FixTest {
    @Test fun expiredFixCannotOverrideHome() = runTest {
        val now = LocalDateTime.of(2027, 1, 4, 11, 0)
        val ms = now.toInstant(ZoneOffset.UTC).toEpochMilli()
        val block = TaskBlockEntity(title = "Visit", dateString = "2027-01-04", startTimeMinutes = 720,
            durationMinutes = 30, latitude = 51.0, longitude = 1.0)
        val targets = TravelTargets.from(listOf(block), emptyList(), 0, now, zone = ZoneOffset.UTC)
        val home = LatLng(51.1, 1.0)
        val phone = LatLng(51.7, 1.0)
        val engine = DepartureEngine({ from, _, mode ->
            RouteSummary(if (from == home) 600.0 else 3000.0, 5000.0, mode)
        }, ZoneOffset.UTC)
        suspend fun estimate(age: Long) = engine.refresh(targets, emptyMap(), Fix(phone, ms - age, 5f), now, ms, home = home).single()
        // The engine trusts a fix for five minutes (DepartureEngine.MAX_FIX_AGE_MS).
        val fresh = estimate(299_999)
        val old = estimate(300_001)
        assertTrue(fresh.isLive)
        assertFalse(old.isLive)
        assertTrue(old.departureMillis > fresh.departureMillis)
    }
}
