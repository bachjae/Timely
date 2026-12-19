package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.reminders.Repeat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Snoozing a weekly 9:00 reminder must not move next week's one to 9:10. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeSnoozeRepeatTest {
    @Test fun snoozeThenCompleteKeepsTheScheduledTime() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        withContext(Dispatchers.IO) { db.clearAllTables() }
        val zone = ZoneId.systemDefault()
        val due = LocalDate.now().plusDays(1).atTime(9, 0)
        val id = withContext(Dispatchers.IO) {
            db.reminderDao().upsert(ReminderEntity(title = "standup", dueAtMillis = due.atZone(zone).toInstant().toEpochMilli(), repeatRule = Repeat.WEEKLY))
        }
        val repo = PlannerRepository(db, app)
        repo.snoozeReminder(id, 10)
        repo.completeReminder(id)
        val r = withContext(Dispatchers.IO) { db.reminderDao().getById(id)!! }
        assertEquals(due.plusWeeks(1).atZone(zone).toInstant().toEpochMilli(), r.dueAtMillis)
        assertNull(r.repeatAnchorMillis)
    }
}
