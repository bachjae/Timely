package com.example

import com.example.data.local.MascotProfileEntity
import com.example.domain.gamification.StreakEngine
import com.example.domain.quickadd.QuickAddParser
import com.example.domain.schedule.Recurrence
import com.example.domain.time.CalendarDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The rules, checked on every platform the shared module builds for.
 *
 * The Android suite already covers these engines in depth; this exists for a narrower reason.
 * Moving the domain into a multiplatform module meant replacing `SimpleDateFormat` and `Calendar`
 * -- which do not exist outside the JVM -- with kotlinx-datetime, in eight files, including the
 * ones the streak and the recurrence engine depend on entirely. A date bug introduced by that swap
 * would be invisible on Android (where the old tests still pass against the same JVM) and would
 * surface on somebody's iPhone. So these run on Kotlin/Native as well.
 */
class SharedRulesTest {

    // ----------------------------------------------------------------------------
    // The date helper the port hangs on
    // ----------------------------------------------------------------------------

    @Test
    fun `dates offset across a month boundary`() {
        assertEquals("2026-10-01", CalendarDate.offset("2026-09-30", 1))
        assertEquals("2026-09-30", CalendarDate.offset("2026-10-01", -1))
    }

    @Test
    fun `dates offset across a year boundary`() {
        assertEquals("2027-01-01", CalendarDate.offset("2026-12-31", 1))
    }

    @Test
    fun `a leap day is a real day`() {
        assertEquals("2028-02-29", CalendarDate.offset("2028-02-28", 1))
        assertEquals("2028-03-01", CalendarDate.offset("2028-02-29", 1))
        assertEquals(29, CalendarDate.lastDayOfMonth("2028-02-10"))
        assertEquals(28, CalendarDate.lastDayOfMonth("2026-02-10"))
    }

    @Test
    fun `consecutive days are recognised, and gaps are not`() {
        assertTrue(CalendarDate.isDayAfter("2026-09-06", "2026-09-07"))
        assertTrue(CalendarDate.isDayAfter("2026-12-31", "2027-01-01"))
        assertFalse(CalendarDate.isDayAfter("2026-09-06", "2026-09-08"))
        assertFalse(CalendarDate.isDayAfter("2026-09-07", "2026-09-06"))
    }

    @Test
    fun `nonsense in is nonsense out, never an exception`() {
        assertNull(CalendarDate.parse("not a date"))
        assertFalse(CalendarDate.isValid(""))
        assertEquals("banana", CalendarDate.offset("banana", 3))
        assertFalse(CalendarDate.isDayAfter("banana", "2026-09-07"))
        assertEquals(0, CalendarDate.daysBetween("banana", "2026-09-07"))
    }

    @Test
    fun `days between counts both directions`() {
        assertEquals(7, CalendarDate.daysBetween("2026-09-01", "2026-09-08"))
        assertEquals(-7, CalendarDate.daysBetween("2026-09-08", "2026-09-01"))
        assertEquals(0, CalendarDate.daysBetween("2026-09-08", "2026-09-08"))
    }

    @Test
    fun `a week window ends on the day it was asked about`() {
        val week = CalendarDate.window("2026-09-07", 7)

        assertEquals(7, week.size)
        assertEquals("2026-09-01", week.first())
        assertEquals("2026-09-07", week.last())
    }

    @Test
    fun `weekdays and weekends are named correctly`() {
        // 2026-09-07 is a Monday; the 12th is the Saturday after it.
        assertEquals("Mon", CalendarDate.shortWeekdayLabel("2026-09-07"))
        assertEquals("Monday", CalendarDate.weekdayLabel("2026-09-07"))
        assertFalse(CalendarDate.isWeekend("2026-09-07"))
        assertTrue(CalendarDate.isWeekend("2026-09-12"))
        assertTrue(CalendarDate.isWeekend("2026-09-13"))
    }

    @Test
    fun `the clock reads the way a person writes it`() {
        assertEquals("12:00 AM", CalendarDate.formatClock(0))
        assertEquals("9:05 AM", CalendarDate.formatClock(9 * 60 + 5))
        assertEquals("12:00 PM", CalendarDate.formatClock(12 * 60))
        assertEquals("7:30 PM", CalendarDate.formatClock(19 * 60 + 30))
        assertEquals("11:59 PM", CalendarDate.formatClock(23 * 60 + 59))
    }

