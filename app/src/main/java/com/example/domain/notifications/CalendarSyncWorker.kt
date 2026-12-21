package com.example.domain.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository

/**
 * Keeps subscribed calendar feeds fresh in the background so an event moved on the user's real
 * calendar shows up here without them opening the sync hub.
 */
class CalendarSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repository = PlannerRepository(AppDatabase.getDatabase(applicationContext), applicationContext)
        if (!repository.getSettingsOnce().autoSyncCalendarsEnabled) return Result.success()

        val outcomes = repository.syncAllCalendars()
        // A feed that failed is worth a few more attempts on WorkManager's backoff; one that stays
        // broken shows its error in the hub and waits for the next periodic run.
        return if (outcomes.any { !it.isSuccess } && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
