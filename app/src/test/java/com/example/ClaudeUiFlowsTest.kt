package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.local.AppDatabase
import com.example.data.local.TaskBlockEntity
import com.example.domain.RETURN_TITLE
import com.example.domain.time.Dates
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.ProfilePage
import com.example.ui.viewmodel.Tab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real app UI, driven by taps and typing as a user would. One test per class (own JVM). */
abstract class UiFlow : ScreenshotTest() {
    protected lateinit var planner: PlannerViewModel

    protected fun launch(tab: Tab) {
        planner = PlannerViewModel(app, repo)
        planner.setTab(tab)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) {
                        TimelyApp(planner, FocusViewModel(repo), MapViewModel(app, repo))
                    }
                }
            }
        }
        settle()
    }

    protected fun settle(ms: Long = 1200) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    protected fun tasks() = runBlocking { AppDatabase.getDatabase(app).taskBlockDao().getAllTasks().first() }

    protected fun waitFor(what: String, check: () -> Boolean) {
        val until = System.currentTimeMillis() + 8000
        while (!check()) {
            if (System.currentTimeMillis() > until) throw AssertionError("Timed out: $what")
            settle(200); Thread.sleep(30)
        }
    }
}

class CalendarLeaveByFlow : UiFlow() {
    override val populate = false
    @Test fun calendarShowsWhenToLeave() {
        // Tomorrow at 14:00 with a known 25 min trip and a 10 min buffer: leave by 13:25.
        val day = Dates.format(java.time.LocalDate.now().plusDays(1))
        runBlocking {
            repo.insertTask(TaskBlockEntity(title = "Dentist", dateString = day, startTimeMinutes = 14 * 60, durationMinutes = 30,
                location = "Clinic", latitude = 51.5, longitude = -0.1, travelTimeMinutes = 25, leaveAlertMinutes = 10))
            repo.refreshDepartures(allowNetwork = false)
        }
        launch(Tab.CALENDAR)
        planner.selectDate(day)
        settle()
        compose.onNodeWithText("Leave by ${Dates.formatTime(13 * 60 + 25)}").assertExists()
    }
}

class QuickAddEventFlow : UiFlow() {
    override val populate = false
    @Test fun typingAnEventShowsWhatItUnderstoodAndOpensTheEditor() {
        launch(Tab.TODAY)
        compose.onNode(hasSetTextAction()).performTextInput("gym tomorrow 7-8am")
        settle(800)
        compose.onNode(hasText("Event · Tomorrow", substring = true)).assertExists()
        compose.onNode(hasText("Exercise", substring = true)).assertExists()
        compose.onNodeWithContentDescription("Add").performClick()
        waitFor("editor opens") { planner.chrome.value.editingTask != null }
        val block = planner.chrome.value.editingTask!!
        assertEquals(7 * 60, block.startTimeMinutes)
        assertEquals(60, block.durationMinutes)
        compose.onNodeWithText("Save").performClick()
        waitFor("event saved") { tasks().any { it.title.equals("gym", true) } }
    }
}

class QuickAddRepeatFlow : UiFlow() {
    override val populate = false
    @Test fun repeatingLineIsSavedAsARepeatingReminder() {
        launch(Tab.TODAY)
        compose.onNode(hasSetTextAction()).performTextInput("yoga every tue thu 7am")
        settle(800)
        compose.onNode(hasText("Event", substring = true)).assertDoesNotExist()
        compose.onNodeWithContentDescription("Add").performClick()
        waitFor("reminder saved") {
            runBlocking { repo.observeReminders().first() }.any { it.title == "yoga" && it.repeatRule == "WEEKLY" }
        }
        assertTrue(tasks().isEmpty())
    }
}

class HeadHomeEditorFlow : UiFlow() {
    @Test fun headHomeToggleAddsTheTripHome() {
        launch(Tab.TODAY)
        planner.editTask(TaskBlockEntity(
            title = "Dinner", dateString = Dates.format(java.time.LocalDate.now().plusDays(1)), startTimeMinutes = 19 * 60,
            durationMinutes = 90, location = "Bistro", latitude = 51.53, longitude = -0.1
        ))
        settle()
        compose.onNodeWithText("Head home after").performScrollTo().performClick()
        settle(400)
        compose.onNodeWithText("Save").performClick()
        waitFor("leg saved") { tasks().any { it.title == RETURN_TITLE } }
        val dinner = tasks().single { it.title == "Dinner" }
        assertEquals(dinner.id, tasks().single { it.title == RETURN_TITLE }.parentTaskId)
    }
}

class AiOfferFlow : UiFlow() {
    @Test fun smartAiOfferShowsAndStaysHiddenOnceDismissed() {
        planner = PlannerViewModel(app, repo)
        planner.ai.offerDismissed = false
        launch(Tab.TODAY)
        compose.onNodeWithText("Turn on smart AI").assertExists()
        compose.onNodeWithContentDescription("Hide").performClick()
        settle()
        compose.onNodeWithText("Turn on smart AI").assertDoesNotExist()
        assertTrue(PlannerViewModel(app, repo).ai.offerDismissed)
    }
}

class PlacesReservedNameFlow : UiFlow() {
    @Test fun customPlaceCannotBeNamedHome() {
        launch(Tab.TODAY)
        planner.openProfile(true)
        planner.openProfilePage(ProfilePage.PLACES)
        settle()
        compose.onNodeWithText("Home", substring = false).assertExists()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[fields.fetchSemanticsNodes().size - 2].performTextInput("home")
        settle(500)
        compose.onNode(hasText("Set home in its slot above.")).assertExists()
        compose.onNodeWithText("Save place").assertIsNotEnabled()
    }
}

class EditorAutoCategoryFlow : UiFlow() {
    override val populate = false
    /** The editor's Title box, not the quick-add bar behind the sheet. */
    private fun titleField() = compose.onNode(hasSetTextAction() and hasContentDescription("Title"))
    @Test fun categoryFollowsTheTitleUntilPickedByHand() {
        launch(Tab.TODAY)
        planner.newTask(Dates.today(), 600)
        settle()
        titleField().performTextInput("gym")
        settle(500)
        compose.onNodeWithText("Save").performClick()
        waitFor("saved") { tasks().any { it.title == "gym" } }
        assertEquals("Exercise", tasks().single { it.title == "gym" }.category)

        waitFor("first editor closed") { planner.chrome.value.editingTask == null }
        settle(1500)
        planner.newTask(Dates.today(), 700)
        waitFor("second editor open") { runCatching { titleField().assertExists() }.isSuccess }
        titleField().performTextInput("standup")
        settle(300)
        compose.onNodeWithText("Health").performScrollTo().performClick()
        titleField().performTextInput(" notes")
        settle(500)
        compose.onNodeWithText("Save").performClick()
        waitFor("saved") { tasks().any { it.title.startsWith("standup") } }
        assertEquals("a category picked by hand sticks", "Health", tasks().single { it.title.startsWith("standup") }.category)
    }
}
