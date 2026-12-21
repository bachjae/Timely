package com.example

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.RouteSummary
import com.example.data.repository.PlannerRepository
import com.example.data.repository.TravelServices
import com.example.domain.location.Fix
import com.example.domain.time.Dates
import com.example.domain.travel.TravelLeg
import com.example.domain.travel.TravelSource
import com.example.ui.screens.TimelineItem
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.timelineItems
import com.example.ui.screens.travelSummary
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.PlannerViewModel
import com.example.ui.viewmodel.Tab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Today, clicked through with a fake router: no network, no clock-dependent journeys. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class TodayScreenTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel
    private var routeSeconds: Double? = 1200.0
    private var routed = 0
    private var fix: Fix? = null
    private var locationAsked = 0
    private val today = Dates.today()

    @Before
    fun setUp() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PlannerRepository(
            db, app,
            TravelServices(
                route = { _, _, _, mode -> routed++; routeSeconds?.let { RouteSummary(it, 8_000.0, mode) } },
                geocode = { null as ResolvedLocation? },
                position = { fix }
            )
        )
        settings()
    }

    private fun settings(change: (AppSettingsEntity) -> AppSettingsEntity = { it }) = runBlocking {
        // Ritual dates are set so no sheet opens over the screen.
        repo.saveSettings(
            change(AppSettingsEntity(onboardingCompleted = true, displayName = "Jae", lastKickoffPromptDate = today, lastWrapupPromptDate = today))
        )
    }

    private fun home() = runBlocking {
        repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.5, longitude = -0.12))
    }

    private fun block(
        title: String, start: Int, place: String = "", lat: Double? = null, lon: Double? = null,
        change: (TaskBlockEntity) -> TaskBlockEntity = { it }
    ) = runBlocking {
        repo.insertTask(
            change(
                TaskBlockEntity(
                    title = title, dateString = today, startTimeMinutes = start, durationMinutes = 60,
                    location = place, latitude = lat, longitude = lon
                )
            )
        )
    }

    private fun studio(start: Int = 720, change: (TaskBlockEntity) -> TaskBlockEntity = { it }) =
        block("Design review", start, "North Studio", 51.52, -0.09, change)

    private fun show() {
        planner = PlannerViewModel(app, repo)
        val focus = FocusViewModel(repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, { locationAsked++ }, {})) {
                    Box(Modifier.fillMaxSize().background(TimelyColors.Canvas)) { TodayScreen(planner, focus) }
                }
            }
        }
    }

    /** Room answers on its own threads, so the main looper has to be run while waiting. */
    private fun until(condition: () -> Boolean) = compose.waitUntil(5_000) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    private fun waitFor(text: String) = try {
        until { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: Throwable) {
        compose.onRoot().printToLog("TREE")
        throw AssertionError("never showed '$text'; routed=$routed tasks=${planner.tasks.value}", e)
    }

    private fun gone(text: String) =
        assertEquals(text, 0, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size)

    private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick)

    private fun tap(text: String, substring: Boolean = false) {
        waitFor(text)
        compose.onAllNodesWithText(text, substring = substring)[0].tap()
        compose.waitForIdle()
    }

    private fun leave(minute: Int) = "leave ${Dates.formatTime(minute)}"

    @Test
    fun `two located blocks show both journeys with the leave times`() {
        home()
        studio(720)
        block("Lunch with Sam", 840, "Elm Cafe", 51.55, -0.05)
        show()
        waitFor("Drive to North Studio")
        // 20 minutes measured plus the 10 minute buffer.
        waitFor("20 min · ${leave(690)}")
        waitFor("Drive to Elm Cafe")
        waitFor("20 min · ${leave(810)}")
        waitFor("2 journeys today")
        gone("est.")
    }

    @Test
    fun `zz debug`() = runBlocking {
        home()
        studio()
        repo.measureTravel(today)
        println("DBG routed=$routed " + repo.observePlaces().first() + db.taskBlockDao().getTasksForDate(today).first())
        Unit
    }

    @Test
    fun `tapping a journey asks for directions`() {
        home()
        studio()
        show()
        tap("Drive to North Studio")
        val request = planner.chrome.value.navigate
        assertNotNull(request)
        assertEquals("North Studio", request!!.name)
        assertEquals(Tab.MAP, planner.chrome.value.tab)
    }

    @Test
    fun `a place that cannot be found asks to check the travel time`() {
        home()
        block("Dentist", 720, "Somewhere vague")
        show()
        waitFor("Check travel time")
        gone("leave ")
        tap("Drive to Somewhere vague")
        assertEquals("Dentist", planner.chrome.value.editingTask?.title)
    }

    @Test
    fun `without Home the row says so and opens the travel sheet`() {
        studio()
        show()
        waitFor("Set Home to get travel time")
        tap("Set Home to get travel time")
        waitFor("What's missing")
        waitFor("Location access")
        tap("Allow location")
        assertEquals(1, locationAsked)
    }

    @Test
    fun `an old stored time is marked as an estimate`() {
        routeSeconds = null
        home()
        studio { it.copy(travelTimeMinutes = 15) }
        show()
        waitFor("15 min · ${leave(695)} · est.")
    }

    @Test
    fun `a typed time is kept and labelled`() {
        home()
        studio { it.copy(travelTimeMinutes = 35, travelSource = "USER") }
        show()
        waitFor("35 min · ${leave(675)} · your time")
        assertEquals(0, routed)
    }

    @Test
    fun `transit is never shown as a drive`() {
        home()
        studio { it.copy(travelMode = "TRANSIT", travelTimeMinutes = 40, travelSource = "USER") }
        show()
        waitFor("Transit to North Studio")
        waitFor("40 min · ${leave(670)}")
        gone("Drive to")
        assertEquals(0, routed)
    }

    @Test
    fun `a journey that does not fit says how short it is`() {
        home()
        block("Standup", 660)
        studio(725)
        show()
        waitFor("Doesn't fit: 25 min short")
    }

    @Test
    fun `switched off means no journeys and no routing`() {
        settings { it.copy(autoTravelEnabled = false) }
        home()
        studio()
        show()
        waitFor("Design review")
        waitFor("Off")
        gone("Drive to")
        assertEquals(0, routed)
    }

    @Test
    fun `the travel entry is there on an empty day and its switch turns travel off`() {
        home()
        show()
        waitFor("Add a place to a block to see journeys")
        tap("Travel")
        waitFor("Automatic travel")
        waitFor("18 Willow Lane")
        tap("Automatic travel")
        until { planner.settings.value?.autoTravelEnabled == false }
        waitFor("Off")
    }

    @Test
    fun `current location can be saved as Home from the sheet`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        fix = Fix(LatLng(51.6, -0.2), System.currentTimeMillis(), 10f)
        studio()
        show()
        tap("Travel")
        tap("Use current location")
        until { runBlocking { repo.observePlaces().first() }.any { it.name == "Home" && it.latitude == 51.6 } }
        waitFor("Change")
        gone("Location access")
    }

    @Test
    fun `privacy masking hides imported titles and places in the rows`() {
        settings { it.copy(privacyMaskingEnabled = true) }
        home()
        block("Secret scan", 720, "Private Clinic", 51.52, -0.09) { it.copy(calendarSubscriptionId = 5, calendarSource = "ICS_IMPORT") }
        show()
        waitFor("Drive to Busy")
        gone("Secret scan")
        gone("Private Clinic")
    }

    @Test
    fun `yesterday's late block shows until when it runs`() {
        runBlocking {
            repo.insertTask(TaskBlockEntity(title = "Night shift", dateString = Dates.offset(-1), startTimeMinutes = 1380, durationMinutes = 120))
        }
        show()
        waitFor("Until ${Dates.formatTime(60)} · Night shift")
    }

    @Test
    fun `mark done and Add work on today whatever date the calendar is on`() {
        val id = block("Write report", 720)
        show()
        waitFor("Write report")
        compose.onAllNodesWithContentDescription("Mark done")[0].tap()
        until { planner.tasks.value.firstOrNull { it.id == id }?.isCompleted == true }
        planner.selectDate(Dates.offset(3))
        tap("Add")
        assertEquals(today, planner.chrome.value.editingTask?.dateString)
    }

    // --- Timeline order ---

    private fun item(id: Long, start: Int, length: Int = 60) =
        TaskBlockEntity(id = id, title = "b$id", dateString = today, startTimeMinutes = start, durationMinutes = length)

    private fun leg(id: Long, arrive: Int, leave: Int?) = TravelLeg(
        id, "b$id", "Home", "There", "DRIVING", arrive, leave?.let { arrive - it - 10 }, leave,
        leave?.let { TravelSource.MEASURED }
    )

    private fun describe(items: List<TimelineItem>) = items.map {
        when (it) {
            is TimelineItem.Block -> "block ${it.task.id}"
            is TimelineItem.Travel -> "travel ${it.leg.targetTaskId}"
            is TimelineItem.Free -> "free ${it.start} ${it.minutes}"
            is TimelineItem.Now -> "now"
        }
    }

    @Test
    fun `free time ends when you have to leave`() {
        val items = timelineItems(listOf(item(2, 720), item(1, 480)), listOf(leg(2, 720, 690)), 420, 1320, 600)
        assertEquals(listOf("free 420 60", "block 1", "now", "free 540 150", "travel 2", "block 2"), describe(items))
    }

    @Test
    fun `no free gap when leaving is before the last block ends`() {
        val items = timelineItems(listOf(item(1, 480, 180), item(2, 690)), listOf(leg(2, 690, 650)), 480, 1320, null)
        assertEquals(listOf("block 1", "travel 2", "block 2"), describe(items))
    }

    @Test
    fun `now sits between a journey and its block while on the way, and only once`() {
        val items = timelineItems(listOf(item(1, 720), item(2, 900)), listOf(leg(1, 720, 690)), null, 1320, 700)
        assertEquals(listOf("travel 1", "now", "block 1", "block 2"), describe(items))
    }

    @Test
    fun `an unknown journey leaves the gap up to the block`() {
        val items = timelineItems(listOf(item(1, 720)), listOf(leg(1, 720, null)), 600, 1320, 1000)
        assertEquals(listOf("free 600 120", "travel 1", "block 1", "now"), describe(items))
    }

    @Test
    fun `the travel line says what is missing`() {
        assertEquals("Off", travelSummary(false, false, false, emptyList(), false))
        assertEquals("Allow location or set Home", travelSummary(true, false, false, emptyList(), true))
        assertEquals("Set Home", travelSummary(true, true, false, emptyList(), true))
        assertEquals("1 journey today", travelSummary(true, false, true, listOf(leg(1, 720, 690)), true))
    }
}
