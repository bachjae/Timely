package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.ResolvedLocation
import com.example.data.repository.PlannerRepository
import com.example.domain.ai.AiParsers
import com.example.domain.ai.SmartAddProposal
import com.example.domain.reminders.QuickAddType
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.screens.QuickAddComposer
import com.example.ui.screens.quickAddEventStart
import com.example.ui.theme.TimelyColors
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class QuickAddComposerTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel
    private val asked = mutableListOf<String>()

    @Before fun setUp() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = PlannerRepository(db, app, offlineTravel())
        planner = PlannerViewModel(app, repo)
        planner.geocode = { asked += it; null }
        planner.smartReady = { false }
    }


    private fun show() {
        compose.setContent {
            TimelyTheme {
                Box(Modifier.fillMaxWidth().background(TimelyColors.Canvas).padding(16.dp)) { QuickAddComposer(planner) }
            }
        }
    }

    private fun tasks() = runBlocking { repo.getAllTasks().first() }
    private fun reminders() = runBlocking { repo.observeReminders().first() }

    private fun await(what: () -> Boolean) = compose.waitUntil(5_000) { shadowOf(Looper.getMainLooper()).idle(); what() }

    private fun type(text: String) = compose.onNodeWithTag("quickadd-field").performTextInput(text)
    private fun tapType() = compose.onNodeWithTag("quickadd-type").performScrollTo().performClick()
    private fun add() = compose.onNodeWithContentDescription("Add").performClick()

    private fun undo() {
        await { planner.chrome.value.toast?.undo != null }
        planner.chrome.value.toast!!.undo!!.invoke()
    }

    @Test fun `reminder line changed to task saves a backlog block, and undo removes it`() {
        show()
        type("buy milk")
        compose.onNodeWithText("Reminder").assertIsDisplayed()
        tapType()
        compose.onNodeWithText("Task").assertIsDisplayed()
        add()
        await { tasks().size == 1 }
        val t = tasks().single()
        assertEquals("buy milk", t.title)
        assertTrue(t.isBacklog)
        assertFalse(t.isPinned)
        assertEquals(Dates.today(), t.dateString)
        assertEquals(60, t.durationMinutes)
        assertEquals("Essential", t.category)
        assertEquals("LOW_SHALLOW", t.energyLevel)
        assertTrue(reminders().isEmpty())
        await { planner.chrome.value.toast != null }
        assertEquals("Task added to backlog", planner.chrome.value.toast!!.message)
        undo()
        await { tasks().isEmpty() }
    }

    @Test fun `task line changed to event saves a pinned block at the time the chip showed`() {
        show()
        type("write report tomorrow for 2 hours")
        compose.onNodeWithText("Task").assertIsDisplayed()
        compose.onNodeWithText("2 h").assertExists()
        tapType()
        compose.onNodeWithText("Event").assertIsDisplayed()
        val tomorrow = LocalDate.now().plusDays(1)
        compose.onNodeWithText("Tomorrow ${Dates.formatTime(java.time.LocalTime.of(9, 0))}").assertExists()
        add()
        await { tasks().size == 1 }
        val t = tasks().single()
        assertTrue(t.isPinned)
        assertFalse(t.isBacklog)
        assertEquals(Dates.format(tomorrow), t.dateString)
        assertEquals(540, t.startTimeMinutes)
        assertEquals(120, t.durationMinutes)
        assertEquals("Deep Work", t.category)
        assertEquals("HIGH_DEEP", t.energyLevel)
        await { planner.chrome.value.toast != null }
        assertTrue(planner.chrome.value.toast!!.message.startsWith("Event added Tomorrow"))
        undo()
        await { tasks().isEmpty() }
    }

    @Test fun `event line changed to reminder saves a reminder, and undo removes it`() {
        show()
        type("dentist tomorrow 3pm")
        compose.onNodeWithText("Event").assertIsDisplayed()
        tapType()
        compose.onNodeWithText("Reminder").assertIsDisplayed()
        add()
        await { reminders().size == 1 }
        val r = reminders().single()
        val due = LocalDate.now().plusDays(1).atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(due, r.dueAtMillis)
        assertEquals("dentist", r.title)
        assertTrue(tasks().isEmpty())
        undo()
        await { reminders().isEmpty() }
    }

    @Test fun `an event saved as understood keeps its saved place coordinates without a search`() {
        runBlocking { repo.savePlace(SavedPlaceEntity(name = "North Studio", address = "North Studio, 1 High St, Leeds", latitude = 53.8, longitude = -1.5)) }
        show()
        type("meeting at north studio tomorrow 2pm")
        await { compose.waitForIdle(); planner.places.value.isNotEmpty() }
        add()
        await { tasks().size == 1 }
        val t = tasks().single()
        assertEquals("North Studio", t.location)
        assertEquals(53.8, t.latitude!!, 0.0001)
        assertEquals("North Studio, 1 High St, Leeds", t.formattedAddress)
        assertTrue(asked.isEmpty())
    }

    @Test fun `unknown place offline saves at once with no coordinates`() {
        planner.quickAdd("meeting at Blue Bottle tomorrow 2pm")
        await { tasks().size == 1 && asked.isNotEmpty() }
        val t = tasks().single()
        assertEquals("Blue Bottle", t.location)
        assertNull(t.latitude)
        assertNull(t.longitude)
    }

    @Test fun `undo does not wait for a slow place search`() {
        val answer = CompletableDeferred<ResolvedLocation?>()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val hanging = com.example.data.repository.TravelServices(
            route = { _, _, _, _ -> null },
            geocode = { asked += it; answer.await() },
            position = { null }
        )
        planner = PlannerViewModel(app, PlannerRepository(db, app, hanging))
        planner.geocode = { null }
        planner.smartReady = { false }
        planner.quickAdd("meeting at Blue Bottle tomorrow 2pm")
        await { asked.isNotEmpty() }
        try {
            undo()
            await { tasks().isEmpty() }
        } finally {
            answer.complete(null) // measuring holds a lock the other tests share
        }
    }

    @Test fun `a place found later updates the block but an undone block is not brought back`() {
        val answer = CompletableDeferred<ResolvedLocation?>()
        planner.geocode = { answer.await() }
        val found = ResolvedLocation("Blue Bottle", "Blue Bottle, Main St, Leeds", 1.0, 2.0)
        planner.quickAdd("meeting at Blue Bottle tomorrow 2pm")
        await { tasks().size == 1 }
        assertNull(tasks().single().latitude)
        undo()
        await { tasks().isEmpty() }
        answer.complete(found)
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(200)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(tasks().isEmpty())

        planner.geocode = { found }
        planner.quickAdd("meeting at Blue Bottle tomorrow 2pm")
        await { tasks().singleOrNull()?.latitude == 1.0 }
        assertEquals("Blue Bottle", tasks().single().location)
    }

    @Test fun `arriving home uses the saved place and monthly keeps its anchor day`() {
        runBlocking { repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow Lane", latitude = 51.5, longitude = -0.1)) }
        planner.quickAdd("water the plants when I get home")
        await { reminders().size == 1 }
        val home = reminders().single()
        assertEquals(ReminderEntity.TRIGGER_ARRIVE, home.placeTrigger)
        assertEquals(51.5, home.placeLatitude!!, 0.0001)
        planner.quickAdd("pay rent every month")
        await { reminders().size == 2 }
        val rent = reminders().first { it.repeatRule == Repeat.MONTHLY }
        assertEquals(LocalDate.now().dayOfMonth.toString(), rent.repeatDetail)
    }

    @Test fun `without a saved home the place is kept and nothing is searched`() {
        planner.quickAdd("water the plants when I get home")
        await { reminders().size == 1 }
        val r = reminders().single()
        assertEquals("Home", r.placeName)
        assertEquals(ReminderEntity.TRIGGER_NONE, r.placeTrigger)
        assertNull(r.placeLatitude)
        assertTrue(asked.isEmpty())
        await { planner.chrome.value.toast != null }
        assertTrue(planner.chrome.value.toast!!.message.contains("No map location for Home"))
    }

    @Test fun `model fills gaps but the picked type and the typed date win`() {
        planner.smartReady = { true }
        val input = "sort the garage friday"
        planner.smartRead = { AiParsers.parseSmartAdd("""{"kind":"event","date":"2030-01-01","time":"10:00","duration":90}""", it, LocalDateTime.now()) }
        planner.quickAdd(input, QuickAddType.TASK)
        await { tasks().size == 1 }
        val t = tasks().single()
        assertTrue(t.isBacklog)
        assertEquals(90, t.durationMinutes)
        val friday = LocalDate.now().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.FRIDAY))
        assertEquals(Dates.format(friday), t.dateString)
        assertFalse(planner.chrome.value.aiBusy)
    }

    @Test fun `a slow or broken model falls back to the rules`() {
        planner.smartReady = { true }
        planner.smartRead = { throw IllegalStateException("engine") }
        planner.quickAdd("buy milk")
        await { reminders().size == 1 }
        assertEquals("buy milk", reminders().single().title)
        assertFalse(planner.chrome.value.aiBusy)

        planner.smartRead = { CompletableDeferred<SmartAddProposal?>().await() }
        planner.quickAdd("buy bread")
        await { planner.chrome.value.aiBusy }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(9))
        await { reminders().size == 2 }
        assertFalse(planner.chrome.value.aiBusy)
    }

    // Wednesday 16 December 2026, 10:30.
    private val now = LocalDateTime.of(2026, 12, 16, 10, 30)

    @Test fun `parseSmartAdd keeps the typed date over the model's`() {
        val p = AiParsers.parseSmartAdd("""{"kind":"reminder","date":"2027-03-03","time":"09:00"}""", "call mum tomorrow 6pm", now)!!
        assertEquals(LocalDateTime.of(2026, 12, 17, 18, 0), p.dueAt)
        assertEquals(QuickAddType.REMINDER, p.type)
    }

    @Test fun `parseSmartAdd gives null for broken output`() {
        assertNull(AiParsers.parseSmartAdd("I cannot help with that", "buy milk", now))
        assertNull(AiParsers.parseSmartAdd("{broken", "buy milk", now))
    }

    @Test fun `parseSmartAdd adds a model place and takes it out of the title`() {
        val p = AiParsers.parseSmartAdd("""{"kind":"reminder","place":"costco"}""", "buy batteries costco", now)!!
        assertNotNull(p.place)
        assertEquals("buy batteries", p.title)
    }

    @Test fun `an event with no time starts next hour today, else nine`() {
        assertEquals(LocalDateTime.of(2026, 12, 16, 11, 0), quickAddEventStart(null, false, now))
        assertEquals(LocalDateTime.of(2026, 12, 18, 9, 0), quickAddEventStart(LocalDateTime.of(2026, 12, 18, 0, 0), true, now))
        assertEquals(LocalDateTime.of(2026, 12, 17, 9, 0), quickAddEventStart(null, false, now.withHour(23)))
    }

    @Test fun `screenshot of a task being typed`() {
        show()
        type("write the report for 2 hours friday urgent")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/c2_composer_task.png")
    }

    @Test fun `screenshot of an event with a place being typed`() {
        show()
        type("lunch with Sam at Blue Bottle tomorrow 1pm")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/c2_composer_event_place.png")
        // The row scrolls: the rest of what was understood is one swipe away.
        compose.onNodeWithText("Relationship").performScrollTo()
        compose.onNodeWithText("Blue Bottle").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/screenshots/c2_composer_event_place_scrolled.png")
    }
}
