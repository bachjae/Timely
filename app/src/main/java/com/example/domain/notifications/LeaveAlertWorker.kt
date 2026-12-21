package com.example.domain.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import com.example.domain.travel.LeaveAlertPlanner
import com.example.domain.travel.TravelMode
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.TimeUnit

/**
 * The "when do I leave" loop. Re-measures every upcoming journey from the phone's position,
 * stores the departure times, posts "Leave in 15 min" / "Leave now", then re-enqueues itself:
 * rarely when departures are far off, every 5 minutes in the final hour.
 */
class LeaveAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        val estimates = repo.refreshDepartures(allowNetwork = true)
        val settings = repo.getSettingsOnce()

        if (settings.autoTravelEnabled && settings.notificationsEnabled && settings.taskRemindersEnabled && AppNotifications.canPost(context)) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val sent = prefs.getStringSet(KEY_SENT, emptySet()).orEmpty()
                .filter { key -> key.split(':').getOrNull(2)?.toLongOrNull()?.let { it > now - DAY } ?: false }
                .toMutableSet()

            for (due in LeaveAlertPlanner.due(estimates, now, sent)) {
                val e = due.estimate
                val (title, body) = alertText(due)
                val where = e.destinationName.ifBlank { e.title }
                AppNotifications.postLeaveAlert(
                    context, e.targetKey, title, body,
                    e.destinationLatitude, e.destinationLongitude, where, e.travelMode
                )
                sent += due.dedupeKey
            }
            prefs.edit().putStringSet(KEY_SENT, sent).apply()
        }

        enqueue(context, LeaveAlertPlanner.nextCheckMinutes(estimates, System.currentTimeMillis()))
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "timely_leave_check"
        private const val PREFS = "timely_leave_alerts"
        private const val KEY_SENT = "sent"
        private const val DAY = 24 * 60 * 60 * 1000L

        /** The notification's title and body. */
        fun alertText(due: LeaveAlertPlanner.Due): Pair<String, String> {
            val e = due.estimate
            val title = when (due.alert) {
                LeaveAlertPlanner.Alert.LEAVE_NOW -> "Leave now"
                LeaveAlertPlanner.Alert.LEAVE_SOON -> "Leave in ${due.minutesLeft} min"
            }
            val arrive = Dates.toLocalDateTime(e.arrivalMillis).toLocalTime()
                .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
            val mode = if (e.travelMode.equals("TRANSIT", ignoreCase = true)) "transit"
                else TravelMode.from(e.travelMode).label.lowercase()
            val where = e.destinationName.ifBlank { e.title }
            val body = "${e.title} · $where · ${e.travelMinutes} min $mode · Arrive by $arrive" +
                if (e.isLive) "" else " · Estimate"
            return title to body
        }

        fun enqueue(context: Context, delayMinutes: Long) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE,
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<LeaveAlertWorker>()
                        .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                        .build()
                )
            }
        }

        /** Called when a journey is started or its target is completed, so its alert disappears. */
        fun dismiss(context: Context, targetKey: String) {
            AppNotifications.cancel(context, AppNotifications.travelNotificationId(targetKey))
        }
    }
}
