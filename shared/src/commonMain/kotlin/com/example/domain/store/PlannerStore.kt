package com.example.domain.store

import com.example.data.local.AppSettingsEntity
import com.example.data.local.BlockItemEntity
import com.example.data.local.CompanionPairingEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import kotlinx.coroutines.flow.Flow

/**
 * What a platform has to be able to store.
 *
 * The shape of this is deliberately narrow. Android already has a Room database with seventeen
 * tables and a repository over it, and none of that is going to be rewritten to make an iOS app
 * possible -- so this is not "the database", it is the subset the *shared* rules need in order to
 * run anywhere. Android satisfies it by delegating to what it already has; iOS satisfies it with
 * its own store.
 *
 * The alternative was a shared database layer, and it is worth saying why not. Room 2.7 does
 * support Kotlin Multiplatform, so it was possible; it would also have meant migrating a schema
 * that a real person has real data in, on the strength of a build that cannot be tested on this
 * machine. Two stores behind one interface can be verified one at a time.
 */
interface PlannerStore {

    fun observeTasks(): Flow<List<TaskBlockEntity>>
    suspend fun tasksOn(dateString: String): List<TaskBlockEntity>
    suspend fun upsertTasks(tasks: List<TaskBlockEntity>)
    suspend fun deleteTask(id: Long)

    fun observeBlockItems(): Flow<List<BlockItemEntity>>
    suspend fun itemsFor(taskId: Long): List<BlockItemEntity>
    suspend fun replaceItems(taskId: Long, items: List<BlockItemEntity>)

    fun observeProfile(): Flow<MascotProfileEntity?>
    suspend fun profile(): MascotProfileEntity?
    suspend fun saveProfile(profile: MascotProfileEntity)

    fun observeSettings(): Flow<AppSettingsEntity?>
    suspend fun settings(): AppSettingsEntity
    suspend fun saveSettings(settings: AppSettingsEntity)

    suspend fun ritualFor(dateString: String): DailyRitualEntity?
    suspend fun saveRitual(ritual: DailyRitualEntity)

    fun observePairing(): Flow<CompanionPairingEntity?>
    suspend fun savePairing(pairing: CompanionPairingEntity)
    suspend fun clearPairing()

    /**
     * Whether an event has already been paid for.
     *
     * The seed ledger is the one piece of storage with a rule attached rather than a shape: an
     * event pays once, and the check has to be atomic or ticking a block twice quickly pays twice.
     * Implementations do it with an insert that ignores conflicts, and return whether the insert
     * was the one that landed.
     */
    suspend fun recordEarningIfNew(eventKey: String, seeds: Int, reason: String): Boolean
    suspend fun forgetEarning(eventKey: String): Int
}
