package com.example

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.reminders.ReminderGrouping
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.ui.screens.ReminderGroups
import com.example.ui.theme.TimelyTheme
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Complete, delete, undo and checklist, from the list the user sees. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h892dp-xxhdpi")
class ReminderFlowTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var repo: PlannerRepository
    private lateinit var planner: PlannerViewModel

    @Before fun setUp() {
        com.example.ui.components.LiquidGlassConfig.shaders = false
        app = ApplicationProvider.getApplicationContext()
        val db = AppDatabase.getDatabase(app)
        runBlocking { withContext(Dispatchers.IO) { db.clearAllTables() } }
        repo = PlannerRepository(db, app, offlineTravel())
        planner = PlannerViewModel(app, repo)
    }

    private fun rows() = runBlocking { repo.observeReminders().first() }
    private fun save(r: ReminderEntity) = runBlocking { repo.saveReminder(r) }
    private fun await(condition: () -> Boolean) = compose.waitUntil(5_000) { compose.waitForIdle(); condition() }

    private fun show() {
        compose.setContent {
            TimelyTheme {
                val list by repo.observeReminders().collectAsState(emptyList())
                Column { ReminderGroups(planner, list, System.currentTimeMillis()) }
            }
        }
        await { rows().isNotEmpty() }
    }

    @Test fun `swipe right completes`() {
        save(ReminderEntity(title = "Call mum"))
        show()
        compose.onNodeWithText("Call mum").performTouchInput { swipeRight() }
        await { rows().single().isCompleted }
        planner.completeReminder(rows().single())
        await { !rows().single().isCompleted }
    }

    @Test fun `swipe left deletes and undo brings it back`() {
        save(ReminderEntity(title = "Call mum", notes = "Sunday"))
        show()
        compose.onNodeWithText("Call mum").performTouchInput { swipeLeft() }
        await { rows().isEmpty() && planner.chrome.value.toast?.undo != null }
        planner.chrome.value.toast!!.undo!!.invoke()
        await { rows().singleOrNull()?.notes == "Sunday" }
    }

    @Test fun `completing a repeating reminder moves it on and unticks the checklist`() {
        val due = System.currentTimeMillis() + 3_600_000
        save(ReminderEntity(title = "Pills", dueAtMillis = due, repeatRule = Repeat.DAILY, checklist = "[x] One\nTwo"))
        planner.completeReminder(rows().single())
        await { rows().single().dueAtMillis!! > due }
        assertEquals("One\nTwo", rows().single().checklist)
        assertEquals(false, rows().single().isCompleted)
    }

    @Test fun `checklist items toggle`() {
        save(ReminderEntity(title = "Shop", checklist = "Milk\nBread"))
        planner.toggleChecklistItem(rows().single(), 1)
        await { rows().single().checklist == "Milk\n[x] Bread" }
    }

    @Test fun `overdue comes first and all-day is not overdue on its day`() {
        val now = Dates.toMillis("2026-12-16", 15 * 60)
        val zone = java.time.ZoneId.systemDefault()
        val grouped = ReminderGrouping.group(
            listOf(
                ReminderEntity(id = 1, title = "today all day", dueAtMillis = Dates.toMillis("2026-12-16", 9 * 60), isAllDay = true),
                ReminderEntity(id = 2, title = "late", dueAtMillis = Dates.toMillis("2026-12-16", 14 * 60)),
                ReminderEntity(id = 3, title = "name only place", placeName = "Shop"),
                ReminderEntity(id = 4, title = "tomorrow", dueAtMillis = Dates.toMillis("2026-12-17", 60))
            ), now, zone
        )
        assertEquals(listOf("late", "today all day", "name only place"), grouped[0].items.map { it.title })
        assertEquals(listOf("tomorrow"), grouped[1].items.map { it.title })
    }
}
