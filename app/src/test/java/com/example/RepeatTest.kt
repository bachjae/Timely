package com.example

import com.example.domain.reminders.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class RepeatTest {
    private val wed = LocalDateTime.of(2026, 12, 16, 9, 0)

    @Test fun daily() = assertEquals(wed.plusDays(1), Repeat.next(wed, Repeat.DAILY, ""))

    @Test fun `weekly on chosen days`() {
        assertEquals(LocalDateTime.of(2026, 12, 18, 9, 0), Repeat.next(wed, Repeat.WEEKLY, "1,5"))
        assertEquals(LocalDateTime.of(2026, 12, 21, 9, 0), Repeat.next(LocalDateTime.of(2026, 12, 18, 9, 0), Repeat.WEEKLY, "1,5"))
    }

    @Test fun `monthly on the 31st clamps`() =
        assertEquals(LocalDateTime.of(2027, 2, 28, 9, 0), Repeat.next(LocalDateTime.of(2027, 1, 31, 9, 0), Repeat.MONTHLY, ""))

    @Test fun `stops after end date`() = assertNull(Repeat.next(wed, Repeat.DAILY, "", until = wed.plusHours(2)))

    @Test fun `no repeat has no next`() = assertNull(Repeat.next(wed, Repeat.NONE, ""))

    @Test fun labels() {
        assertEquals("Weekdays", Repeat.label(Repeat.WEEKLY, "1,2,3,4,5"))
        assertEquals("Every Mon, Thu", Repeat.label(Repeat.WEEKLY, "1,4"))
        assertEquals("Every 3 days", Repeat.label(Repeat.EVERY_N_DAYS, "3"))
    }
}
