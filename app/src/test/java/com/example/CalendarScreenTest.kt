package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.RouteSummary
import com.example.data.repository.PlannerRepository
import com.example.data.repository.TravelServices
import com.example.domain.time.Dates
import com.example.ui.screens.CalendarScreen
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.TimeZone

/** Calendar month/week/day: moving around, edges of the clock, and travel on the Day view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class CalendarScreenTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel
    private lateinit var zone: TimeZone
    private var routed = 0

    @Before
    fun setUp() = runBlocking {
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PlannerRepository(
            db, app,
            TravelServices(
                route = { _, _, _, mode -> routed++; RouteSummary(seconds = 1200.0, meters = 8000.0, mode = mode) },
                geocode = { null },
                position = { null }
            )
        )
        repo.saveSettings(AppSettingsEntity(onboardingCompleted = true))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(zone)
    }

    private fun block(title: String, date: LocalDate, start: Int, minutes: Int = 60, place: String = "", lat: Double? = null) = runBlocking {
        repo.insertTask(
            TaskBlockEntity(
                title = title, dateString = Dates.format(date), startTimeMinutes = start, durationMinutes = minutes,
                location = place, latitude = lat, longitude = lat?.let { -0.1 }
            )
        )
    }

    private fun show(date: LocalDate) {
        planner = PlannerViewModel(app, repo)
        planner.selectDate(Dates.format(date))
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    CalendarScreen(planner)
                }
            }
        }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun gone(text: String) =
        assertEquals(0, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size)

    private fun tap(description: String) = compose.onNodeWithContentDescription(description).performClick()

    private fun selected() = planner.chrome.value.selectedDate

    private fun header(date: LocalDate) = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))

    @Test
    fun aShortBlockStillShowsItsTitleAndTimeOnTheDayView() {
        val date = LocalDate.of(2027, 6, 16)
        block("Dentist", date, start = 900, minutes = 15, place = "Harley Street")
        show(date)
        compose.onNodeWithText("Day").performClick()
        waitForText("Dentist")
        compose.onNodeWithText("Dentist").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(16.dp)
        compose.onNodeWithText(" · Harley Street", substring = true).assertIsDisplayed().assertHeightIsAtLeast(12.dp)
    }

    @Test
    fun monthWeekAndDayEachMoveAround() {
        val date = LocalDate.of(2027, 6, 16)
        show(date)
        waitForText("June")

        tap("Next month")
        waitForText("July 2027")
        assertEquals("2027-06-16", selected())

        compose.onNodeWithText("Week").performClick()
        // The header follows the selected week, not the month that was being paged.
        waitForText("June")
        tap("Next week")
        assertEquals("2027-06-23", selected())
        tap("Previous week")
        assertEquals("2027-06-16", selected())

        compose.onNodeWithText("Day").performClick()
        waitForText(header(date))
        tap("Next day")
        waitForText(header(date.plusDays(1)))
        tap("Previous day")
        tap("Previous day")
        assertEquals("2027-06-15", selected())
    }

    @Test
    fun jumpingAcrossAYearUpdatesTheHeader() {
        show(LocalDate.of(2026, 12, 15))
        waitForText("December 2026")
        tap("Next month")
        waitForText("January 2027")
        compose.onNodeWithText("2027").assertExists()
        gone("2026")

        // A date chosen elsewhere (Today, a notification) brings the grid with it.
        compose.runOnIdle { planner.selectDate("2028-03-09") }
        waitForText("March 2028")
        compose.onNodeWithText("2028").assertExists()

        // Week view across new year.
        compose.runOnIdle { planner.selectDate("2026-12-31") }
        compose.onNodeWithText("Week").performClick()
        tap("Next week")
        assertEquals("2027-01-07", selected())
        compose.onNodeWithText("2027").assertExists()
    }

    @Test
    fun sixWeekMonthShowsItsLastDay() {
        // August 2027 starts on a Sunday, so it needs six rows.
        show(LocalDate.of(2027, 8, 1))
        waitForText("August 2027")
        compose.onNodeWithContentDescription("31 AUGUST, 0 items").performScrollTo().performClick()
        assertEquals("2027-08-31", selected())
        // February 2027 is exactly four weeks: no rows of March hang off the end.
        compose.runOnIdle { planner.selectDate("2027-02-10") }
        waitForText("February 2027")
        compose.onNodeWithContentDescription("8 MARCH, 0 items").assertDoesNotExist()
    }

    @Test
    fun addAndTapOpenTheEditorOnTheSelectedDay() {
        val date = LocalDate.of(2027, 6, 16)
        block("Dentist", date, 600)
        show(date)
        waitForText("Dentist")

        tap("Add block")
        assertEquals("2027-06-16", planner.chrome.value.editingTask?.dateString)
        assertEquals(0L, planner.chrome.value.editingTask?.id)

        compose.runOnIdle { planner.editTask(null) }
        compose.onNodeWithText("Dentist").performScrollTo().performClick()
        assertEquals("Dentist", planner.chrome.value.editingTask?.title)
        assertNotNull(planner.chrome.value.editingTask)
    }

    @Test
    fun dayViewShowsTheTravelRowWithItsLeaveTime() {
        val date = LocalDate.of(2027, 6, 16)
        runBlocking { repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.50, longitude = -0.12)) }
        block("Design review", date, 12 * 60, place = "North Studio", lat = 51.55)
        show(date)
        waitForText("Design review")
        gone("North Studio · ")
        compose.onNodeWithText("Day").performClick()

        // 12:00 minus 20 minutes on the road minus the 10 minute arrive-early buffer.
        waitForText("leave ${Dates.formatTime(11 * 60 + 30)}")
        compose.onNodeWithText("Drive to North Studio", substring = true).assertExists()
    }

    @Test
    fun noTravelRowWhenAutomaticTravelIsOff() {
        val date = LocalDate.of(2027, 6, 16)
        runBlocking {
            repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, autoTravelEnabled = false))
            repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.50, longitude = -0.12))
        }
        block("Design review", date, 12 * 60, place = "North Studio", lat = 51.55)
        show(date)
        compose.onNodeWithText("Day").performClick()
        waitForText("Design review")
        compose.waitUntil(5_000) { planner.settings.value != null }
        compose.waitForIdle()
        gone("Drive to")
        gone("Check travel time")
        assertEquals(0, routed)
    }

    @Test
    fun aBlockThatRunsPastMidnightShowsOnTheNextDayToo() {
        val date = LocalDate.of(2027, 6, 16)
        block("Night shift", date, 22 * 60, minutes = 180)
        show(date.plusDays(1))
        waitForText("Night shift")
        compose.onNodeWithText("Until ${Dates.formatTime(60)}", substring = true).assertExists()
        compose.onNodeWithContentDescription("17 JUNE, 1 items").assertExists()
        compose.onNodeWithContentDescription("16 JUNE, 1 items").assertExists()

        compose.onNodeWithText("Day").performClick()
        waitForText("Until ${Dates.formatTime(60)}")
        tap("Next day")
        waitForText("Nothing planned")
    }

    @Test
    fun clockChangeDayKeepsWallClockTimes() {
        // The UK skips 01:00-02:00 on 28 March 2027.
        val date = LocalDate.of(2027, 3, 28)
        block("Brunch", date, 9 * 60)
        show(date)
        waitForText("Brunch")
        compose.onNodeWithText("Day").performClick()
        waitForText("${Dates.formatTime(540)} – ${Dates.formatTime(600)}")
        tap("Next day")
        assertEquals("2027-03-29", selected())
        tap("Previous day")
        tap("Previous day")
        assertEquals("2027-03-27", selected())
    }

    @Test
    fun privacyMaskingHidesImportedBlocks() {
        val date = LocalDate.of(2027, 6, 16)
        runBlocking {
            repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, privacyMaskingEnabled = true))
            repo.insertTask(
                TaskBlockEntity(
                    title = "Therapy", dateString = Dates.format(date), startTimeMinutes = 600, durationMinutes = 60,
                    location = "Harley Clinic", calendarSource = "ICS_IMPORT", calendarSubscriptionId = 3
                )
            )
        }
        show(date)
        waitForText("Busy")
        gone("Therapy")
        gone("Harley Clinic")
    }
}
