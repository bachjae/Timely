package com.example

import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.DeviceCalendarReader
import com.example.domain.engine.IcsCalendarImporter
import com.example.domain.time.Dates
import com.example.ui.screens.calendarLeaveLabel
import com.example.ui.screens.calendarTimeLabel
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocW3CalendarTest {
    private fun ms(value: String) = Instant.parse(value).toEpochMilli()
    private fun starts(fields: String) = IcsCalendarImporter.parseIcs(
        "BEGIN:VEVENT\nUID:test\n$fields\nEND:VEVENT\n"
    ).map { it.startMillis }

    @Test fun multipleDateExceptionsKeepRemainingDays() {
        val expected = listOf(1, 4).map {
            LocalDate.of(2026, 3, it).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        assertEquals(expected, starts("DTSTART;VALUE=DATE:20260301\nRRULE:FREQ=DAILY;COUNT=4\nEXDATE;VALUE=DATE:20260302,20260303"))
    }

    @Test fun sundayWeekStartGroupsSundayWithFollowingMonday() {
        assertEquals(listOf(ms("2026-01-04T09:00:00Z"), ms("2026-01-05T09:00:00Z")),
            starts("DTSTART:20260104T090000Z\nRRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=SU,MO;COUNT=2"))
    }

    @Test fun deviceDatesStayLocalAcrossDst() {
        val zone = ZoneId.of("America/Los_Angeles")
        assertEquals(ms("2026-03-08T08:00:00Z"), DeviceCalendarReader.localMidnight(ms("2026-03-08T00:00:00Z"), zone))
        assertEquals(ms("2026-03-09T07:00:00Z"), DeviceCalendarReader.localMidnight(ms("2026-03-09T00:00:00Z"), zone))
    }

    @Test fun leaveLabelDatesPreviousEveningOnly() {
        val zone = ZoneId.of("America/New_York")
        val time = ms("2026-01-05T04:30:00Z")
        val same = "Leave by ${Dates.formatTime(LocalTime.of(23, 30))}"
        assertEquals(same, calendarLeaveLabel(time, "2026-01-04", zone))
        assertTrue(calendarLeaveLabel(time, "2026-01-05", zone).contains(", "))
    }

    @Test fun distinguishAllDayAndOvernight() {
        val task = TaskBlockEntity(title = "Trip", dateString = "2026-01-04", startTimeMinutes = 0,
            durationMinutes = 1440, calendarSource = "ICS_IMPORT")
        assertEquals("All day", calendarTimeLabel(task))
        assertTrue(calendarTimeLabel(task.copy(startTimeMinutes = 1410, durationMinutes = 60)).endsWith("(+1 day)"))
    }
}
