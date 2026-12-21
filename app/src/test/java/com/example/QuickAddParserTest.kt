package com.example

import com.example.domain.reminders.QuickAddClassifier
import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.QuickAddType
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

    private fun at(day: Int, hour: Int, minute: Int = 0, month: Int = 12) = LocalDateTime.of(2026, month, day, hour, minute)

    private fun check(line: String, due: LocalDateTime?, minutes: Int? = null, title: String? = null) {
        val r = QuickAddParser.parse(line, now)
        assertEquals("due of '$line'", due, r.dueAt)
        assertEquals("duration of '$line'", minutes, r.durationMinutes)
        if (title != null) assertEquals("title of '$line'", title, r.title)
    }

    @Test fun `bare hour with a date in either order`() {
        check("Meet Jo at 5 tmr", at(17, 17), title = "Meet Jo")
        check("tmr at 5 meet Jo", at(17, 17), title = "meet Jo")
        check("Call Jo at 9 friday", at(18, 9))
        check("Call Jo at 9 in the evening", at(16, 21))
    }

    @Test fun `ranges`() {
        check("Study 5-6pm", at(16, 17), 60, "Study")
        check("Study 5pm-6pm", at(16, 17), 60)
        check("Study 9:30-11", at(17, 9, 30), 90)
        check("Study from 2 to 3", at(16, 14), 60, "Study")
        check("Study between 2 and 4", at(16, 14), 120)
        check("Lunch 11-1", at(16, 11), 120)
        check("Lunch 11-1pm", at(16, 11), 120)
        check("Party 11pm to 1am", at(16, 23), 120)
        check("Gym 6-7 tomorrow", at(17, 18), 60, "Gym")
        check("Coffee at 5.30", at(16, 17, 30), title = "Coffee")
    }

    @Test fun `durations`() {
        check("Read for 30 min", null, 30, "Read")
        check("Read for 1.5 hours", null, 90, "Read")
        check("Read for an hour and a half", null, 90, "Read")
        check("Read 2h", null, 120, "Read")
        check("Read 45 min", null, 45, "Read")
        check("Read 1h30", null, 90, "Read")
    }

    @Test fun `spoken clock times`() {
        check("Tea half past 6", at(16, 18, 30), title = "Tea")
        check("Tea quarter to 5", at(16, 16, 45))
        check("Tea quarter past five", at(16, 17, 15))
        check("Tea at noon tomorrow", at(17, 12))
        check("Tea at midnight", at(16, 23, 59))
    }

    @Test fun `weekends, short days and ends of periods`() {
        check("Hike this weekend", at(19, 0))
        check("Hike next weekend", at(26, 0))
        for (day in listOf("Hike mon", "Hike on mon", "Hike mon 5pm")) {
            assertEquals(day, 21, QuickAddParser.parse(day, now).dueAt!!.dayOfMonth)
        }
        check("Hike sat", at(19, 0), title = "Hike")
        check("Send it eod", at(16, 17), title = "Send it")
        check("Send it end of month", at(31, 0), title = "Send it")
    }

    @Test fun `relative phrases`() {
        check("Stretch in an hour and a half", now.plusMinutes(90), title = "Stretch")
        check("Stretch in half an hour", now.plusMinutes(30), title = "Stretch")
        check("Stretch in a couple of hours", now.plusHours(2), title = "Stretch")
    }

    @Test fun `more repeats`() {
        fun repeat(line: String, rule: String, detail: String) {
            val r = QuickAddParser.parse(line, now)
            assertEquals(line, rule to detail, r.repeatRule to r.repeatDetail)
            assertEquals(line, "Water plants", r.title)
        }
        repeat("Water plants every other day", Repeat.EVERY_N_DAYS, "2")
        repeat("Water plants every 2 weeks", Repeat.EVERY_N_DAYS, "14")
        repeat("Water plants every weekend", Repeat.WEEKLY, "6,7")
        repeat("Water plants every morning", Repeat.DAILY, "")
        repeat("Water plants every mon, wed and fri", Repeat.WEEKLY, "1,3,5")
        assertEquals(at(17, 9), QuickAddParser.parse("Water plants every morning", now).dueAt)
        assertEquals(at(16, 20), QuickAddParser.parse("Water plants every night", now).dueAt)
        assertEquals(at(17, 7), QuickAddParser.parse("Water plants every morning at 7", now).dueAt)
    }

    @Test fun `common typos`() {
        for (word in listOf("tomorow", "tommorow", "tomorrrow", "2moro")) check("Call Jo $word", at(17, 0), title = "Call Jo")
        check("Call Jo tonite", at(16, 20))
        check("Call Jo nxt thurday", at(17, 0).let { QuickAddParser.parse("x next thursday", now).dueAt })
        check("Call Jo wensday", at(23, 0))
        check("Call Jo firday", at(18, 0))
    }

    @Test fun `numbers and lookalikes are not times`() {
        for (line in listOf(
            "Buy 2 litres of milk", "Read 1984", "Call 911", "Look at the report", "Chapter 5-6",
            "Score was 3 to 2", "May need to call the bank", "Good at chess", "Pick at 25", "Due 31/02",
            "Invite between 5 and 10 people", "Morning pages", "Pages 5-6", "Update to 2.30"
        )) {
            val r = QuickAddParser.parse(line, now)
            assertNull(line, r.dueAt)
            assertNull(line, r.durationMinutes)
            assertEquals(line, r.title)
        }
    }

    @Test fun `classifier picks the type and details`() {
        fun c(line: String) = QuickAddClassifier.classify(line, now, listOf("Home", "North Studio"))
        assertEquals(QuickAddType.EVENT, c("Dentist tomorrow at 3").type)
        assertEquals(QuickAddType.TASK, c("write the report for 2 hours").type)
        assertEquals(QuickAddType.REMINDER, c("call mum 5pm").type)
        assertEquals(QuickAddType.REMINDER, c("remind me to study at 5pm").type)
        val arrive = c("water plants when I get home")
        assertEquals(listOf(QuickAddType.REMINDER, "Home", "ARRIVE"), listOf(arrive.type, arrive.place, arrive.placeTrigger))
        val event = c("Meeting at the north studio 2pm by bus")
        assertEquals("Meeting", event.title)
        assertEquals("North Studio", event.place)
        assertEquals("TRANSIT", event.travelMode)
        val urgent = c("finish thesis asap tonight")
        assertEquals("finish thesis", urgent.title)
        assertTrue(urgent.isHighPriority)
        assertEquals("EVENING", urgent.timeOfDayPreference)
        assertEquals(at(16, 0), urgent.dueAt)
        assertEquals("Look at the report", c("Look at the report").title)
        assertNull(c("Good at chess").place)
    }

    @Test fun `classifier never throws and ranges are ordered`() {
        for (line in listOf("", "   ", "🎉🎂", "a".repeat(500), "31/02", "at 25", "at", "@", "when i leave", "remind me", "İstanbul at 5pm !!")) {
            val r = QuickAddClassifier.classify(line, now, listOf("", "Home"))
            if (line.isNotBlank()) assertTrue(line, r.title.isNotBlank())
            r.matched.zipWithNext { a, b -> assertTrue(line, a.last < b.first) }
            r.matched.forEach { assertTrue(line, it.first >= 0 && it.last < line.length) }
        }
    }
}
