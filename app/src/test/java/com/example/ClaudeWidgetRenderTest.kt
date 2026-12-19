package com.example

import android.app.Application
import android.appwidget.AppWidgetManager
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import com.example.widget.NextWidgetProvider
import com.example.widget.TimelyWidgets
import com.example.widget.TodayWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Widgets as a launcher would show them, rendered from the real database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeWidgetRenderTest {
    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository
    private val manager get() = shadowOf(AppWidgetManager.getInstance(app))

    @Before fun setUp() = runBlocking {
        app = ApplicationProvider.getApplicationContext()
        db = AppDatabase.getDatabase(app)
        withContext(Dispatchers.IO) { db.clearAllTables() }
        repo = PlannerRepository(db, app)
    }

    private fun View.text(name: String): String {
        val id = app.resources.getIdentifier(name, "id", app.packageName)
        val v = findViewById<TextView>(id)
        return if (v.visibility == View.VISIBLE) v.text.toString() else ""
    }

    @Test fun `today widget lists today's tasks and strikes nothing that is open`() = runBlocking {
        val today = Dates.today()
        repo.insertTask(TaskBlockEntity(title = "Stretch", dateString = today, startTimeMinutes = 23 * 60, durationMinutes = 15))
        repo.insertTask(TaskBlockEntity(title = "Tomorrow thing", dateString = Dates.format(java.time.LocalDate.now().plusDays(1)), startTimeMinutes = 600, durationMinutes = 15))
        val id = manager.createWidget(TodayWidgetProvider::class.java, R.layout.widget_today)
        TimelyWidgets.refresh(app)
        val view = manager.getViewFor(id)
        assertEquals("Stretch", view.text("title_0"))
        assertEquals("", view.text("title_1"))
    }

    @Test fun `next widget shows the next event and when to leave`() = runBlocking {
        val now = System.currentTimeMillis()
        val start = Dates.toLocalDateTime(now + 3 * 3600_000L)
        val tid = repo.insertTask(TaskBlockEntity(title = "Dentist", dateString = Dates.format(start.toLocalDate()),
            startTimeMinutes = start.hour * 60 + start.minute, durationMinutes = 30, location = "Clinic", latitude = 1.0, longitude = 1.0))
        db.departureEstimateDao().upsert(DepartureEstimateEntity(
            targetKey = "task:$tid", title = "Dentist", destinationName = "Clinic", destinationLatitude = 1.0, destinationLongitude = 1.0,
            travelMode = "DRIVING", arrivalMillis = now + 3 * 3600_000L, departureMillis = now + 2 * 3600_000L,
            travelMinutes = 50, bufferMinutes = 10, rushHourApplied = false, isLive = true, computedAtMillis = now))
        val id = manager.createWidget(NextWidgetProvider::class.java, R.layout.widget_next)
        TimelyWidgets.refresh(app)
        val view = manager.getViewFor(id)
        assertEquals("Dentist", view.text("next_title"))
        assertTrue(view.text("next_leave"), view.text("next_leave").startsWith("Leave by "))
    }

    @Test fun `an event already under way never says leave now`() = runBlocking {
        val now = System.currentTimeMillis()
        val started = Dates.toLocalDateTime(now - 10 * 60_000L)
        val tid = repo.insertTask(TaskBlockEntity(title = "Class", dateString = Dates.format(started.toLocalDate()),
            startTimeMinutes = started.hour * 60 + started.minute, durationMinutes = 60, location = "Campus", latitude = 1.0, longitude = 1.0))
        db.departureEstimateDao().upsert(DepartureEstimateEntity(
            targetKey = "task:$tid", title = "Class", destinationName = "Campus", destinationLatitude = 1.0, destinationLongitude = 1.0,
            travelMode = "DRIVING", arrivalMillis = now - 10 * 60_000L, departureMillis = now - 40 * 60_000L,
            travelMinutes = 20, bufferMinutes = 10, rushHourApplied = false, isLive = true, computedAtMillis = now))
        val id = manager.createWidget(NextWidgetProvider::class.java, R.layout.widget_next)
        TimelyWidgets.refresh(app)
        val view = manager.getViewFor(id)
        assertEquals("Class", view.text("next_title"))
        assertEquals("", view.text("next_leave"))
    }

    @Test fun `next widget says free when nothing is left`() = runBlocking {
        val id = manager.createWidget(NextWidgetProvider::class.java, R.layout.widget_next)
        TimelyWidgets.refresh(app)
        assertEquals(app.getString(R.string.widget_free), manager.getViewFor(id).text("next_title"))
    }
}
