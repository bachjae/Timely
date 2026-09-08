package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.repository.SampleDataProvider
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.dialogueFor
import com.example.domain.notifications.BlockActionReceiver
import com.example.ui.mascot.TimmyArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * Timmy on the home screen: his current face, a line about the day, and the next thing due.
 *
 * The widget reads the same data the app does and derives the mood through the same
 * [GamificationEngine] the Timmy tab uses, so the face on the home screen is never telling a
 * different story from the one inside the app.
 *
 * Android has no general lock-screen widget API, so this is home-screen only. The launcher also
 * refreshes it at most every 30 minutes on its own, which is why [refresh] exists: the app calls
 * it whenever the schedule actually changes.
 */
class TimmyWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id -> render(context, appWidgetManager, id) }
    }

    private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
        // A widget update has no lifecycle to hang a coroutine off, so this uses its own scope and
        // pushes the finished RemoteViews when the read completes. The placeholder below is what
        // the launcher shows for the fraction of a second in between.
        scope.launch {
            val views = RemoteViews(context.packageName, R.layout.widget_timmy)
            val state = readState(context)

            views.setImageViewResource(R.id.widget_timmy, TimmyArt.forMood(state.mood))
            views.setTextViewText(R.id.widget_phrase, state.phrase)
            views.setTextViewText(R.id.widget_detail, state.detail)
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
            // The tick has its own target so the rest of the widget still opens the app. Hidden
            // when there is nothing to tick, because a button that does nothing is worse than
            // no button.
            views.setViewVisibility(
                R.id.widget_tick,
                if (state.hasSomethingToTick) android.view.View.VISIBLE else android.view.View.GONE
            )
            views.setOnClickPendingIntent(R.id.widget_tick, tickNextIntent(context))

            manager.updateAppWidget(widgetId, views)
        }
    }

    private data class WidgetState(
        val mood: com.example.domain.gamification.HamsterMood,
        val phrase: String,
        val detail: String,
        val hasSomethingToTick: Boolean
    )

    private suspend fun readState(context: Context): WidgetState {
        val database = AppDatabase.getDatabase(context)
        val today = SampleDataProvider.getTodayDateString()
        val nowMinutes = SampleDataProvider.getNowMinutesOfDay()

        val todayTasks = (database.taskBlockDao().getTasksForDate(today).firstOrNull() ?: emptyList())
            .filter { !it.isBacklog }
        val profile = database.mascotProfileDao().getProfile()
            ?: com.example.data.local.MascotProfileEntity(id = 0)

        val mood = GamificationEngine.evaluateMood(
            todayTasks, profile, nowMinutes, System.currentTimeMillis()
        )
        val context2 = GamificationEngine.buildMoodContext(todayTasks, nowMinutes)

        val done = todayTasks.count { it.isCompleted }
        val next = todayTasks
            .filter { !it.isCompleted && it.startTimeMinutes >= nowMinutes }
            .minByOrNull { it.startTimeMinutes }

        val detail = when {
            todayTasks.isEmpty() -> "Nothing planned yet"
            next != null -> "Next: ${next.title} at ${formatTime(next.startTimeMinutes)}"
            else -> "$done of ${todayTasks.size} done"
        }

        val inProgress = todayTasks.any {
            !it.isCompleted &&
                it.startTimeMinutes <= nowMinutes &&
                nowMinutes < it.startTimeMinutes + it.durationMinutes
        }

        return WidgetState(
            mood = mood,
            phrase = mood.dialogueFor(context2),
            detail = detail,
            hasSomethingToTick = inProgress || next != null
        )
    }

    private fun formatTime(minutes: Int): String {
        val hours = (minutes / 60) % 24
        val mins = minutes % 60
        val suffix = if (hours >= 12) "PM" else "AM"
        val display = if (hours % 12 == 0) 12 else hours % 12
        return String.format(java.util.Locale.getDefault(), "%d:%02d %s", display, mins, suffix)
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Ticks off whatever is running now, or whatever is next.
     *
     * Carries no task id: the receiver re-chooses, because the launcher may have drawn this
     * widget an hour before the thumb arrived.
     */
    private fun tickNextIntent(context: Context): PendingIntent {
        val intent = Intent(context, BlockActionReceiver::class.java).apply {
            action = BlockActionReceiver.ACTION_COMPLETE_NEXT
            // The receiver ignores the value for this action but requires one to be present, so
            // that a malformed broadcast from anywhere else is dropped rather than acted on.
            putExtra(BlockActionReceiver.EXTRA_TASK_ID, WIDGET_SENTINEL_ID)
        }
        return PendingIntent.getBroadcast(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Stands in for a task id on the widget's tick, which names no particular block. */
        private const val WIDGET_SENTINEL_ID = 1L

        /**
         * Redraws every placed widget now.
         *
         * Called when the schedule changes rather than waiting for the launcher's own half-hourly
         * poll, so ticking a block off updates Timmy's face on the home screen straight away.
         * A no-op when the user has not placed one.
         */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(
                ComponentName(context, TimmyWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, TimmyWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
            )
        }
    }
}
