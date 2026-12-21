package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.data.repository.TravelServices
import com.example.domain.time.Dates
import com.example.ui.screens.TaskEditorSheet
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The block editor: what it shows about travel and exactly what it saves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class TaskEditorTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel
    private var id = 0L

    @Before
    fun setUp() = runBlocking {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PlannerRepository(db, app, TravelServices(route = { _, _, _, _ -> null }, geocode = { null }, position = { null }))
        // Off, so nothing is measured behind the editor's back and the saved row is exactly its own.
        repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, autoTravelEnabled = false))
    }

    private val studio = TaskBlockEntity(
        title = "Design review", dateString = "2027-06-16", startTimeMinutes = 12 * 60, durationMinutes = 60,
        location = "North Studio", latitude = 51.55, longitude = -0.1, travelTimeMinutes = 20,
        travelSource = "MEASURED", originLocation = "Home", distanceKm = 8.0
    )

    private fun open(task: TaskBlockEntity) {
        id = runBlocking { repo.insertTask(task) }
        planner = PlannerViewModel(app, repo)
        planner.editTask(task.copy(id = id))
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    val chrome by planner.chrome.collectAsState()
                    chrome.editingTask?.let { TaskEditorSheet(planner, it) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun shows(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun field(value: String): SemanticsNodeInteraction = compose.onNode(hasSetTextAction() and hasText(value))

    private fun tap(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun row(): TaskBlockEntity? = runBlocking { repo.getAllTasks().first().firstOrNull { it.id == id } }

    private fun pump(until: () -> Boolean) {
        repeat(300) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (until()) return
            Thread.sleep(10)
        }
        throw AssertionError("Timed out")
    }

    private fun save(): TaskBlockEntity {
        compose.onNodeWithText("Save").performClick()
        pump { planner.chrome.value.editingTask == null }
        return row()!!
    }

    @Test
    fun aBacklogBlockStaysInTheBacklog() {
        open(studio.copy(isBacklog = true, location = "", latitude = null, longitude = null, travelTimeMinutes = 0, travelSource = ""))
        assert(shows("Keep in Backlog"))
        compose.onNodeWithContentDescription("Move to backlog").assertDoesNotExist()
        assertEquals(true, save().isBacklog)
    }

    @Test
    fun aBacklogBlockCanBePutOnTheSchedule() {
        open(studio.copy(isBacklog = true))
        tap("Keep in Backlog")
        assertEquals(false, save().isBacklog)
    }

    @Test
    fun aMeasuredTimeIsShownWithItsLeaveTimeAndKept() {
        open(studio)
        assert(shows("20 min · measured"))
        assert(shows("Leave ${Dates.formatTime(11 * 60 + 30)}"))
        val saved = save()
        assertEquals(20, saved.travelTimeMinutes)
        assertEquals("MEASURED", saved.travelSource)
        assertEquals("Home", saved.originLocation)
        assertEquals(8.0, saved.distanceKm!!, 0.0)
    }

    @Test
    fun changingTheModeDropsAMeasuredTime() {
        open(studio)
        tap("Walk")
        assert(shows("Not measured yet"))
        val saved = save()
        assertEquals("WALKING", saved.travelMode)
        assertEquals(0, saved.travelTimeMinutes)
        assertEquals("", saved.travelSource)
    }

    @Test
    fun transitRoundTripsAndIsOnlyTyped() {
        open(studio.copy(travelMode = "TRANSIT", travelTimeMinutes = 35, travelSource = "USER"))
        assert(shows("35 min · your time"))
        assert(shows("Transit can't be looked up: type it"))
        assert(!shows("Measure instead"))
        val saved = save()
        assertEquals("TRANSIT", saved.travelMode)
        assertEquals(35, saved.travelTimeMinutes)
        assertEquals("USER", saved.travelSource)
    }

    @Test
    fun choosingTransitAndTypingATimeSavesBoth() {
        open(studio)
        tap("Transit")
        assert(shows("Not measured yet"))
        typeTravel("42")
        assert(shows("42 min · your time"))
        val saved = save()
        assertEquals("TRANSIT", saved.travelMode)
        assertEquals(42, saved.travelTimeMinutes)
        assertEquals("USER", saved.travelSource)
    }

    @Test
    fun aTypedTimeIsSavedAsTheUsersOwn() {
        open(studio)
        typeTravel("45")
        assert(shows("45 min · your time"))
        assert(shows("Leave ${Dates.formatTime(12 * 60 - 45 - 10)}"))
        val saved = save()
        assertEquals(45, saved.travelTimeMinutes)
        assertEquals("USER", saved.travelSource)
    }

    @Test
    fun measureInsteadForgetsTheTypedTime() {
        open(studio.copy(travelSource = "USER"))
        tap("Measure instead")
        assert(shows("Not measured yet"))
        val saved = save()
        assertEquals(0, saved.travelTimeMinutes)
        assertEquals("", saved.travelSource)
    }

    @Test
    fun aPlaceThatWasOnlyTypedIsSaved() {
        open(studio)
        // Hold the clock so the search-as-you-type request never starts: tests stay off the network.
        compose.mainClock.autoAdvance = false
        field("North Studio").performTextClearance()
        compose.mainClock.advanceTimeByFrame()
        locationField().performTextInput("Grandma's house")
        compose.mainClock.advanceTimeByFrame()
        val saved = save()
        assertEquals("Grandma's house", saved.location)
        assertNull(saved.latitude)
        assertNull(saved.longitude)
        assertNull(saved.formattedAddress)
        assertEquals(0, saved.travelTimeMinutes)
        assertEquals("", saved.travelSource)
    }

    @Test
    fun clearingThePlaceClearsTheJourney() {
        open(studio.copy(travelSource = "USER"))
        field("North Studio").performTextClearance()
        compose.waitForIdle()
        assert(!shows("Travel time"))
        val saved = save()
        assertEquals("", saved.location)
        assertEquals(0, saved.travelTimeMinutes)
        assertEquals("", saved.originLocation)
    }

    @Test
    fun deleteRemovesTheBlock() {
        open(studio)
        compose.onNodeWithContentDescription("Delete block").performClick()
        pump { row() == null }
    }

    @Test
    fun moveToBacklogMovesIt() {
        open(studio)
        compose.onNodeWithContentDescription("Move to backlog").performClick()
        pump { row()?.isBacklog == true }
        assertNull(planner.chrome.value.editingTask)
    }

    /** Text fields in sheet order: title, location, then the travel time once there is a place. */
    private fun textField(index: Int) = compose.onAllNodes(hasSetTextAction())[index]

    private fun locationField() = textField(1)

    private fun typeTravel(minutes: String) {
        textField(2).performScrollTo().performTextInput(minutes)
        compose.waitForIdle()
    }
}
