package com.example

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.repository.PlannerRepository
import com.example.ui.screens.SettingsPage
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class SettingsScreenTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel
    private var notificationRequests = 0

    @Before
    fun reset() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        runBlocking(Dispatchers.IO) { db.clearAllTables() }
        repo = PlannerRepository(db, app, offlineTravel())
    }

    private fun open(settings: AppSettingsEntity = AppSettingsEntity(onboardingCompleted = true)) {
        runBlocking { repo.saveSettings(settings) }
        planner = PlannerViewModel(ApplicationProvider.getApplicationContext(), repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({ notificationRequests++ }, {}, {}, {})) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { SettingsPage(planner) }
                }
            }
        }
        awaitSaved { true }
        // The page composes with the defaults first; wait for the stored day to be drawn.
        await { shown(settings.dayStartMinutes) >= twiceIfWork(settings, settings.dayStartMinutes) }
        await { shown(settings.dayEndMinutes) >= twiceIfWork(settings, settings.dayEndMinutes) }
    }

    private fun shown(minute: Int) =
        compose.onAllNodesWithText(com.example.domain.time.Dates.formatTime(minute)).fetchSemanticsNodes().size

    private fun twiceIfWork(s: AppSettingsEntity, minute: Int) =
        if (minute == s.workStartMinutes || minute == s.workEndMinutes) 2 else 1

    private fun await(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun saved() = runBlocking { repo.getSettingsOnce() }

    private fun awaitSaved(condition: (AppSettingsEntity) -> Boolean) {
        // The page must have the new row too, or the next tap is computed from the old one.
        await { condition(saved()) && planner.settings.value == saved() }
        compose.waitForIdle()
        // collectAsState picks the row up on a later turn of the main loop.
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    // Stepper order on the page: arrive early, day start, day end, default focus, work start, work end.
    private fun tap(button: String, index: Int) =
        compose.onAllNodesWithContentDescription(button)[index].performScrollTo().performClick()

    private fun tapText(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `day, work hours, work days and switches are saved`() {
        open()
        compose.onNodeWithText("Your day").assertExists()
        compose.onNodeWithText("Work hours").assertExists()
        compose.onNodeWithText("Working hours").assertDoesNotExist()

        tap("Decrease", 1); awaitSaved { it.dayStartMinutes == 405 }
        tap("Decrease", 1); awaitSaved { it.dayStartMinutes == 390 }
        tap("Increase", 2); awaitSaved { it.dayEndMinutes == 1335 }
        tap("Increase", 4); awaitSaved { it.workStartMinutes == 555 }
        tap("Decrease", 5); awaitSaved { it.workEndMinutes == 1005 }
        tapText("Sat"); awaitSaved { it.workDays == "1,2,3,4,5,6" }
        tapText("Mon"); awaitSaved { it.workDays == "2,3,4,5,6" }
        tapText("Automatic travel"); awaitSaved { !it.autoTravelEnabled }
        tapText("I don't work set hours"); awaitSaved { it.workDays == "" }
        compose.onNodeWithText("Work starts").assertDoesNotExist()
        tapText("I don't work set hours"); awaitSaved { it.workDays == "1,2,3,4,5" }
        assertEquals(555 to 1005, saved().workStartMinutes to saved().workEndMinutes)
    }

    @Test
    fun `shortening the day pulls the work hours in with it`() {
        open(AppSettingsEntity(onboardingCompleted = true, dayEndMinutes = 1020))
        tap("Decrease", 2)
        awaitSaved { it.dayEndMinutes == 1005 }
        assertEquals(540 to 1005, saved().workStartMinutes to saved().workEndMinutes)
        await { shown(1005) == 2 } // "Day ends" and "Work ends" both read 16:45
        // Work can't be stretched back out past the end of the day.
        compose.onAllNodesWithContentDescription("Increase")[5].assertIsNotEnabled()
    }

    @Test
    fun `a day equal to the work hours is pointed out`() {
        open(AppSettingsEntity(onboardingCompleted = true, dayStartMinutes = 540, dayEndMinutes = 1020))
        compose.onNodeWithText("Your day is the same as your work hours", substring = true).assertExists()
        tap("Decrease", 1)
        awaitSaved { it.dayStartMinutes == 525 }
        compose.onNodeWithText("Your day is the same as your work hours", substring = true).assertDoesNotExist()
    }

    @Test
    fun `turning notifications on asks for the permission`() {
        open()
        tapText("Notifications"); awaitSaved { !it.notificationsEnabled }
        assertEquals(0, notificationRequests)
        tapText("Notifications"); awaitSaved { it.notificationsEnabled }
        assertEquals(1, notificationRequests)
    }

    @Test
    fun `a name with a space can be typed`() {
        open()
        val field = compose.onAllNodes(hasSetTextAction())[0]
        for (part in listOf("Jae", " ", "Kim")) {
            field.performTextInput(part)
            await { saved().displayName.isNotEmpty() }
            compose.waitForIdle()
        }
        awaitSaved { it.displayName == "Jae Kim" }
        field.assert(hasText("Jae Kim"))
    }
}
