package com.example

import android.app.Application
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.repository.PlannerRepository
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.onboarding.clampWorkToDay
import com.example.ui.screens.onboarding.clockSpan
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Clicks through the real onboarding and reads back what it saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xhdpi")
class OnboardingFlowTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var repo: PlannerRepository
    private val asked = mutableListOf<String>()

    @Before
    fun reset() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        runBlocking(Dispatchers.IO) { db.clearAllTables() }
        repo = PlannerRepository(db, app, offlineTravel())
    }

    private fun start() {
        val planner = PlannerViewModel(ApplicationProvider.getApplicationContext(), repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(
                    LocalPermissions provides Permissions({ asked += "notifications" }, {}, { asked += "location" }, {})
                ) { OnboardingScreen(planner) }
            }
        }
    }

    private fun next() {
        noOldLabel()
        compose.onNodeWithText("Continue").performClick()
        compose.waitForIdle()
    }

    private fun noOldLabel() =
        compose.onAllNodesWithText("Working hours", substring = true, ignoreCase = true).assertCountEquals(0)

    /** The [index]th stepper button on the page, tapped [times] times. */
    private fun tap(button: String, index: Int, times: Int = 1) = repeat(times) {
        compose.onAllNodesWithContentDescription(button)[index].performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun finish(): AppSettingsEntity {
        noOldLabel()
        compose.onNodeWithText("Start using Timely").performClick()
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            runBlocking { repo.getSettingsOnce() }.onboardingCompleted
        }
        return runBlocking { repo.getSettingsOnce() }
    }

    @Test
    fun `saves the day, the work hours and the work days`() {
        start()
        next()
        compose.onNodeWithText("Your day").assertExists()
        tap("Decrease", 0, 2) // 7:00 to 6:30
        next()
        compose.onNodeWithText("Your work hours").assertExists()
        tap("Increase", 0) // work starts 9:15
        tap("Decrease", 1) // work ends 16:45
        compose.onNodeWithText("Fri").performScrollTo().performClick()
        next()
        next()
        val s = finish()
        assertEquals(390, s.dayStartMinutes)
        assertEquals(1320, s.dayEndMinutes)
        assertEquals(555, s.workStartMinutes)
        assertEquals(1005, s.workEndMinutes)
        assertEquals("1,2,3,4", s.workDays)
        assertEquals(10, s.leaveBufferMinutes)
    }

    @Test
    fun `untouched flow keeps the defaults, and Back keeps the choices`() {
        start()
        next()
        next()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Your day").assertExists()
        next()
        next()
        next()
        val s = finish()
        assertEquals(listOf(420, 1320, 540, 1020), listOf(s.dayStartMinutes, s.dayEndMinutes, s.workStartMinutes, s.workEndMinutes))
        assertEquals("1,2,3,4,5", s.workDays)
    }

    @Test
    fun `no set hours saves no work days`() {
        start()
        next()
        next()
        compose.onNodeWithText("I don't work set hours").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Work starts").assertDoesNotExist()
        compose.onNodeWithText("Mon").assertDoesNotExist()
        // Turning it off again brings Monday to Friday back.
        compose.onNodeWithText("I don't work set hours").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Mon").assertIsSelected()
        compose.onNodeWithText("Sat").assertIsNotSelected()
        // So does deselecting every day, the other way round.
        for (day in listOf("Mon", "Tue", "Wed", "Thu", "Fri")) {
            compose.onNodeWithText(day).performScrollTo().performClick()
            compose.waitForIdle()
        }
        compose.onNodeWithText("Work starts").assertDoesNotExist()
        next()
        next()
        assertEquals("", finish().workDays)
    }

    @Test
    fun `a day that runs past midnight can be chosen`() {
        start()
        next()
        tap("Increase", 1, 12) // ends 22:00 -> 1:00
        compose.onNodeWithText("Your day ends after midnight.").assertExists()
        next()
        next()
        next()
        val s = finish()
        assertEquals(420, s.dayStartMinutes)
        assertEquals(60, s.dayEndMinutes)
        assertEquals(540 to 1020, s.workStartMinutes to s.workEndMinutes)
    }

    @Test
    fun `the end of the day skips over its start`() {
        start()
        next()
        tap("Decrease", 1, 60) // 22:00 down to 7:00, which is taken
        compose.onNodeWithText("Your day ends after midnight.").assertExists()
        next()
        next()
        next()
        val s = finish()
        assertNotEquals(s.dayStartMinutes, s.dayEndMinutes)
        assertEquals(405, s.dayEndMinutes)
    }

    @Test
    fun `a short day pulls the work hours inside it`() {
        start()
        next()
        tap("Increase", 0, 12) // starts 10:00
        tap("Decrease", 1, 24) // ends 16:00
        next()
        next()
        next()
        val s = finish()
        assertEquals(600 to 960, s.workStartMinutes to s.workEndMinutes)
    }

    @Test
    fun `permission buttons ask, then offer settings`() {
        start()
        next()
        next()
        next()
        for (title in listOf("Notifications", "Location")) {
            compose.onNodeWithContentDescription("Allow $title").performScrollTo().performClick()
            compose.waitForIdle()
        }
        assertEquals(listOf("notifications", "location"), asked)
        compose.onNodeWithContentDescription("Location requested. Open settings").performScrollTo().performClick()
        assertEquals(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            shadowOf(compose.activity).nextStartedActivity.action
        )
    }

    @Test
    fun `work hours are clamped into the day`() {
        assertEquals(540 to 1020, clampWorkToDay(420, 1320, 540, 1020))
        assertEquals(600 to 960, clampWorkToDay(600, 960, 540, 1020))
        // Wholly before or after the day: moved to the nearer edge with its length.
        assertEquals(720 to 960, clampWorkToDay(720, 1320, 360, 600))
        assertEquals(360 to 600, clampWorkToDay(120, 600, 660, 900))
        // Night shift inside a night day.
        assertEquals(1320 to 360, clampWorkToDay(960, 600, 1320, 360))
        // Night shift against a normal day ends up at its evening edge.
        assertEquals(840 to 1320, clampWorkToDay(420, 1320, 1320, 360))
        // Whatever goes in, the result lies inside the day and is not empty.
        val times = 0 until 1440 step 45
        for (ds in times) for (de in times) if (ds != de) for (ws in times) for (we in times) {
            val (from, to) = clampWorkToDay(ds, de, ws, we)
            val day = clockSpan(ds, de)
            val at = clockSpan(ds, from)
            assertNotEquals(from, to)
            assertTrue("$ds-$de $ws-$we gave $from-$to", at < day && at + clockSpan(from, to) <= day)
        }
    }
}
