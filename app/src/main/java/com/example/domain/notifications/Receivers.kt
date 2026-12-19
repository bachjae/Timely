package com.example.domain.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Runs [block] off the main thread while keeping the broadcast alive until it finishes. */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try { block() } finally { pending.finish() }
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
            if (AppNotifications.postReminder(context, id, reminder.title, reminderBody(reminder))) {
                ReminderScheduler.markFired(context, reminder)
            }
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
                ACTION_SNOOZE -> repo.snoozeReminder(id, minutes = 10)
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
        if (intent.action !in setOf(
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED,
                android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            )) return
        // AlarmBootReceiver re-arms clock alarms at boot, including before the first unlock.
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) com.example.domain.alarm.Alarms.restore(context)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            com.example.domain.focus.FocusRules.restore(context)
        }
        async {
            val repo = repository(context)
            repo.rearmAllReminders()
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                ReminderScheduler.postMissed(context, repo.observeReminders().first())
            }
            BackgroundWork.schedule(context)
            LeaveAlertWorker.enqueue(context, delayMinutes = 0)
        }
    }
}
