package com.example

import com.example.domain.engine.IcsCalendarImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