    // ----------------------------------------------------------------------------
    // The engines that depend on it
    // ----------------------------------------------------------------------------

    @Test
    fun `a kept day extends a streak, and a gap ends it`() {
        val profile = MascotProfileEntity(id = 0, currentStreakDays = 4, lastStreakDate = "2026-09-06")

        val nextDay = StreakEngine.closeDay(profile, "2026-09-07", plannedBlocks = 5, completedBlocks = 5)
        assertEquals(StreakEngine.Outcome.EXTENDED, nextDay.outcome)
        assertEquals(5, nextDay.profile.currentStreakDays)

        val afterAGap = StreakEngine.closeDay(profile, "2026-09-09", plannedBlocks = 5, completedBlocks = 5)
        assertEquals(1, afterAGap.profile.currentStreakDays)
    }

    @Test
    fun `a missed day spends a freeze before it breaks anything`() {
        val profile = MascotProfileEntity(
            id = 0, currentStreakDays = 9, lastStreakDate = "2026-09-06", streakFreezes = 1
        )

        val frozen = StreakEngine.closeDay(profile, "2026-09-07", plannedBlocks = 5, completedBlocks = 0)

        assertEquals(StreakEngine.Outcome.FROZEN, frozen.outcome)
        assertEquals(9, frozen.profile.currentStreakDays)
        assertEquals(0, frozen.profile.streakFreezes)
    }

    @Test
    fun `a rest day neither breaks nor extends`() {
        val profile = MascotProfileEntity(id = 0, currentStreakDays = 3, lastStreakDate = "2026-09-06")

        val rested = StreakEngine.closeDay(profile, "2026-09-07", plannedBlocks = 0, completedBlocks = 0)

        assertEquals(StreakEngine.Outcome.RESTED, rested.outcome)
        assertEquals(3, rested.profile.currentStreakDays)
    }

    @Test
    fun `weekly recurrence keeps its weekday across a month boundary`() {
        val dates = Recurrence.datesFor(Recurrence.WEEKLY, "2026-09-29", "2026-09-29", "2026-10-21")

        assertEquals(listOf("2026-09-29", "2026-10-06", "2026-10-13", "2026-10-20"), dates)
    }

    @Test
    fun `monthly recurrence lands on the last day of a short month`() {
        assertEquals(
            listOf("2026-02-28"),
            Recurrence.datesFor(Recurrence.MONTHLY, "2026-01-31", "2026-02-01", "2026-02-28")
        )
        assertEquals(
            listOf("2028-02-29"),
            Recurrence.datesFor(Recurrence.MONTHLY, "2028-01-31", "2028-02-01", "2028-02-29")
        )
    }

    @Test
    fun `weekday recurrence skips both weekend days`() {
        val dates = Recurrence.datesFor(Recurrence.WEEKDAYS, "2026-09-07", "2026-09-11", "2026-09-14")

        assertEquals(listOf("2026-09-11", "2026-09-14"), dates)
    }

    @Test
    fun `quick add reads a time, a length and a day`() {
        val parsed = QuickAddParser.parse("dentist tomorrow 2:30pm 45m", todayDateString = "2026-09-07")

        assertEquals("dentist", parsed.title)
        assertEquals("2026-09-08", parsed.dateString)
        assertEquals(14 * 60 + 30, parsed.startMinutes)
        assertEquals(45, parsed.durationMinutes)
    }

    @Test
    fun `quick add still refuses to read a bare number as a time`() {
        val parsed = QuickAddParser.parse("read chapter 7", todayDateString = "2026-09-07")

        assertEquals("read chapter 7", parsed.title)
        assertNull(parsed.startMinutes)
    }

    @Test
    fun `a weekday name resolves to the next such day, counting today`() {
        // 2026-09-07 is a Monday.
        assertEquals("2026-09-07", QuickAddParser.parse("gym monday", "2026-09-07").dateString)
        assertEquals("2026-09-11", QuickAddParser.parse("gym friday", "2026-09-07").dateString)
    }
}
