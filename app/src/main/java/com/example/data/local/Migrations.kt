package com.example.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {

    /**
     * v5 -> v6: the mascot is gone, reminders and saved places arrive, and settings gain the
     * travel options. Tasks, habits, rituals and connected calendars are carried over untouched.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS `mascot_profile`")
            db.execSQL("DROP TABLE IF EXISTS `daily_contract`")

            db.execSQL(CREATE_SETTINGS_V6.replace("`app_settings`", "`app_settings_new`"))
            db.execSQL(
                "INSERT INTO `app_settings_new` (`id`, `dayStartMinutes`, `dayEndMinutes`, " +
                    "`defaultFocusMinutes`, `notificationsEnabled`, `taskRemindersEnabled`, " +
                    "`reminderLeadMinutes`, `autoSyncCalendarsEnabled`, `privacyMaskingEnabled`, " +
                    "`onboardingCompleted`) " +
                    "SELECT `id`, `dayStartMinutes`, `dayEndMinutes`, `defaultFocusMinutes`, " +
                    "`notificationsEnabled`, `taskRemindersEnabled`, `reminderLeadMinutes`, " +
                    "`autoSyncCalendarsEnabled`, `privacyMaskingEnabled`, `onboardingCompleted` " +
                    "FROM `app_settings`"
            )
            db.execSQL("DROP TABLE `app_settings`")
            db.execSQL("ALTER TABLE `app_settings_new` RENAME TO `app_settings`")

            db.execSQL(CREATE_REMINDERS_V6)
            db.execSQL(CREATE_SAVED_PLACES_V6)
            db.execSQL(CREATE_DEPARTURES_V6)
        }
    }

    /**
     * v6 -> v7: work hours split from the day, plus travel settings. Before v7 onboarding asked for
     * "Working hours" and stored them as the day, so a work-length day (10 h or less) is copied
     * into the new work hours. The day itself is never changed.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `app_settings` ADD COLUMN `workStartMinutes` INTEGER NOT NULL DEFAULT 540")
            db.execSQL("ALTER TABLE `app_settings` ADD COLUMN `workEndMinutes` INTEGER NOT NULL DEFAULT 1020")
            db.execSQL("ALTER TABLE `app_settings` ADD COLUMN `workDays` TEXT NOT NULL DEFAULT '1,2,3,4,5'")
            db.execSQL("ALTER TABLE `app_settings` ADD COLUMN `autoTravelEnabled` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `task_blocks` ADD COLUMN `travelSource` TEXT NOT NULL DEFAULT ''")
            db.execSQL(
                "UPDATE `app_settings` SET `workStartMinutes` = `dayStartMinutes`, `workEndMinutes` = `dayEndMinutes` " +
                    "WHERE `onboardingCompleted` = 1 AND `dayEndMinutes` - `dayStartMinutes` BETWEEN 60 AND 600"
            )
        }
    }

    // Copied from Room's generated schema for v6, so the migrated database validates exactly.
    internal const val CREATE_SETTINGS_V6 = "CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `dayStartMinutes` INTEGER NOT NULL, `dayEndMinutes` INTEGER NOT NULL, `defaultFocusMinutes` INTEGER NOT NULL, `notificationsEnabled` INTEGER NOT NULL, `taskRemindersEnabled` INTEGER NOT NULL, `reminderLeadMinutes` INTEGER NOT NULL, `autoSyncCalendarsEnabled` INTEGER NOT NULL, `privacyMaskingEnabled` INTEGER NOT NULL, `onboardingCompleted` INTEGER NOT NULL, `leaveBufferMinutes` INTEGER NOT NULL DEFAULT 10, `routingServerUrl` TEXT NOT NULL DEFAULT 'https://valhalla1.openstreetmap.de', `displayName` TEXT NOT NULL DEFAULT '', `lastKickoffPromptDate` TEXT NOT NULL DEFAULT '', `lastWrapupPromptDate` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`id`))"
    internal const val CREATE_REMINDERS_V6 = "CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `notes` TEXT NOT NULL, `dueAtMillis` INTEGER, `isAllDay` INTEGER NOT NULL, `repeatRule` TEXT NOT NULL, `repeatDetail` TEXT NOT NULL, `repeatUntilMillis` INTEGER, `placeName` TEXT NOT NULL, `placeAddress` TEXT NOT NULL, `placeLatitude` REAL, `placeLongitude` REAL, `placeTrigger` TEXT NOT NULL, `placeRadiusMeters` INTEGER NOT NULL, `imageUri` TEXT NOT NULL, `checklist` TEXT NOT NULL, `isCompleted` INTEGER NOT NULL, `completedAtMillis` INTEGER, `createdAtMillis` INTEGER NOT NULL)"
    internal const val CREATE_SAVED_PLACES_V6 = "CREATE TABLE IF NOT EXISTS `saved_places` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `address` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `savedAtMillis` INTEGER NOT NULL)"
    internal const val CREATE_DEPARTURES_V6 = "CREATE TABLE IF NOT EXISTS `departure_estimates` (`targetKey` TEXT NOT NULL, `title` TEXT NOT NULL, `destinationName` TEXT NOT NULL, `destinationLatitude` REAL NOT NULL, `destinationLongitude` REAL NOT NULL, `travelMode` TEXT NOT NULL, `arrivalMillis` INTEGER NOT NULL, `departureMillis` INTEGER NOT NULL, `travelMinutes` INTEGER NOT NULL, `bufferMinutes` INTEGER NOT NULL, `rushHourApplied` INTEGER NOT NULL, `isLive` INTEGER NOT NULL, `computedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`targetKey`))"
}
