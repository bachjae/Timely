package com.example.domain.notifications

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.local.ReminderEntity
import com.example.domain.location.Locations
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Arms the system for a reminder: an exact alarm for its due time, a geofence for its place.
 * Called whenever a reminder is saved, completed or deleted, and after a reboot.
 */
object ReminderScheduler {

    private const val TAG = "ReminderScheduler"
    /** All-day reminders ring at 9:00 on their day. */
    private const val ALL_DAY_ALERT_MINUTES = 9 * 60

    private const val PREFS = "timely_reminder_alarms"
    /** A reboot posts anything that should have rung this recently. */
    private const val MISSED_WINDOW_MILLIS = 24 * 3_600_000L
    internal const val EXTRA_OCCURRENCE = "occurrence_millis"

    /**
     * Re-arms [reminder]. A notification already in the tray stays there (a reboot or clock change
     * must not wipe it) unless the reminder is completed or has moved to a later time.
     */
    fun sync(context: Context, reminder: ReminderEntity) {
        disarm(context, reminder.id)
        val now = System.currentTimeMillis()
        val alert = alertTimeMillis(reminder)
        if (reminder.isCompleted || (alert != null && alert > now)) {
            AppNotifications.cancel(context, AppNotifications.reminderNotificationId(reminder.id))
        }
        if (reminder.isCompleted) {
            forgetSnooze(context, reminder.id)
            return
        }
        arm(context, reminder, now)
        armSnooze(context, reminder, now)
        registerGeofence(context, reminder)
    }

    /** For a deleted reminder: alarms, geofence and notification all go. */
    fun cancel(context: Context, reminderId: Long) {
        disarm(context, reminderId)
        forgetSnooze(context, reminderId)
        AppNotifications.cancel(context, AppNotifications.reminderNotificationId(reminderId))
    }

    private fun disarm(context: Context, reminderId: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(alarmIntent(context, reminderId))
        alarms.cancel(snoozeIntent(context, reminderId))
        runCatching {
            LocationServices.getGeofencingClient(context).removeGeofences(listOf(geofenceId(reminderId)))
        }
    }

    fun alertTimeMillis(reminder: ReminderEntity): Long? {
        val due = reminder.dueAtMillis ?: return null
        if (!reminder.isAllDay) return due
        val day = Dates.toLocalDateTime(due).toLocalDate()
        return Dates.toMillis(Dates.format(day), ALL_DAY_ALERT_MINUTES)
    }

    /**
     * When the alarm should next ring, strictly after [now]: the reminder's own time, or for a
     * repeating one that is overdue, its next occurrence. The row itself is not changed.
     */
    fun nextAlertMillis(reminder: ReminderEntity, now: Long = System.currentTimeMillis()): Long? {
        val alert = alertTimeMillis(reminder) ?: return null
        if (alert > now) return alert
        if (reminder.repeatRule == Repeat.NONE) return null
        val due = Dates.toLocalDateTime(alert)
        val next = Repeat.nextAfter(
            due, reminder.repeatRule, reminder.repeatDetail,
            reminder.repeatUntilMillis?.let { Dates.toLocalDateTime(it) }, Dates.toLocalDateTime(now)
        ) ?: return null
        return alertTimeMillis(reminder.copy(dueAtMillis = millis(next)))
    }

    /** Arms only the alarm; used after it rings so a repeating reminder rings again. */
    fun arm(context: Context, reminder: ReminderEntity, now: Long = System.currentTimeMillis()) {
        val at = nextAlertMillis(reminder, now) ?: return
        setAlarm(context, at, alarmIntent(context, reminder.id, at))
    }

    /**
     * Rings a repeating reminder once more at [at] without moving the series. Remembered so a reboot
     * re-arms it; dropped once the reminder is completed, deleted or given a different time.
     */
    fun snooze(context: Context, reminder: ReminderEntity, at: Long) {
        prefs(context).edit().putString("snooze:${reminder.id}", "${reminder.dueAtMillis}:$at").apply()
        AppNotifications.cancel(context, AppNotifications.reminderNotificationId(reminder.id))
        armSnooze(context, reminder, System.currentTimeMillis())
    }

