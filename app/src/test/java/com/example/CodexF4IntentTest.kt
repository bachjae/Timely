package com.example

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class CodexF4IntentTest {
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0)

    @Test fun appointments() {
        fun event(line: String, title: String, date: String, place: String? = null, duration: Int? = null) {
            val result = QuickAddParser.parse(line, now)
            assertTrue(line, result.isEvent)
            assertEquals(line, title, result.title)
            assertEquals(line, LocalDateTime.parse(date), result.dueAt)
            assertEquals(line, place, result.place)
            if (duration != null) assertEquals(line, duration, result.durationMinutes)
        }
        event("gym at 6", "gym", "2026-12-16T18:00")
        event("Gym tmrw 7am", "Gym", "2026-12-17T07:00")
        event("meeting 3-4pm", "meeting", "2026-12-16T15:00", duration = 60)
        event("meeting tomorrow 3pm for 45 min", "meeting", "2026-12-17T15:00", duration = 45)
        event("dentist friday 3pm at Main St Clinic", "dentist", "2026-12-18T15:00", "Main St Clinic")
        event("lunch w/ sam fri noon at Joe's", "lunch w/ sam", "2026-12-18T12:00", "Joe's")
    }

    @Test fun datesAreNotPlaces() {
        for (line in listOf("meeting at May 4 3pm", "meeting at Friday noon")) {
            assertNull(line, QuickAddParser.parse(line, now).place)
        }
        val rent = QuickAddParser.parse("remind me to pay rent on the 1st", now)
        assertFalse(rent.isEvent)
        assertEquals("pay rent", rent.title)
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0), rent.dueAt)
        assertTrue(rent.isAllDay)
    }

    @Test fun firstOccurrenceMatchesWeekdays() {
        for ((line, days, date) in listOf(
            Triple("every monday 9am standup", "1", "2026-12-21T09:00"),
            Triple("yoga every tue thu 7am", "2,4", "2026-12-17T07:00"),
            Triple("class 9-10:15am mon wed", "1,3", "2026-12-21T09:00")
        )) {
            val r = QuickAddParser.parse(line, now)
            assertEquals(line, Repeat.WEEKLY, r.repeatRule)
            assertEquals(line, days, r.repeatDetail)
            assertEquals(line, LocalDateTime.parse(date), r.dueAt)
        }
    }

    @Test fun midnightIsTheEndOfTheGivenDate() {
        // "Tomorrow at midnight" is the end of tomorrow; 00:00 on the 17th would be tonight.
        val result = QuickAddParser.parse("meeting tomorrow at midnight", now)
        assertEquals(LocalDateTime.of(2026, 12, 17, 23, 59), result.dueAt)
    }

    @Test fun passedWeeklyStart() {
        val result = QuickAddParser.parse("every wednesday 9am standup", now)
        assertEquals(LocalDateTime.of(2026, 12, 23, 9, 0), result.dueAt)
    }

    @Test fun nextThirtyFirstFromApril() {
        val result = QuickAddParser.parse("pay rent on the 31st", now.withMonth(4))
        assertEquals(LocalDateTime.of(2026, 5, 31, 0, 0), result.dueAt)
    }
}
