package com.example.domain.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Runs [block] off the main thread while keeping the broadcast alive until it finishes. */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } catch (e: Exception) {
            // A failure here must not take the whole app down from the background.
            android.util.Log.w("TimelyReceivers", "Broadcast handling failed", e)
        } finally {
            pending.finish()
        }
    }
}

private fun repository(context: Context) =
    PlannerRepository(AppDatabase.getDatabase(context), context.applicationContext)

internal fun reminderBody(r: ReminderEntity): String {
    val parts = mutableListOf<String>()
    r.dueAtMillis?.let {
        val dt = Dates.toLocalDateTime(it)
        parts += if (r.isAllDay) Dates.relativeDay(dt.toLocalDate())
        else "${Dates.relativeDay(dt.toLocalDate())} · ${dt.toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))}"
    }
    if (r.placeName.isNotBlank()) parts += r.placeName
    if (r.notes.isNotBlank()) parts += r.notes
    return parts.joinToString(" · ").ifBlank { "Reminder" }
}

/** A timed reminder came due. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(AppNotifications.EXTRA_REMINDER_ID, -1)
        if (id < 0) return
        async {
            val reminder = repository(context).getReminder(id) ?: return@async
            if (reminder.isCompleted) return@async
            val occurrence = intent.getLongExtra(ReminderScheduler.EXTRA_OCCURRENCE, -1L).takeIf { it >= 0 }
            val shown = if (occurrence != null && reminder.repeatRule != Repeat.NONE) {
                reminder.copy(dueAtMillis = occurrence)
            } else reminder
            AppNotifications.postReminder(context, id, reminder.title, reminderBody(shown))
            ReminderScheduler.markDelivered(context, id, occurrence ?: System.currentTimeMillis())
            if (reminder.repeatRule != Repeat.NONE) ReminderScheduler.arm(context, reminder)
        }
    }
}

/** Arrived at or left a reminder's place. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { ReminderScheduler.reminderIdFromGeofence(it.requestId) }
        val arriving = event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER
        async {
            val repo = repository(context)
            for (id in ids) {
                val reminder = repo.getReminder(id) ?: continue
                if (reminder.isCompleted) continue
                val verb = if (arriving) "Arrived at" else "Left"
                AppNotifications.postReminder(context, id, reminder.title, "$verb ${reminder.placeName}")
            }
        }
    }

    companion object {
        fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 7001, Intent(context, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }
}

/** Complete / Snooze buttons on a reminder notification. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(AppNotifications.EXTRA_REMINDER_ID, -1)
        if (id < 0) return
        async {
            val repo = repository(context)
            when (intent.action) {
                ACTION_COMPLETE -> repo.completeReminder(id)
                ACTION_SNOOZE -> {
                    val reminder = repo.getReminder(id)
                    // Moving a repeating reminder's time would shift every later occurrence.
                    if (reminder != null && reminder.repeatRule != Repeat.NONE) {
                        ReminderScheduler.snooze(context, reminder, System.currentTimeMillis() + 10 * 60_000L)
                    } else repo.snoozeReminder(id, minutes = 10)
                }
            }
            AppNotifications.cancel(context, AppNotifications.reminderNotificationId(id))
        }
    }

    companion object {
        const val ACTION_COMPLETE = "com.example.timely.COMPLETE_REMINDER"
        const val ACTION_SNOOZE = "com.example.timely.SNOOZE_REMINDER"

        fun pending(context: Context, reminderId: Long, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            (reminderId * 2 + if (action == ACTION_COMPLETE) 0 else 1).toInt(),
            Intent(context, ReminderActionReceiver::class.java).setAction(action)
                .putExtra(AppNotifications.EXTRA_REMINDER_ID, reminderId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

/** Alarms and geofences don't survive a reboot or an app update; re-arm them. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        async {
            val repo = repository(context)
            repo.rearmAllReminders()
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) postMissed(context, repo)
            BackgroundWork.schedule(context)
            LeaveAlertWorker.enqueue(context, delayMinutes = 0)
        }
    }

    /** Alarms that fell due while the phone was off never fire, so post them once now. */
    private suspend fun postMissed(context: Context, repo: PlannerRepository) {
        for (reminder in repo.observeReminders().first()) {
            val at = ReminderScheduler.missedAlertMillis(context, reminder) ?: continue
            val body = reminderBody(reminder.copy(dueAtMillis = at))
            AppNotifications.postReminder(context, reminder.id, reminder.title, body)
            ReminderScheduler.markDelivered(context, reminder.id, at)
        }
    }
}
