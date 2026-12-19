package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.HabitEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.ValhallaClient
import com.example.domain.ai.PlanVerifier
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.DeviceCalendarReader
import com.example.domain.location.Locations
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.notifications.ReminderScheduler
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.domain.travel.DepartureEngine
import com.example.domain.travel.TravelTargets
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * @param appContext application context, needed to read the phone's own calendars through the
 *   platform's CalendarProvider. Always pass the application context, never an Activity -- the
 *   repository outlives any screen.
 */
class PlannerRepository(
    private val database: AppDatabase,
    private val appContext: Context
) {

    private val taskDao = database.taskBlockDao()
    private val habitDao = database.habitDao()
    private val ritualDao = database.dailyRitualDao()
    private val reminderDao = database.reminderDao()
    private val placeDao = database.savedPlaceDao()
    private val departureDao = database.departureEstimateDao()
    private val subscriptionDao = database.calendarSubscriptionDao()
    private val settingsDao = database.appSettingsDao()

    private val calendarSync = CalendarSyncService(
        taskDao = taskDao,
        subscriptionDao = subscriptionDao,
        fetchDeviceCalendar = { calendarId, from, to ->
            DeviceCalendarReader.readEvents(appContext, calendarId, from, to)
        }
    )

    init {
        // A delayed first-run insert must never overwrite an onboarding choice or profile.
        CoroutineScope(Dispatchers.IO).launch {
            database.withTransaction {
                if (settingsDao.getSettings() == null) settingsDao.upsert(AppSettingsEntity())
            }
        }
    }

    fun getTasksForDate(dateString: String): Flow<List<TaskBlockEntity>> =
        taskDao.getTasksForDate(dateString)

    fun getBacklogTasks(): Flow<List<TaskBlockEntity>> =
        taskDao.getBacklogTasks()

    fun getAllTasks(): Flow<List<TaskBlockEntity>> =
        taskDao.getAllTasks()

    fun getAllHabits(): Flow<List<HabitEntity>> =
        habitDao.getAllHabits()

    fun getRitualForDate(dateString: String): Flow<DailyRitualEntity?> =
        ritualDao.getRitualForDate(dateString)

    fun getAllRituals(): Flow<List<DailyRitualEntity>> =
        ritualDao.getAllRituals()

    suspend fun insertTask(task: TaskBlockEntity): Long =
        taskDao.insertTask(task)

    suspend fun insertTasks(tasks: List<TaskBlockEntity>) =
        taskDao.insertTasks(tasks)

    suspend fun toggleTask(task: TaskBlockEntity) {
        val key = TravelTargets.taskKey(task.id)
        val done = database.withTransaction {
            val current = taskDao.getTaskById(task.id) ?: return@withTransaction false
            val completing = !current.isCompleted
            taskDao.updateTask(current.copy(
                isCompleted = completing,
                actualMinutesSpent = if (completing && current.actualMinutesSpent == 0) {
                    current.durationMinutes
                } else current.actualMinutesSpent
            ))
            if (completing) departureDao.delete(key)
            completing
        }
        if (done) LeaveAlertWorker.dismiss(appContext, key)
    }

    suspend fun updateTask(task: TaskBlockEntity) =
        taskDao.updateTask(task)

    suspend fun deleteTask(task: TaskBlockEntity) =
        deleteTaskById(task.id)

    suspend fun deleteTaskById(id: Long) {
        val key = TravelTargets.taskKey(id)
        database.withTransaction {
            taskDao.deleteTaskById(id)
            departureDao.delete(key)
        }
        LeaveAlertWorker.dismiss(appContext, key)
    }

    suspend fun insertHabit(habit: HabitEntity): Long =
        habitDao.insertHabit(habit)

    suspend fun updateHabit(habit: HabitEntity) =
        habitDao.updateHabit(habit)

    suspend fun deleteHabit(habit: HabitEntity) =
        habitDao.deleteHabit(habit)

    suspend fun saveRitual(ritual: DailyRitualEntity) =
        ritualDao.insertOrUpdate(ritual)

    suspend fun runAutoScheduleForDate(dateString: String) = database.withTransaction {
        val inputs = taskDao.planInputs(dateString)
        val (backlog, scheduled) = inputs.partition { it.isBacklog }
        val fixed = scheduled.filter { PlanVerifier.isFixed(it) }.associateBy { it.id }
        val habits = habitDao.getAllHabits().firstOrNull() ?: emptyList()
        val settings = settingsDao.getSettings() ?: AppSettingsEntity()

        val autoScheduled = AutoSchedulerEngine.autoScheduleDay(
            dateString = dateString,
            currentScheduled = scheduled.map { if (it.id in fixed) it.copy(isPinned = true) else it },
            backlogTasks = backlog.map { it.copy(dateString = dateString) },
            habits = habits,
            allowSplitting = true,
            dayStartMinutes = settings.dayStartMinutes,
            dayEndMinutes = settings.dayEndMinutes
        )

        taskDao.insertTasks(autoScheduled.filter { it.id !in fixed })
        Unit
    }

    /** What [applyPlan] changed, so [undoPlan] can put back exactly that and nothing else. */
    data class AppliedPlan(
        /** Rows as they were before, for every input the plan changed or removed. */
        val before: List<TaskBlockEntity>,
        /** Rows as the plan wrote them, with their real ids. */
        val written: List<TaskBlockEntity>,
        /** Input ids the plan removed. */
        val removed: List<Long>,
        /** Ids of rows the plan created (split halves, habits). */
        val created: List<Long>
    )

    /**
     * Writes a plan made from [inputs] for [date]. In one transaction it first checks the day and
     * the backlog still look exactly like [inputs]; if anything changed since, nothing is written
     * and null is returned. Only changed rows are written.
     */
    suspend fun applyPlan(date: String, inputs: List<TaskBlockEntity>, result: List<TaskBlockEntity>): AppliedPlan? =
        database.withTransaction {
            if (taskDao.planInputs(date).toSet() != inputs.toSet()) return@withTransaction null
            val old = inputs.associateBy { it.id }
            // A plan may only rewrite rows it was given, each once; anything else is a bug upstream.
            val planIds = result.map { it.id }.filter { it != 0L }
            if (planIds.size != planIds.toSet().size || planIds.any { it !in old }) return@withTransaction null
            val kept = result.mapTo(hashSetOf()) { it.id }
            val removed = inputs.map { it.id }.filter { it !in kept }
            removed.forEach { taskDao.deleteTaskById(it) }
            val changed = result.filter { it.id == 0L || old[it.id] != it }
            val ids = taskDao.insertTasks(changed)
            val written = changed.mapIndexed { i, t -> if (t.id == 0L) t.copy(id = ids[i]) else t }
            AppliedPlan(
                before = inputs.filter { it.id in removed || (it.id in kept && result.first { r -> r.id == it.id } != it) },
                written = written,
                removed = removed,
                created = changed.indices.filter { changed[it].id == 0L }.map { ids[it] }
            )
        }

    /**
     * Reverts [plan] if every row it wrote is still as it left it and nothing it removed has come
     * back. Returns false, changing nothing, when something was edited, synced or completed since.
     */
    suspend fun undoPlan(plan: AppliedPlan): Boolean = database.withTransaction {
        if (plan.written.any { taskDao.getTaskById(it.id) != it }) return@withTransaction false
        if (plan.removed.any { taskDao.getTaskById(it) != null }) return@withTransaction false
        plan.created.forEach { taskDao.deleteTaskById(it) }
        taskDao.insertTasks(plan.before)
        true
    }

    /** Writes a plan's rows without checks; for callers that own the whole day. */
    suspend fun applySchedule(result: List<TaskBlockEntity>, replaced: Collection<Long>) = database.withTransaction {
        val kept = result.mapTo(hashSetOf()) { it.id }
        replaced.filter { it != 0L && it !in kept }.forEach { taskDao.deleteTaskById(it) }
        taskDao.insertTasks(result)
    }

    suspend fun recalculateTravelBuffersForDate(dateString: String) =
        rewriteDay(dateString) { AutoSchedulerEngine.insertTravelBuffers(it) }

    suspend fun shiftDelayedEvent(delayedTaskId: Long, extendedMinutes: Int, dateString: String) =
        rewriteDay(dateString) {
            AutoSchedulerEngine.insertTravelBuffers(AutoSchedulerEngine.shiftScheduleForDelayedEvent(delayedTaskId, extendedMinutes, it))
        }

    /**
     * Reads a day's blocks, changes them and writes back only the ones that changed, in one
     * transaction: a tick, a delete or a move made meanwhile is never overwritten by a stale copy.
     */
    private suspend fun rewriteDay(dateString: String, change: (List<TaskBlockEntity>) -> List<TaskBlockEntity>) =
        database.withTransaction {
            val before = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
            val byId = before.associateBy { it.id }
            val changed = change(before).filter { it.id != 0L && byId[it.id] != null && byId[it.id] != it }
            if (changed.isNotEmpty()) taskDao.insertTasks(changed)
        }

    // --- Connected calendars ---

    fun observeCalendarSubscriptions(): Flow<List<CalendarSubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun connectCalendar(url: String, label: String? = null): CalendarSyncService.SyncOutcome =
        calendarSync.subscribeAndSync(url, label)

    /** True when the user has granted read access to the phone's calendars. */
    fun hasDeviceCalendarPermission(): Boolean = DeviceCalendarReader.hasPermission(appContext)

    /** The calendars already on this phone, ready to be ticked in a picker. */
    suspend fun listDeviceCalendars(): List<DeviceCalendarReader.DeviceCalendar> =
        DeviceCalendarReader.listCalendars(appContext)

    suspend fun connectDeviceCalendar(
        calendar: DeviceCalendarReader.DeviceCalendar
    ): CalendarSyncService.SyncOutcome = calendarSync.connectDeviceCalendarAndSync(
        deviceCalendarId = calendar.id,
        label = calendar.displayName,
        accountName = calendar.subtitle
    )

    suspend fun syncAllCalendars(): List<CalendarSyncService.SyncOutcome> = calendarSync.syncAll()

    suspend fun disconnectCalendar(subscriptionId: Long) = calendarSync.unsubscribe(subscriptionId)

    suspend fun setCalendarEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) =
        calendarSync.setEnabled(subscription, enabled)

    // --- Settings ---

    /** Emits null until the settings row exists, so callers can wait rather than assume defaults. */
    fun observeSettings(): Flow<AppSettingsEntity?> = settingsDao.observeSettings()

    suspend fun getSettingsOnce(): AppSettingsEntity = settingsDao.getSettings() ?: AppSettingsEntity()

    suspend fun saveSettings(settings: AppSettingsEntity) = settingsDao.upsert(settings)

    /** Read-modify-write against the persisted row so concurrent toggles can't clobber each other. */
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) = database.withTransaction {
        val current = settingsDao.getSettings() ?: AppSettingsEntity()
        settingsDao.upsert(transform(current))
    }

    // --- Reminders ---

    fun observeReminders(): Flow<List<ReminderEntity>> = reminderDao.observeAll()

    suspend fun getReminder(id: Long): ReminderEntity? = reminderDao.getById(id)

    /** Saves and arms the reminder's alarm and geofence. Returns its id. */
    suspend fun saveReminder(input: ReminderEntity): Long {
        // A new due time or rule set in the editor replaces any snooze anchor.
        val stored = if (input.id == 0L) null else reminderDao.getById(input.id)
        val rescheduled = stored == null || stored.dueAtMillis != input.dueAtMillis || stored.repeatRule != input.repeatRule
        val reminder = if (!rescheduled) input else input.copy(
            repeatAnchorMillis = null,
            repeatAnchorAllDay = false,
            repeatDetail = Repeat.anchoredDetail(input.repeatRule, input.repeatDetail, input.dueAtMillis?.let { Dates.toLocalDateTime(it) })
        )
        val id = reminderDao.upsert(reminder)
        val saved = reminder.copy(id = if (reminder.id == 0L) id else reminder.id)
        ReminderScheduler.sync(appContext, saved)
        if (saved.placeLatitude != null) LeaveAlertWorker.enqueue(appContext, 0)
        return saved.id
    }

    /**
     * Completing a repeating reminder moves it to its next occurrence instead of closing it, the
     * way a recurring reminder should behave.
     */
    suspend fun completeReminder(id: Long) {
        val saved = database.withTransaction {
            val r = reminderDao.getById(id)?.takeUnless { it.isCompleted } ?: return@withTransaction null
            val due = r.dueAtMillis
            var detail = r.repeatDetail
            // The next occurrence still ahead: a daily reminder done 5 days late skips the missed days.
            val next = if (due != null && r.repeatRule != Repeat.NONE) {
                val until = r.repeatUntilMillis?.let { Dates.toLocalDateTime(it) }
                val now = java.time.LocalDateTime.now()
                // Repeats continue from the scheduled time, not from a snoozed one.
                val from = Dates.toLocalDateTime(r.repeatAnchorMillis ?: due)
                // Older reminders on the 29th-31st have no day saved: keep the one they're on.
                if (r.repeatDetail.isBlank() || (r.repeatRule == Repeat.EVERY_N_MONTHS && ':' !in r.repeatDetail)) {
                    detail = Repeat.anchoredDetail(r.repeatRule, r.repeatDetail, from)
                }
                var n = Repeat.next(from, r.repeatRule, detail, until)
                var guard = 0
                while (n != null && !n.isAfter(now) && guard++ < 1_000_000) n = Repeat.next(n, r.repeatRule, detail, until)
                n
            } else null
            val updated = if (next != null) {
                r.copy(
                    dueAtMillis = next.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    repeatAnchorMillis = null,
                    repeatAnchorAllDay = false,
                    isAllDay = if (r.repeatAnchorMillis != null) r.repeatAnchorAllDay else r.isAllDay,
                    repeatDetail = detail,
                    checklist = r.checklist.lines().joinToString("\n") { it.removePrefix("[x] ") }
                )
            } else {
                r.copy(isCompleted = true, completedAtMillis = System.currentTimeMillis(), repeatAnchorMillis = null, repeatAnchorAllDay = false)
            }
            reminderDao.upsert(updated)
            departureDao.delete(TravelTargets.reminderKey(id))
            updated
        } ?: return
        ReminderScheduler.sync(appContext, saved)
        LeaveAlertWorker.dismiss(appContext, TravelTargets.reminderKey(id))
    }

    suspend fun reopenReminder(id: Long) {
        val updated = database.withTransaction {
            val r = reminderDao.getById(id) ?: return@withTransaction null
            r.copy(isCompleted = false, completedAtMillis = null).also { reminderDao.upsert(it) }
        } ?: return
        ReminderScheduler.sync(appContext, updated)
    }

    suspend fun snoozeReminder(id: Long, minutes: Int) {
        val updated = database.withTransaction {
            val r = reminderDao.getById(id) ?: return@withTransaction null
            r.copy(
                dueAtMillis = System.currentTimeMillis() + minutes * 60_000L,
                repeatAnchorMillis = if (r.repeatRule != Repeat.NONE) r.repeatAnchorMillis ?: r.dueAtMillis else null,
                repeatAnchorAllDay = if (r.repeatRule == Repeat.NONE) false else if (r.repeatAnchorMillis != null) r.repeatAnchorAllDay else r.isAllDay,
                isAllDay = false,
                isCompleted = false,
                completedAtMillis = null
            ).also { reminderDao.upsert(it) }
        } ?: return
        ReminderScheduler.sync(appContext, updated)
    }

    suspend fun deleteReminder(id: Long) {
        val key = TravelTargets.reminderKey(id)
        database.withTransaction {
            reminderDao.deleteById(id)
            departureDao.delete(key)
        }
        ReminderScheduler.cancel(appContext, id)
        LeaveAlertWorker.dismiss(appContext, key)
    }

    suspend fun rearmAllReminders() {
        reminderDao.getOpen().forEach { ReminderScheduler.sync(appContext, it) }
    }

    // --- Saved places ---

    fun observePlaces(): Flow<List<SavedPlaceEntity>> = placeDao.observeAll()

    /**
     * A place with an id (Move, or Undo of a delete) updates that row. A new place replaces the one
     * place with the same name, as the Save sheet says. With several, it can't tell which one is
     * meant, so it is added alongside them.
     */
    suspend fun savePlace(place: SavedPlaceEntity): Long = database.withTransaction {
        if (place.id != 0L) return@withTransaction placeDao.upsert(place)
        val existing = placeDao.getAll().filter { it.name.equals(place.name, true) }
        placeDao.upsert(place.copy(id = existing.singleOrNull()?.id ?: 0L))
    }

    suspend fun deletePlace(id: Long) = placeDao.deleteById(id)

    // --- Departures ---

    fun observeDepartures(): Flow<List<DepartureEstimateEntity>> = departureDao.observeAll()

    /**
     * Re-measures every upcoming journey and stores the departure times. Shared by the
     * background leave-alert loop and the open app, so both show the same time.
     */
    suspend fun refreshDepartures(allowNetwork: Boolean = true): List<DepartureEstimateEntity> {
        val settings = getSettingsOnce()
        val now = LocalDateTime.now()
        val nowMillis = System.currentTimeMillis()
        val tasks = taskDao.getAllTasks().firstOrNull().orEmpty()
        val reminders = reminderDao.getOpen()
        // A week ahead, so the calendar can show "Leave by" on coming days too. Only the next
        // few hours are re-measured on every pass; later trips keep their first measurement.
        val targets = TravelTargets.from(tasks, reminders, settings.leaveBufferMinutes, now, horizonHours = 7 * 24)
        val home = placeDao.getAll().firstOrNull { it.name.equals("Home", true) }?.let { LatLng(it.latitude, it.longitude) }

        val previous = departureDao.getAll().associateBy { it.targetKey }
        val fix = if (allowNetwork) Locations.current(appContext) else null
        val engine = DepartureEngine(route = { from, to, mode ->
            if (allowNetwork) ValhallaClient.route(settings.routingServerUrl, from, to, mode) else null
        })
        val fresh = engine.refresh(targets, previous, fix, now, nowMillis, home)

        val keep = fresh.map { it.targetKey }.toSet()
        previous.keys.filter { it !in keep }.forEach { departureDao.delete(it) }
        fresh.forEach { departureDao.upsert(it) }
        return fresh
    }

    suspend fun clearDeparture(targetKey: String) = departureDao.delete(targetKey)

    suspend fun clearEstimatedDepartures() = departureDao.deleteEstimated()
}
