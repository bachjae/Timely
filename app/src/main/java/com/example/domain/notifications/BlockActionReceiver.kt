package com.example.domain.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.AppDatabase
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.data.repository.SampleDataProvider
import com.example.widget.TimmyWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * Acting on a block without opening the app.
 *
 * Two places send here, for the same reason: a reminder that can only be dismissed, and a widget
 * that can only be looked at, both make you open the app to do a thing that takes one tap. That
 * round trip is where the habit dies.
 *
 * Everything here is a single, reversible edit to one row. Nothing destructive is reachable from
 * a notification or a home screen — the worst a stray tap can do is tick something off, which the
 * app can un-tick.
 */
class BlockActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, 0L)
        if (taskId <= 0L) return
        val action = intent.action ?: return

        // goAsync keeps the process alive across the database write. Without it the receiver can
        // return before the coroutine runs and the tap does nothing, intermittently.
        val pending = goAsync()
        scope.launch {
            try {
                val database = AppDatabase.getDatabase(context.applicationContext)
                val repository = PlannerRepository(database, context.applicationContext)
                val task = database.taskBlockDao().getTaskById(taskId)

                when {
                    task == null -> Log.w(TAG, "Action $action for a block that is gone: $taskId")

                    action == ACTION_COMPLETE -> {
                        repository.updateTask(
                            task.copy(
                                isCompleted = true,
                                wasAutoSettled = false,
                                actualMinutesSpent =
                                    if (task.actualMinutesSpent == 0) task.durationMinutes
                                    else task.actualMinutesSpent
                            )
                        )
                        // Seeds are deliberately not awarded here. The ledger is keyed on the
                        // event and the in-app path already pays for it; paying from two places
                        // means auditing both every time the economy changes.
                    }

                    action == ACTION_SNOOZE -> {
                        val pushedTo = (task.startTimeMinutes + SNOOZE_MINUTES)
                            .coerceAtMost(24 * 60 - task.durationMinutes)
                        repository.updateTask(task.copy(startTimeMinutes = pushedTo.coerceAtLeast(0)))
                    }

                    action == ACTION_COMPLETE_NEXT -> {
                        // The widget knows what it drew, but a lot can happen between the launcher
                        // drawing it and a thumb arriving, so the block is re-chosen here rather
                        // than trusted from the intent.
                        val next = nextBlockToday(database)
                        if (next != null) {
                            repository.updateTask(
                                next.copy(
                                    isCompleted = true,
                                    wasAutoSettled = false,
                                    actualMinutesSpent =
                                        if (next.actualMinutesSpent == 0) next.durationMinutes
                                        else next.actualMinutesSpent
                                )
                            )
                        }
                    }
                }

                if (action != ACTION_COMPLETE_NEXT) {
                    NotificationManagerCompat.from(context)
                        .cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
                }
                TimmyWidgetProvider.refresh(context)
            } catch (error: Exception) {
                Log.e(TAG, "Block action $action failed", error)
            } finally {
                pending.finish()
            }
        }
    }

    /**
     * The block a person means by "the next one".
     *
     * Whatever is running right now if something is, otherwise the soonest still to come. Not
     * simply the earliest unfinished block: at half past two that would be the nine o'clock one
     * you already missed, and ticking that is never what the tap meant.
     */
    private suspend fun nextBlockToday(database: AppDatabase): TaskBlockEntity? {
        val today = SampleDataProvider.getTodayDateString()
        val nowMinutes = SampleDataProvider.getNowMinutesOfDay()
        val open = (database.taskBlockDao().getTasksForDate(today).firstOrNull() ?: emptyList())
            .filter { !it.isBacklog && !it.isCompleted }

        return open.firstOrNull {
            it.startTimeMinutes <= nowMinutes && nowMinutes < it.startTimeMinutes + it.durationMinutes
        } ?: open.filter { it.startTimeMinutes >= nowMinutes }.minByOrNull { it.startTimeMinutes }
    }

    companion object {
        private const val TAG = "BlockAction"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        const val ACTION_COMPLETE = "com.example.action.COMPLETE_BLOCK"
        const val ACTION_SNOOZE = "com.example.action.SNOOZE_BLOCK"
        const val ACTION_COMPLETE_NEXT = "com.example.action.COMPLETE_NEXT_BLOCK"

        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"

        /** Long enough to finish what you are doing, short enough not to be a way of avoiding it. */
        const val SNOOZE_MINUTES = 15
    }
}
