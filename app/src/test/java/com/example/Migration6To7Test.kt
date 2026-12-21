package com.example

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.Migrations
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A real v6 database gains work hours without its day changing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration6To7Test {

    private fun migrate(dayStart: Int, dayEnd: Int, onboarded: Boolean): AppSettingsEntity = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = context.getDatabasePath("migration-6-7.db").apply { parentFile?.mkdirs(); delete() }

        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            // Tasks, habits, rituals and calendars are unchanged since v5; the rest is v6's own SQL.
            javaClass.classLoader!!.getResource("schema_v5.sql").readText().lines()
                .filter { line -> line.isNotBlank() && listOf("mascot_profile", "daily_contract", "`app_settings`").none { it in line } }
                .forEach { db.execSQL(it) }
            db.execSQL(Migrations.CREATE_SETTINGS_V6)
            db.execSQL(Migrations.CREATE_REMINDERS_V6)
            db.execSQL(Migrations.CREATE_SAVED_PLACES_V6)
            db.execSQL(Migrations.CREATE_DEPARTURES_V6)
            db.execSQL(
                "INSERT INTO app_settings (id, dayStartMinutes, dayEndMinutes, defaultFocusMinutes, notificationsEnabled, " +
                    "taskRemindersEnabled, reminderLeadMinutes, autoSyncCalendarsEnabled, privacyMaskingEnabled, " +
                    "onboardingCompleted) VALUES (0, $dayStart, $dayEnd, 25, 1, 1, 10, 1, 0, ${if (onboarded) 1 else 0})"
            )
            db.execSQL(
                "INSERT INTO task_blocks (title, description, category, dateString, startTimeMinutes, durationMinutes, isCompleted, isPinned, isDefensiveLocked, energyLevel, timeOfDayPreference, bufferMinutes, calendarSource, externalUid, calendarSubscriptionId, isBacklog, actualMinutesSpent, notes, isSplitSubtask, location, originLocation, travelTimeMinutes, travelMode, leaveAlertMinutes, isMeeting) " +
                    "VALUES ('Dentist', '', 'Health', '2026-12-23', 600, 30, 0, 1, 0, 'HIGH_DEEP', 'ANY', 10, 'LOCAL', '', 0, 0, 0, '', 0, 'Clinic', '', 15, 'DRIVING', 10, 0)"
            )
            db.version = 6
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
            .addMigrations(Migrations.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()
        val task = room.taskBlockDao().getAllTasks().first().single()
        assertEquals("Dentist", task.title)
        assertEquals("", task.travelSource)
        assertEquals(15, task.travelTimeMinutes)
        val settings = room.appSettingsDao().getSettings()!!
        room.close()
        assertEquals(dayStart, settings.dayStartMinutes)
        assertEquals(dayEnd, settings.dayEndMinutes)
        assertEquals("1,2,3,4,5", settings.workDays)
        assertEquals(true, settings.autoTravelEnabled)
        settings
    }

    private fun work(settings: AppSettingsEntity) = settings.workStartMinutes to settings.workEndMinutes

    @Test fun `a work-length day becomes the work hours`() {
        assertEquals(540 to 1020, work(migrate(540, 1020, onboarded = true)))
        assertEquals(480 to 1080, work(migrate(480, 1080, onboarded = true))) // exactly 10 hours
    }

    @Test fun `a long day keeps nine to five`() {
        assertEquals(540 to 1020, work(migrate(390, 1320, onboarded = true)))
    }

    @Test fun `an install that never onboarded keeps nine to five`() {
        assertEquals(540 to 1020, work(migrate(480, 960, onboarded = false)))
    }
}
