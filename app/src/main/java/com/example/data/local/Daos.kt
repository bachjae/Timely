package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskBlockDao {
    @Query("SELECT * FROM task_blocks WHERE dateString = :dateString ORDER BY startTimeMinutes ASC")
    fun getTasksForDate(dateString: String): Flow<List<TaskBlockEntity>>

    @Query("SELECT * FROM task_blocks WHERE isBacklog = 1 ORDER BY id DESC")
    fun getBacklogTasks(): Flow<List<TaskBlockEntity>>

    @Query("SELECT * FROM task_blocks ORDER BY dateString ASC, startTimeMinutes ASC")
    fun getAllTasks(): Flow<List<TaskBlockEntity>>

    @Query("SELECT * FROM task_blocks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): TaskBlockEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskBlockEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<TaskBlockEntity>)

    @Update
    suspend fun updateTask(task: TaskBlockEntity)

    @Delete
    suspend fun deleteTask(task: TaskBlockEntity)

    @Query("DELETE FROM task_blocks WHERE id = :id")
    suspend fun deleteTaskById(id: Long)

    @Query("DELETE FROM task_blocks WHERE dateString = :dateString")
    suspend fun deleteTasksForDate(dateString: String)

    /**
     * Replaces a day's schedule in one atomic step.
     *
     * Auto-Schedule used to delete the day and then insert the new plan as two separate
     * statements. A failure between them -- or the process being killed -- left the day wiped,
     * and observers of the flow briefly saw an empty schedule mid-rewrite.
     */
    @Transaction
    suspend fun replaceScheduleForDate(dateString: String, tasks: List<TaskBlockEntity>) {
        deleteTasksForDate(dateString)
        insertTasks(tasks)
    }

    @Query("SELECT * FROM task_blocks WHERE calendarSubscriptionId = :subscriptionId")
    suspend fun getTasksForSubscription(subscriptionId: Long): List<TaskBlockEntity>

    @Query("DELETE FROM task_blocks WHERE calendarSubscriptionId = :subscriptionId")
    suspend fun deleteTasksForSubscription(subscriptionId: Long)
}

@Dao
interface CalendarSubscriptionDao {
    @Query("SELECT * FROM calendar_subscriptions ORDER BY id ASC")
    fun observeAll(): Flow<List<CalendarSubscriptionEntity>>

    @Query("SELECT * FROM calendar_subscriptions ORDER BY id ASC")
    suspend fun getAll(): List<CalendarSubscriptionEntity>

    @Query("SELECT * FROM calendar_subscriptions WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): CalendarSubscriptionEntity?

    @Query(
        "SELECT * FROM calendar_subscriptions " +
            "WHERE sourceType = 'DEVICE' AND deviceCalendarId = :deviceCalendarId LIMIT 1"
    )
    suspend fun findByDeviceCalendarId(deviceCalendarId: Long): CalendarSubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(subscription: CalendarSubscriptionEntity): Long

    @Query("DELETE FROM calendar_subscriptions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 0 LIMIT 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 0 LIMIT 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: AppSettingsEntity)
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY id ASC")
    fun getAllHabits(): Flow<List<HabitEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabit(habit: HabitEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHabits(habits: List<HabitEntity>)

    @Update
    suspend fun updateHabit(habit: HabitEntity)

    @Delete
    suspend fun deleteHabit(habit: HabitEntity)
}

@Dao
interface DailyRitualDao {
    @Query("SELECT * FROM daily_rituals WHERE dateString = :dateString LIMIT 1")
    fun getRitualForDate(dateString: String): Flow<DailyRitualEntity?>

    @Query("SELECT * FROM daily_rituals ORDER BY dateString DESC")
    fun getAllRituals(): Flow<List<DailyRitualEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(ritual: DailyRitualEntity)
}

@Dao
interface MascotProfileDao {
    @Query("SELECT * FROM mascot_profile WHERE id = 0 LIMIT 1")
    fun observeProfile(): Flow<MascotProfileEntity?>

    @Query("SELECT * FROM mascot_profile WHERE id = 0 LIMIT 1")
    suspend fun getProfile(): MascotProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: MascotProfileEntity)
}

@Dao
interface DailyContractDao {
    @Query("SELECT * FROM daily_contract WHERE dateString = :dateString LIMIT 1")
    fun observeContract(dateString: String): Flow<DailyContractEntity?>

    @Query("SELECT * FROM daily_contract WHERE dateString = :dateString LIMIT 1")
    suspend fun getContract(dateString: String): DailyContractEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(contract: DailyContractEntity)
}
