package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.AutoSchedulerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class PlannerRepository(private val database: AppDatabase) {

    private val taskDao = database.taskBlockDao()
    private val habitDao = database.habitDao()
    private val ritualDao = database.dailyRitualDao()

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

        val autoScheduled = AutoSchedulerEngine.autoScheduleDay(
            dateString = dateString,
            currentScheduled = currentTasks,
            backlogTasks = backlogTasks,
            habits = habits,
            allowSplitting = true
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
}
