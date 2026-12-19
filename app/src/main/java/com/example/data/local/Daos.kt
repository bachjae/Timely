package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskBlockDao {
    @Query("SELECT * FROM task_blocks WHERE dateString = :dateString AND isBacklog = 0 ORDER BY startTimeMinutes ASC")
    fun getTasksForDate(dateString: String): Flow<List<TaskBlockEntity>>

    @Query("SELECT * FROM task_blocks WHERE isBacklog = 1 ORDER BY id DESC")
    fun getBacklogTasks(): Flow<List<TaskBlockEntity>>

    @Query("SELECT * FROM task_blocks ORDER BY dateString ASC, startTimeMinutes ASC")
    fun getAllTasks(): Flow<List<TaskBlockEntity>>

    @Query("SELECT * FROM task_blocks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): TaskBlockEntity?

    /** What a day plan works from: the date's scheduled blocks and the open local backlog. */
    @Query("SELECT * FROM task_blocks WHERE (dateString = :dateString AND isBacklog = 0) OR (isBacklog = 1 AND isCompleted = 0 AND calendarSource = 'LOCAL')")
    suspend fun planInputs(dateString: String): List<TaskBlockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskBlockEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<TaskBlockEntity>): List<Long>

    @Update
    suspend fun updateTask(task: TaskBlockEntity)

    @Delete
    suspend fun deleteTask(task: TaskBlockEntity)

    @Query("DELETE FROM task_blocks WHERE id = :id")
    suspend fun deleteTaskById(id: Long)

    @Query("DELETE FROM task_blocks WHERE dateString = :dateString")
    suspend fun deleteTasksForDate(dateString: String)

    @Query("SELECT * FROM task_blocks WHERE calendarSubscriptionId = :subscriptionId")
    suspend fun getTasksForSubscription(subscriptionId: Long): List<TaskBlockEntity>

    @Query("DELETE FROM task_blocks WHERE calendarSubscriptionId = :subscriptionId")
    suspend fun deleteTasksForSubscription(subscriptionId: Long)
}

@Dao
interface CalendarSubscriptionDao {
    // Task and subscription DAOs share this Room database and coroutine transaction.
    @androidx.room.Transaction
    suspend fun calendarWrite(block: suspend () -> Unit) {
        block()
    }

    @Query("SELECT * FROM calendar_subscriptions WHERE id = :id")
    suspend fun subscriptionById(id: Long): CalendarSubscriptionEntity?

    @Query("UPDATE calendar_subscriptions SET isEnabled = :enabled WHERE id = :id")
    suspend fun updateEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE calendar_subscriptions SET lastSyncedAtMillis = :atMillis, " +
        "lastErrorMessage = :error, lastEventCount = COALESCE(:eventCount, lastEventCount) WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, atMillis: Long, error: String, eventCount: Int?)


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
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY isCompleted ASC, dueAtMillis IS NULL, dueAtMillis ASC, createdAtMillis DESC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE isCompleted = 0")
    suspend fun getOpen(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(reminder: ReminderEntity): Long

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SavedPlaceDao {
    @Query("SELECT * FROM saved_places ORDER BY savedAtMillis DESC")
    fun observeAll(): Flow<List<SavedPlaceEntity>>

    @Query("SELECT * FROM saved_places ORDER BY savedAtMillis DESC")
    suspend fun getAll(): List<SavedPlaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: SavedPlaceEntity): Long

    @Query("DELETE FROM saved_places WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface DepartureEstimateDao {
    /** Estimates not measured from a live fix, e.g. from an old Home. */
    @Query("DELETE FROM departure_estimates WHERE isLive = 0")
    suspend fun deleteEstimated()

    @Query("SELECT * FROM departure_estimates ORDER BY departureMillis ASC")
    fun observeAll(): Flow<List<DepartureEstimateEntity>>

    @Query("SELECT * FROM departure_estimates")
    suspend fun getAll(): List<DepartureEstimateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(estimate: DepartureEstimateEntity)

    @Query("DELETE FROM departure_estimates WHERE targetKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM departure_estimates WHERE arrivalMillis < :beforeMillis")
    suspend fun deleteOlderThan(beforeMillis: Long)
}
