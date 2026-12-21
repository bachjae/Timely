package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.ResolvedLocation
import com.example.data.remote.RouteSummary
import com.example.data.remote.ValhallaClient
import com.example.domain.location.Fix
import com.example.domain.location.Locations
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.notifications.ReminderScheduler
import com.example.domain.reminders.Repeat
import com.example.domain.time.Dates
import com.example.domain.travel.DepartureEngine
import com.example.domain.travel.TravelMode
import com.example.domain.travel.TravelPlanner
import com.example.domain.travel.TravelSource
import com.example.domain.travel.TravelTargets
import java.time.LocalDateTime
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.DeviceCalendarReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.ceil

/** The network and GPS calls travel needs, so tests can supply their own. */
class TravelServices(
    val route: suspend (String, LatLng, LatLng, TravelMode) -> RouteSummary? =
        { url, from, to, mode -> ValhallaClient.route(url, from, to, mode) },
    val geocode: suspend (String) -> ResolvedLocation? = { OpenStreetMapGeocodingService.resolveLocation(it) },
    val position: suspend (Context) -> Fix? = { Locations.current(it) }
)

/**
 * @param appContext application context, needed to read the phone's own calendars through the
 *   platform's CalendarProvider. Always pass the application context, never an Activity -- the
 *   repository outlives any screen.
 */
