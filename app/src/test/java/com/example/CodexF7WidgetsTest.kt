package com.example

import android.app.Application
import android.appwidget.AppWidgetManager
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import com.example.widget.*
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CodexF7WidgetsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val db get() = AppDatabase.getDatabase(app)
    private val manager get() = shadowOf(AppWidgetManager.getInstance(app))
    private val repo get() = PlannerRepository(db, app)
    private fun refresh() = runBlocking { TimelyWidgets.refresh(app) }

    @org.junit.Before fun emptyDatabase() = runBlocking {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }
    }

    @Test fun todayEmptyAndAdd() {
        val id = manager.createWidget(TodayWidgetProvider::class.java, R.layout.widget_today)
        refresh()
        val panel = manager.getViewFor(id)
        assertEquals(View.VISIBLE, panel.findViewById<View>(R.id.widget_empty).visibility)
        assertEquals(View.GONE, panel.findViewById<View>(R.id.row_0).visibility)
        assertTrue(panel.findViewById<View>(R.id.widget_add).performClick())
        shadowOf(Looper.getMainLooper()).idle()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, intent.component!!.className)
        assertTrue(intent.getBooleanExtra(TimelyWidgets.EXTRA_ADD, false))
    }

    @Test fun checkingReordersOpenWorkWithoutManualRefresh() {
        val first = TaskBlockEntity(title = "Read", dateString = Dates.today(), startTimeMinutes = 480, durationMinutes = 15)
        val key = runBlocking {
            repo.insertTask(first.copy(title = "Tomorrow", dateString = LocalDate.now().plusDays(1).toString(), startTimeMinutes = 0))
            repo.insertTask(first.copy(title = "Stretch", startTimeMinutes = 600))
            repo.insertTask(first)
        }
        val id = manager.createWidget(TodayWidgetProvider::class.java, R.layout.widget_today)
        refresh()
        fun top() = manager.getViewFor(id).findViewById<TextView>(R.id.title_0).text.toString()
        assertEquals("Read", top())
        assertEquals(View.GONE, manager.getViewFor(id).findViewById<View>(R.id.row_2).visibility)
        assertTrue(manager.getViewFor(id).findViewById<View>(R.id.check_0).performClick())
        val until = System.nanoTime() + 8_000_000_000L
        while (top() != "Stretch" && System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(15)
        }
        assertTrue(runBlocking { db.taskBlockDao().getTaskById(key)!!.isCompleted })
        assertEquals("Stretch", top())
    }

    @Test fun nextUsesMatchingEstimate() {
        val day = LocalDate.now().plusDays(1)
        val start = day.atTime(14, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val task = TaskBlockEntity(title = "Studio", dateString = day.toString(), startTimeMinutes = 840,
            durationMinutes = 30, latitude = 42.0, longitude = 1.0, location = "Loft")
        runBlocking {
            repo.insertTask(task.copy(title = "Done", startTimeMinutes = 600, isCompleted = true))
            repo.insertTask(task.copy(title = "Later", startTimeMinutes = 960))
            val key = repo.insertTask(task)
            db.departureEstimateDao().upsert(DepartureEstimateEntity(targetKey = "task:$key", title = "Studio",
                destinationName = "Loft", destinationLatitude = 42.0, destinationLongitude = 1.0, travelMode = "DRIVING",
                arrivalMillis = start, departureMillis = start - 37 * 60000L, travelMinutes = 27, bufferMinutes = 10,
                rushHourApplied = false, isLive = false, computedAtMillis = System.currentTimeMillis()))
        }
        val id = manager.createWidget(NextWidgetProvider::class.java, R.layout.widget_next)
        refresh()
        val view = manager.getViewFor(id)
        assertEquals("Studio", view.findViewById<TextView>(R.id.next_title).text.toString())
        val leave = view.findViewById<TextView>(R.id.next_leave)
        assertEquals(View.VISIBLE, leave.visibility)
        assertEquals("Leave by " + Dates.formatTime(803, Locale.US), leave.text.toString())
    }
}
