package com.example

import com.example.data.local.TaskBlockEntity
import com.example.ui.screens.heroBlock
import com.example.ui.screens.isAllDayBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiW1HeroLogicTest {
    private fun t(title: String, start: Int, dur: Int, done: Boolean = false, src: String = "LOCAL") =
        TaskBlockEntity(title = title, dateString = "2026-12-19", startTimeMinutes = start, durationMinutes = dur,
            isCompleted = done, calendarSource = src)

    @Test fun allDayDetection() {
        assertTrue(t("Holiday", 0, 1440, src = "ICS_IMPORT").isAllDayBlock())
        assertFalse(t("Midnight call", 0, 30).isAllDayBlock())
    }

    @Test fun allDayBannerDoesNotHideTheNextTimedBlock() {
        val day = listOf(t("Public holiday", 0, 1440, src = "ICS_IMPORT"), t("Standup", 600, 30))
        assertEquals("Standup", heroBlock(day, 540)?.title)
    }

    @Test fun allDayBannerLeadsOnlyWhenNothingTimedIsLeft() {
        val day = listOf(t("Public holiday", 0, 1440, src = "ICS_IMPORT"), t("Standup", 600, 30))
        assertEquals("Public holiday", heroBlock(day, 700)?.title)
        assertNull(heroBlock(listOf(t("Public holiday", 0, 1440, done = true)), 700))
    }
}
