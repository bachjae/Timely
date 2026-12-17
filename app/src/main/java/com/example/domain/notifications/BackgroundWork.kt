package com.example.domain.notifications

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Single place that registers Timely's recurring background jobs.
 *
 * [schedule] is deliberately failure-tolerant: `WorkManager.getInstance` throws when its startup
 * initializer hasn't run (a test harness, a direct-boot launch, an OEM that strips the default
 * provider), and none of these jobs is worth taking the app down for -- they are conveniences on
 * top of a planner that works fully offline without them.
 */
object BackgroundWork {

    private const val TAG = "TimelyBackgroundWork"
    private const val WORK_MOOD = "timmy_mood_check"
    private const val WORK_LEAVE_BACKSTOP = "timely_leave_backstop"
    private const val WORK_REMINDERS = "timely_task_reminders"
    private const val WORK_CALENDAR_SYNC = "timely_calendar_sync"

    fun schedule(context: Context) {
        try {
            val workManager = WorkManager.getInstance(context)

            // Timmy's old mood check is gone; make sure an upgraded install stops running it.
            workManager.cancelUniqueWork(WORK_MOOD)

            // LeaveAlertWorker re-enqueues itself on a tight cadence near departures. This periodic
            // run only restarts that loop if the OS ever drops it.
            workManager.enqueueUniquePeriodicWork(
                WORK_LEAVE_BACKSTOP,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<LeaveAlertWorker>(30, TimeUnit.MINUTES).build()
            )

            // 15 minutes is WorkManager's floor for periodic work; ScheduleReminderPlanner widens
            // its trigger windows to match so a lead time between wake-ups still fires.
            workManager.enqueueUniquePeriodicWork(
                WORK_REMINDERS,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<TaskReminderWorker>(15, TimeUnit.MINUTES).build()
            )

            workManager.enqueueUniquePeriodicWork(
                WORK_CALENDAR_SYNC,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CalendarSyncWorker>(6, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .build()
            )
        } catch (e: Exception) {
            Log.w(TAG, "Background jobs unavailable; the planner still works without them.", e)
        }
    }
}
