package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity

/**
 * Settles days that have finished.
 *
 * A block left unticked on a day that has passed is not still pending -- the day is over. Leaving
 * it open made Timmy permanently cross about a Tuesday nobody could do anything about any more,
 * and made every past day read as a failure.
 *
 * So a past block that was never moved elsewhere is marked done, with three deliberate limits:
 *
 * - It earns nothing. Seeds are for work the user actually reported finishing; paying out for
 *   time simply passing would make the economy meaningless, and would be a lie about what
 *   happened. The ledger is never touched here.
 * - It is flagged as auto-settled, so nothing that judges effort counts it. Without that flag the
 *   streak read plain `isCompleted` and therefore scored every past day at 100% -- an unbreakable
 *   streak, a freeze that could never be spent, and a wager that always paid double.
 * - Nothing is recorded against `actualMinutesSpent`, so Planned vs. Actual keeps showing real
 *   logged effort rather than inflating itself overnight.
 *
 * Blocks still in the backlog are left alone: an unscheduled task has no day to have passed.
 */
object PastDayReconciler {

    /**
     * The blocks that need settling, already updated. Returns only rows that actually changed, so
     * a caller can skip the write entirely on the common day where nothing is outstanding.
     *
     * @param todayDateString today, as `yyyy-MM-dd`. String comparison is exact for this format,
     *   and avoids parsing every row on every pass.
     */
    fun settle(tasks: List<TaskBlockEntity>, todayDateString: String): List<TaskBlockEntity> =
        tasks.filter { it.needsSettling(todayDateString) }
            .map { it.copy(isCompleted = true, isDefensiveLocked = false, wasAutoSettled = true) }

    private fun TaskBlockEntity.needsSettling(todayDateString: String): Boolean =
        !isBacklog &&
            !isCompleted &&
            dateString.isNotBlank() &&
            dateString < todayDateString

    /**
     * True when a block was auto-settled rather than genuinely finished.
     *
     * Reads the flag rather than inferring it from zero logged minutes: the old heuristic happened
     * to work only because ticking a block writes its planned duration into `actualMinutesSpent`,
     * which is a coincidence of an unrelated feature and not something to hang the streak on.
     */
    fun wasAutoSettled(task: TaskBlockEntity): Boolean = task.wasAutoSettled

    /** Blocks the user genuinely finished -- the only ones that count towards a streak or a wager. */
    fun genuinelyCompleted(tasks: List<TaskBlockEntity>): List<TaskBlockEntity> =
        tasks.filter { it.isCompleted && !it.wasAutoSettled }
}
