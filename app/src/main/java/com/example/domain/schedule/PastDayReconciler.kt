package com.example.domain.schedule

import com.example.data.local.TaskBlockEntity

/**
 * Settles days that have finished.
 *
 * A block left unticked on a day that has passed is not still pending -- the day is over. Leaving
 * it open made Timmy permanently cross about a Tuesday nobody could do anything about any more,
 * and made every past day read as a failure.
 *
 * So a past block that was never moved elsewhere is marked done, with two deliberate limits:
 *
 * - It earns nothing. Seeds are for work the user actually reported finishing; paying out for
 *   time simply passing would make the economy meaningless, and would be a lie about what
 *   happened. The ledger is never touched here.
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
            .map { it.copy(isCompleted = true, isDefensiveLocked = false) }

    private fun TaskBlockEntity.needsSettling(todayDateString: String): Boolean =
        !isBacklog &&
            !isCompleted &&
            dateString.isNotBlank() &&
            dateString < todayDateString

    /**
     * True when a block was auto-settled rather than genuinely finished.
     *
     * A settled block has no logged minutes against it, which is what tells the two apart when the
     * analytics ask how much of the plan was actually done.
     */
    fun wasAutoSettled(task: TaskBlockEntity, todayDateString: String): Boolean =
        task.isCompleted && task.actualMinutesSpent == 0 && task.dateString < todayDateString
}
