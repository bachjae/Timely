package com.example

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import com.example.ui.screens.SettingsPage
import com.example.ui.screens.SyncPage
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.example.ui.screens.OnboardingScreen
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
        repo = PlannerRepository(AppDatabase.getDatabase(app), app, offlineTravel())
        val today = Dates.today()
        repo.saveSettings(
            AppSettingsEntity(
                onboardingCompleted = true, displayName = "Jae", dayStartMinutes = 480, dayEndMinutes = 1320,
                // Already offered today, or the kickoff or wrap-up sheet opens over Today.
                lastKickoffPromptDate = today, lastWrapupPromptDate = today
            )
        )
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

    /** The real onboarding flow, advanced to [step] by tapping Continue as a user would. */
    protected fun shootOnboarding(step: Int, name: String = "0_onboarding_${step + 1}") {
        val planner = PlannerViewModel(app, repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) { OnboardingScreen(planner) }
                }
            }
        }
        repeat(step) {
            compose.onNodeWithText("Continue").performClick()
            compose.mainClock.advanceTimeBy(1000)
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    /** One page of the profile sheet, on the sheet's own background and padding. */
    internal fun shootPage(name: String, page: @Composable (PlannerViewModel) -> Unit) {
        val planner = PlannerViewModel(app, repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    Box(Modifier.fillMaxSize().background(TimelyColors.Glass3Fallback)) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) { page(planner) }
                    }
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
class OnboardingWelcomeScreenshot : ScreenshotTest() { @Test fun welcome() = shootOnboarding(0) }
class OnboardingDayScreenshot : ScreenshotTest() { @Test fun day() = shootOnboarding(1) }
class OnboardingWorkScreenshot : ScreenshotTest() { @Test fun work() = shootOnboarding(2) }
class OnboardingPermissionsScreenshot : ScreenshotTest() { @Test fun permissions() = shootOnboarding(3) }
class OnboardingAiScreenshot : ScreenshotTest() { @Test fun ai() = shootOnboarding(4) }

/** A small phone, where the seven day chips have to wrap. */
@Config(sdk = [34], qualifiers = "w360dp-h720dp-xhdpi")
class OnboardingWorkSmallScreenshot : ScreenshotTest() { @Test fun work() = shootOnboarding(2, "0_onboarding_3_small") }

/** Tall enough to show the whole Settings and Calendars pages at once. */
@Config(sdk = [34], qualifiers = "w412dp-h1900dp-xhdpi")
class SettingsScreenshot : ScreenshotTest() { @Test fun settings() = shootPage("5_settings") { SettingsPage(it) } }
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class CalendarsScreenshot : ScreenshotTest() { @Test fun calendars() = shootPage("5_calendars") { SyncPage(it) } }

/**
 * Stand-in for MapLibre (no GL in Robolectric), drawn in the app's dark map style: city blocks,
 * minor streets, one avenue, a river, the position puck, and the route ahead turning left onto
 * St. Peter Street, as the navigation camera shows it (heading up, puck in the lower third).
 */
@Composable
private fun FakeMap(modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.background(Color(0xFF0B0B0B))) {
        val w = size.width
        val h = size.height
        val block = w / 4.2f
        val avenueX = w * 0.5f
        val turnY = h * 0.44f

        // River along the top-right.
        drawPath(
            Path().apply {
                moveTo(w * 0.62f, 0f); cubicTo(w * 0.7f, h * 0.12f, w * 0.95f, h * 0.16f, w, h * 0.22f)
                lineTo(w, 0f); close()
            },
            Color(0xFF050505)
        )
        // Buildings: a few per block, inset from the streets.
        val r = Random(7)
        var y = -block * 0.3f
        while (y < h) {
            var x = -block * 0.4f
            while (x < w) {
                repeat(3) {
                    val bw = block * (0.25f + r.nextFloat() * 0.3f)
                    val bh = block * (0.25f + r.nextFloat() * 0.3f)
                    val bx = x + 12f + r.nextFloat() * (block - bw - 24f)
                    val by = y + 12f + r.nextFloat() * (block - bh - 24f)
                    drawRect(Color(0xFF151515), Offset(bx, by), Size(bw, bh))
                }
                x += block
            }
            y += block
        }
        // Minor streets.
        var gx = -block * 0.4f
        while (gx < w) { drawLine(Color(0xFF1E1E1E), Offset(gx, 0f), Offset(gx, h), strokeWidth = 10f); gx += block }
        var gy = -block * 0.3f
        while (gy < h) { drawLine(Color(0xFF1E1E1E), Offset(0f, gy), Offset(w, gy), strokeWidth = 10f); gy += block }
        // The avenue we're on, and St. Peter Street.
        drawLine(Color(0xFF363636), Offset(avenueX, 0f), Offset(avenueX, h), strokeWidth = 22f)
        drawLine(Color(0xFF2A2A2A), Offset(0f, turnY), Offset(w, turnY), strokeWidth = 16f)
        drawText(
            measurer, "St. Peter Street", Offset(w * 0.1f, turnY + 14f),
            style = TextStyle(color = Color(0xFF7A7A7A), fontSize = 11.sp)
        )
        repeat(14) { drawCircle(Color(0xFF5C5C5C), 4f, Offset(r.nextFloat() * w, r.nextFloat() * h)) }

        // Route: travelled part grey, the rest blue with a glow.
        val puck = Offset(avenueX, h * 0.78f)
        drawLine(Color(0xFF5C5C5C), Offset(avenueX, h), puck, strokeWidth = 14f, cap = StrokeCap.Round)
        val ahead = Path().apply { moveTo(puck.x, puck.y); lineTo(avenueX, turnY); lineTo(-20f, turnY) }
        drawPath(ahead, Color(0x594FB3FF), style = Stroke(44f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(ahead, Color(0xFF4FB3FF), style = Stroke(16f, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Puck: heading cone, white dot, blue ring.
        drawPath(
            Path().apply { moveTo(puck.x, puck.y - 70f); lineTo(puck.x - 34f, puck.y); lineTo(puck.x + 34f, puck.y); close() },
            Color(0x334FB3FF)
        )
        drawCircle(Color(0x404FB3FF), 34f, puck)
        drawCircle(Color.White, 15f, puck)
        drawCircle(Color(0xFF4FB3FF), 15f, puck, style = Stroke(5f))
    }
}
