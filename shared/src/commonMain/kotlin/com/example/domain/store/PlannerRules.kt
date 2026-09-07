package com.example.domain.store

import com.example.data.local.TaskBlockEntity
import com.example.domain.companion.DaySummary
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.StreakEngine
import com.example.domain.schedule.PastDayReconciler
import com.example.domain.schedule.Recurrence
import com.example.domain.time.CalendarDate
import kotlinx.coroutines.flow.first

/**
 * The day-closing sequence, written once for both apps.
 *
 * This is the part most likely to drift if each platform wrote its own: the order matters and the
 * order is not obvious. Occurrences are generated before settling, because an occurrence landing
 * on a day that has already passed should be settled in the same pass. Settling runs before the
 * streak, because the streak reads what settling wrote. Both were separate coroutines on Android
 * once, and which ran first was undefined -- so was the result.
 */
object PlannerRules {

    data class RollOver(
        val occurrencesWritten: Int,
        val blocksSettled: Int,
        val messages: List<String>
    )

    /**
     * Brings a store up to date with the calendar: generates repeats, settles days that have
     * finished, and rolls them into the streak.
     *
     * @param today the day the person is living, passed in rather than read, so the sequence can
     *   be tested at any date.
     */
    suspend fun rollOverFinishedDays(store: PlannerStore, today: String = CalendarDate.today()): RollOver {
        val messages = mutableListOf<String>()

        // 1. Repeats first, so an occurrence on a passed day is settled by the step below.
        val horizon = CalendarDate.offset(today, Recurrence.HORIZON_DAYS)
        var written = 0
        val all = store.observeTasksOnce()
        for (seed in all.filter { it.recurrenceRule.isNotBlank() && !it.isBacklog }) {
            val series = all.filter { it.id == seed.id || it.recurrenceParentId == seed.id }
            val missing = Recurrence.missingOccurrences(seed, series, today, horizon)
            if (missing.isNotEmpty()) {
                store.upsertTasks(missing)
                written += missing.size
            }
        }

        // 2. Settle what has passed. Marked, not counted as effort -- see PastDayReconciler.
        val afterRepeats = store.observeTasksOnce()
        val settled = PastDayReconciler.settle(afterRepeats, today)
        if (settled.isNotEmpty()) store.upsertTasks(settled)

        // 3. Roll those days into the streak, reading only what the user genuinely finished.
        val current = store.observeTasksOnce()
        var profile = store.profile() ?: return RollOver(written, settled.size, messages)

        val pastDates = current
            .filter { !it.isBacklog && it.dateString.isNotBlank() && it.dateString < today }
            .map { it.dateString }
            .distinct()
            .sorted()

        for (date in pastDates) {
            if (date <= profile.lastStreakDate) continue
            val dayTasks = current.filter { it.dateString == date && !it.isBacklog }
            val result = StreakEngine.closeDay(
                profile = profile,
                dateString = date,
                plannedBlocks = dayTasks.size,
                completedBlocks = dayTasks.count { it.isCompleted && !it.wasAutoSettled }
            )
            profile = result.profile
            when (result.outcome) {
                StreakEngine.Outcome.FROZEN ->
                    messages += "A freeze covered $date — your ${profile.currentStreakDays}-day streak is intact."
                StreakEngine.Outcome.BROKEN ->
                    messages += "The streak ended on $date. Today starts a new one."
                else -> Unit
            }
        }
        store.saveProfile(profile)

        return RollOver(written, settled.size, messages)
    }

    /**
     * The summary one person's app publishes about their day.
     *
     * Built here rather than on each platform because it is what the other person's companion is
     * computed from: two apps that disagree about what "70% of the day" means will show two
     * different pets, and the whole feature rests on them showing one.
     */
    suspend fun daySummaryFor(
        store: PlannerStore,
        displayName: String,
        today: String = CalendarDate.today(),
        nowMinutes: Int = CalendarDate.nowMinutesOfDay(),
        nowMillis: Long = CalendarDate.nowMillis()
    ): DaySummary {
        val todayTasks = store.tasksOn(today).filter { !it.isBacklog }
        val progress = GamificationEngine.computeDayProgress(todayTasks, nowMinutes)
        val profile = store.profile()

        return DaySummary(
            displayName = displayName,
            dateString = today,
            completedCount = progress.done,
            totalCount = progress.total,
            overdueCount = progress.overdue,
            progressPercent = (progress.fraction * 100).toInt(),
            updatedAtMillis = nowMillis,
            streakDays = profile?.currentStreakDays ?: 0,
            streakFreezes = profile?.streakFreezes ?: 0
        )
    }

    /** One read of everything, for the sequence above. Kept private to make the reads explicit. */
    private suspend fun PlannerStore.observeTasksOnce(): List<TaskBlockEntity> =
        observeTasks().first()
}
