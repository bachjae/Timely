package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyContractEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.sanitized
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.DeviceCalendarReader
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
    private val mascotDao = database.mascotProfileDao()
    private val contractDao = database.dailyContractDao()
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
        // A new install starts genuinely empty -- onboarding and the user's own calendar
        // provide the first content, so nothing on the schedule is ever something they
        // didn't put there. Only the two singleton rows the app needs to run are created.
        CoroutineScope(Dispatchers.IO).launch {
            if (mascotDao.getProfile() == null) {
                mascotDao.upsert(MascotProfileEntity(id = 0))
            }
            if (settingsDao.getSettings() == null) {
                settingsDao.upsert(AppSettingsEntity(id = 0))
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

    // Every write is normalised on the way in, so no out-of-range row can reach the scheduler or
    // the hour grid regardless of which screen produced it. See [sanitized].

    suspend fun insertTask(task: TaskBlockEntity): Long =
        taskDao.insertTask(task.sanitized())

    suspend fun insertTasks(tasks: List<TaskBlockEntity>) =
        taskDao.insertTasks(tasks.map { it.sanitized() })

    suspend fun updateTask(task: TaskBlockEntity) =
        taskDao.updateTask(task.sanitized())

    suspend fun deleteTask(task: TaskBlockEntity) =
        taskDao.deleteTask(task)

    suspend fun deleteTaskById(id: Long) =
        taskDao.deleteTaskById(id)

    suspend fun insertHabit(habit: HabitEntity): Long =
        habitDao.insertHabit(habit.sanitized())

    suspend fun updateHabit(habit: HabitEntity) =
        habitDao.updateHabit(habit.sanitized())

    suspend fun deleteHabit(habit: HabitEntity) =
        habitDao.deleteHabit(habit)

    suspend fun saveRitual(ritual: DailyRitualEntity) =
        ritualDao.insertOrUpdate(ritual)

    suspend fun runAutoScheduleForDate(dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val backlogTasks = taskDao.getBacklogTasks().firstOrNull() ?: emptyList()
        val habits = habitDao.getAllHabits().firstOrNull() ?: emptyList()
        val settings = settingsDao.getSettings() ?: AppSettingsEntity()

        val autoScheduled = AutoSchedulerEngine.autoScheduleDay(
            dateString = dateString,
            currentScheduled = currentTasks,
            backlogTasks = backlogTasks,
            habits = habits,
            allowSplitting = true,
            dayStartMinutes = settings.dayStartMinutes,
            dayEndMinutes = settings.dayEndMinutes
        )

        // One transaction: the day is never observed empty part-way through the rewrite, and a
        // failure leaves the previous schedule intact rather than deleting it.
        taskDao.replaceScheduleForDate(dateString, autoScheduled.map { it.sanitized() })
    }

    suspend fun recalculateTravelBuffersForDate(dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val adjusted = AutoSchedulerEngine.insertTravelBuffers(currentTasks)
        taskDao.insertTasks(adjusted.map { it.sanitized() })
    }

    suspend fun shiftDelayedEvent(delayedTaskId: Long, extendedMinutes: Int, dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(delayedTaskId, extendedMinutes, currentTasks)
        val withBuffers = AutoSchedulerEngine.insertTravelBuffers(shifted)
        taskDao.insertTasks(withBuffers.map { it.sanitized() })
    }

    // --- Gamification: Timmy ---

    fun observeMascotProfile(): Flow<MascotProfileEntity?> = mascotDao.observeProfile()

    suspend fun saveMascotProfile(profile: MascotProfileEntity) = mascotDao.upsert(profile)

    fun observeContract(dateString: String): Flow<DailyContractEntity?> = contractDao.observeContract(dateString)

    suspend fun getContractOnce(dateString: String): DailyContractEntity? = contractDao.getContract(dateString)

    suspend fun saveContract(contract: DailyContractEntity) = contractDao.upsert(contract)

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
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = settingsDao.getSettings() ?: AppSettingsEntity()
        settingsDao.upsert(transform(current))
    }
}
