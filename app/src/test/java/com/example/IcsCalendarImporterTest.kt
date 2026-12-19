package com.example

import com.example.domain.engine.IcsCalendarImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class IcsCalendarImporterTest {

    private fun entry(properties: String) = "BEGIN:VEVENT\nUID:x\n$properties\nEND:VEVENT\n"
    private fun ms(iso: String) = java.time.Instant.parse(iso).toEpochMilli()

    @Test fun windowsAndFixedZones() {
        fun parse(id: String, extra: String = "") =
            IcsCalendarImporter.parseIcs(entry("DTSTART;TZID=$id:20260701T090000") + extra)
        assertEquals(ms("2026-07-01T16:00:00Z"), parse("Pacific Standard Time").single().startMillis)
        assertEquals(ms("2026-07-01T03:30:00Z"), parse("India Standard Time").single().startMillis)
        assertTrue(parse("Unmapped").isEmpty())
        val fixed = "BEGIN:VTIMEZONE\nTZID:LocalOnly\nBEGIN:STANDARD\nTZOFFSETTO:+0545\nEND:STANDARD\nEND:VTIMEZONE"
        assertEquals(ms("2026-07-01T03:15:00Z"), parse("LocalOnly", fixed).single().startMillis)
        assertTrue(parse("LocalOnly").isEmpty())
    }

    @Test fun customRulesPreserveWallTimeThroughBothTransitions() {
        val zone = """
            BEGIN:VTIMEZONE
            TZID:FeedZone
            BEGIN:DAYLIGHT
            DTSTART:19700308T020000
            TZOFFSETFROM:-0500
            TZOFFSETTO:-0400
            RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=2SU
            END:DAYLIGHT
            BEGIN:STANDARD
            DTSTART:19701025T020000
            TZOFFSETFROM:-0400
            TZOFFSETTO:-0500
            RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=-1SU
            END:STANDARD
            END:VTIMEZONE
        """.trimIndent()
        fun pair(day: String) = IcsCalendarImporter.parseIcs(
            entry("DTSTART;TZID=FeedZone:${day}T090000\nRRULE:FREQ=DAILY;COUNT=2") + zone
        ).map { it.startMillis }
        assertEquals(listOf(ms("2026-03-07T14:00:00Z"), ms("2026-03-08T13:00:00Z")), pair("20260307"))
        assertEquals(listOf(ms("2026-10-24T13:00:00Z"), ms("2026-10-25T14:00:00Z")), pair("20261024"))
    }

    @Test fun strictTimestamps() {
        fun parse(value: String) = IcsCalendarImporter.parseIcs(entry("DTSTART$value"))
        assertEquals(ms("2026-07-01T13:00:00Z"), parse(";TZID=America/New_York:20260701T090000").single().startMillis)
        assertEquals(ms("2026-07-01T09:00:00Z"), parse(":20260701T090000Z").single().startMillis)
        val local = java.time.LocalDate.of(2026, 7, 1)
        val zone = java.time.ZoneId.systemDefault()
        assertEquals(local.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), parse(":20260701T090000").single().startMillis)
        assertEquals(local.atStartOfDay(zone).toInstant().toEpochMilli(), parse(";VALUE=DATE:20260701").single().startMillis)
        for (bad in listOf(":20260230", ":20260701T250000Z", ";TZID=Bad/Zone:20260701T090000", ":20260701\nDTEND:bad")) {
            assertTrue(parse(bad).isEmpty())
        }
    }

    @Test fun weeklyExceptionsAndMovedInstanceKeepOriginalKey() {
        val master = entry("DTSTART:20260105T090000Z\nRRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;COUNT=4\nEXDATE:20260107T090000Z")
        val moved = entry("RECURRENCE-ID:20260119T090000Z\nDTSTART:20260120T100000Z")
        val events = IcsCalendarImporter.parseIcs(moved + master)
        assertEquals(3, events.size)
        assertEquals(3, events.map { it.uid }.distinct().size)
        val id = IcsCalendarImporter.parseIcs(master)[1].uid
        assertEquals(ms("2026-01-20T10:00:00Z"), events.single { it.uid == id }.startMillis)
    }

    @Test fun recurrenceBoundsAndInvalidCalendarDays() {
        fun occurrences(date: String, rule: String) =
            IcsCalendarImporter.parseIcs(entry("DTSTART:${date}T090000Z\nRRULE:FREQ=$rule"))
        assertEquals(ms("2026-03-31T09:00:00Z"), occurrences("20260131", "MONTHLY;COUNT=2").last().startMillis)
        assertEquals(ms("2028-02-29T09:00:00Z"), occurrences("20240229", "YEARLY;COUNT=2").last().startMillis)
        assertEquals(2, occurrences("20260101", "DAILY;UNTIL=20260102T090000Z").size)
        val from = ms("2026-01-02T09:00:00Z")
        val daily = entry("DTSTART:20200101T090000Z\nRRULE:FREQ=DAILY")
        assertEquals(from, IcsCalendarImporter.parseIcs(daily, from, from + 86400000).single().startMillis)
    }


    @Test
    fun `parses a standard VEVENT`() {
        val ics = """
            BEGIN:VCALENDAR
            VERSION:2.0
            BEGIN:VEVENT
            UID:abc-123@example.com
            SUMMARY:Design review
            DESCRIPTION:Go over the new hub
            LOCATION:Room 4
            DTSTART:20260910T140000Z
            DTEND:20260910T150000Z
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val events = IcsCalendarImporter.parseIcs(ics)

        assertEquals(1, events.size)
        val event = events.first()
        assertEquals("abc-123@example.com", event.uid)
        assertEquals("Design review", event.summary)
        assertEquals("Room 4", event.location)
        assertEquals(60 * 60 * 1000L, event.endMillis - event.startMillis)
    }

    @Test
    fun `unfolds continuation lines into one property`() {
        val ics = "BEGIN:VCALENDAR\r\n" +
            "BEGIN:VEVENT\r\n" +
            "UID:folded-1\r\n" +
            "SUMMARY:A very long meeting title that the\r\n" +
            "  server wrapped\r\n" +
            "DTSTART:20260910T090000Z\r\n" +
            "END:VEVENT\r\n" +
            "END:VCALENDAR\r\n"

        val events = IcsCalendarImporter.parseIcs(ics)

        assertEquals("A very long meeting title that the server wrapped", events.first().summary)
    }

    @Test
    fun `unescapes commas semicolons and newlines in text values`() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:esc-1
            SUMMARY:Lunch\, then standup\; finally 1:1
            DESCRIPTION:First line\nSecond line
            DTSTART:20260910T120000Z
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val event = IcsCalendarImporter.parseIcs(ics).first()

        assertEquals("Lunch, then standup; finally 1:1", event.summary)
        assertEquals("First line Second line", event.description)
    }

    @Test
    fun `treats an eight digit DTSTART as all day`() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:allday-1
            SUMMARY:Company holiday
            DTSTART;VALUE=DATE:20260911
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        val event = IcsCalendarImporter.parseIcs(ics).first()

        assertTrue(event.isAllDay)
        assertEquals(24 * 60 * 60 * 1000L, event.endMillis - event.startMillis)
    }

    @Test
    fun `skips a VEVENT with no start time`() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            UID:no-start
            SUMMARY:Undated
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()

        assertEquals(0, IcsCalendarImporter.parseIcs(ics).size)
    }

    @Test
    fun `carries the UID onto the task block so re-sync can match it`() {
        val start = System.currentTimeMillis() + 60 * 60 * 1000
        val event = IcsCalendarImporter.IcsEvent(
            uid = "match-me",
            summary = "Standup",
            description = "",
            location = "",
            startMillis = start,
            endMillis = start + 30 * 60 * 1000,
            isAllDay = false
        )

        val blocks = IcsCalendarImporter.toTaskBlocks(listOf(event), start - 1000, start + 1000)

        assertEquals(1, blocks.size)
        assertEquals("match-me", blocks.first().externalUid)
        assertEquals(30, blocks.first().durationMinutes)
        assertEquals("ICS_IMPORT", blocks.first().calendarSource)
    }

    @Test
    fun `drops events outside the requested window`() {
        val now = System.currentTimeMillis()
        val longAgo = IcsCalendarImporter.IcsEvent(
            uid = "old", summary = "Old", description = "", location = "",
            startMillis = now - 365L * 24 * 60 * 60 * 1000, endMillis = now, isAllDay = false
        )

        val blocks = IcsCalendarImporter.toTaskBlocks(listOf(longAgo), now, now + 1000)

        assertTrue(blocks.isEmpty())
    }

    @Test
    fun `places an all-day event at the top of its own day`() {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.SEPTEMBER, 11, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val event = IcsCalendarImporter.IcsEvent(
            uid = "holiday", summary = "Holiday", description = "", location = "",
            startMillis = cal.timeInMillis,
            endMillis = cal.timeInMillis + 24 * 60 * 60 * 1000,
            isAllDay = true
        )

        val block = IcsCalendarImporter
            .toTaskBlocks(listOf(event), cal.timeInMillis - 1, cal.timeInMillis + 1)
            .first()

        assertEquals("2026-09-11", block.dateString)
        assertEquals(0, block.startTimeMinutes)
        assertEquals(1440, block.durationMinutes)
    }

    @Test fun importedEventsAreCategorised() {
        val events = IcsCalendarImporter.parseIcs(entry("DTSTART:20260701T090000Z\nDTEND:20260701T100000Z\nSUMMARY:Gym with Sam"))
        val block = IcsCalendarImporter.toTaskBlocks(events, Long.MIN_VALUE, Long.MAX_VALUE).single()
        assertEquals("Exercise", block.category)
    }
}
