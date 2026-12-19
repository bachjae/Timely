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
        CalendarSubscriptionEntity::class,
        AppSettingsEntity::class,
        ReminderEntity::class,
        SavedPlaceEntity::class,
        DepartureEstimateEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskBlockDao(): TaskBlockDao
    abstract fun habitDao(): HabitDao
    abstract fun dailyRitualDao(): DailyRitualDao
    abstract fun calendarSubscriptionDao(): CalendarSubscriptionDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun reminderDao(): ReminderDao
    abstract fun savedPlaceDao(): SavedPlaceDao
    abstract fun departureEstimateDao(): DepartureEstimateDao

    companion object {
        const val NAME = "autoplan_database.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    NAME
                )
                    // v5 -> v6 keeps every task, habit, ritual and calendar; only the old mascot
                    // tables go. Anything older than v5 was never shipped outside demos.
                    .addMigrations(Migrations.MIGRATION_5_6, Migrations.MIGRATION_6_7)
                    .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
