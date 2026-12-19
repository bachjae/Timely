package com.example

import com.example.ui.screens.alarmSwitchDescription
import com.example.ui.screens.ringDescription
import org.junit.Assert.assertEquals
import org.junit.Test

class UiW4DescriptionsTest {
    @Test fun ringSpeaksSingularUnits() {
        assertEquals("Focus, 1 minute 1 second left", ringDescription("Focus", 61))
        assertEquals("Focus, 25 minutes 0 seconds left", ringDescription("Focus", 1500))
        assertEquals("Break, 0 minutes 0 seconds left", ringDescription("Break", -5))
    }

    @Test fun alarmSwitchNamesTheAlarm() {
        assertEquals("Alarm 7:00 AM", alarmSwitchDescription("7:00 AM", ""))
        assertEquals("Alarm 7:00 AM, Gym", alarmSwitchDescription("7:00 AM", "Gym"))
    }
}
