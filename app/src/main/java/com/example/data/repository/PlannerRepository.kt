package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyContractEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PlannerRepository(private val database: AppDatabase) {

    private val taskDao = database.taskBlockDao()
    private val habitDao = database.habitDao()
    private val ritualDao = database.dailyRitualDao()
    private val mascotDao = database.mascotProfileDao()
    private val contractDao = database.dailyContractDao()
    private val subscriptionDao = database.calendarSubscriptionDao()
    private val settingsDao = database.appSettingsDao()

    private val calendarSync = CalendarSyncService(taskDao, subscriptionDao)

    init {
        // Initialize default sample data if database is empty
        CoroutineScope(Dispatchers.IO).launch {
            val existing = taskDao.getAllTasks().firstOrNull()
            if (existing.isNullOrEmpty()) {
                taskDao.insertTasks(SampleDataProvider.getInitialTasks())
                habitDao.insertHabits(SampleDataProvider.getInitialHabits())
                for (ritual in SampleDataProvider.getInitialRituals()) {
                    ritualDao.insertOrUpdate(ritual)
                }
            }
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

        // Delete old schedule for this date and re-insert updated items
        taskDao.deleteTasksForDate(dateString)
        taskDao.insertTasks(autoScheduled)
    }

    suspend fun recalculateTravelBuffersForDate(dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val adjusted = AutoSchedulerEngine.calculateAndInsertTravelBuffersWithGeocoding(currentTasks)
        taskDao.insertTasks(adjusted)
    }

    suspend fun shiftDelayedEvent(delayedTaskId: Long, extendedMinutes: Int, dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(delayedTaskId, extendedMinutes, currentTasks)
        val withBuffers = AutoSchedulerEngine.calculateAndInsertTravelBuffersWithGeocoding(shifted)
        taskDao.insertTasks(withBuffers)
    }

    // --- Gamification: Timmy the Butler ---

    fun observeMascotProfile(): Flow<MascotProfileEntity?> = mascotDao.observeProfile()

    suspend fun saveMascotProfile(profile: MascotProfileEntity) = mascotDao.upsert(profile)

    fun observeContract(dateString: String): Flow<DailyContractEntity?> = contractDao.observeContract(dateString)

    suspend fun getContractOnce(dateString: String): DailyContractEntity? = contractDao.getContract(dateString)

    suspend fun saveContract(contract: DailyContractEntity) = contractDao.upsert(contract)

    // --- Connected calendars ---

    fun observeCalendarSubscriptions(): Flow<List<CalendarSubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun connectCalendar(url: String, label: String? = null): CalendarSyncService.SyncOutcome =
        calendarSync.subscribeAndSync(url, label)

    suspend fun syncAllCalendars(): List<CalendarSyncService.SyncOutcome> = calendarSync.syncAll()

    suspend fun disconnectCalendar(subscriptionId: Long) = calendarSync.unsubscribe(subscriptionId)

    suspend fun setCalendarEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) =
        calendarSync.setEnabled(subscription, enabled)

    // --- Settings ---

    fun observeSettings(): Flow<AppSettingsEntity> =
        settingsDao.observeSettings().map { it ?: AppSettingsEntity() }

    suspend fun getSettingsOnce(): AppSettingsEntity = settingsDao.getSettings() ?: AppSettingsEntity()

    suspend fun saveSettings(settings: AppSettingsEntity) = settingsDao.upsert(settings)

    /** Read-modify-write against the persisted row so concurrent toggles can't clobber each other. */
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = settingsDao.getSettings() ?: AppSettingsEntity()
        settingsDao.upsert(transform(current))
    }
}
