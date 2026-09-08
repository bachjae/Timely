package com.example.domain.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.data.repository.SampleDataProvider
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
        val context = applicationContext
        val repository = PlannerRepository(AppDatabase.getDatabase(context), context.applicationContext)
        val settings = repository.getSettingsOnce()

        if (!settings.notificationsEnabled || !settings.taskRemindersEnabled) return Result.success()
        if (!AppNotifications.canPost(context)) return Result.success()

        val today = SampleDataProvider.getTodayDateString()
        val nowMinutes = SampleDataProvider.getNowMinutesOfDay()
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

        // Read once for the whole pass, not once per reminder: it is the same position either way,
        // and this is only ever the fix the system already had.
        val whereIAm = if (settings.locationAwareRemindersEnabled) {
            WhereYouAre.lastKnown(context)
        } else {
            WhereYouAre.Reading.Unknown
        }

        for (reminder in due) {
            val verdict = if (reminder.kind == ScheduleReminderPlanner.Kind.LEAVE_NOW) {
                WhereYouAre.judge(
                    reading = whereIAm,
                    destinationLat = reminder.task.latitude,
                    destinationLon = reminder.task.longitude,
                    expectedMetres = reminder.task.distanceKm?.times(1000)
                )
            } else {
                WhereYouAre.Verdict.NO_OPINION
            }

            // Already standing in the gym: being told to set off for it is noise. Marked as
            // handled so it does not come round again on the next wake.
            if (verdict == WhereYouAre.Verdict.ALREADY_THERE) {
                notified += reminder.dedupeKey
                continue
            }

            val message = if (verdict == WhereYouAre.Verdict.FURTHER_THAN_PLANNED) {
                reminder.message + " You're further out than that journey assumed — go now."
            } else {
                reminder.message
            }

            AppNotifications.postScheduleReminder(
                context = context,
                taskId = reminder.task.id,
                variant = reminder.kind.ordinal,
                title = reminder.title,
                message = message
            )
            notified += reminder.dedupeKey
        }

        prefs.edit().putStringSet(KEY_NOTIFIED, notified).apply()
        return Result.success()
    }

    companion object {
        private const val PREFS = "timely_reminders"
        private const val KEY_NOTIFIED = "notified_keys"
    }
}
