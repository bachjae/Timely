package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.notifications.AppNotifications
import com.example.domain.time.Dates
import com.example.domain.travel.TravelTargets
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            block()
        } catch (e: Exception) {
            Log.e("TimelyWidgets", "Widget action failed", e)
        } finally {
            pending.finish()
        }
    }
}

abstract class TimelyProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                runAsync { TimelyWidgets.refresh(context) }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        runAsync { TimelyWidgets.refresh(context) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        runAsync { TimelyWidgets.refresh(context) }
    }
}

class TodayWidgetProvider : TimelyProvider()
class NextWidgetProvider : TimelyProvider()

class WidgetActionReceiver : BroadcastReceiver() {
    internal fun shouldToggle(intent: Intent, task: TaskBlockEntity): Boolean =
        intent.getBooleanExtra("complete", !task.isCompleted) != task.isCompleted

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra("id", -1L)
        if (id < 0) return
        runAsync {
            val db = AppDatabase.getDatabase(context)
            val repo = PlannerRepository(db, context.applicationContext)
            when (intent.action) {
                "task" -> db.taskBlockDao().getTaskById(id)?.let { task ->
                    if (shouldToggle(intent, task)) repo.toggleTask(task)
                }
                "reminder" -> {
                    repo.completeReminder(id)
                    AppNotifications.cancel(context, AppNotifications.reminderNotificationId(id))
                }
            }
            TimelyWidgets.refresh(context)
        }
    }
}

object TimelyWidgets {
    const val EXTRA_ADD = "com.example.widget.ADD"
    private val refreshLock = Mutex()
    private val slots = listOf(
        Slot(R.id.row_0, R.id.check_0, R.id.title_0, R.id.time_0),
        Slot(R.id.row_1, R.id.check_1, R.id.title_1, R.id.time_1),
        Slot(R.id.row_2, R.id.check_2, R.id.title_2, R.id.time_2),
        Slot(R.id.row_3, R.id.check_3, R.id.title_3, R.id.time_3),
        Slot(R.id.row_4, R.id.check_4, R.id.title_4, R.id.time_4),
        Slot(R.id.row_5, R.id.check_5, R.id.title_5, R.id.time_5)
    )
    private data class Slot(val row: Int, val check: Int, val title: Int, val time: Int)

    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        try {
            refreshLock.withLock { render(context.applicationContext) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("TimelyWidgets", "Could not refresh widgets", e)
        }
    }

    private suspend fun render(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val todayIds = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
        val nextIds = manager.getAppWidgetIds(ComponentName(context, NextWidgetProvider::class.java))
        if (todayIds.isEmpty() && nextIds.isEmpty()) return

        val db = AppDatabase.getDatabase(context)
        val now = System.currentTimeMillis()
        val date = Dates.toLocalDateTime(now).toLocalDate()
        val tasks = db.taskBlockDao().getAllTasks().first()
        val departures = db.departureEstimateDao().getAll()
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setAction("com.example.widget.OPEN"),
            PendingIntent.FLAG_IMMUTABLE)
        fun height(id: Int) = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)

        if (todayIds.isNotEmpty()) {
            val reminders = db.reminderDao().getOpen()
            val add = PendingIntent.getActivity(context, 1,
                Intent(context, MainActivity::class.java).setAction(EXTRA_ADD).putExtra(EXTRA_ADD, true), PendingIntent.FLAG_IMMUTABLE)
            for (id in todayIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_today)
                views.setOnClickPendingIntent(R.id.widget_panel, open)
                views.setOnClickPendingIntent(R.id.widget_add, add)
                views.setTextViewText(R.id.widget_date, date.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)))
                val capacity = ((height(id).takeIf { it > 0 } ?: 180) - 42) / 23
                val rows = WidgetRows.build(tasks, reminders, departures, now, capacity)
                views.show(R.id.widget_empty, rows.isEmpty())
                slots.forEachIndexed { index, slot ->
                    val row = rows.getOrNull(index)
                    views.show(slot.row, row != null)
                    if (row != null) {
                        views.check(context, slot.check, row)
                        views.setOnClickPendingIntent(slot.title, open)
                        views.setTextViewText(slot.title, styled(row.title, if (row.done) StrikethroughSpan() else null))
                        views.setTextColor(slot.title, if (row.done) 0x80FFFFFF.toInt() else -1)
                        views.setTextViewText(slot.time, styled(row.time, if (row.leave) StyleSpan(Typeface.BOLD) else null))
                    }
                }
                manager.updateAppWidget(id, views)
            }
        }
        // The DAO orders blocks by date and start time. Include an ongoing block.
        if (nextIds.isEmpty()) return
        val next = WidgetRows.next(tasks, now)
        // Once it has started you are there: no "Leave now" from a stale estimate.
        val estimate = next?.takeIf { WidgetRows.upcoming(it, now) }
            ?.let { task -> departures.find { it.targetKey == TravelTargets.taskKey(task.id) && it.arrivalMillis > now } }
        for (id in nextIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_next)
            views.setOnClickPendingIntent(R.id.widget_panel, open)
            views.bindNext(context, next, estimate, now, height(id) in 1..65)
            manager.updateAppWidget(id, views)
        }
    }

    private fun RemoteViews.bindNext(
        context: Context, task: TaskBlockEntity?, estimate: DepartureEstimateEntity?, now: Long, compact: Boolean
    ) {
        show(R.id.next_check, task != null)
        show(R.id.next_time, task != null && (!compact || estimate == null))
        show(R.id.next_leave, task != null && estimate != null)
        setTextViewText(R.id.next_title, task?.title ?: context.getString(R.string.widget_free))
        if (task == null) return
        val range = WidgetRows.range(task, now)
        setTextViewText(R.id.next_time, range)
        check(context, R.id.next_check, WidgetRows.Row(task.id, task.title, range))
        if (estimate != null) {
            val leave = if (estimate.departureMillis <= now) "Leave now"
                else "Leave by " + WidgetRows.clock(estimate.departureMillis)
            val day = Dates.toLocalDateTime(estimate.departureMillis).toLocalDate()
            val today = Dates.toLocalDateTime(now).toLocalDate()
            val prefix = if (compact && day > today) Dates.relativeDay(day, today, Locale.US) + " · " else ""
            setTextViewText(R.id.next_leave, prefix + leave)
        }
    }

    private fun RemoteViews.show(id: Int, visible: Boolean) =
        setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

    private fun styled(text: String, span: Any?) = SpannableString(text).apply {
        if (span != null && text.isNotEmpty()) setSpan(span, 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun RemoteViews.check(context: Context, viewId: Int, row: WidgetRows.Row) {
        setImageViewResource(viewId, if (row.done) R.drawable.ic_widget_check_on else R.drawable.ic_widget_check_off)
        setContentDescription(viewId, context.getString(if (row.done) R.string.widget_undo else R.string.widget_done, row.title))
        val kind = if (row.reminder) "reminder" else "task"
        val intent = Intent(context, WidgetActionReceiver::class.java)
            .setAction(kind).setData(android.net.Uri.parse("timely://widget/$kind/${row.id}/${!row.done}"))
            .putExtra("id", row.id).putExtra("complete", !row.done)
        setOnClickPendingIntent(viewId, PendingIntent.getBroadcast(context, viewId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }
}
