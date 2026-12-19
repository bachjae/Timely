package com.example

import androidx.compose.ui.test.*
import com.example.domain.time.Dates
import com.example.ui.viewmodel.Tab
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CodexF4SaveTest : UiFlow() {
    override val populate = false

    @Test fun previewAndStoredEvent() {
        launch(Tab.TODAY)
        assertNull(planner.ai.readyFile())
        val date = Dates.format(LocalDate.now().plusDays(1))
        compose.onNode(hasSetTextAction()).performTextInput("gym tomorrow 7-8am")
        settle()
        val range = Dates.formatTime(420) + "–" + Dates.formatTime(480)
        val label = compose.onNodeWithText("Event · Tomorrow $range", substring = true)
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].single().text
        compose.onNodeWithContentDescription("Add").performClick()
        waitFor("event editor") { planner.chrome.value.editingTask != null }
        settle()
        compose.onNodeWithText("Save").performClick()
        waitFor("stored block") { tasks().isNotEmpty() }
        val row = tasks().single()
        assertEquals("gym", row.title.lowercase())
        assertEquals(date, row.dateString)
        assertEquals(420, row.startTimeMinutes)
        assertEquals(60, row.durationMinutes)
        assertTrue(runBlocking { repo.observeReminders().first() }.isEmpty())
        assertEquals("Event · Tomorrow $range · ${row.category}", label)
        assertEquals("Exercise", row.category) // the app files workouts under Exercise
    }

    @Test fun callIsOnlyAReminder() {
        launch(Tab.TODAY)
        compose.onNode(hasSetTextAction()).performTextInput("call mom")
        settle()
        compose.onNodeWithContentDescription("Add").performClick()
        fun saved() = runBlocking { repo.observeReminders().first() }
        waitFor("stored reminder") { saved().isNotEmpty() }
        val row = saved().single()
        assertEquals("call mom", row.title.lowercase())
        assertNull(row.dueAtMillis)
        assertTrue(tasks().isEmpty())
        assertNull(planner.chrome.value.editingTask)
    }

    @Test fun repeatingYogaSavesBothWeekdaysWithoutTrip() {
        launch(Tab.TODAY)
        planner.ai.setEnabled(false)
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("yoga every tue thu 7am")
        settle()
        compose.onNodeWithContentDescription("Add").performClick()
        fun rows() = runBlocking { repo.observeReminders().first() }
        waitFor("weekly reminder") { rows().isNotEmpty() }
        val reminder = rows().single()
        assertTrue(tasks().isEmpty())
        assertEquals("WEEKLY", reminder.repeatRule)
        assertEquals("2,4", reminder.repeatDetail)
        assertEquals("yoga", reminder.title.lowercase())
        val due = Dates.toLocalDateTime(reminder.dueAtMillis!!)
        assertEquals(java.time.LocalTime.of(7, 0), due.toLocalTime())
        assertTrue(due.dayOfWeek.value in listOf(2, 4))
    }
}
