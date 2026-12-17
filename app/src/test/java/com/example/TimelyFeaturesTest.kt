package com.example

import com.example.data.remote.PhotonHit
import com.example.data.remote.PhotonPoint
import com.example.data.remote.coordinateSearch
import com.example.domain.alarm.ClockAlarm
import com.example.domain.focus.FocusPlace
import com.example.domain.focus.FocusRule
import com.example.domain.navigation.LaneDirection
import com.example.domain.navigation.LaneGuidance
import java.time.LocalDateTime
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class TimelyFeaturesTest {
    private val monday = LocalDateTime.parse("2026-12-14T09:00")

    @Test fun focusUsesInclusiveStartExclusiveEndAndSelectedDays() {
        val rule = FocusRule(start = 540, end = 1020, days = 1)
        assertFalse(rule.active(monday.minusSeconds(1), false))
        assertTrue(rule.active(monday, false))
        assertFalse(rule.active(monday.plusHours(8), false))
        assertFalse(rule.active(monday.plusDays(1), true))
        assertFalse(rule.copy(enabled = false).active(monday, true))
    }

    @Test fun overnightFocusBelongsToStartingDay() {
        val rule = FocusRule(start = 1320, end = 420, days = 1)
        assertFalse(rule.active(monday.withHour(3), false))
        assertTrue(rule.active(monday.withHour(22), false))
        assertTrue(rule.active(monday.plusDays(1).withHour(6), false))
        assertFalse(rule.active(monday.plusDays(1).withHour(7), false))
    }

    @Test fun placeDoesNotDependOnClockOrWeekday() {
        val rule = FocusRule(days = 0, place = FocusPlace("Home", 0.0, 0.0))
        assertTrue(rule.active(monday, true))
        assertFalse(rule.active(monday, false))
        assertFalse(rule.copy(enabled = false).active(monday, true))
    }

    @Test fun weeklyAndOneShotAlarmsDoNotRetriggerAtTheCurrentMinute() {
        val now = ZonedDateTime.parse("2026-12-14T08:00Z")
        val alarm = ClockAlarm(minute = 480)
        assertEquals(now.plusDays(1).toInstant().toEpochMilli(), alarm.next(now))
        assertEquals(now.plusDays(7).toInstant().toEpochMilli(), alarm.copy(days = 1).next(now))
        assertNull(alarm.copy(enabled = false).next(now))
        val snooze = now.plusMinutes(9).toInstant().toEpochMilli()
        assertEquals(snooze, alarm.copy(snoozeUntil = snooze).next(now))
    }

    @Test fun alarmTracksLocalTimeThroughDaylightSavingChanges() {
        val now = ZonedDateTime.parse("2026-03-07T09:00-05:00[America/New_York]")
        val expected = ZonedDateTime.parse("2026-03-08T08:00-04:00[America/New_York]")
        assertEquals(expected.toInstant().toEpochMilli(), ClockAlarm(minute = 480).next(now))
    }

    @Test fun coordinatesAreValidatedAndGeoJsonIsLongitudeFirst() {
        assertEquals(0.0, coordinateSearch("0, 10")!!.latitude, 0.0)
        assertNull(coordinateSearch("91, 10"))
        assertNull(coordinateSearch("12, NaN"))
        assertNull(coordinateSearch("London, UK"))
        val result = PhotonHit(PhotonPoint(listOf(-0.12, 51.5)), mapOf("name" to "Gallery", "city" to "London")).resolve("Gallery")!!
        assertEquals("Gallery, London", result.formattedAddress)
        assertEquals(51.5, result.latitude, 0.0)
        assertEquals(-0.12, result.longitude, 0.0)
    }

    @Test fun activeDirectionIsPreservedWithoutInventingStraightArrows() {
        val lanes = LaneGuidance.fromComponents(listOf(Triple(false, emptyList(), null), Triple(true, emptyList(), "right")))
        assertTrue(lanes.first().directions.isEmpty())
        assertEquals(listOf(LaneDirection.RIGHT), lanes.last().directions)
        assertEquals("Use the right lane", LaneGuidance.summary(lanes))
    }
}
