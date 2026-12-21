package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.data.repository.TravelServices
import com.example.domain.engine.FocusAudioSynthesizer
import com.example.domain.time.Dates
import com.example.ui.screens.FocusScreen
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.FocusMode
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class FocusTimerTest {

    @get:Rule
    val compose = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var focus: FocusViewModel
    private var clock = 1_000_000L

    @Before
    fun setUp() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PlannerRepository(db, app, TravelServices(route = { _, _, _, _ -> null }, geocode = { null }, position = { null }))
        focus = FocusViewModel(repo) { clock }
    }

    @After
    fun tearDown() {
        focus.reset()
        FocusAudioSynthesizer.stopSound()
    }

    private val state get() = focus.state.value

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Moves the wall clock on and returns to the app, as after time in the background. */
    private fun pass(seconds: Int) {
        clock += seconds * 1000L
        focus.onResume()
        idle()
    }

    private fun block(title: String): TaskBlockEntity = runBlocking {
        val t = TaskBlockEntity(title = title, dateString = Dates.today(), startTimeMinutes = 600, durationMinutes = 60)
        t.copy(id = db.taskBlockDao().insertTask(t))
    }

    private fun minutes(task: TaskBlockEntity) = runBlocking { db.taskBlockDao().getTaskById(task.id)?.actualMinutesSpent }

    private fun awaitMinutes(task: TaskBlockEntity, expected: Int) {
        repeat(300) {
            idle()
            if (minutes(task) == expected) return
            Thread.sleep(10)
        }
        assertEquals(expected, minutes(task))
    }

    @Test
    fun startPauseResumeAndReset() {
        focus.start()
        pass(60)
        assertEquals(24 * 60, state.remainingSeconds)
        focus.start() // ignored while running: the deadline must not move
        pass(60)
        assertEquals(23 * 60, state.remainingSeconds)

        clock += 30_000 // pause reads the clock, not the last tick
        focus.pause()
        assertEquals(23 * 60 - 30, state.remainingSeconds)
        assertFalse(state.running)
        assertTrue(state.started)

        pass(600) // paused time doesn't count
        focus.start()
        pass(30)
        assertEquals(22 * 60, state.remainingSeconds)

        focus.reset()
        assertEquals(25 * 60, state.remainingSeconds)
        assertFalse(state.started)
    }

    @Test
    fun finishingInTheBackgroundLogsTheMinutesOnce() {
        val task = block("Write")
        focus.link(task)
        focus.start()
        pass(3600)
        assertTrue(state.finished)
        assertEquals(1, state.completedIntervals)
        awaitMinutes(task, 25)
        focus.end() // already over: nothing more to log
        focus.pause()
        pass(60)
        awaitMinutes(task, 25)
    }

    @Test
    fun pausingAfterTheDeadlineFinishes() {
        val task = block("Write")
        focus.link(task)
        focus.start()
        clock += 26 * 60_000
        focus.pause()
        assertTrue(state.finished)
        assertFalse(state.running)
        awaitMinutes(task, 25)
    }

    @Test
    fun endingEarlyLogsTimeSpent() {
        val task = block("Write")
        focus.link(task)
        focus.start()
        clock += 7 * 60_000 + 20_000
        focus.end()
        assertFalse(state.started)
        awaitMinutes(task, 7)
    }

    @Test
    fun switchingTaskMidSessionKeepsElapsedTimeWithTheOldOne() {
        val first = block("First")
        val second = block("Second")
        focus.link(first)
        focus.start()
        pass(10 * 60)
        focus.link(second)
        focus.setDuration(50) // "Focus on this" also sets a length; ignored mid-session
        assertEquals(25, state.durationMinutes)
        awaitMinutes(first, 10)
        pass(15 * 60)
        assertTrue(state.finished)
        awaitMinutes(second, 15)
        awaitMinutes(first, 10)
    }

    @Test
    fun deletedLinkedTaskDoesNotCrashOrComeBack() {
        val task = block("Gone")
        focus.link(task)
        focus.start()
        runBlocking { db.taskBlockDao().deleteTask(task) }
        pass(25 * 60)
        repeat(20) { idle(); Thread.sleep(5) }
        assertTrue(state.finished)
        assertNull(minutes(task))
    }

    @Test
    fun breaksReturnToFocusAndTheFourthIsLong() {
        focus.setDuration(50)
        for (i in 1..4) {
            focus.start()
            pass(50 * 60)
            assertEquals(i, state.completedIntervals)
            focus.startBreak()
            assertEquals(if (i == 4) FocusMode.LONG_BREAK else FocusMode.SHORT_BREAK, state.mode)
            assertTrue(state.running)
            pass(state.totalSeconds)
            assertEquals(FocusMode.FOCUS, state.mode)
            assertEquals(50, state.durationMinutes)
            assertEquals(50 * 60, state.remainingSeconds)
            assertFalse(state.finished)
            assertFalse(state.started)
        }
        assertEquals(4, state.completedIntervals)
    }

    @Test
    fun soundTogglesWithoutCrashing() {
        focus.setSound(FocusAudioSynthesizer.SoundType.PINK_NOISE)
        focus.start()
        idle()
        focus.setSound(FocusAudioSynthesizer.SoundType.CLOCK_PULSE)
        focus.pause()
        focus.start()
        focus.setSound(null)
        focus.reset()
        assertFalse(FocusAudioSynthesizer.isCurrentlyPlaying())
    }

    @Test
    fun screenClicksDriveTheTimer() {
        val task = block("Draft report")
        val planner = PlannerViewModel(app, repo)
        compose.setContent {
            TimelyTheme {
                CompositionLocalProvider(LocalPermissions provides Permissions({}, {}, {}, {})) {
                    FocusScreen(planner, focus)
                }
            }
        }
        compose.onNodeWithText("Pick a task").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Draft report")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Draft report").performClick()
        compose.onNodeWithText("15 min").performClick()
        compose.onNodeWithText("Start focus").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(state.running)
        assertEquals(task.id, state.linkedTask?.id)
        assertEquals(15, state.durationMinutes)
        compose.onNodeWithText("Pause").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(state.running)
        compose.onNodeWithContentDescription("Reset").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(state.started)

        compose.onNodeWithText("Start focus").performScrollTo().performClick()
        compose.waitForIdle()
        clock += 15 * 60_000
        compose.runOnUiThread { focus.onResume() }
        compose.waitForIdle()
        compose.onNodeWithText("Start break").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(FocusMode.SHORT_BREAK, state.mode)
        clock += 5 * 60_000
        compose.runOnUiThread { focus.onResume() }
        compose.waitForIdle()
        compose.onNodeWithText("Start focus").performScrollTo().assertExists()
    }
}
