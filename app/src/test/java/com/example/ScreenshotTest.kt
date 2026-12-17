package com.example

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.repository.PlannerRepository
import com.example.domain.navigation.Lane
import com.example.domain.navigation.LaneDirection
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.components.LocalBackdrop
import com.example.ui.components.backdropSource
import com.example.ui.components.rememberBackdrop
import com.example.ui.map.NavigationOverlay
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.GuidanceUi
import com.example.ui.viewmodel.MapViewModel
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import kotlin.random.Random

/** Renders the real screens with seeded data, for design review against DESIGN_SPEC. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
abstract class ScreenshotTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var repo: PlannerRepository
    private lateinit var app: Application

    @Before
    fun seed() = runBlocking {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        repo = PlannerRepository(AppDatabase.getDatabase(app), app)
        repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, displayName = "Jae", dayStartMinutes = 480, dayEndMinutes = 1320))
        val today = Dates.today()
        val now = Dates.nowMinutesOfDay().coerceIn(600, 1200)
        val designId = repo.insertTask(TaskBlockEntity(title = "Design review", dateString = today, startTimeMinutes = now + 40, durationMinutes = 60, category = "Work", location = "North Studio", latitude = 51.52, longitude = -0.09, travelTimeMinutes = 20))
        repo.insertTask(TaskBlockEntity(title = "Review project brief", dateString = today, startTimeMinutes = now - 20, durationMinutes = 45, category = "Deep Work"))
        repo.insertTask(TaskBlockEntity(title = "Gym", dateString = today, startTimeMinutes = now + 160, durationMinutes = 60, category = "Exercise", isCompleted = false))
        repo.insertTask(TaskBlockEntity(title = "Inbox zero", dateString = today, startTimeMinutes = 0, durationMinutes = 30, isBacklog = true))
        val zoneNow = System.currentTimeMillis()
        repo.saveReminder(ReminderEntity(title = "Call mum", dueAtMillis = zoneNow + 3 * 3600_000))
        repo.saveReminder(ReminderEntity(title = "Pay rent", dueAtMillis = zoneNow + 4 * 86_400_000L, repeatRule = Repeat.MONTHLY, isAllDay = true))
        repo.saveReminder(ReminderEntity(title = "Buy oat milk", placeName = "Elm Café", placeLatitude = 51.5, placeLongitude = -0.1, placeTrigger = ReminderEntity.TRIGGER_ARRIVE, checklist = "[x] Oat milk\nBread"))
        repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.5, longitude = -0.12))
        AppDatabase.getDatabase(app).departureEstimateDao().upsert(
            DepartureEstimateEntity(
                targetKey = "task:$designId", title = "Design review", destinationName = "North Studio",
                destinationLatitude = 51.52, destinationLongitude = -0.09, travelMode = "DRIVING",
                arrivalMillis = zoneNow + 40 * 60_000, departureMillis = zoneNow + 12 * 60_000,
                travelMinutes = 20, bufferMinutes = 10, rushHourApplied = false, isLive = true, computedAtMillis = zoneNow
            )
        )
    }

    protected fun shoot(name: String, tab: Tab) {
        val planner = PlannerViewModel(app, repo)
        val focus = FocusViewModel(repo)
        val map = MapViewModel(app, repo)
        planner.setTab(tab)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) { TimelyApp(planner, focus, map) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    protected fun shootNavigation() {
        val map = MapViewModel(app, repo)
        val g = GuidanceUi(
            instruction = "Turn left onto St. Peter Street", street = "St. Peter Street",
            distanceToManeuverMeters = 300.0, maneuverType = ManeuverType.TURN, maneuverModifier = ManeuverModifier.LEFT,
            lanes = listOf(
                Lane(listOf(LaneDirection.LEFT), true, LaneDirection.LEFT),
                Lane(listOf(LaneDirection.LEFT, LaneDirection.STRAIGHT), true, LaneDirection.LEFT),
                Lane(listOf(LaneDirection.STRAIGHT), false, null),
                Lane(listOf(LaneDirection.RIGHT), false, null)
            ),
            speedKmh = 56, remainingSeconds = 1200.0, remainingMeters = 8400.0,
            position = LatLng(51.5, -0.1), destinationName = "North Studio"
        )
        compose.setContent {
            TimelyTheme {
                val backdrop = rememberBackdrop()
                CompositionLocalProvider(LocalBackdrop provides backdrop) {
                    Box(Modifier.fillMaxSize()) {
                        FakeMap(Modifier.fillMaxSize().backdropSource(backdrop))
                        NavigationOverlay(map, g) {}
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/3_navigation.png")
    }
}

// One class per screen: each runs in its own forked JVM (Robolectric's native canvas does not
// survive several Compose hosts in one process).
class TodayScreenshot : ScreenshotTest() { @Test fun today() = shoot("1_today", Tab.TODAY) }
class CalendarScreenshot : ScreenshotTest() { @Test fun calendar() = shoot("2_calendar", Tab.CALENDAR) }
class NavigationScreenshot : ScreenshotTest() { @Test fun navigation() = shootNavigation() }
class FocusScreenshot : ScreenshotTest() { @Test fun focus() = shoot("4_focus", Tab.FOCUS) }

/** Stand-in for MapLibre (no GL in Robolectric): greyscale street grid and a blue route. */
@Composable
private fun FakeMap(modifier: Modifier) {
    Canvas(modifier.background(Color(0xFF0B0B0B))) {
        val r = Random(3)
        repeat(26) {
            val x = r.nextFloat() * size.width
            drawLine(Color(0xFF242424), Offset(x, 0f), Offset(x + r.nextFloat() * 400 - 200, size.height), strokeWidth = 3f + r.nextFloat() * 10)
        }
        repeat(30) {
            val y = r.nextFloat() * size.height
            drawLine(Color(0xFF1E1E1E), Offset(0f, y), Offset(size.width, y + r.nextFloat() * 300 - 150), strokeWidth = 2f + r.nextFloat() * 8)
        }
        repeat(40) { drawCircle(Color(0xFF5C5C5C), 4f, Offset(r.nextFloat() * size.width, r.nextFloat() * size.height)) }
        val route = listOf(Offset(size.width * 0.55f, size.height * 0.95f), Offset(size.width * 0.6f, size.height * 0.6f), Offset(size.width * 0.35f, size.height * 0.5f), Offset(size.width * 0.4f, size.height * 0.2f))
        route.zipWithNext().forEach { (a, b) ->
            drawLine(Color(0x594FB3FF), a, b, strokeWidth = 48f, cap = StrokeCap.Round)
            drawLine(Color(0xFF4FB3FF), a, b, strokeWidth = 16f, cap = StrokeCap.Round)
        }
    }
}
