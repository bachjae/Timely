package com.example

import com.example.data.local.AppSettingsEntity
import com.example.domain.schedule.WorkHours
import com.example.domain.schedule.workHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WorkHoursTest {
    private val wednesday = LocalDate.of(2026, 12, 23)
    private val saturday = LocalDate.of(2026, 12, 26)

    @Test fun `applies on its days only`() {
        val week = WorkHours(540, 1020, setOf(1, 2, 3, 4, 5))
        assertTrue(week.appliesOn(wednesday))
        assertFalse(week.appliesOn(saturday))
        assertFalse(WorkHours.NONE.appliesOn(wednesday))
        assertFalse(WorkHours(540, 540, setOf(3)).appliesOn(wednesday))
    }

    @Test fun `days parse and format`() {
        assertEquals(setOf(1, 3, 7), WorkHours.parseDays(" 7, 1,3,3,9,x,"))
        assertEquals(emptySet<Int>(), WorkHours.parseDays(""))
        assertEquals("1,3,7", WorkHours.formatDays(setOf(7, 1, 3)))
    }

    @Test fun `only work and deep work are work`() {
        assertTrue(WorkHours.isWorkCategory("Work"))
        assertTrue(WorkHours.isWorkCategory("Deep Work"))
        listOf("Essential", "Health", "Exercise", "Home", "Relationship")
            .forEach { assertFalse(it, WorkHours.isWorkCategory(it)) }
    }

    @Test fun `settings give work hours and new installs get the usual week`() {
        val s = AppSettingsEntity()
        assertEquals(WorkHours(540, 1020, setOf(1, 2, 3, 4, 5)), s.workHours())
        assertEquals(WorkHours(600, 900, emptySet()), s.copy(workStartMinutes = 600, workEndMinutes = 900, workDays = "").workHours())
    }
}
