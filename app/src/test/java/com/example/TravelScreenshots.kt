package com.example

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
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
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Today and the Calendar day view with journeys, for design review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
abstract class TravelScreenshotTest {

    @get:Rule val compose = createComposeRule()

    protected fun shoot(name: String, tab: Tab, vararg taps: String, sheet: Boolean = false) {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        val app: Application = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = PlannerRepository(
            db, app,
            TravelServices(
                route = { _, _, _, mode -> RouteSummary(1200.0, 8_000.0, mode) },
                geocode = { null },
                position = { null }
            )
        )
        val today = Dates.today()
        runBlocking {
            repo.saveSettings(
                AppSettingsEntity(onboardingCompleted = true, displayName = "Jae", lastKickoffPromptDate = today, lastWrapupPromptDate = today)
            )
            repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.5, longitude = -0.12))
            fun block(title: String, start: Int, length: Int, place: String = "", lat: Double? = null, lon: Double? = null) =
                TaskBlockEntity(
                    title = title, dateString = today, startTimeMinutes = start, durationMinutes = length,
                    location = place, latitude = lat, longitude = lon
                )
            repo.insertTask(block("Design review", 720, 60, "North Studio", 51.52, -0.09).copy(travelTimeMinutes = 20, originLocation = "Home", travelSource = "MEASURED"))
            repo.insertTask(block("Lunch with Sam", 810, 45, "Elm Café", 51.55, -0.05).copy(travelTimeMinutes = 20, originLocation = "North Studio", travelSource = "MEASURED"))
            repo.insertTask(block("Dentist", 900, 30, "Harley Street"))
        }
        val planner = PlannerViewModel(app, repo)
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
        compose.waitForIdle()
        taps.forEach {
            compose.onAllNodesWithText(it)[0].performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(1000)
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Drive to North Studio", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
        val root = if (sheet) compose.onNode(isDialog()) else compose.onRoot()
        root.captureRoboImage("build/screenshots/$name.png")
    }
}

// One class per shot, as in ScreenshotTest.
class TodayTravelScreenshot : TravelScreenshotTest() {
    @Test fun today() = shoot("travel_today", Tab.TODAY)
}
class DayTravelScreenshot : TravelScreenshotTest() {
    @Test fun day() = shoot("travel_day", Tab.CALENDAR, "Day")
}
class TravelSheetScreenshot : TravelScreenshotTest() {
    @Test fun sheet() = shoot("travel_sheet", Tab.TODAY, "Travel", sheet = true)
}
