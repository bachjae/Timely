package com.example

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ReminderEntity
import com.example.domain.notifications.AppNotifications
import com.example.domain.notifications.ReminderScheduler
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QaW4ReminderSchedulerTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun r(id: Long = 5, due: Long? = System.currentTimeMillis() + 3_600_000, done: Boolean = false) =
        ReminderEntity(id = id, title = "T", dueAtMillis = due, isCompleted = done)

    private fun postNotification(id: Long) {
        val nm = context.getSystemService(NotificationManager::class.java)
        AppNotifications.ensureChannels(context)
        nm.notify(
            AppNotifications.reminderNotificationId(id),
            NotificationCompat.Builder(context, AppNotifications.CHANNEL_REMINDERS).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("x").build()
        )
    }

    private fun shown(id: Long) = shadowOf(context.getSystemService(NotificationManager::class.java))
        .getNotification(AppNotifications.reminderNotificationId(id)) != null

    @Test fun rearmingKeepsAVisibleNotification() {
        // An overdue reminder re-armed at boot keeps the alert the user hasn't dealt with yet.
        postNotification(5)
        ReminderScheduler.sync(context, r(due = System.currentTimeMillis() - 60_000))
        assertTrue(shown(5))
    }

    @Test fun movingToALaterTimeClearsTheStaleNotification() {
        // Completing a repeating reminder in the app moves it to its next occurrence without
        // marking it completed; the alert for the old occurrence must go.
        postNotification(5)
        ReminderScheduler.sync(context, r(due = System.currentTimeMillis() + 86_400_000))
        assertFalse(shown(5))
    }

    @Test fun completingClearsNotificationAndAlarm() {
        postNotification(5)
        ReminderScheduler.sync(context, r())
        assertEquals(1, shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
        ReminderScheduler.sync(context, r(done = true))
        assertFalse(shown(5))
        assertEquals(0, shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
    }

    @Test fun missedAtBootOnlyUnfiredRecentOnes() {
        val now = 10_000_000_000L
        val recent = r(1, now - 60_000)
        val future = r(2, now + 60_000)
        val old = r(3, now - ReminderScheduler.MISSED_WINDOW_MILLIS - 1)
        val fired = r(4, now - 60_000)
        val done = r(6, now - 60_000, done = true)
        val missed = ReminderScheduler.missedReminders(listOf(recent, future, old, fired, done), now) { id -> if (id == 4L) now - 60_000 else null }
        assertEquals(listOf(1L), missed.map { it.id })
    }
}
