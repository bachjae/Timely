package com.example

import android.content.Intent
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DepartureEstimateEntity
import com.example.domain.travel.TravelTargets
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.Dates
import com.example.widget.WidgetActionReceiver
import com.example.widget.WidgetRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreW2WidgetsTest {
    private val date = "2026-12-19"
    private val now = Dates.toMillis(date, 10)
    private val task = TaskBlockEntity(id = 1L, title = "Read", dateString = date,
        startTimeMinutes = 600, durationMinutes = 60)
    private val reminder = ReminderEntity(id = 2L, title = "Call", dueAtMillis = now)

    @Test fun completedBlocksYieldToDueRemindersAtVisibleCapacity() {
        val tasks = listOf(task, task.copy(id = 3L, isCompleted = true))
        val rows = WidgetRows.build(tasks, listOf(reminder), emptyList(), now, capacity = 2)
        assertEquals(listOf("Read", "Call"), rows.map { it.title })
    }

    @Test fun onlyEarlierDatesShowOverdue() {
        val rows = WidgetRows.build(emptyList(), listOf(reminder,
            reminder.copy(id = 3L, dueAtMillis = Dates.toMillis(date, 0) - 1)), emptyList(), now)
        assertEquals(listOf("Overdue", WidgetRows.clock(now)), rows.map { it.time })
    }

    @Test fun overnightBlockStaysUntilItsEnd() {
        val night = task.copy(dateString = Dates.offset(-1, date), startTimeMinutes = 1410)
        val tasks = listOf(night, task)
        assertEquals(night, WidgetRows.next(tasks, now))
        assertTrue(WidgetRows.range(night, now).startsWith("Ongoing"))
        assertEquals(task, WidgetRows.next(tasks, Dates.toMillis(date, 30)))
    }

    @Test fun futureRangeNamesTomorrow() {
        val tomorrow = task.copy(dateString = Dates.offset(1, date))
        assertTrue(WidgetRows.range(tomorrow, now).startsWith("Tomorrow"))
    }

    @Test fun startedBlockIgnoresFutureDeparture() {
        val estimate = DepartureEstimateEntity(
            targetKey = TravelTargets.taskKey(task.id), title = task.title, destinationName = "Work",
            destinationLatitude = 0.0, destinationLongitude = 0.0, travelMode = "DRIVING",
            arrivalMillis = now + 3600000L, departureMillis = now + 60000L, travelMinutes = 59,
            bufferMinutes = 0, rushHourApplied = false, isLive = false, computedAtMillis = now
        )
        val started = task.copy(startTimeMinutes = 0)
        assertFalse(WidgetRows.build(listOf(started), emptyList(), listOf(estimate), now).single().leave)
    }

    @Test fun compactHeightFitsHeaderPaddingAndDeparture() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.resources.getXml(R.xml.widget_next_info).use { xml ->
            while (xml.next() != org.xmlpull.v1.XmlPullParser.START_TAG) {
                check(xml.eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT)
            }
            val attrs = app.obtainStyledAttributes(xml, intArrayOf(android.R.attr.minResizeHeight))
            try {
                assertTrue(attrs.getDimension(0, 0f) >= 60f * app.resources.displayMetrics.density)
            } finally {
                attrs.recycle()
            }
        }
    }

    @Test fun repeatedCompletionCannotUndoTheFirstTap() {
        val receiver = WidgetActionReceiver()
        val complete = Intent("task").putExtra("complete", true)
        assertTrue(receiver.shouldToggle(complete, task))
        assertFalse(receiver.shouldToggle(complete, task.copy(isCompleted = true)))
        assertTrue(receiver.shouldToggle(Intent("task").putExtra("complete", false), task.copy(isCompleted = true)))
    }
}
