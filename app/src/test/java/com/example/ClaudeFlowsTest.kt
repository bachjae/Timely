package com.example

import android.app.Application
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.RETURN_TITLE
import com.example.domain.reminders.CategoryClassifier
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.components.Mood
import com.example.ui.viewmodel.PlannerViewModel
import com.example.widget.WidgetActionReceiver
import com.example.widget.WidgetRows
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** End-to-end flows through the real ViewModel, repository and Room database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeFlowsTest {
    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private lateinit var vm: PlannerViewModel
    private val tomorrow get() = LocalDate.now().plusDays(1)

    @Before fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        db = AppDatabase.getDatabase(app)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }
        repo = PlannerRepository(db, app)
        repo.saveSettings(AppSettingsEntity(onboardingCompleted = true))
        vm = PlannerViewModel(app, repo)
    }

    /** Pumps the main looper until [check] holds, or fails after a few seconds. */
    private fun <T> eventually(what: String, get: () -> T, check: (T) -> Boolean): T {
        val until = System.currentTimeMillis() + 8_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            val v = get()
            if (check(v)) return v
            if (System.currentTimeMillis() > until) throw AssertionError("Timed out: $what (last: $v)")
            Thread.sleep(20)
        }
    }

    /** Waits until the ViewModel finishes a save or delete and shows [message]. */
    private fun toast(message: String) = eventually("toast $message", { vm.chrome.value.toast }) { it?.message == message }!!

    private fun tasks() = runBlocking { db.taskBlockDao().getAllTasks().first() }
    private fun reminders() = runBlocking { repo.observeReminders().first() }

    /** What the quick-add bar hands over: the rule-based reading of the line. */
    private fun fallback(text: String): ReminderEntity {
        val p = com.example.domain.reminders.QuickAddParser.parse(text)
        return ReminderEntity(
            title = p.title.ifBlank { text }, isAllDay = p.isAllDay, repeatRule = p.repeatRule, repeatDetail = p.repeatDetail,
            dueAtMillis = p.dueAt?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        )
    }

    // ---- F4 quick add ---------------------------------------------------------------------

    @Test fun `quick add of a timed range opens an event editor with the right time and category`() {
        vm.quickAdd("gym tomorrow 7-8am", fallback("gym tomorrow 7-8am"))
        val block = eventually("editor opens", { vm.chrome.value.editingTask }) { it != null }!!
        assertEquals("gym", block.title.lowercase())
        assertEquals(Dates.format(tomorrow), block.dateString)
        assertEquals(7 * 60, block.startTimeMinutes)
        assertEquals(60, block.durationMinutes)
        assertEquals("Exercise", block.category)
    }

    @Test fun `quick add of a plain to-do saves a reminder, not an event`() {
        vm.quickAdd("call mom", fallback("call mom"))
        val saved = eventually("reminder saved", { reminders() }) { it.isNotEmpty() }
        assertEquals("call mom", saved.single().title.lowercase())
        assertNull(vm.chrome.value.editingTask)
        assertTrue(tasks().isEmpty())
    }

    @Test fun `repeating line stays a repeating reminder`() {
        vm.quickAdd("standup every monday 9am", fallback("standup every monday 9am"))
        val saved = eventually("reminder saved", { reminders() to vm.chrome.value.editingReminder }) {
            it.first.isNotEmpty() || it.second != null
        }
        val r = saved.first.firstOrNull() ?: saved.second!!
        assertEquals(Repeat.WEEKLY, r.repeatRule)
        assertTrue(r.title.lowercase().contains("standup"))
        assertTrue(tasks().isEmpty())
    }

    @Test fun `event with a saved place uses that place's coordinates`() {
        runBlocking { repo.savePlace(SavedPlaceEntity(name = "Gym", address = "1 Fit St", latitude = 1.0, longitude = 2.0)) }
        eventually("places load", { vm.places.value }) { it.isNotEmpty() }
        vm.quickAdd("workout at Gym tomorrow 6pm", fallback("x"))
        val block = eventually("editor opens", { vm.chrome.value.editingTask }) { it != null }!!
        assertEquals(1.0, block.latitude!!, 0.0)
        assertEquals(18 * 60, block.startTimeMinutes)
        assertEquals("Exercise", block.category)
    }

    // ---- F5 classifier ----------------------------------------------------------------------

    @Test fun `classifier puts everyday titles in the right bucket`() {
        val cases = mapOf(
            "gym" to "Exercise", "Gym session" to "Exercise", "run 5k" to "Exercise", "yoga class" to "Exercise",
            "team standup" to "Work", "client meeting" to "Work",
            "dentist" to "Health", "doctor appointment" to "Health",
            "renew passport" to "Essential", "groceries" to "Home", "pay rent" to "Home",
            "dinner with sam" to "Relationship", "date night" to "Relationship",
            "clean kitchen" to "Home", "laundry" to "Home",
            "xyzzy" to "Essential"
        )
        val wrong = cases.filter { (t, c) -> CategoryClassifier.classify(t) != c }
            .map { (t, c) -> "$t → ${CategoryClassifier.classify(t)} (want $c)" }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    // ---- F8 head home after ----------------------------------------------------------------

    private fun seedHome() {
        runBlocking { repo.savePlace(SavedPlaceEntity(name = "Home", address = "18 Willow", latitude = 51.50, longitude = -0.12)) }
        eventually("home loads", { vm.places.value }) { p -> p.any { it.name == "Home" } }
    }

    private val event get() = TaskBlockEntity(
        title = "Dinner", dateString = Dates.format(tomorrow), startTimeMinutes = 19 * 60, durationMinutes = 90,
        location = "Bistro", latitude = 51.52, longitude = -0.09
    )

    private fun leg() = tasks().firstOrNull { it.title == RETURN_TITLE }

    /** When the leg arrives home, as a date-time: a long trip may cross midnight. */
    private fun TaskBlockEntity.arrival() = Dates.parseOrNull(dateString)!!.atStartOfDay().plusMinutes(startTimeMinutes.toLong())

    /** The event's end plus the trip home: when the leg must arrive. */
    private fun arrivesAfter(endMinute: Int, leg: TaskBlockEntity) =
        tomorrow.atStartOfDay().plusMinutes((endMinute + leg.travelTimeMinutes).toLong()) == leg.arrival()

    @Test fun `head home after adds a back home block after the event`() {
        seedHome()
        vm.saveTask(event, returnHome = true)
        toast("Block added")
        val leg = eventually("leg created", { leg() }) { it != null }!!
        val parent = tasks().single { it.title == "Dinner" }
        assertEquals(parent.id, leg.parentTaskId)
        assertEquals(51.50, leg.latitude!!, 0.0)
        // Leaves as the event ends; arrives after the trip.
        assertTrue("arrives ${leg.arrival()} after a ${leg.travelTimeMinutes} min trip", arrivesAfter(19 * 60 + 90, leg))
    }

    @Test fun `turning head home off removes the leg, and moving the event moves it`() {
        seedHome()
        vm.saveTask(event, returnHome = true)
        toast("Block added")
        eventually("leg", { leg() }) { it != null }
        val parent = eventually("parent", { tasks().firstOrNull { it.title == "Dinner" } }) { it != null }!!
        eventually("vm sees tasks", { vm.tasks.value }) { it.size == 2 }
        vm.saveTask(parent.copy(startTimeMinutes = 20 * 60), returnHome = true)
        val moved = eventually("leg moves", { leg() }) { it != null && arrivesAfter(20 * 60 + 90, it) }!!
        assertEquals(1, tasks().count { it.title == RETURN_TITLE })
        eventually("vm sees move", { vm.tasks.value }) { l -> l.any { it.id == moved.id && it.startTimeMinutes == moved.startTimeMinutes } }
        eventually("second save finished", { vm.chrome.value.toast?.message }) { it == "Block updated" }
        vm.saveTask(parent.copy(startTimeMinutes = 20 * 60), returnHome = false)
        eventually("leg removed", { leg() }) { it == null }
    }

    @Test fun `deleting the event removes the leg and undo brings both back`() {
        seedHome()
        vm.saveTask(event, returnHome = true)
        toast("Block added")
        eventually("leg", { leg() }) { it != null }
        eventually("vm sees", { vm.tasks.value }) { it.size == 2 }
        vm.deleteTask(vm.tasks.value.single { it.title == "Dinner" })
        eventually("both gone", { tasks() }) { it.isEmpty() }
        toast("Block deleted").undo!!.invoke()
        eventually("both back", { tasks() }) { it.size == 2 }
    }

    @Test fun `no leg for an event at home or without Home saved`() {
        vm.saveTask(event, returnHome = true)
        toast("Block added")
        eventually("saved", { tasks() }) { it.isNotEmpty() }
        Thread.sleep(200); shadowOf(Looper.getMainLooper()).idle()
        assertNull("no Home saved", leg())
        seedHome()
        vm.saveTask(event.copy(title = "Nap", latitude = 51.50, longitude = -0.12), returnHome = true)
        eventually("saved", { tasks() }) { l -> l.any { it.title == "Nap" } }
        Thread.sleep(200); shadowOf(Looper.getMainLooper()).idle()
        assertNull("event is at Home", leg())
    }

    @Test fun `moving to backlog drops the leg`() {
        seedHome()
        vm.saveTask(event, returnHome = true)
        toast("Block added")
        eventually("leg", { leg() }) { it != null }
        eventually("vm sees", { vm.tasks.value }) { it.size == 2 }
        vm.moveToBacklog(vm.tasks.value.single { it.title == "Dinner" })
        eventually("leg dropped", { leg() }) { it == null }
    }

    @Test fun `changing Home moves the leg's destination`() {
        seedHome()
        vm.saveTask(event, returnHome = true)
        toast("Block added")
        eventually("leg", { leg() }) { it != null }
        eventually("vm sees", { vm.tasks.value }) { it.size == 2 }
        vm.savePlace("Home", "New flat", 12.0, 12.0)
        eventually("leg follows", { leg() }) { it!!.latitude == 12.0 }
    }

    // ---- F7 widgets -------------------------------------------------------------------------

    @Test fun `widget check marks a task done in the database without opening the app`() {
        val id = runBlocking { repo.insertTask(TaskBlockEntity(title = "Stretch", dateString = Dates.today(), startTimeMinutes = 600, durationMinutes = 15)) }
        WidgetActionReceiver().onReceive(app, Intent("task").putExtra("id", id))
        eventually("done", { tasks().single() }) { it.isCompleted }
        WidgetActionReceiver().onReceive(app, Intent("task").putExtra("id", id))
        eventually("undone", { tasks().single() }) { !it.isCompleted }
    }

    @Test fun `widget completes a reminder`() {
        val id = runBlocking { repo.saveReminder(ReminderEntity(title = "Pills", dueAtMillis = System.currentTimeMillis())) }
        WidgetActionReceiver().onReceive(app, Intent("reminder").putExtra("id", id))
        eventually("done", { runBlocking { db.reminderDao().getOpen() } }) { open -> open.none { it.id == id } }
    }

    @Test fun `widget rows list today's open work first when the widget is small`() {
        val today = Dates.today()
        val list = (0 until 8).map {
            TaskBlockEntity(id = it + 1L, title = "T$it", dateString = today, startTimeMinutes = 480 + it * 60, durationMinutes = 30, isCompleted = it < 5)
        }
        val rows = WidgetRows.build(list, emptyList(), emptyList(), System.currentTimeMillis())
        val open = rows.filter { !it.done }.map { it.title }
        assertEquals("all 3 open tasks must be visible", listOf("T5", "T6", "T7"), open)
    }

    // ---- F1 photos --------------------------------------------------------------------------

    @Test fun `every mood photo decodes and moods differ by context`() {
        Mood.entries.forEach {
            val bmp = BitmapFactory.decodeResource(app.resources, it.photo)
            assertNotNull("${it.name} decodes", bmp)
        }
        val gym = TaskBlockEntity(title = "Gym", category = CategoryClassifier.classify("Gym"), dateString = "", startTimeMinutes = 0, durationMinutes = 60)
        assertEquals(Mood.WORKOUT, Mood.forNext(gym, false, 600, true))
        assertEquals(Mood.MEAL, Mood.forNext(gym.copy(title = "Lunch with Ana", category = "Relationship"), false, 700, true))
        assertEquals(Mood.FOCUS, Mood.forNext(gym.copy(title = "Standup", category = CategoryClassifier.classify("standup")), false, 700, true))
        assertEquals(Mood.COMMUTE, Mood.forNext(gym, true, 600, true))
        assertEquals(Mood.DONE, Mood.forNext(null, false, 600, true))
        assertEquals(Mood.NIGHT, Mood.forNext(null, false, 30, false))
        assertFalse(Mood.entries.map { it.photo }.groupBy { it }.any { it.value.size > 1 })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeIconTest {
    @Test fun `launcher icon is adaptive with a themed monochrome layer`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        for (id in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)) {
            val icon = app.getDrawable(id) as android.graphics.drawable.AdaptiveIconDrawable
            assertNotNull(icon.foreground)
            assertNotNull(icon.background)
            assertNotNull("themed icons need a monochrome layer", icon.monochrome)
        }
    }
}
