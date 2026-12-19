package com.example

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** Date edge cases. Now: Thu 31 Dec 2026, 23:50. */
class QaW1ParserTest {
    private val now = LocalDateTime.of(2026, 12, 31, 23, 50)
    private fun p(s: String) = QuickAddParser.parse(s, now)

    @Test fun leapDayFindsNextLeapYear() {
        val r = p("dentist feb 29")
        assertEquals(LocalDate.of(2028, 2, 29).atStartOfDay(), r.dueAt)
        assertEquals("dentist", r.title)
        assertEquals(LocalDate.of(2028, 2, 29).atTime(20, 0), p("party 29 feb 8pm").dueAt)
        assertEquals(LocalDate.of(2028, 2, 29).atStartOfDay(), p("x 2/29").dueAt)
    }

    @Test fun explicitYearIsUsed() {
        assertEquals(LocalDate.of(2027, 1, 5).atStartOfDay(), p("jan 5, 2027 dentist").dueAt)
        assertEquals("dentist", p("jan 5, 2027 dentist").title)
        assertEquals(LocalDate.of(2027, 5, 1).atStartOfDay(), p("dentist 5/1/2027").dueAt)
        assertEquals("dentist", p("dentist 5/1/2027").title)
        assertEquals(LocalDate.of(2027, 3, 4).atStartOfDay(), p("x 4 march 2027").dueAt)
        val later = QuickAddParser.parse("jan 5, 2027 dentist", LocalDateTime.of(2027, 1, 31, 9, 0))
        assertEquals(LocalDate.of(2027, 1, 5).atStartOfDay(), later.dueAt)
    }

    @Test fun dotMinutesAreTime() {
        val r = p("thing at 5.30pm")
        assertEquals(LocalDate.of(2027, 1, 1).atTime(17, 30), r.dueAt)
        assertEquals("thing", r.title)
    }

    @Test fun zeroPmIsNotATime() {
        assertNull(p("lunch 0pm").dueAt)
    }

    @Test fun everyNHoursIsNotADuration() {
        val r = p("every 2 hours stretch")
        assertNull(r.durationMinutes)
        assertEquals(Repeat.NONE, r.repeatRule)
        assertEquals("every 2 hours stretch", r.title)
        assertEquals(120, p("meeting 2pm for 2 hours").durationMinutes)
    }
}
