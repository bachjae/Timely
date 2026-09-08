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

    /**
     * Everything imported from some *other* connected calendar.
     *
     * Used to spot the same meeting arriving from two calendars the user has both connected.
     * Locally-created blocks (subscription id 0) are excluded deliberately: the user's own block
     * is never the duplicate.
     */
    @Query("SELECT * FROM task_blocks WHERE calendarSubscriptionId != 0 AND calendarSubscriptionId != :subscriptionId")
    suspend fun getImportedTasksExcludingSubscription(subscriptionId: Long): List<TaskBlockEntity>

    /**
     * Every block that has a place attached, newest first.
     *
     * Used to carry a location the user set on one occurrence of a repeating event onto the rest
     * of the series, so a weekly gym session is addressed once rather than every week.
     */
    @Query("SELECT * FROM task_blocks WHERE location != '' ORDER BY dateString DESC")
    suspend fun getTasksWithLocation(): List<TaskBlockEntity>

    /** Every block that is the first of a repeating series. */
    @Query("SELECT * FROM task_blocks WHERE recurrenceRule != '' AND isBacklog = 0")
    suspend fun getRecurrenceSeeds(): List<TaskBlockEntity>

    /** A whole series: its seed and every occurrence generated from it. */
    @Query("SELECT * FROM task_blocks WHERE id = :seriesId OR recurrenceParentId = :seriesId ORDER BY dateString")
    suspend fun getSeries(seriesId: Long): List<TaskBlockEntity>

    /** Occurrences of a series from a date forward -- what "delete future ones too" removes. */
    @Query("DELETE FROM task_blocks WHERE recurrenceParentId = :seriesId AND dateString >= :fromDate")
    suspend fun deleteSeriesFrom(seriesId: Long, fromDate: String)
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

@Dao
interface SeedLedgerDao {
    /**
     * Records an earning if it has not been recorded before.
     *
     * [OnConflictStrategy.IGNORE] is the whole mechanism: a second insert for the same event key
     * returns -1 and changes nothing, so the caller can tell "this genuinely just happened" from
     * "this already paid out" without a read-then-write race between them.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun recordIfNew(entry: SeedLedgerEntity): Long

    @Query("SELECT * FROM seed_ledger WHERE eventKey = :eventKey LIMIT 1")
    suspend fun find(eventKey: String): SeedLedgerEntity?

    @Query("SELECT COALESCE(SUM(seedsAwarded), 0) FROM seed_ledger")
    suspend fun totalAwarded(): Int

    /** Undoes an earning, so an action the user reverses can be earned again once genuinely redone. */
    @Query("DELETE FROM seed_ledger WHERE eventKey = :eventKey")
    suspend fun forget(eventKey: String)
}

@Dao
interface SavedPlaceDao {
    @Query("SELECT * FROM saved_places ORDER BY sortOrder ASC, label ASC")
    fun observeAll(): Flow<List<SavedPlaceEntity>>

    @Query("SELECT * FROM saved_places ORDER BY sortOrder ASC, label ASC")
    suspend fun getAll(): List<SavedPlaceEntity>

    @Query("SELECT * FROM saved_places WHERE label = :label COLLATE NOCASE LIMIT 1")
    suspend fun findByLabel(label: String): SavedPlaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: SavedPlaceEntity): Long

    @Query("DELETE FROM saved_places WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CompanionPairingDao {
    @Query("SELECT * FROM companion_pairing WHERE isActive = 1 LIMIT 1")
    fun observeActive(): Flow<CompanionPairingEntity?>

    @Query("SELECT * FROM companion_pairing WHERE isActive = 1 LIMIT 1")
    suspend fun getActive(): CompanionPairingEntity?

    @Query("SELECT * FROM companion_pairing WHERE pairingCode = :code LIMIT 1")
    suspend fun find(code: String): CompanionPairingEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pairing: CompanionPairingEntity)

    @Query("DELETE FROM companion_pairing WHERE pairingCode = :code")
    suspend fun deleteByCode(code: String)
}

@Dao
interface SharedMemoryDao {
    @Query("SELECT * FROM shared_memories ORDER BY keptAtMillis ASC")
    fun observeAll(): Flow<List<SharedMemoryEntity>>

    @Query("SELECT * FROM shared_memories")
    suspend fun getAll(): List<SharedMemoryEntity>

    // Kept once each: the second sighting of the same milestone is the expected case, because both
    // phones may notice the same seven-day streak on the same evening.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun keep(memories: List<SharedMemoryEntity>)

    @Query("DELETE FROM shared_memories")
    suspend fun clear()
}

@Dao
interface HandoffDao {
    @Query("SELECT * FROM handoffs WHERE state = 'OFFERED' ORDER BY createdAtMillis DESC")
    fun observeOpen(): Flow<List<HandoffEntity>>

    @Query("SELECT * FROM handoffs WHERE id = :id LIMIT 1")
    suspend fun find(id: String): HandoffEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(handoffs: List<HandoffEntity>)

    @Query("UPDATE handoffs SET state = :state WHERE id = :id")
    suspend fun setState(id: String, state: String)

    @Query("DELETE FROM handoffs")
    suspend fun clear()
}

