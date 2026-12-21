package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import com.example.ui.screens.ExportPage
import com.example.ui.screens.HabitsPage
import com.example.ui.screens.InsightsPage
import com.example.ui.screens.SyncPage
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The Habits, Insights, Calendars and Export pages of the profile sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class ProfilePagesTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel
    private val asked = mutableListOf<String>()

    @Before
    fun reset() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        db = AppDatabase.getDatabase(app)
        runBlocking(Dispatchers.IO) { db.clearAllTables() }
        repo = PlannerRepository(db, app, offlineTravel())
        runBlocking { repo.saveSettings(AppSettingsEntity(onboardingCompleted = true)) }
    }

    private fun open(page: @Composable (PlannerViewModel) -> Unit) {
        planner = PlannerViewModel(app, repo)
        val permissions = Permissions(
            notifications = {}, calendar = { asked += "calendar" }, location = {}, backgroundLocation = {},
            openAppSettings = { asked += "app settings" }
        )
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides permissions) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { page(planner) }
                }
            }
        }
        await { planner.settings.value != null }
    }

    private fun await(condition: () -> Boolean) {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        compose.waitForIdle()
    }

    private fun awaitText(text: String) = await {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun habits() = runBlocking { repo.getAllHabits().first() }
    private fun settings() = runBlocking { repo.getSettingsOnce() }
    private fun subscriptions() = runBlocking { repo.observeCalendarSubscriptions().first() }

    @Test
    fun `habits can be added, ticked, unticked and deleted`() {
        open { HabitsPage(it) }
        compose.onNodeWithText("No habits yet", substring = true).assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("Read")
        compose.onNodeWithText("Add").performClick()
        awaitText("0 day streak")

        compose.onNodeWithText("Read").performClick()
        awaitText("1 day streak · best 1")
        assertEquals(Dates.today(), habits().single().completedDatesCsv)
        compose.onNodeWithContentDescription("Done today").assertExists()

        compose.onNodeWithText("Read").performClick()
        awaitText("0 day streak")
        assertEquals("", habits().single().completedDatesCsv)

        compose.onNodeWithContentDescription("Delete habit").performClick()
        await { habits().isEmpty() && planner.chrome.value.toast?.undo != null }
        planner.chrome.value.toast!!.undo!!.invoke()
        await { habits().size == 1 }
    }

    @Test
    fun `a broken streak is not shown as current`() {
        val old = (10..12).joinToString(",") { Dates.offset(-it) }
        runBlocking { repo.insertHabit(HabitEntity(title = "Run", completedDatesCsv = old, currentStreak = 3, bestStreak = 3)) }
        open { HabitsPage(it) }
        awaitText("0 day streak · best 3")
    }

    @Test
    fun `insights with nothing to show say so`() {
        open { InsightsPage(it) }
        compose.onNodeWithText("Nothing from the last 7 days yet", substring = true).assertExists()
    }

    @Test
    fun `insights count this week's blocks`() {
        runBlocking {
            repo.insertTask(TaskBlockEntity(title = "Write", dateString = Dates.today(), startTimeMinutes = 600, durationMinutes = 60, isCompleted = true, actualMinutesSpent = 50))
        }
        open { InsightsPage(it) }
        awaitText("1/1")
        compose.onNodeWithText("50 min").assertExists()
    }

    @Test
    fun `calendar access that is refused leads to app settings`() {
        open { SyncPage(it) }
        compose.onNodeWithText("Open app settings").assertDoesNotExist()
        compose.onNodeWithText("Allow calendar access").performClick()
        compose.onNodeWithText("Open app settings").performScrollTo().performClick()
        assertEquals(listOf("calendar", "app settings"), asked)

        // Granting it and coming back to the app lists the phone's calendars without reopening.
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitText("No calendars found on this phone.")
        compose.onNodeWithText("Allow calendar access").assertDoesNotExist()
    }

    @Test
    fun `calendars can be switched off and removed, and the options are saved`() {
        runBlocking {
            db.calendarSubscriptionDao().upsert(
                CalendarSubscriptionEntity(url = "https://example.invalid/a.ics", label = "Team", lastErrorMessage = "Couldn't reach that calendar.")
            )
        }
        open { SyncPage(it) }
        awaitText("Couldn't reach that calendar.")
        compose.onNodeWithContentDescription("Show Team").performClick()
        await { !subscriptions().single().isEnabled }
        compose.onNodeWithContentDescription("Remove calendar").performClick()
        await { subscriptions().isEmpty() }

        compose.onNodeWithText("Sync now").performScrollTo().performClick()
        await { planner.chrome.value.toast?.message == "No calendars connected" }

        compose.onNodeWithText("Sync automatically").performScrollTo().performClick()
        await { !settings().autoSyncCalendarsEnabled }
        compose.onNodeWithText("Hide event titles").performScrollTo().performClick()
        await { settings().privacyMaskingEnabled }
    }

    @Test
    fun `a link that can't be fetched is listed with its error`() {
        open { SyncPage(it) }
        // Port 1 on this machine: refused at once, nothing leaves the host.
        compose.onNode(hasSetTextAction()).performTextInput("http://127.0.0.1:1/team.ics")
        compose.onNodeWithText("Subscribe").performScrollTo().performClick()
        await { subscriptions().singleOrNull()?.lastErrorMessage?.isNotBlank() == true }
        compose.onNodeWithText(subscriptions().single().lastErrorMessage).assertExists()
    }

    @Test
    fun `export writes the file and opens the share sheet`() {
        runBlocking {
            repo.insertTask(TaskBlockEntity(title = "Plan launch", dateString = Dates.today(), startTimeMinutes = 600, durationMinutes = 30))
        }
        open { ExportPage(it) }
        await { planner.tasks.value.isNotEmpty() }
        compose.onNodeWithText("Share CSV").performClick()
        val chooser = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("text/csv", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        val text = app.cacheDir.resolve("timely-export.csv").readText()
        assertTrue(text, "Plan launch" in text)
    }
}
