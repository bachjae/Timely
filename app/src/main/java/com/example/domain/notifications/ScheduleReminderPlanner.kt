package com.example.domain.notifications

import com.example.data.local.TaskBlockEntity

/**
 * Decides which schedule reminders are due right now. Kept free of Android types so the timing
 * rules -- the part that is easy to get subtly wrong -- can be unit-tested directly.
 */
object ScheduleReminderPlanner {

    enum class Kind { STARTING_SOON }

    data class Reminder(
        val task: TaskBlockEntity,
        val kind: Kind,
        val minutesUntil: Int
    ) {
        /**
         * Stable identity, so a reminder fires once even though the worker runs repeatedly. A block
         * moved to another time gets a new one and is announced again.
         */
        val dedupeKey: String get() = "${task.dateString}:${task.id}:$kind:${task.startTimeMinutes}"

        val title: String
            get() = "Starting soon"

        val message: String
            get() = if (minutesUntil <= 0) "\"${task.title}\" starts now."
            else "\"${task.title}\" starts in $minutesUntil min."
    }

    /**
     * The worker can only wake on WorkManager's 15-minute minimum cadence, so a reminder is
     * considered due across a window rather than at an exact minute -- otherwise a lead time that
     * falls between two wake-ups would silently never fire. Each reminder is still posted only
     * once, via [Reminder.dedupeKey].
     */
    const val WAKE_CADENCE_MINUTES = 15

    fun dueReminders(
        tasks: List<TaskBlockEntity>,
        nowMinutes: Int,
        leadMinutes: Int,
        alreadyNotified: Set<String>
    ): List<Reminder> {
        val candidates = mutableListOf<Reminder>()

        for (task in tasks) {
            if (task.isCompleted || task.isBacklog) continue

            // Leave alerts are LeaveAlertWorker's job; it measures the route live.

            val alertAt = task.startTimeMinutes - leadMinutes
            if (nowMinutes in (alertAt - WAKE_CADENCE_MINUTES) until task.startTimeMinutes) {
                candidates += Reminder(task, Kind.STARTING_SOON, task.startTimeMinutes - nowMinutes)
            }
        }

        return candidates
            .filter { it.dedupeKey !in alreadyNotified }
            .sortedBy { it.minutesUntil }
    }
}