@Dao
interface DayWagerDao {
    @Query("SELECT * FROM day_wagers WHERE dateString = :dateString LIMIT 1")
    suspend fun find(dateString: String): DayWagerEntity?

    @Query("SELECT * FROM day_wagers WHERE dateString = :dateString LIMIT 1")
    fun observe(dateString: String): Flow<DayWagerEntity?>

    @Query("SELECT * FROM day_wagers WHERE isSettled = 0 AND dateString < :beforeDate")
    suspend fun unsettledBefore(beforeDate: String): List<DayWagerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(wager: DayWagerEntity)
}

@Dao
interface EarnedBadgeDao {
    @Query("SELECT * FROM earned_badges ORDER BY earnedAtMillis DESC")
    fun observeAll(): Flow<List<EarnedBadgeEntity>>

    @Query("SELECT badgeId FROM earned_badges")
    suspend fun earnedIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun award(badge: EarnedBadgeEntity): Long
}

@Dao
interface HabitatItemDao {
    @Query("SELECT * FROM habitat_items")
    fun observeAll(): Flow<List<HabitatItemEntity>>

    @Query("SELECT itemId FROM habitat_items")
    suspend fun ownedIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: HabitatItemEntity)
}

@Dao
interface DailyQuestDao {
    @Query("SELECT * FROM daily_quests WHERE dateString = :dateString LIMIT 1")
    fun observe(dateString: String): Flow<DailyQuestEntity?>

    @Query("SELECT * FROM daily_quests WHERE dateString = :dateString LIMIT 1")
    suspend fun find(dateString: String): DailyQuestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(quests: DailyQuestEntity)
}

@Dao
interface DayTemplateDao {
    @Query("SELECT * FROM day_templates ORDER BY lastUsedAtMillis DESC, createdAtMillis DESC")
    fun observeAll(): Flow<List<DayTemplateEntity>>

    @Query("SELECT * FROM day_templates WHERE id = :templateId LIMIT 1")
    suspend fun find(templateId: Long): DayTemplateEntity?

    @Query("SELECT * FROM day_template_blocks WHERE templateId = :templateId ORDER BY startTimeMinutes")
    suspend fun blocksFor(templateId: Long): List<DayTemplateBlockEntity>

    @Query("SELECT * FROM day_template_blocks ORDER BY templateId, startTimeMinutes")
    fun observeAllBlocks(): Flow<List<DayTemplateBlockEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: DayTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlocks(blocks: List<DayTemplateBlockEntity>)

    @Update
    suspend fun updateTemplate(template: DayTemplateEntity)

    @Query("DELETE FROM day_template_blocks WHERE templateId = :templateId")
    suspend fun deleteBlocksFor(templateId: Long)

    @Query("DELETE FROM day_templates WHERE id = :templateId")
    suspend fun deleteTemplate(templateId: Long)

    /** Saving a template replaces its contents wholesale, so a re-save cannot leave orphan rows. */
    @Transaction
    suspend fun save(template: DayTemplateEntity, blocks: List<DayTemplateBlockEntity>): Long {
        val id = insertTemplate(template)
        val templateId = if (template.id != 0L) template.id else id
        deleteBlocksFor(templateId)
        insertBlocks(blocks.map { it.copy(id = 0, templateId = templateId) })
        return templateId
    }

    @Transaction
    suspend fun delete(templateId: Long) {
        deleteBlocksFor(templateId)
        deleteTemplate(templateId)
    }
}

@Dao
interface BlockItemDao {
    @Query("SELECT * FROM block_items ORDER BY parentTaskId, orderIndex")
    fun observeAll(): Flow<List<BlockItemEntity>>

    @Query("SELECT * FROM block_items WHERE parentTaskId = :taskId ORDER BY orderIndex")
    suspend fun forTask(taskId: Long): List<BlockItemEntity>

    @Query("SELECT * FROM block_items WHERE parentTaskId IN (:taskIds) ORDER BY parentTaskId, orderIndex")
    suspend fun forTasks(taskIds: List<Long>): List<BlockItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<BlockItemEntity>)

    @Update
    suspend fun update(item: BlockItemEntity)

    @Query("DELETE FROM block_items WHERE parentTaskId = :taskId")
    suspend fun deleteForTask(taskId: Long)

    @Query("DELETE FROM block_items WHERE id = :itemId")
    suspend fun deleteItem(itemId: Long)

    /**
     * Replaces a block's items wholesale.
     *
     * The editor hands back the list it holds, so a re-save cannot leave behind items the user
     * deleted. Ids are preserved where the caller kept them, which is what keeps a tick from
     * being lost when the block is edited for some unrelated reason.
     */
    @Transaction
    suspend fun replaceFor(taskId: Long, items: List<BlockItemEntity>) {
        deleteForTask(taskId)
        if (items.isEmpty()) return
        upsertAll(
            items.mapIndexed { index, item ->
                item.copy(
                    // The editor uses negative ids for rows that have never been saved, so that
                    // unsaved rows are distinct as composition keys. They are placeholders, not
                    // keys: written as-is, two blocks each adding a first item would both claim
                    // -1 and the second would replace the first. Zero lets Room assign a real one.
                    id = if (item.id > 0) item.id else 0,
                    parentTaskId = taskId,
                    orderIndex = index
                )
            }
        )
    }
}
