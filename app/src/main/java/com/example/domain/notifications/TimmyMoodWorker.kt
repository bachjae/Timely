package com.example.domain.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.repository.PlannerRepository
import com.example.data.repository.SampleDataProvider
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.HamsterMood
import com.example.domain.gamification.dialogueFor
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.TimeUnit

/**
 * Periodic check of Timmy's mood -- posts a local notification (no server, no push service) when
 * he's genuinely worried: an overdue block, a schedule collision, or hunger after a long stretch
 * unfed. Cooldown-gated so it nudges rather than spams.
 */
class TimmyMoodWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val repository = PlannerRepository(AppDatabase.getDatabase(context), context.applicationContext)
        val settings = repository.getSettingsOnce()

        if (!settings.notificationsEnabled || !settings.moodNudgesEnabled) return Result.success()
        if (!AppNotifications.canPost(context)) return Result.success()

        val today = SampleDataProvider.getTodayDateString()
        val nowMinutes = SampleDataProvider.getNowMinutesOfDay()
        val todayTasks = (repository.getAllTasks().firstOrNull() ?: emptyList())
            .filter { it.dateString == today && !it.isBacklog }
        val profile = repository.observeMascotProfile().firstOrNull() ?: return Result.success()

        val now = System.currentTimeMillis()
        val mood = GamificationEngine.evaluateMood(todayTasks, profile, nowMinutes, now)
        if (mood !in NUDGE_WORTHY_MOODS) return Result.success()

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cooldownKey = "last_notified_$mood"
        if (now - prefs.getLong(cooldownKey, 0L) < COOLDOWN_MILLIS) return Result.success()

        val moodContext = GamificationEngine.buildMoodContext(todayTasks, nowMinutes)
        AppNotifications.postTimmyNudge(
            context = context,
            title = "${profile.name} needs you",
            message = mood.dialogueFor(moodContext)
        )
        prefs.edit().putLong(cooldownKey, now).apply()

        return Result.success()
    }

    companion object {
        private const val PREFS = "timmy_notify"
        private val COOLDOWN_MILLIS = TimeUnit.HOURS.toMillis(2)

        private val NUDGE_WORTHY_MOODS = setOf(
            HamsterMood.ANGRY_OVERDUE,
            HamsterMood.ANXIOUS_OVERLAP,
            HamsterMood.HUNGRY
        )
    }
}
