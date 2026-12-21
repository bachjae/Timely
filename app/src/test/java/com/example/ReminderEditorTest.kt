package com.example

import android.Manifest
import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.isDialog
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.screens.ReminderEditorSheet
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Clicks through the reminder sheet and checks the row that gets saved. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class ReminderEditorTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var repo: PlannerRepository
    private var openedSettings = 0
    private var askedNotifications = 0

    @Before fun setUp() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        val db = AppDatabase.getDatabase(app)
        runBlocking { withContext(Dispatchers.IO) { db.clearAllTables() } }
        repo = PlannerRepository(db, app, offlineTravel())
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun open(original: ReminderEntity) {
        val planner = PlannerViewModel(app, repo)
        val permissions = Permissions({ askedNotifications++ }, {}, {}, {}, openAppSettings = { openedSettings++ })
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides permissions) { ReminderEditorSheet(planner, original) }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun saved(done: (ReminderEntity) -> Boolean = { true }): ReminderEntity {
        var row: ReminderEntity? = null
        compose.waitUntil(5_000) {
            row = runBlocking { repo.observeReminders().first() }.singleOrNull()?.takeIf(done)
            row != null
        }
        return row!!
    }

    private fun millis(date: LocalDate, minutes: Int) = Dates.toMillis(Dates.format(date), minutes)
    private val due = LocalDate.now().plusDays(10)

    @Test fun `new reminder with title, date, every n days, an end and a checklist`() {
        open(ReminderEntity(title = ""))
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Water plants")
        tap("Date & time")
        tap("Every N days")
        compose.onNodeWithContentDescription("Increase").performScrollTo().performClick()
        compose.onNodeWithText("Every 3 days").assertExists()
        tap("Ends")
        compose.onNodeWithText("Last day").assertExists()
        compose.onAllNodes(hasSetTextAction()).onLast().performScrollTo().performTextInput("Fern")
        compose.onNodeWithText("Save").performClick()
        val row = saved()
        assertEquals("Water plants", row.title)
        assertEquals(Repeat.EVERY_N_DAYS, row.repeatRule)
        assertEquals("3", row.repeatDetail)
        assertEquals("Fern", row.checklist)
        val last = Dates.toLocalDateTime(row.repeatUntilMillis!!)
        assertEquals(Dates.toLocalDateTime(row.dueAtMillis!!).toLocalDate().plusMonths(1), last.toLocalDate())
        assertEquals(23, last.hour)
    }

    @Test fun `saving keeps a typed place that has no coordinates`() {
        open(ReminderEntity(title = "Milk", placeName = "Corner shop"))
        compose.onNodeWithText("has no map location yet", substring = true).assertExists()
        compose.onNodeWithText("Save").performClick()
        val row = saved()
        assertEquals("Corner shop", row.placeName)
        assertEquals(ReminderEntity.TRIGGER_NONE, row.placeTrigger)
        assertNull(row.placeLatitude)
    }

    @Test fun `editing keeps the monthly anchor day and the end date`() {
        val anchored = LocalDate.of(2027, 2, 28)
        val until = millis(LocalDate.of(2027, 12, 31), 0)
        val id = runBlocking {
            repo.saveReminder(
                ReminderEntity(title = "Rent", dueAtMillis = millis(anchored, 600), repeatRule = Repeat.MONTHLY, repeatDetail = "31", repeatUntilMillis = until)
            )
        }
        open(runBlocking { repo.getReminder(id)!! })
        tap("Monthly")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        val row = saved { it.repeatUntilMillis != until }
        assertEquals("31", row.repeatDetail)
        assertEquals(LocalDate.of(2027, 12, 31), Dates.toLocalDateTime(row.repeatUntilMillis!!).toLocalDate())
    }

    @Test fun `turning the date off drops repeat and end`() {
        open(ReminderEntity(title = "Stretch", dueAtMillis = millis(due, 600), repeatRule = Repeat.DAILY, repeatUntilMillis = millis(due.plusDays(5), 0)))
        tap("Date & time")
        compose.onNodeWithText("Save").performClick()
        val row = saved()
        assertNull(row.dueAtMillis)
        assertNull(row.repeatUntilMillis)
        assertEquals(Repeat.NONE, row.repeatRule)
    }

    @Test fun `warns when notifications are off and offers a fix`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        open(ReminderEntity(title = "Call", dueAtMillis = millis(due, 600)))
        tap("Turn on")
        tap("Open app settings")
        assertEquals(1, askedNotifications)
        assertEquals(1, openedSettings)
    }

    @Test fun `place reminder without location access says so`() {
        open(ReminderEntity(title = "Milk", placeName = "Shop", placeLatitude = 1.0, placeLongitude = 2.0, placeTrigger = ReminderEntity.TRIGGER_ARRIVE))
        compose.onNodeWithText("Place reminders need your precise location.").assertExists()
    }

    @Test fun `editor screenshot`() {
        open(
            ReminderEntity(
                title = "Pay rent", dueAtMillis = millis(due, 540), repeatRule = Repeat.EVERY_N_DAYS, repeatDetail = "14",
                repeatUntilMillis = millis(due.plusMonths(3), 0), placeName = "Corner shop"
            )
        )
        compose.onNode(isDialog()).captureRoboImage("build/screenshots/reminder_editor.png")
    }
}