class PlannerRepository(
    private val database: AppDatabase,
    private val appContext: Context,
    private val travelServices: TravelServices = TravelServices()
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
        },
        isMaskingEnabled = { settingsDao.getSettings()?.privacyMaskingEnabled == true }
    )

    /**
     * A new install starts genuinely empty -- onboarding and the user's own calendar provide the
     * first content, so nothing on the schedule is ever something they didn't put there. Only the
     * settings row the app needs to run is created. Tests wait for this before closing the database.
     */
    internal val seeding: Job = CoroutineScope(Dispatchers.IO).launch {
        settingsDao.insertIfAbsent(AppSettingsEntity(id = 0))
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

    suspend fun updateTask(task: TaskBlockEntity) =
        taskDao.updateTask(task)

    suspend fun deleteTask(task: TaskBlockEntity) =
        taskDao.deleteTask(task)

    suspend fun deleteTaskById(id: Long) =
        taskDao.deleteTaskById(id)

    suspend fun insertHabit(habit: HabitEntity): Long =
        habitDao.insertHabit(habit)

    suspend fun updateHabit(habit: HabitEntity) =
        habitDao.updateHabit(habit)

    suspend fun deleteHabit(habit: HabitEntity) =
        habitDao.deleteHabit(habit)

    suspend fun saveRitual(ritual: DailyRitualEntity) =
        ritualDao.insertOrUpdate(ritual)

    /** Replaces a day's schedule with an accepted auto-schedule preview. */
    suspend fun applySchedule(dateString: String, result: List<TaskBlockEntity>) {
        database.withTransaction {
            taskDao.insertTasks(result)
            // Only a block that was split into pieces goes; anything else the plan left out stays.
            val kept = result.map { it.id }.toSet()
            result.mapNotNull { it.parentTaskId }.toSet()
                .filter { it != 0L && it !in kept }
                .forEach { taskDao.deleteTaskById(it) }
        }
    }

    suspend fun shiftDelayedEvent(delayedTaskId: Long, extendedMinutes: Int, dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(delayedTaskId, extendedMinutes, currentTasks)
        val withBuffers = AutoSchedulerEngine.insertTravelBuffers(shifted)
        taskDao.insertTasks(withBuffers)
    }

    // --- Connected calendars ---

    fun observeCalendarSubscriptions(): Flow<List<CalendarSubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun connectCalendar(url: String, label: String? = null): CalendarSyncService.SyncOutcome =
        calendarSync.subscribeAndSync(url, label).also { measureTodayQuietly() }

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
    ).also { measureTodayQuietly() }

    suspend fun syncAllCalendars(): List<CalendarSyncService.SyncOutcome> =
        calendarSync.syncAll().also { measureTodayQuietly() }

    suspend fun disconnectCalendar(subscriptionId: Long) = calendarSync.unsubscribe(subscriptionId)

    suspend fun setCalendarEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) {
        calendarSync.setEnabled(subscription, enabled)
        if (enabled) measureTodayQuietly()
    }

    // --- Settings ---

    /** Emits null until the settings row exists, so callers can wait rather than assume defaults. */
    fun observeSettings(): Flow<AppSettingsEntity?> = settingsDao.observeSettings()

    suspend fun getSettingsOnce(): AppSettingsEntity = settingsDao.getSettings() ?: AppSettingsEntity()

    suspend fun saveSettings(settings: AppSettingsEntity) = settingsDao.upsert(settings)

    /** Read-modify-write against the persisted row so concurrent toggles can't clobber each other. */
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = settingsDao.getSettings() ?: AppSettingsEntity()
        settingsDao.upsert(transform(current))
    }

    // --- Reminders ---

    fun observeReminders(): Flow<List<ReminderEntity>> = reminderDao.observeAll()

    suspend fun getReminder(id: Long): ReminderEntity? = reminderDao.getById(id)

    /** Saves and arms the reminder's alarm and geofence. Returns its id. */
    suspend fun saveReminder(reminder: ReminderEntity): Long {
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
        val r = reminderDao.getById(id) ?: return
        val due = r.dueAtMillis
        // A monthly rule remembers its day, so a short month doesn't move it for good.
        val detail = if (due != null && r.repeatRule == Repeat.MONTHLY && r.repeatDetail.isBlank()) {
            Dates.toLocalDateTime(due).dayOfMonth.toString()
        } else r.repeatDetail
        val next = if (due != null && r.repeatRule != Repeat.NONE) {
            nextUpcoming(r.copy(repeatDetail = detail), Dates.toLocalDateTime(due))
        } else null
        val updated = if (next != null) {
            r.copy(
                dueAtMillis = next.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(),
                repeatDetail = detail,
                checklist = r.checklist.lines().joinToString("\n") { it.removePrefix("[x] ") }
            )
        } else {
            r.copy(isCompleted = true, completedAtMillis = System.currentTimeMillis())
        }
        reminderDao.upsert(updated)
        ReminderScheduler.sync(appContext, updated)
        departureDao.delete(TravelTargets.reminderKey(id))
        LeaveAlertWorker.dismiss(appContext, TravelTargets.reminderKey(id))
    }

    /** The next occurrence that isn't already past, so an overdue repeat is completed once. */
    private fun nextUpcoming(r: ReminderEntity, due: LocalDateTime): LocalDateTime? {
        val until = r.repeatUntilMillis?.let { Dates.toLocalDateTime(it) }
        val now = LocalDateTime.now()
        var next = Repeat.next(due, r.repeatRule, r.repeatDetail, until)
        while (next != null &&
            if (r.isAllDay) next.toLocalDate().isBefore(now.toLocalDate()) else !next.isAfter(now)
        ) {
            next = Repeat.next(next, r.repeatRule, r.repeatDetail, until)
        }
        return next
    }

    /** A place reminder whose time or state changed needs its leave time worked out again. */
    private suspend fun recheckDeparture(r: ReminderEntity) {
        if (r.placeLatitude == null) return
        departureDao.delete(TravelTargets.reminderKey(r.id))
        LeaveAlertWorker.enqueue(appContext, 0)
    }

    suspend fun reopenReminder(id: Long) {
        val r = reminderDao.getById(id) ?: return
        val updated = r.copy(isCompleted = false, completedAtMillis = null)
        reminderDao.upsert(updated)
        ReminderScheduler.sync(appContext, updated)
        recheckDeparture(updated)
    }

    suspend fun snoozeReminder(id: Long, minutes: Int) {
        val r = reminderDao.getById(id) ?: return
        val updated = r.copy(
            dueAtMillis = System.currentTimeMillis() + minutes * 60_000L,
            isAllDay = false,
            isCompleted = false
        )
        reminderDao.upsert(updated)
        ReminderScheduler.sync(appContext, updated)
        recheckDeparture(updated)
    }

    suspend fun deleteReminder(id: Long) {
        ReminderScheduler.cancel(appContext, id)
        reminderDao.deleteById(id)
        departureDao.delete(TravelTargets.reminderKey(id))
        LeaveAlertWorker.dismiss(appContext, TravelTargets.reminderKey(id))
    }

    suspend fun rearmAllReminders() {
        reminderDao.getOpen().forEach { ReminderScheduler.sync(appContext, it) }
    }

    // --- Saved places ---

    fun observePlaces(): Flow<List<SavedPlaceEntity>> = placeDao.observeAll()

    suspend fun savePlace(place: SavedPlaceEntity): Long = placeDao.upsert(place)

    suspend fun deletePlace(id: Long) = placeDao.deleteById(id)

    // --- Departures ---

    fun observeDepartures(): Flow<List<DepartureEstimateEntity>> = departureDao.observeAll()

    /**
     * Re-measures every upcoming journey and stores the departure times. Shared by the
     * background leave-alert loop and the open app, so both show the same time.
     */
    suspend fun refreshDepartures(allowNetwork: Boolean = true): List<DepartureEstimateEntity> {
        val settings = getSettingsOnce()
        if (!settings.autoTravelEnabled) {
            departureDao.getAll().forEach {
                departureDao.delete(it.targetKey)
                LeaveAlertWorker.dismiss(appContext, it.targetKey)
            }
            return emptyList()
        }
        val fix = if (allowNetwork) currentFix() else null
        if (allowNetwork) {
            val today = Dates.today()
            quietly { measureTravel(today) { fix } }
            quietly { measureTravel(Dates.offset(1, today)) { fix } }
        }

        val now = LocalDateTime.now()
        val nowMillis = System.currentTimeMillis()
        val tasks = taskDao.getAllTasks().firstOrNull().orEmpty()
        val reminders = reminderDao.getOpen()
        val targets = TravelTargets.from(tasks, reminders, settings.leaveBufferMinutes, now)

        val previous = departureDao.getAll().associateBy { it.targetKey }
        val engine = DepartureEngine(route = { from, to, mode ->
            if (allowNetwork) travelServices.route(settings.routingServerUrl, from, to, mode) else null
        })
        val fresh = engine.refresh(targets, previous, fix, now, nowMillis)

        val keep = fresh.map { it.targetKey }.toSet()
        previous.keys.filter { it !in keep }.forEach { departureDao.delete(it) }
        fresh.forEach { departureDao.upsert(it) }
        return fresh
    }

    suspend fun clearDeparture(targetKey: String) = departureDao.delete(targetKey)

    // --- Automatic travel ---

    private val _lastPosition = MutableStateFlow<LatLng?>(null)

    /** The last position travel saw, so the screen can start the first journey from it. */
    val lastPosition: StateFlow<LatLng?> = _lastPosition.asStateFlow()

    /** Recent successful routes, so reopening a day doesn't ask the public server again. */
    private val routeCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, RouteSummary>>()

    /**
     * Fills in the travel time of located [blocks], so auto-plan can reserve it. Writes nothing;
     * the list keeps its order and size, and blocks that can't be measured keep what they had.
     * A backlog block has no place in the day yet, so it is measured from Home.
     */
    suspend fun withTravelTimes(blocks: List<TaskBlockEntity>): List<TaskBlockEntity> {
        val settings = getSettingsOnce()
        if (!settings.autoTravelEnabled || blocks.none { TravelPlanner.isLocated(it) }) return blocks
        val places = placeDao.observeAll().first()
        val out = blocks.toMutableList()
        var fix: Fix? = null
        var asked = false
        suspend fun position(): LatLng? {
            if (!asked) {
                fix = currentFix()
                asked = true
            }
            return fix?.point ?: _lastPosition.value
        }

        val home = TravelPlanner.homeOf(places)
        blocks.forEachIndexed { i, block ->
            if (!block.isBacklog || block.isCompleted || !TravelPlanner.isLocated(block)) return@forEachIndexed
            val origin = if (home != null) {
                TravelPlanner.Origin(TravelPlanner.HOME, LatLng(home.latitude, home.longitude))
            } else position()?.let { TravelPlanner.Origin(TravelPlanner.CURRENT, it) }
            out[i] = measureOne(resolve(block, places), origin, settings.routingServerUrl)
        }

        blocks.withIndex().filter { !it.value.isBacklog }.groupBy { it.value.dateString }
            .forEach { (date, placed) ->
                val ids = placed.mapNotNull { p -> p.value.id.takeIf { it != 0L } }.toSet()
                val stored = taskDao.getTasksForDate(date).first()
                    .filter { !it.isBacklog && it.id !in ids }
                    .map { IndexedValue(-1, it) }
                walkDay(date, stored + placed, places, settings, ::position) { index, measured ->
                    if (index >= 0) out[index] = measured
                }
            }
        return out
    }

    /**
     * Measures the journey to every located block on [date] and saves the result. Typed times and
     * transit are left as they are, and start times never move.
     */
    suspend fun measureTravel(date: String) {
        var fix: Fix? = null
        var asked = false
        measureTravel(date) {
            if (!asked) {
                fix = currentFix()
                asked = true
            }
            fix
        }
    }

    // Off the caller's thread, so the shared lock is always released, even if its screen goes away.
    private suspend fun measureTravel(date: String, fix: suspend () -> Fix?) = kotlinx.coroutines.withContext(Dispatchers.IO) {
        measureLock.withLock { measureLocked(date, fix) }
    }

    private suspend fun measureLocked(date: String, fix: suspend () -> Fix?) {
        val settings = getSettingsOnce()
        if (!settings.autoTravelEnabled) return
        val rows = taskDao.getTasksForDate(date).first().filter { !it.isBacklog }
        if (rows.none { TravelPlanner.isLocated(it) && !it.isCompleted }) return
        val places = placeDao.observeAll().first()
        walkDay(
            date, rows.map { IndexedValue(it.id.toInt(), it) }, places, settings,
            { fix()?.point ?: _lastPosition.value }
        ) { _, measured ->
            val before = rows.first { it.id == measured.id }
            val now = taskDao.getTaskById(measured.id) ?: return@walkDay
            // Edited while we were measuring: leave it for the next run.
            if (now.location != before.location || now.latitude != before.latitude ||
                now.longitude != before.longitude || now.travelMode != before.travelMode ||
                now.travelTimeMinutes != before.travelTimeMinutes || now.travelSource != before.travelSource
            ) return@walkDay
            val updated = now.copy(
                latitude = measured.latitude,
                longitude = measured.longitude,
                formattedAddress = measured.formattedAddress,
                travelTimeMinutes = measured.travelTimeMinutes,
                originLocation = measured.originLocation,
                travelSource = measured.travelSource,
                distanceKm = measured.distanceKm
            )
            if (updated != now) taskDao.updateTask(updated)
        }
    }

    /**
     * Goes through a day in order, measuring each located block from the one before it. [blocks]
     * with a negative index only serve as origins.
     */
    private suspend fun walkDay(
        date: String,
        blocks: List<IndexedValue<TaskBlockEntity>>,
        places: List<SavedPlaceEntity>,
        settings: AppSettingsEntity,
        position: suspend () -> LatLng?,
        onMeasured: suspend (Int, TaskBlockEntity) -> Unit
    ) {
        val home = TravelPlanner.homeOf(places)
        val today = Dates.today()
        val nowMinutes = Dates.nowMinutesOfDay()
        var previous: TaskBlockEntity? = null
        for ((index, block) in blocks.sortedBy { it.value.startTimeMinutes }) {
            if (!TravelPlanner.isLocated(block)) continue
            val resolved = resolve(block, places)
            if (index >= 0 && !block.isCompleted) {
                val current = if (previous == null && date == today && block.startTimeMinutes > nowMinutes) {
                    position()
                } else null
                val origin = TravelPlanner.originOf(previous, resolved, date, today, nowMinutes, home, current)
                onMeasured(index, measureOne(resolved, origin, settings.routingServerUrl))
            }
            previous = resolved
        }
    }

    /** Adds coordinates to a typed place: a saved place of that name first, then search. */
    private suspend fun resolve(t: TaskBlockEntity, places: List<SavedPlaceEntity>): TaskBlockEntity {
        if (t.latitude != null && t.longitude != null) return t
        val typed = t.location.ifBlank { t.formattedAddress.orEmpty() }.trim()
        val name = TravelPlanner.placeName(t)
        val saved = places.firstOrNull {
            it.name.equals(typed, ignoreCase = true) || it.name.equals(name, ignoreCase = true)
        }
        if (saved != null) {
            return t.copy(latitude = saved.latitude, longitude = saved.longitude, formattedAddress = saved.address)
        }
        val found = quietly { travelServices.geocode(typed) } ?: return t
        return t.copy(
            latitude = found.latitude,
            longitude = found.longitude,
            formattedAddress = found.formattedAddress
        )
    }

    private suspend fun measureOne(
        t: TaskBlockEntity, origin: TravelPlanner.Origin?, routingUrl: String
    ): TaskBlockEntity {
        if (t.travelSource == TravelSource.USER.name) return t
        val routed = t.travelSource == TravelSource.MEASURED.name || t.travelSource == TravelSource.ESTIMATED.name
        fun cleared() = t.copy(travelTimeMinutes = 0, travelSource = "", distanceKm = null)
        // Transit can't be looked up; a time left over from another mode must not pose as one.
        if (t.travelMode.equals("TRANSIT", ignoreCase = true)) return if (routed) cleared() else t

        val destination = TravelPlanner.pointOf(t)
        if (origin != null && TravelPlanner.samePlace(origin.name, origin.point, TravelPlanner.placeName(t), destination)) {
            return if (routed) cleared() else t
        }
        val from = origin?.point
        if (origin != null && from != null && destination != null) {
            val route = routeCached(routingUrl, from, destination, TravelMode.from(t.travelMode))
            if (route != null) {
                return t.copy(
                    travelTimeMinutes = ceil(route.seconds / 60.0).toInt().coerceAtLeast(1),
                    originLocation = origin.name,
                    travelSource = TravelSource.MEASURED.name,
                    distanceKm = route.meters / 1000.0
                )
            }
        }
        // Couldn't measure: an old value stays only if it was for a journey from the same place.
        val stillApplies = t.travelSource.isBlank() ||
            (origin != null && t.originLocation.equals(origin.name, ignoreCase = true))
        return if (stillApplies) t else cleared()
    }

    private suspend fun routeCached(url: String, from: LatLng, to: LatLng, mode: TravelMode): RouteSummary? {
        val key = String.format(
            java.util.Locale.ROOT, "%s|%.4f,%.4f|%.4f,%.4f|%s",
            url, from.latitude, from.longitude, to.latitude, to.longitude, mode
        )
        val now = System.currentTimeMillis()
        routeCache[key]?.let { (at, route) -> if (now - at < ROUTE_CACHE_MS) return route }
        return quietly { travelServices.route(url, from, to, mode) }?.also { routeCache[key] = now to it }
    }

    private suspend fun currentFix(): Fix? =
        quietly { travelServices.position(appContext) }?.also { _lastPosition.value = it.point }

    private suspend fun measureTodayQuietly() {
        quietly { measureTravel(Dates.today()) }
    }

    /** Travel is an extra: a failing service must not fail the thing that asked for it. */
    private inline fun <T> quietly(block: () -> T): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("TimelyTravel", "Travel lookup failed", e)
        null
    }

    private companion object {
        const val ROUTE_CACHE_MS = 15 * 60_000L
        /** Shared by every instance, so the worker and the open app don't write over each other. */
        val measureLock = Mutex()
    }
}
