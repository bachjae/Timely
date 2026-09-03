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
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.data.repository.SampleDataProvider
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.HamsterMood
import com.example.domain.gamification.dialogueFor
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.TimeUnit

/**
 * Periodic background check of Timmy's mood -- fires a local notification (no server, no
 * push service) when he's genuinely worried (an overdue block, a schedule collision, or
 * hunger after a long stretch unfed). Cooldown-gated so it nudges, never spams.
 */
class TimmyMoodWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val database = AppDatabase.getDatabase(context)
        val repository = PlannerRepository(database)

        val today = SampleDataProvider.getTodayDateString()
        val nowMinutes = SampleDataProvider.getNowMinutesOfDay()
        val allTasks = repository.getAllTasks().firstOrNull() ?: emptyList()
        val todayTasks = allTasks.filter { it.dateString == today && !it.isBacklog }
        val profile = repository.observeMascotProfile().firstOrNull() ?: return Result.success()

        val mood = GamificationEngine.evaluateMood(todayTasks, profile, nowMinutes, System.currentTimeMillis())
        if (mood != HamsterMood.ANGRY_OVERDUE && mood != HamsterMood.ANXIOUS_OVERLAP && mood != HamsterMood.HUNGRY) {
            return Result.success()
        }

        val prefs = context.getSharedPreferences("timmy_notify", Context.MODE_PRIVATE)
        val cooldownKey = "last_notified_$mood"
        val lastNotified = prefs.getLong(cooldownKey, 0L)
        val cooldownMillis = TimeUnit.HOURS.toMillis(2)
        if (System.currentTimeMillis() - lastNotified < cooldownMillis) {
            return Result.success()
        }

        val moodContext = com.example.domain.gamification.GamificationEngine.buildMoodContext(todayTasks, nowMinutes)
        postNotification(context, profile.name, mood.dialogueFor(moodContext))
        prefs.edit().putLong(cooldownKey, System.currentTimeMillis()).apply()

        return Result.success()
    }

    private fun postNotification(context: Context, mascotName: String, message: String) {
        ensureChannel(context)

        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return // User hasn't granted notification permission -- silently skip, never crash.
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, NOTIFICATION_ID, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$mascotName needs you")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Timmy's Check-ins",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Gentle nudges from Timmy about overdue blocks or schedule conflicts."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "timmy_checkins"
        private const val NOTIFICATION_ID = 4201
        private const val WORK_NAME = "timmy_mood_check"

        /** Schedules the recurring mood check. Safe to call every app launch (replaces, doesn't duplicate). */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TimmyMoodWorker>(30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
