package com.example

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.Migrations
import com.example.data.local.ReminderEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An install from before the redesign keeps its schedule, habits and settings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    @Test fun `v5 database migrates to the latest version without losing data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = context.getDatabasePath("migration-test.db").apply { parentFile?.mkdirs(); delete() }

        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            javaClass.classLoader!!.getResource("schema_v5.sql").readText().lines()
                .filter { it.isNotBlank() }.forEach { db.execSQL(it) }
            db.execSQL(
                "INSERT INTO task_blocks (title, description, category, dateString, startTimeMinutes, durationMinutes, isCompleted, isPinned, isDefensiveLocked, energyLevel, timeOfDayPreference, bufferMinutes, calendarSource, externalUid, calendarSubscriptionId, isBacklog, actualMinutesSpent, notes, isSplitSubtask, location, originLocation, travelTimeMinutes, travelMode, leaveAlertMinutes, isMeeting) " +
                    "VALUES ('Deep work', '', 'Work', '2026-12-17', 540, 90, 0, 0, 0, 'HIGH_DEEP', 'ANY', 10, 'LOCAL', '', 0, 0, 0, '', 0, '', '', 0, 'DRIVING', 10, 0)"
            )
            db.execSQL("INSERT INTO app_settings VALUES (0, 420, 1200, 50, 1, 0, 1, 15, 1, 0, 1)")
            db.execSQL("INSERT INTO mascot_profile VALUES (0, 'Timmy', 3, 10, 100, 5, 5, 0.5, 0, '', '')")
            db.version = 5
        }

        val room = Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
            .addMigrations(Migrations.MIGRATION_5_6, Migrations.MIGRATION_6_7)
            .allowMainThreadQueries()
            .build()

        val tasks = room.taskBlockDao().getAllTasks().first()
        assertEquals("Deep work", tasks.single().title)

        val settings = room.appSettingsDao().getSettings()!!
        assertEquals(420, settings.dayStartMinutes)
        assertEquals(50, settings.defaultFocusMinutes)
        assertEquals(540, settings.workStartMinutes)
        assertEquals("1,2,3,4,5", settings.workDays)
        assertEquals(true, settings.autoTravelEnabled)
        assertEquals(10, settings.leaveBufferMinutes)
        assertEquals("https://valhalla1.openstreetmap.de", settings.routingServerUrl)

        room.reminderDao().upsert(ReminderEntity(title = "Call mom"))
        assertEquals("Call mom", room.reminderDao().observeAll().first().single().title)

        room.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE name = 'mascot_profile'").use {
            assertFalse(it.moveToFirst())
        }
        room.close()
    }
}
