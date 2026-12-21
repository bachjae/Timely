package com.example.domain.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.domain.time.Dates
import kotlinx.coroutines.flow.firstOrNull

/**
 * Wakes on WorkManager's cadence, looks at today's real schedule, and posts "starts in N minutes"
 * and "leave now" alerts for blocks coming up. Entirely local: it reads the app's own database.
 */
class TaskReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        post(applicationContext)
        return Result.success()
    }

    companion object {
        private const val PREFS = "timely_reminders"
        private const val KEY_NOTIFIED = "notified_keys"

        /** The worker's whole job, callable without WorkManager. */
        internal suspend fun post(context: Context) {
            val repository = PlannerRepository(AppDatabase.getDatabase(context), context.applicationContext)
            val settings = repository.getSettingsOnce()

            if (!settings.notificationsEnabled || !settings.taskRemindersEnabled) return
            if (!AppNotifications.canPost(context)) return

            val today = Dates.today()
            val nowMinutes = Dates.nowMinutesOfDay()
            val todayTasks = (repository.getAllTasks().firstOrNull() ?: emptyList())
                .filter { it.dateString == today && !it.isBacklog }

            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // Yesterday's keys are dead weight; the date prefix makes them easy to drop.
            val notified = prefs.getStringSet(KEY_NOTIFIED, emptySet())
                .orEmpty()
                .filter { it.startsWith("$today:") }
                .toMutableSet()

            val due = ScheduleReminderPlanner.dueReminders(
                tasks = todayTasks,
                nowMinutes = nowMinutes,
                leadMinutes = settings.reminderLeadMinutes,
                alreadyNotified = notified
            )

            for (reminder in due) {
                AppNotifications.postScheduleReminder(
                    context = context,
                    taskId = reminder.task.id,
                    title = reminder.title,
                    message = reminder.message
                )
                notified += reminder.dedupeKey
            }

            prefs.edit().putStringSet(KEY_NOTIFIED, notified).apply()
        }
    }
}
