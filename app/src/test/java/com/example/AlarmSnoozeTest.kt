package com.example

import com.example.domain.alarm.ClockAlarm
import com.example.domain.alarm.snoozeFailures
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmSnoozeTest {
    @Test fun onlyFailedAlarmsKeepRinging() {
        val once = ClockAlarm(id = "once")
        val repeat = ClockAlarm(id = "repeat", days = 1)
        val edited = once.copy(enabled = false, label = "Edited")
        val attempts = mutableListOf<ClockAlarm>()
        val failed = snoozeFailures(
            listOf(once, repeat, ClockAlarm(id = "deleted")), listOf(edited, repeat), 123L
        ) {
            attempts += it
            it.id == repeat.id
        }
        assertEquals(listOf(edited.copy(enabled = true, snoozeUntil = 123L), repeat.copy(snoozeUntil = 123L)), attempts)
        assertEquals(listOf(edited), failed)
        assertEquals(emptyList<ClockAlarm>(), snoozeFailures(failed, listOf(edited), 456L) { true })
    }
}
