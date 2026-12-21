package com.example

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import com.example.domain.travel.TravelLeg
import com.example.domain.travel.TravelSource
import com.example.ui.screens.AutoSchedulePreviewSheet
import com.example.ui.screens.KickoffDialog
import com.example.ui.screens.Ritual
import com.example.ui.screens.WrapupDialog
import com.example.ui.screens.legLine
import com.example.ui.screens.ritualDate
import com.example.ui.screens.ritualDue
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.AutoSchedulePreview
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp")
class RitualsTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var locale: Locale
    private val today = Dates.today()

    @Before
    fun setUp() {
        locale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repo = PlannerRepository(db, app, offlineTravel())
        // The repository creates the settings row in the background; wait so it can't overwrite ours.
        runBlocking { while (db.appSettingsDao().getSettings() == null) kotlinx.coroutines.delay(5) }
        runBlocking {
            repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, dayStartMinutes = 0, dayEndMinutes = 1440))
        }
    }

    @After
    fun tearDown() {
        Locale.setDefault(locale)
        runBlocking { repo.seeding.join() }
        db.close()
    }

    private fun insert(title: String, completed: Boolean = false, source: String = "LOCAL", pinned: Boolean = false, minutes: Int = 60) =
        runBlocking {
            repo.insertTask(
                TaskBlockEntity(title = title, dateString = today, startTimeMinutes = 600, durationMinutes = minutes,
                    isCompleted = completed, calendarSource = source, isPinned = pinned)
            )
        }

    private fun blocks() = runBlocking { repo.getAllTasks().first().associateBy { it.title } }
    private fun ritual() = runBlocking { repo.getAllRituals().first().firstOrNull { it.dateString == today } }

    @Test
    fun `ritual times with a 6-30 to 10pm day and an overnight day`() {
        assertNull(ritualDue(390, 1320, 389))
        assertEquals(Ritual.KICKOFF, ritualDue(390, 1320, 390))
        assertEquals(Ritual.KICKOFF, ritualDue(390, 1320, 1319))
        assertEquals(Ritual.WRAPUP, ritualDue(390, 1320, 1320))
        // 2 PM to 2 AM
        assertEquals(Ritual.KICKOFF, ritualDue(840, 120, 900))
        assertEquals(Ritual.KICKOFF, ritualDue(840, 120, 60))
        assertEquals(Ritual.WRAPUP, ritualDue(840, 120, 300))
        val d = LocalDate.of(2026, 3, 10)
        assertEquals(d, ritualDate(390, 1320, 60, d))
        assertEquals(d, ritualDate(840, 120, 900, d))
        assertEquals(d.minusDays(1), ritualDate(840, 120, 300, d))
    }

    @Test
    fun `travel lines`() {
        val leg = TravelLeg(1, "Shoot", "Home", "North Studio, 4 High St, Leeds", "DRIVING", 570, 20, 550, TravelSource.MEASURED)
        assertEquals("Drive to North Studio, 20 min, leave 9:10\u202fAM", legLine(leg))
        assertEquals("Walk to North Studio, 20 min, leave 9:10\u202fAM, est.", legLine(leg.copy(travelMode = "WALKING", source = TravelSource.ESTIMATED)))
        assertEquals("Transit to North Studio, 20 min, leave 9:10\u202fAM", legLine(leg.copy(travelMode = "TRANSIT", source = TravelSource.USER)))
        assertEquals("Check travel time to North Studio", legLine(leg.copy(travelMinutes = null, leaveMinutes = null, source = null)))
        assertEquals("Check travel time to Shoot · No Home set",
            legLine(leg.copy(destinationName = "", travelMinutes = null, leaveMinutes = null, problem = "No Home set")))
    }

    @Test
    fun `kickoff saves the intention`() {
        insert("All day", source = "DEVICE", minutes = 1440)
        insert("Standup")
        val vm = PlannerViewModel(app, repo)
        vm.setKickoffOpen(true)
        compose.setContent { TimelyTheme { KickoffDialog(vm) } }
        compose.onNodeWithText("1 blocks · 1 h planned").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Ship it")
        compose.onNodeWithText("Start day").performClick()
        compose.waitUntil(5_000) { ritual()?.morningKickoffCompleted == true }
        assertEquals("Ship it", ritual()?.morningNotes)
    }

    @Test
    fun `wrap-up returns only the ticked local blocks to Backlog`() {
        insert("Finished", completed = true)
        insert("Unfinished", pinned = true)
        insert("Keep me")
        insert("Imported", source = "DEVICE")
        val vm = PlannerViewModel(app, repo)
        compose.setContent { TimelyTheme { WrapupDialog(vm) } }
        compose.onNodeWithText("Imported").assertDoesNotExist()
        compose.onNodeWithContentDescription("Keep me").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.waitUntil(5_000) { ritual()?.eveningWrapupCompleted == true && blocks().getValue("Unfinished").isBacklog }
        val after = blocks()
        assertEquals(false, after.getValue("Unfinished").isPinned)
        assertEquals(false, after.getValue("Keep me").isBacklog)
        assertEquals(false, after.getValue("Finished").isBacklog)
        assertEquals(false, after.getValue("Imported").isBacklog)
        assertEquals(25, ritual()?.productivityScore)
    }

    @Test
    fun `preview sheet lists journeys and what won't fit`() {
        val vm = PlannerViewModel(app, repo)
        val legs = listOf(
            TravelLeg(1, "Shoot", "Home", "North Studio", "DRIVING", 570, 20, 550, TravelSource.MEASURED),
            TravelLeg(2, "Lunch", "North Studio", "Cafe", "CYCLING", 720, null, null, null)
        )
        compose.setContent {
            TimelyTheme { AutoSchedulePreviewSheet(vm, AutoSchedulePreview(today, emptyList(), emptyList(), 2, legs = legs)) }
        }
        compose.onNodeWithText("2 won't fit").assertExists()
        compose.onNodeWithText("Drive to North Studio, 20 min, leave 9:10\u202fAM").assertExists()
        compose.onNodeWithText("Check travel time to Cafe").assertExists()
        compose.onNodeWithText("Nothing to move. Your day already fits.").assertDoesNotExist()
    }
}
