package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TaskBlockEntity::class,
        HabitEntity::class,
        DailyRitualEntity::class,
        MascotProfileEntity::class,
        DailyContractEntity::class,
        CalendarSubscriptionEntity::class,
        AppSettingsEntity::class,
        SeedLedgerEntity::class,
        SavedPlaceEntity::class,
        CompanionPairingEntity::class,
        DayWagerEntity::class,
        EarnedBadgeEntity::class,
        HabitatItemEntity::class,
        DailyQuestEntity::class,
        DayTemplateEntity::class,
        DayTemplateBlockEntity::class,
        BlockItemEntity::class,
        SharedMemoryEntity::class,
        HandoffEntity::class
    ],
    version = 14,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskBlockDao(): TaskBlockDao
    abstract fun habitDao(): HabitDao
    abstract fun dailyRitualDao(): DailyRitualDao
    abstract fun mascotProfileDao(): MascotProfileDao
    abstract fun dailyContractDao(): DailyContractDao
    abstract fun calendarSubscriptionDao(): CalendarSubscriptionDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun seedLedgerDao(): SeedLedgerDao
    abstract fun savedPlaceDao(): SavedPlaceDao
    abstract fun companionPairingDao(): CompanionPairingDao
    abstract fun dayWagerDao(): DayWagerDao
    abstract fun earnedBadgeDao(): EarnedBadgeDao
    abstract fun habitatItemDao(): HabitatItemDao
    abstract fun dailyQuestDao(): DailyQuestDao
    abstract fun dayTemplateDao(): DayTemplateDao
    abstract fun blockItemDao(): BlockItemDao
    abstract fun sharedMemoryDao(): SharedMemoryDao
    abstract fun handoffDao(): HandoffDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "autoplan_database.db"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
