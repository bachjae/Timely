package com.example

import androidx.compose.ui.test.*
import com.example.data.local.*
import com.example.domain.time.Dates
import com.example.ui.viewmodel.Tab
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CodexF9CalendarTest : UiFlow() {
    override val populate = false
    private val day = LocalDate.now().plusDays(1).toString()
    private val event = TaskBlockEntity(title = "Studio appointment", dateString = day, startTimeMinutes = 840,
        durationMinutes = 45, location = "Studio", latitude = 51.5, longitude = -0.1, leaveAlertMinutes = 10)

    private fun showDay() {
        launch(Tab.CALENDAR)
        planner.selectDate(day)
        settle()
        compose.onNodeWithText("Day").performClick()
        settle()
        compose.onNodeWithText(event.title).performScrollTo().assertIsDisplayed()
    }

    @Test fun leaveRowAndChipPrecedeAppointment() {
        runBlocking {
            repo.insertTask(event.copy(travelTimeMinutes = 27))
            repo.refreshDepartures(allowNetwork = false)
        }
        showDay()
        val clock = Dates.formatTime(803)
        val row = compose.onNodeWithText("Leave by $clock")
        row.performScrollTo().assertIsDisplayed()
        val chip = compose.onNodeWithText("Leave at $clock").assertHasClickAction().assertIsDisplayed()
        val top = compose.onNodeWithText(event.title).fetchSemanticsNode().boundsInRoot.top
        assertTrue(row.fetchSemanticsNode().boundsInRoot.bottom <= top)
        assertTrue(chip.fetchSemanticsNode().boundsInRoot.bottom <= top)
        compose.onNodeWithText("Add Home", substring = true).assertDoesNotExist()
    }

    @Test fun missingOriginOpensPlaces() {
        runBlocking { repo.insertTask(event) }
        showDay()
        compose.onNodeWithText("Leave by", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Add Home or turn on location to see when to leave").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Home address").assertExists()
    }
}
