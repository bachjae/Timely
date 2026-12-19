package com.example

import com.example.data.local.ReminderEntity
import com.example.domain.reminders.QuickAddParser
import com.example.ui.screens.dueLabel
import com.example.ui.screens.parsedLabel
import java.time.ZoneId
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QaW3ReminderLabelsTest {
    @Test fun plainTextHasNoChip() = assertNull(parsedLabel(QuickAddParser.parse("buy milk")))
    @Test fun repeatingLineIsNotLabelledEvent() {
        val l = parsedLabel(QuickAddParser.parse("yoga every tue thu 7am"))!!
        assertTrue(l, !l.startsWith("Event") && l.contains("Every"))
    }
    @Test fun noDueMeansNullLabel() = assertNull(dueLabel(ReminderEntity(title = "x"), ZoneId.of("UTC")))
}
