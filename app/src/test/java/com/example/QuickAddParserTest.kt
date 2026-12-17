package com.example

import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class QuickAddParserTest {

    // Wednesday 17 Dec 2026, 10:30
    private val now = LocalDateTime.of(2026, 12, 16, 10, 30)

    @Test fun `tomorrow at 5pm`() {
        val r = QuickAddParser.parse("Call mom tomorrow 5pm", now)
        assertEquals("Call mom", r.title)
        assertEquals(LocalDateTime.of(2026, 12, 17, 17, 0), r.dueAt)
        assertFalse(r.isAllDay)
    }

    @Test fun `time alone is its next occurrence`() {
        assertEquals(LocalDateTime.of(2026, 12, 16, 15, 0), QuickAddParser.parse("Pay rent at 3pm", now).dueAt)
        assertEquals(LocalDateTime.of(2026, 12, 17, 9, 0), QuickAddParser.parse("Standup 9:00", now).dueAt)
    }

    @Test fun `date alone is all day`() {
        val r = QuickAddParser.parse("Dentist on friday", now)
        assertEquals("Dentist", r.title)
        assertEquals(LocalDateTime.of(2026, 12, 18, 0, 0), r.dueAt)
        assertTrue(r.isAllDay)
    }

    @Test fun `next weekday skips to next week`() {
        assertEquals(LocalDateTime.of(2026, 12, 25, 0, 0), QuickAddParser.parse("Lunch next friday", now).dueAt)
        assertEquals(LocalDateTime.of(2026, 12, 21, 0, 0), QuickAddParser.parse("Gym next monday", now).dueAt)
    }

    @Test fun `month and day, rolling into next year when past`() {
        assertEquals(LocalDateTime.of(2027, 1, 5, 0, 0), QuickAddParser.parse("Taxes jan 5", now).dueAt)
        assertEquals(LocalDateTime.of(2026, 12, 24, 18, 30), QuickAddParser.parse("Dinner 24 december 6:30pm", now).dueAt)
    }

    @Test fun `relative offsets`() {
        assertEquals(now.plusMinutes(20), QuickAddParser.parse("Check oven in 20 min", now).dueAt)
        assertEquals(now.plusHours(2), QuickAddParser.parse("Move car in 2 hours", now).dueAt)
        assertEquals("Move car", QuickAddParser.parse("Move car in 2 hours", now).title)
    }

    @Test fun `repeats`() {
        val daily = QuickAddParser.parse("Take vitamins every day 8am", now)
        assertEquals("Take vitamins", daily.title)
        assertEquals(Repeat.DAILY, daily.repeatRule)
        assertEquals(LocalDateTime.of(2026, 12, 17, 8, 0), daily.dueAt)

        val weekly = QuickAddParser.parse("Bins out every monday and thursday 7pm", now)
        assertEquals(Repeat.WEEKLY, weekly.repeatRule)
        assertEquals("1,4", weekly.repeatDetail)
        assertEquals("Bins out", weekly.title)
        assertEquals(LocalDateTime.of(2026, 12, 17, 19, 0), weekly.dueAt)
    }

    @Test fun `plain text is left alone`() {
        val r = QuickAddParser.parse("Buy milk", now)
        assertEquals("Buy milk", r.title)
        assertNull(r.dueAt)
        assertFalse(r.hasInterpretation)
    }

    @Test fun `words that only look like dates stay in the title`() {
        val sun = QuickAddParser.parse("Sat in the sun with Mon", now)
        assertEquals("Sat in the sun with Mon", sun.title)
        assertNull(sun.dueAt)
        assertEquals("Read chapter 12", QuickAddParser.parse("Read chapter 12", now).title)
        assertNull(QuickAddParser.parse("Read chapter 12", now).dueAt)
    }

    @Test fun `tonight defaults to eight`() {
        assertEquals(LocalDateTime.of(2026, 12, 16, 20, 0), QuickAddParser.parse("Call Sam tonight", now).dueAt)
    }

    @Test fun `noon and midday words`() {
        assertEquals(LocalDateTime.of(2026, 12, 17, 12, 0), QuickAddParser.parse("Lunch tomorrow noon", now).dueAt)
        assertEquals(LocalDateTime.of(2026, 12, 17, 18, 0), QuickAddParser.parse("Run tomorrow evening", now).dueAt)
    }
}
