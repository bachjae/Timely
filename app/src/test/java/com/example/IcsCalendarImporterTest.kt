package com.example

import com.example.domain.engine.IcsCalendarImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar
import java.util.TimeZone

class IcsCalendarImporterTest {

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

    // --- zones, parameters, recurrence ---

    private val device: ZoneId = ZoneId.systemDefault()

    private fun utc(text: String) = Instant.parse(text).toEpochMilli()

    private fun local(text: String, zone: ZoneId) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun parse(vararg events: List<String>): List<IcsCalendarImporter.IcsEvent> {
        val lines = listOf("BEGIN:VCALENDAR") +
            events.flatMap { listOf("BEGIN:VEVENT") + it + "END:VEVENT" } + "END:VCALENDAR"
        return IcsCalendarImporter.parseIcs(
            lines.joinToString("\r\n"),
            windowStartMillis = utc("2026-09-01T00:00:00Z"),
            windowEndMillis = utc("2026-11-30T00:00:00Z")
        ).sortedBy { it.startMillis }
    }

    private fun event(vararg lines: String) = lines.toList()

    private fun startsIn(zone: ZoneId, events: List<IcsCalendarImporter.IcsEvent>) =
        events.map { Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDateTime().toString() }

    private val newYork = ZoneId.of("America/New_York")

    @Test
    fun `TZID is honoured, including Windows zone names, and unknown zones are device local`() {
        val events = parse(
            event("UID:a", "DTSTART;TZID=America/New_York:20260910T090000", "DTEND;TZID=America/New_York:20260910T100000"),
            event("UID:b", "DTSTART;TZID=\"Eastern Standard Time\":20260911T090000"),
            event("UID:c", "DTSTART;TZID=Nowhere/Nothing:20260912T090000")
        )
        assertEquals(utc("2026-09-10T13:00:00Z"), events[0].startMillis)
        assertEquals(utc("2026-09-10T14:00:00Z"), events[0].endMillis)
        assertEquals(utc("2026-09-11T13:00:00Z"), events[1].startMillis)
        assertEquals(local("2026-09-12T09:00", device), events[2].startMillis)
    }

    @Test
    fun `properties with parameters are read`() {
        val e = parse(
            event(
                "UID:p", "SUMMARY;LANGUAGE=en-US:Planning", "DESCRIPTION;ALTREP=\"cid:part1@example.com\":Agenda",
                "LOCATION;LANGUAGE=en:Room 9", "DTSTART:20260910T090000Z"
            )
        ).single()
        assertEquals("Planning", e.summary)
        assertEquals("Agenda", e.description)
        assertEquals("Room 9", e.location)
    }

    @Test
    fun `cancelled events are not imported`() {
        assertEquals(0, parse(event("UID:x", "STATUS:CANCELLED", "DTSTART:20260910T090000Z")).size)
    }

    @Test
    fun `DURATION sets the end`() {
        val e = parse(event("UID:d", "DTSTART:20260910T090000Z", "DURATION:PT1H30M")).single()
        assertEquals(90 * 60_000L, e.endMillis - e.startMillis)
    }

    @Test
    fun `an alarm inside an event does not overwrite its fields`() {
        val e = parse(
            event(
                "UID:al", "DESCRIPTION:Real notes", "DTSTART:20260910T090000Z", "DTEND:20260910T100000Z",
                "BEGIN:VALARM", "ACTION:DISPLAY", "DESCRIPTION:Reminder", "DURATION:PT5M", "TRIGGER:-PT15M", "END:VALARM"
            )
        ).single()
        assertEquals("Real notes", e.description)
        assertEquals(60 * 60_000L, e.endMillis - e.startMillis)
    }

    @Test
    fun `an unreadable date skips the event instead of becoming now`() {
        assertEquals(0, parse(event("UID:bad", "DTSTART:next tuesday")).size)
        assertEquals(0, parse(event("UID:bad2", "DTSTART:20261340T990000Z")).size)
    }

    @Test
    fun `daily with count and exdate`() {
        val events = parse(
            event(
                "UID:d", "DTSTART;TZID=America/New_York:20260910T090000", "DURATION:PT30M",
                "RRULE:FREQ=DAILY;COUNT=4", "EXDATE;TZID=America/New_York:20260911T090000"
            )
        )
        assertEquals(listOf("2026-09-10T09:00", "2026-09-12T09:00", "2026-09-13T09:00"), startsIn(newYork, events))
        assertEquals("d:" + events[0].startMillis, events[0].uid)
        assertEquals(3, events.map { it.uid }.distinct().size)
    }

    @Test
    fun `weekly by day with interval and until keeps wall clock across the clock change`() {
        // US clocks go back on 2026-11-01.
        val events = parse(
            event(
                "UID:w", "DTSTART;TZID=America/New_York:20261019T100000",
                "RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;UNTIL=20261104T235959Z"
            )
        )
        assertEquals(
            listOf("2026-10-19T10:00", "2026-10-21T10:00", "2026-11-02T10:00", "2026-11-04T10:00"),
            startsIn(newYork, events)
        )
    }

    @Test
    fun `an endless series that began years ago is bounded to the window`() {
        val events = parse(event("UID:old", "DTSTART:20150105T090000Z", "RRULE:FREQ=WEEKLY"))
        assertEquals(12, events.size) // Mondays 7 Sep to 23 Nov
        assertEquals(utc("2026-09-07T09:00:00Z"), events.first().startMillis)
    }

    @Test
    fun `monthly and yearly rules`() {
        val secondTuesday = parse(event("UID:m", "DTSTART:20260908T090000Z", "RRULE:FREQ=MONTHLY;BYDAY=2TU"))
        assertEquals(
            listOf("2026-09-08T09:00", "2026-10-13T09:00", "2026-11-10T09:00"),
            startsIn(ZoneId.of("UTC"), secondTuesday)
        )
        val lastWeekday = parse(
            event("UID:l", "DTSTART:20260930T090000Z", "RRULE:FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1")
        )
        assertEquals(
            listOf("2026-09-30T09:00", "2026-10-30T09:00"),
            startsIn(ZoneId.of("UTC"), lastWeekday).take(2)
        )
        val the31st = parse(event("UID:e", "DTSTART:20260831T090000Z", "RRULE:FREQ=MONTHLY"))
        assertEquals(listOf("2026-10-31T09:00"), startsIn(ZoneId.of("UTC"), the31st))
        val yearly = parse(event("UID:y", "DTSTART;VALUE=DATE:20000915", "RRULE:FREQ=YEARLY"))
        assertEquals(listOf("2026-09-15T00:00"), startsIn(device, yearly))
        assertTrue(yearly.single().isAllDay)
    }

    @Test
    fun `a moved or cancelled occurrence overrides the series and keeps its identity`() {
        val events = parse(
            event("UID:s", "SUMMARY:Standup", "DTSTART:20260910T090000Z", "RRULE:FREQ=DAILY;COUNT=3"),
            event("UID:s", "SUMMARY:Standup (late)", "RECURRENCE-ID:20260911T090000Z", "DTSTART:20260911T140000Z"),
            event("UID:s", "RECURRENCE-ID:20260912T090000Z", "STATUS:CANCELLED", "DTSTART:20260912T090000Z")
        )
        assertEquals(listOf("Standup", "Standup (late)"), events.map { it.summary })
        assertEquals("s:" + utc("2026-09-11T09:00:00Z"), events[1].uid)
        assertEquals(utc("2026-09-11T14:00:00Z"), events[1].startMillis)
    }
}