    private fun armSnooze(context: Context, reminder: ReminderEntity, now: Long) {
        val stored = prefs(context).getString("snooze:${reminder.id}", null) ?: return
        val due = stored.substringBefore(':')
        val at = stored.substringAfter(':').toLongOrNull()
        if (at == null || at <= now || due != reminder.dueAtMillis.toString()) {
            forgetSnooze(context, reminder.id)
            return
        }
        setAlarm(context, at, snoozeIntent(context, reminder.id, at))
    }

    private fun forgetSnooze(context: Context, reminderId: Long) {
        prefs(context).edit().remove("snooze:$reminderId").apply()
    }

    /** Records that the alert for [occurrence] reached the tray, so a reboot doesn't post it again. */
    fun markDelivered(context: Context, reminderId: Long, occurrence: Long) {
        if (AppNotifications.canPost(context)) {
            prefs(context).edit().putLong("delivered:$reminderId", occurrence).apply()
        }
    }

    /**
     * The occurrence of [reminder] that came due in the last day and never rang (the phone was off),
     * or null. Returns its alert time.
     */
    fun missedAlertMillis(context: Context, reminder: ReminderEntity, now: Long = System.currentTimeMillis()): Long? {
        if (reminder.isCompleted) return null
        var at = alertTimeMillis(reminder) ?: return null
        if (at > now) return null
        val windowStart = now - MISSED_WINDOW_MILLIS
        if (reminder.repeatRule != Repeat.NONE && at < windowStart) {
            // The row may be far behind; only an occurrence inside the window matters.
            at = nextAlertMillis(reminder, windowStart)?.takeIf { it <= now } ?: return null
        }
        if (now - at > MISSED_WINDOW_MILLIS) return null
        return at.takeIf { prefs(context).getLong("delivered:${reminder.id}", Long.MIN_VALUE) < it }
    }

    private fun millis(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @SuppressLint("ScheduleExactAlarm")
    private fun setAlarm(context: Context, at: Long, pending: PendingIntent) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        } catch (e: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerGeofence(context: Context, reminder: ReminderEntity) {
        val lat = reminder.placeLatitude ?: return
        val lon = reminder.placeLongitude ?: return
        val transition = when (reminder.placeTrigger) {
            ReminderEntity.TRIGGER_ARRIVE -> Geofence.GEOFENCE_TRANSITION_ENTER
            ReminderEntity.TRIGGER_LEAVE -> Geofence.GEOFENCE_TRANSITION_EXIT
            else -> return
        }
        if (!Locations.hasPrecise(context) || !Locations.hasBackground(context)) return
        val fence = Geofence.Builder()
            .setRequestId(geofenceId(reminder.id))
            .setCircularRegion(lat, lon, reminder.placeRadiusMeters.coerceIn(100, 1000).toFloat())
            .setTransitionTypes(transition)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofence(fence)
            .build()
        runCatching {
            LocationServices.getGeofencingClient(context)
                .addGeofences(request, GeofenceReceiver.pending(context))
                .addOnFailureListener { Log.w(TAG, "Geofence for reminder ${reminder.id} failed: ${it.message}") }
        }.onFailure { Log.w(TAG, "Geofence for reminder ${reminder.id} failed: ${it.message}") }
    }

    fun geofenceId(reminderId: Long) = "reminder:$reminderId"

    fun reminderIdFromGeofence(requestId: String): Long? = requestId.removePrefix("reminder:").toLongOrNull()

    private fun alarmIntent(context: Context, reminderId: Long, occurrence: Long? = null): PendingIntent =
        broadcast(context, reminderId, occurrence, action = null)

    /** A different action makes this a separate alarm from the series' own. */
    private fun snoozeIntent(context: Context, reminderId: Long, occurrence: Long? = null): PendingIntent =
        broadcast(context, reminderId, occurrence, action = "com.example.timely.SNOOZED_ALARM")

    private fun broadcast(context: Context, reminderId: Long, occurrence: Long?, action: String?): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java)
            .setAction(action)
            .putExtra(AppNotifications.EXTRA_REMINDER_ID, reminderId)
        if (occurrence != null) intent.putExtra(EXTRA_OCCURRENCE, occurrence)
        return PendingIntent.getBroadcast(
            context, reminderId.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
