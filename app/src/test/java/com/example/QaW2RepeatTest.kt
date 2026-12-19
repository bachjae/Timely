package com.example

import com.example.domain.reminders.CategoryClassifier
import com.example.domain.reminders.Repeat
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class QaW2RepeatTest {
    private fun dt(y: Int, m: Int, d: Int) = LocalDateTime.of(y, m, d, 9, 0)

    @Test fun weeklyLabelSortsAndDedupes() {
        assertEquals("Weekdays", Repeat.label(Repeat.WEEKLY, "5,4,3,2,1"))
        assertEquals("Every Mon, Wed", Repeat.label(Repeat.WEEKLY, "3,1,3"))
    }

    @Test fun everyZeroDaysLabelMatchesNext() {
        assertEquals("Every day", Repeat.label(Repeat.EVERY_N_DAYS, "0"))
        assertEquals(dt(2025, 1, 2), Repeat.next(dt(2025, 1, 1), Repeat.EVERY_N_DAYS, "0"))
    }

    @Test fun monthEndAndLeap() {
        assertEquals(dt(2024, 2, 29), Repeat.next(dt(2024, 1, 31), Repeat.EVERY_N_MONTHS, "1:31"))
        assertEquals(dt(2025, 2, 28), Repeat.next(dt(2025, 1, 31), Repeat.EVERY_N_MONTHS, "1:31"))
        assertEquals(dt(2025, 3, 31), Repeat.next(dt(2025, 2, 28), Repeat.EVERY_N_MONTHS, "1:31"))
    }

    @Test fun weeksAndUntil() {
        assertEquals(dt(2025, 1, 13), Repeat.next(dt(2025, 1, 5), Repeat.EVERY_N_WEEKS, "2:1,3")) // Sun -> Mon 2 weeks on... Jan 13
        assertEquals(null, Repeat.next(dt(2025, 1, 1), Repeat.DAILY, "", dt(2025, 1, 1)))
        assertEquals(dt(2025, 1, 2), Repeat.next(dt(2025, 1, 1), Repeat.DAILY, "", dt(2025, 1, 2)))
    }

    @Test fun classifierRealisticTitles() {
        mapOf("Pay rent" to "Home", "Dentist appointment" to "Health", "Call mom" to "Relationship",
            "Team meeting" to "Work", "Study for exam" to "Deep Work", "Go to the gym" to "Exercise",
            "Take medication" to "Health", "Pick up kids" to "Essential", "Buy groceries" to "Home",
            "Dinner with Sarah" to "Relationship", "Renew passport" to "Essential")
            .forEach { (t, c) -> assertEquals(t, c, CategoryClassifier.classify(t)) }
    }
}
