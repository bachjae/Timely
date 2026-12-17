package com.example.domain.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R

/**
 * Every local notification Timely posts goes through here. Nothing leaves the device: WorkManager
 * and AlarmManager wake the app, the app reads its own database, and posts to the tray.
 */
object AppNotifications {

    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_TRAVEL = "travel"
    const val CHANNEL_SCHEDULE = "schedule_reminders"
    const val CHANNEL_DOWNLOADS = "downloads"

    const val EXTRA_ACTION = "timely_action"
    const val ACTION_NAVIGATE = "navigate"
    const val ACTION_OPEN_REMINDER = "open_reminder"
    const val EXTRA_LAT = "lat"
    const val EXTRA_LON = "lon"
    const val EXTRA_NAME = "name"
    const val EXTRA_MODE = "mode"
    const val EXTRA_TARGET_KEY = "target_key"
    const val EXTRA_START_NOW = "start_now"
    const val EXTRA_REMINDER_ID = "reminder_id"

    private const val ID_SCHEDULE_BASE = 5000
    private const val ID_REMINDER_BASE = 20000
    private const val ID_TRAVEL_BASE = 40000

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun reminderNotificationId(reminderId: Long) = ID_REMINDER_BASE + (reminderId % 20000).toInt()
    fun travelNotificationId(targetKey: String) = ID_TRAVEL_BASE + (targetKey.hashCode() and 0x3FFF)

    /** A schedule block about to start. */
    fun postScheduleReminder(context: Context, taskId: Long, title: String, message: String) {
        val id = ID_SCHEDULE_BASE + (taskId % 1000).toInt()
        post(context, id, base(context, CHANNEL_SCHEDULE, title, message, openApp(context, id)))
    }

    /** A reminder that came due, with Complete and Snooze actions. */
    fun postReminder(context: Context, reminderId: Long, title: String, message: String) {
        val id = reminderNotificationId(reminderId)
        val open = openApp(context, id) {
            putExtra(EXTRA_ACTION, ACTION_OPEN_REMINDER)
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val builder = base(context, CHANNEL_REMINDERS, title, message, open)
            .addAction(0, "Complete", ReminderActionReceiver.pending(context, reminderId, ReminderActionReceiver.ACTION_COMPLETE))
            .addAction(0, "Snooze 10 min", ReminderActionReceiver.pending(context, reminderId, ReminderActionReceiver.ACTION_SNOOZE))
        post(context, id, builder)
    }

    /**
     * "Leave in 15 min" / "Leave now". Navigate starts guidance; tapping the body opens the
     * route preview. Re-posting for the same target replaces the earlier stage.
     */
    fun postLeaveAlert(
        context: Context,
        targetKey: String,
        title: String,
        body: String,
        latitude: Double,
        longitude: Double,
        destinationName: String,
        mode: String
    ) {
        val id = travelNotificationId(targetKey)
        fun navIntent(startNow: Boolean, requestCode: Int) = openApp(context, requestCode) {
            putExtra(EXTRA_ACTION, ACTION_NAVIGATE)
            putExtra(EXTRA_LAT, latitude)
            putExtra(EXTRA_LON, longitude)
            putExtra(EXTRA_NAME, destinationName)
            putExtra(EXTRA_MODE, mode)
            putExtra(EXTRA_TARGET_KEY, targetKey)
            putExtra(EXTRA_START_NOW, startNow)
        }
        val builder = base(context, CHANNEL_TRAVEL, title, body, navIntent(false, id))
            .addAction(0, "Navigate", navIntent(true, id + 1))
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
        post(context, id, builder)
    }

    fun cancel(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    private fun base(context: Context, channel: String, title: String, message: String, content: PendingIntent) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_timely)
            .setColor(0xFFF8F8F8.toInt())
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(content)
            .setAutoCancel(true)

    private fun openApp(context: Context, requestCode: Int, extras: Intent.() -> Unit = {}): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            extras()
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun post(context: Context, id: Int, builder: NotificationCompat.Builder) {
        if (!canPost(context)) return
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(id, builder.build())
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.deleteNotificationChannel("timmy_checkins")
        listOf(
            NotificationChannel(CHANNEL_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders when they come due or when you reach a place."
            },
            NotificationChannel(CHANNEL_TRAVEL, "Travel", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When to leave to arrive on time."
            },
            NotificationChannel(CHANNEL_SCHEDULE, "Schedule", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A heads-up before a block starts."
            },
            NotificationChannel(CHANNEL_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress of the on-device AI model download."
            }
        ).forEach { if (manager.getNotificationChannel(it.id) == null) manager.createNotificationChannel(it) }
    }
}
