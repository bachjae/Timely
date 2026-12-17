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
import com.example.domain.time.Dates
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/**
 * Arms the system for a reminder: an exact alarm for its due time, a geofence for its place.
 * Called whenever a reminder is saved, completed or deleted, and after a reboot.
 */
object ReminderScheduler {

    private const val TAG = "ReminderScheduler"
    /** All-day reminders ring at 9:00 on their day. */
    private const val ALL_DAY_ALERT_MINUTES = 9 * 60

    fun sync(context: Context, reminder: ReminderEntity) {
        cancel(context, reminder.id)
        if (reminder.isCompleted) return
        scheduleAlarm(context, reminder)
        registerGeofence(context, reminder)
    }

    fun cancel(context: Context, reminderId: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(alarmIntent(context, reminderId))
        runCatching {
            LocationServices.getGeofencingClient(context).removeGeofences(listOf(geofenceId(reminderId)))
        }
        AppNotifications.cancel(context, AppNotifications.reminderNotificationId(reminderId))
    }

    fun alertTimeMillis(reminder: ReminderEntity): Long? {
        val due = reminder.dueAtMillis ?: return null
        if (!reminder.isAllDay) return due
        val day = Dates.toLocalDateTime(due).toLocalDate()
        return Dates.toMillis(Dates.format(day), ALL_DAY_ALERT_MINUTES)
    }

    @SuppressLint("ScheduleExactAlarm")
    private fun scheduleAlarm(context: Context, reminder: ReminderEntity) {
        val at = alertTimeMillis(reminder) ?: return
        if (at <= System.currentTimeMillis()) return
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = alarmIntent(context, reminder.id)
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
        LocationServices.getGeofencingClient(context)
            .addGeofences(request, GeofenceReceiver.pending(context))
            .addOnFailureListener { Log.w(TAG, "Geofence for reminder ${reminder.id} failed: ${it.message}") }
    }

    fun geofenceId(reminderId: Long) = "reminder:$reminderId"

    fun reminderIdFromGeofence(requestId: String): Long? = requestId.removePrefix("reminder:").toLongOrNull()

    private fun alarmIntent(context: Context, reminderId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            Intent(context, ReminderAlarmReceiver::class.java).putExtra(AppNotifications.EXTRA_REMINDER_ID, reminderId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
