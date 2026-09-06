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
import com.example.MainActivity
import com.example.R

/**
 * Every local notification Timely posts goes through here. Nothing leaves the device: there is no
 * push service, no server and no account -- WorkManager wakes the app, the app reads its own Room
 * database, and posts directly to the system tray.
 */
object AppNotifications {

    const val CHANNEL_TIMMY = "timmy_checkins"
    const val CHANNEL_SCHEDULE = "schedule_reminders"

    private const val ID_TIMMY = 4201
    private const val ID_REMINDER_BASE = 5000

    /** True when the OS will actually show what we post (API 33+ needs the runtime grant). */
    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun postTimmyNudge(context: Context, title: String, message: String) {
        post(context, CHANNEL_TIMMY, ID_TIMMY, title, message, NotificationCompat.PRIORITY_DEFAULT)
    }

    /**
     * Posts a reminder for one scheduled block. The id is derived from the task so a re-run of the
     * worker updates the existing notification instead of stacking duplicates.
     */
    /**
     * Posts one schedule reminder.
     *
     * [variant] separates the kinds of reminder a single block can raise. Keying only on the task
     * meant "leave now" and "starts soon" shared an id, so whichever arrived second silently
     * replaced the first -- and on a block with travel, that is the one telling you to go.
     */
    fun postScheduleReminder(
        context: Context,
        taskId: Long,
        variant: Int,
        title: String,
        message: String
    ) {
        val id = ID_REMINDER_BASE + (taskId % 1000).toInt() * REMINDER_VARIANTS + variant
        post(
            context = context,
            channelId = CHANNEL_SCHEDULE,
            notificationId = id,
            title = title,
            message = message,
            priority = NotificationCompat.PRIORITY_HIGH,
            // Both act on the block from the shade. Opening the app to tick something off is the
            // round trip where the habit dies.
            actions = listOf(
                blockAction(context, id, taskId, BlockActionReceiver.ACTION_COMPLETE, "Done"),
                blockAction(
                    context, id, taskId, BlockActionReceiver.ACTION_SNOOZE,
                    "Snooze ${BlockActionReceiver.SNOOZE_MINUTES}m"
                )
            )
        )
    }

    /** One action button, addressed to [BlockActionReceiver]. */
    private fun blockAction(
        context: Context,
        notificationId: Int,
        taskId: Long,
        action: String,
        label: String
    ): NotificationCompat.Action {
        val intent = Intent(context, BlockActionReceiver::class.java).apply {
            this.action = action
            putExtra(BlockActionReceiver.EXTRA_TASK_ID, taskId)
            putExtra(BlockActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            // Distinct per action, or the second would reuse the first's extras.
            notificationId * 8 + action.hashCode().and(7),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action.Builder(0, label, pending).build()
    }

    /** How many distinct reminders one block can have outstanding. See [postScheduleReminder]. */
    private const val REMINDER_VARIANTS = 4

    private fun post(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        message: String,
        priority: Int,
        actions: List<NotificationCompat.Action> = emptyList()
    ) {
        if (!canPost(context)) return
        ensureChannels(context)

        val openApp = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openApp,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(priority)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .also { builder -> actions.forEach(builder::addAction) }
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notificationId, notification)
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (manager.getNotificationChannel(CHANNEL_TIMMY) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_TIMMY, "Timmy's Check-ins", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Gentle nudges from Timmy about overdue blocks or schedule conflicts."
                }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_SCHEDULE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_SCHEDULE, "Schedule Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Heads-up before a block starts, and when it's time to leave for one."
                }
            )
        }
    }
}
