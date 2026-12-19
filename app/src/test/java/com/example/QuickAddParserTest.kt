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

    // Wednesday 16 Dec 2026, 10:30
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

    private fun parse(text: String) = QuickAddParser.parse(text, now)

    @Test fun gymIntent() {
        assertEquals("Exercise", parse("gym").category)
        assertFalse(parse("gym tomorrow").isEvent)
        val gym = parse("gym tomorrow 6pm")
        assertEquals("Exercise", gym.category)
        assertTrue(gym.isEvent)
        assertEquals(now.plusDays(1).withHour(18).withMinute(0), gym.dueAt)
    }

    @Test fun reminderPrefixes() {
        listOf("Remind me to", "remind me", "don't forget to", "I need to", "need to", "todo:").forEach {
            val r = parse("$it call mom 5pm!")
            assertEquals("call mom", r.title)
            assertFalse(r.isEvent)
            assertEquals("Relationship", r.category)
        }
    }

    @Test fun ranges() {
        mapOf("5-6pm" to (17 to 60), "5pm-6:30pm" to (17 to 90),
            "from 3 to 4pm" to (15 to 60), "3pm to 5pm" to (15 to 120),
            "11-1pm" to (11 to 120), "11pm-1am" to (23 to 120)).forEach { (text, expected) ->
            val r = parse("Read $text")
            val start = now.toLocalDate().atTime(expected.first, 0)
            assertEquals("Read", r.title)
            assertEquals(start, r.dueAt)
            assertEquals(expected.second, r.durationMinutes)
            assertEquals(start.plusMinutes(expected.second.toLong()), r.endAt)
            assertTrue(r.isEvent)
        }
    }

    @Test fun durations() {
        mapOf("for an hour" to 60, "for 1 hour" to 60, "for 45 min" to 45,
            "for 2h" to 120, "1.5 hours" to 90, "1h30" to 90, "90 min" to 90,
            "half an hour" to 30, "for an hour and a half" to 90).forEach { (text, minutes) ->
            val r = parse("gym tomorrow 7am $text")
            assertEquals("gym", r.title)
            assertEquals(minutes, r.durationMinutes)
            assertEquals(now.toLocalDate().plusDays(1).atTime(7, 0).plusMinutes(minutes.toLong()), r.endAt)
            assertTrue(r.isEvent)
        }
        assertFalse(parse("Read for 2h").isEvent)
        assertNull(parse("Read in 2 hours").durationMinutes)
    }

    @Test fun locationsAndHighlights() {
        val input = "meet Sam at Blue Bottle at 10am."
        val r = parse(input)
        assertEquals("meet Sam", r.title)
        assertEquals("Blue Bottle", r.place)
        assertEquals(now.toLocalDate().plusDays(1).atTime(10, 0), r.dueAt)
        assertEquals(listOf("at Blue Bottle", "at 10am"), r.matched.map { input.substring(it) })
        mapOf("at the gym" to "gym", "at Starbucks" to "Starbucks",
            "@ Costco" to "Costco", "in the office" to "office").forEach { (text, place) ->
            val result = parse("Read $text 5pm")
            assertEquals(place, result.place)
            assertEquals("Read", result.title)
            assertTrue(result.isEvent)
        }
        assertEquals("Exercise", parse("Train at Planet Fitness 5pm").category)
        assertEquals("Look at notes", parse("Look at notes 5pm").title)
        val pickup = parse("pick up kids at 3")
        assertNull(pickup.place)
        assertEquals(now.toLocalDate().atTime(15, 0), pickup.dueAt)
        assertFalse(pickup.isEvent)
    }

    @Test fun appointmentsAndMeals() {
        val dentist = parse("dentist next tue 2:30pm")
        assertEquals(LocalDateTime.of(2026, 12, 22, 14, 30), dentist.dueAt)
        assertEquals("Health", dentist.category)
        assertTrue(dentist.isEvent)
        val lunch = parse("lunch with Sam noon!")
        assertEquals("lunch with Sam", lunch.title)
        assertEquals(now.toLocalDate().atTime(12, 0), lunch.dueAt)
        assertTrue(lunch.isEvent)
    }

    @Test fun metersStayInTitle() {
        val result = parse("buy 2 m of rope")
        assertEquals("buy 2 m of rope", result.title)
        assertNull(result.durationMinutes)
    }

    @Test fun timePunctuation() {
        for (time in listOf("10am", "10pm", "10a.m.", "10p.m.")) {
            val input = "Read at " + time.removeSuffix(".") + "."
            assertEquals("at $time", input.substring(parse(input).matched.single()))
        }
    }

    @Test fun calendarWordsAreNotPlaces() {
        listOf("trip in June", "dentist at Tuesday 3pm", "party in December", "meet at Today",
            "meet at Tomorrow", "meet at Tonight", "meet at Noon", "meet at Midnight").forEach {
            assertNull(it, parse(it).place)
        }
        assertEquals("Home", parse("Read at home").place)
        assertEquals("Work", parse("Read at work").place)
        assertEquals("Blue Bottle", parse("Read at Blue Bottle Tomorrow").place)
    }
}
