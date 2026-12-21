package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.notifications.AppNotifications
import com.example.domain.notifications.ReminderActionReceiver
import com.example.domain.notifications.ReminderAlarmReceiver
import com.example.domain.notifications.ReminderScheduler
import com.example.domain.notifications.RescheduleReceiver
import com.example.domain.notifications.TaskReminderWorker
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** Alarms, notification actions and re-arming, run through the real receivers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderReceiversTest {

    private lateinit var app: Application
    private lateinit var repo: PlannerRepository
    private val hour = 3_600_000L
    private val day = 24 * hour

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        val db = AppDatabase.getDatabase(app)
        runBlocking { withContext(Dispatchers.IO) { db.clearAllTables() } }
        repo = PlannerRepository(db, app, offlineTravel())
        app.getSharedPreferences("timely_reminder_alarms", Context.MODE_PRIVATE).edit().clear().commit()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        notifications.cancelAll()
    }

    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))
    private fun posted(id: Long) = shadowOf(notifications).getNotification(AppNotifications.reminderNotificationId(id))
    private fun alarmTimes() = alarms.scheduledAlarms.map { it.triggerAtTime }

    private fun save(r: ReminderEntity): ReminderEntity = runBlocking { r.copy(id = repo.saveReminder(r)) }
    private fun row(id: Long) = runBlocking { repo.getReminder(id) }

    private fun await(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Timed out" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun send(intent: Intent) {
        app.sendBroadcast(intent)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun alarm(id: Long) = Intent(app, ReminderAlarmReceiver::class.java)
        .putExtra(AppNotifications.EXTRA_REMINDER_ID, id)

    private fun action(id: Long, action: String) = Intent(app, ReminderActionReceiver::class.java)
        .setAction(action).putExtra(AppNotifications.EXTRA_REMINDER_ID, id)

    private fun boot(action: String = Intent.ACTION_BOOT_COMPLETED) =
        send(Intent(app, RescheduleReceiver::class.java).setAction(action))

    @Test fun `timed and all-day reminders arm at the right time`() {
        val timed = System.currentTimeMillis() + 2 * hour
        save(ReminderEntity(title = "Call", dueAtMillis = timed))
        val date = Dates.toLocalDateTime(timed + 3 * day).toLocalDate()
        save(ReminderEntity(title = "Rent", dueAtMillis = Dates.toMillis(Dates.format(date), 0), isAllDay = true))
        assertEquals(listOf(timed, Dates.toMillis(Dates.format(date), 9 * 60)).sorted(), alarmTimes().sorted())
    }

    @Test fun `exact alarm refused falls back to an inexact one`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val at = System.currentTimeMillis() + hour
        save(ReminderEntity(title = "Call", dueAtMillis = at))
        assertEquals(listOf(at), alarmTimes())
    }

    @Test fun `alarm posts with complete and snooze, and complete closes it`() {
        val r = save(ReminderEntity(title = "Call mum", dueAtMillis = System.currentTimeMillis() + hour))
        send(alarm(r.id))
        await { posted(r.id) != null }
        assertEquals(listOf("Complete", "Snooze 10 min"), posted(r.id).actions.map { it.title.toString() })
        send(action(r.id, ReminderActionReceiver.ACTION_COMPLETE))
        await { row(r.id)!!.isCompleted && posted(r.id) == null }
        assertTrue(alarmTimes().isEmpty())
    }

    @Test fun `snooze moves a one-off ten minutes`() {
        val r = save(ReminderEntity(title = "Call", dueAtMillis = System.currentTimeMillis() + hour))
        val before = System.currentTimeMillis()
        send(action(r.id, ReminderActionReceiver.ACTION_SNOOZE))
        await { row(r.id)!!.dueAtMillis!! < before + 11 * 60_000 }
        await { alarmTimes() == listOf(row(r.id)!!.dueAtMillis) }
    }

    @Test fun `snoozing a repeating reminder leaves the series where it was`() {
        val due = System.currentTimeMillis() - 60_000
        val r = save(ReminderEntity(title = "Pills", dueAtMillis = due, repeatRule = Repeat.DAILY))
        send(action(r.id, ReminderActionReceiver.ACTION_SNOOZE))
        await { alarmTimes().size == 2 }
        assertEquals(due, row(r.id)!!.dueAtMillis)
        // A reboot keeps the snooze.
        ReminderScheduler.sync(app, row(r.id)!!)
        assertEquals(2, alarmTimes().size)
        assertTrue(alarmTimes().min() < System.currentTimeMillis() + 11 * 60_000)
        // Completing drops it.
        send(action(r.id, ReminderActionReceiver.ACTION_COMPLETE))
        await { row(r.id)!!.dueAtMillis != due && alarmTimes().size == 1 }
    }

    @Test fun `an overdue repeating reminder arms its next occurrence without moving`() {
        val due = System.currentTimeMillis() - 3 * day - hour
        val r = save(ReminderEntity(title = "Pills", dueAtMillis = due, repeatRule = Repeat.DAILY))
        assertEquals(due, row(r.id)!!.dueAtMillis)
        assertEquals(listOf(due + 4 * day), alarmTimes())
    }

    @Test fun `a repeating reminder rings again after it fires`() {
        val due = System.currentTimeMillis() - 1000
        val r = save(ReminderEntity(title = "Pills", dueAtMillis = due, repeatRule = Repeat.DAILY))
        alarms.scheduledAlarms.clear()
        send(alarm(r.id))
        await { posted(r.id) != null && alarmTimes() == listOf(due + day) }
    }

    @Test fun `repeat stops after its last day`() {
        val due = System.currentTimeMillis() - 2 * day
        save(ReminderEntity(title = "Course", dueAtMillis = due, repeatRule = Repeat.DAILY, repeatUntilMillis = due))
        assertTrue(alarmTimes().isEmpty())
    }

    @Test fun `rearm on boot or clock change keeps a visible notification`() {
        val r = save(ReminderEntity(title = "Call", dueAtMillis = System.currentTimeMillis() - 1000))
        send(alarm(r.id))
        await { posted(r.id) != null }
        runBlocking { repo.rearmAllReminders() }
        assertNotNull(posted(r.id))
        runBlocking { repo.deleteReminder(r.id) }
        assertNull(posted(r.id))
    }

    @Test fun `boot posts a recently missed reminder once`() {
        val recent = save(ReminderEntity(title = "Missed", dueAtMillis = System.currentTimeMillis() - 2 * hour))
        val old = save(ReminderEntity(title = "Ancient", dueAtMillis = System.currentTimeMillis() - 3 * day))
        boot()
        await { posted(recent.id) != null }
        assertNull(posted(old.id))
        notifications.cancelAll()
        boot()
        Thread.sleep(400)
        assertNull(posted(recent.id))
    }

    @Test fun `boot posts the latest missed occurrence of a repeating reminder`() {
        val r = save(ReminderEntity(title = "Pills", dueAtMillis = System.currentTimeMillis() - 5 * day - hour, repeatRule = Repeat.DAILY))
        boot()
        await { posted(r.id) != null }
    }

    @Test fun `clock change does not post missed reminders`() {
        val r = save(ReminderEntity(title = "Missed", dueAtMillis = System.currentTimeMillis() - hour))
        boot(Intent.ACTION_TIME_CHANGED)
        Thread.sleep(400)
        assertNull(posted(r.id))
    }

    @Test fun `notifications off posts nothing and does not crash`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val r = save(ReminderEntity(title = "Call", dueAtMillis = System.currentTimeMillis() + hour))
        send(alarm(r.id))
        Thread.sleep(400)
        assertNull(posted(r.id))
    }

    @Test fun `place reminder without location permission saves quietly`() {
        val r = save(
            ReminderEntity(title = "Milk", placeName = "Shop", placeLatitude = 1.0, placeLongitude = 2.0, placeTrigger = ReminderEntity.TRIGGER_ARRIVE)
        )
        assertNotNull(row(r.id))
        assertTrue(alarmTimes().isEmpty())
    }

    @Test fun `block starting soon is announced once, not completed or backlog ones`() = runBlocking {
        val now = Dates.nowMinutesOfDay()
        if (now > 23 * 60 + 40) return@runBlocking
        repo.saveSettings(AppSettingsEntity(reminderLeadMinutes = 10, notificationsEnabled = true, taskRemindersEnabled = true))
        app.getSharedPreferences("timely_reminders", Context.MODE_PRIVATE).edit().clear().commit()
        val block = TaskBlockEntity(title = "Standup", dateString = Dates.today(), startTimeMinutes = now + 8, durationMinutes = 15)
        repo.insertTask(block)
        repo.insertTask(block.copy(title = "Done", isCompleted = true))
        repo.insertTask(block.copy(title = "Later", isBacklog = true))
        fun run() = runBlocking { TaskReminderWorker.post(app) }
        run()
        assertEquals(1, shadowOf(notifications).allNotifications.size)
        notifications.cancelAll()
        run()
        assertEquals(0, shadowOf(notifications).allNotifications.size)
    }
}
