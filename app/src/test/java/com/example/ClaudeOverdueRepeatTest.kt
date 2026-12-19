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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeOverdueRepeatTest {
    @Test fun completingALongOverdueDailyReminderMovesItIntoTheFuture() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        withContext(Dispatchers.IO) { db.clearAllTables() }
        val due = System.currentTimeMillis() - 5L * 24 * 3600 * 1000
        val id = withContext(Dispatchers.IO) {
            db.reminderDao().upsert(ReminderEntity(title = "meds", dueAtMillis = due, repeatRule = Repeat.DAILY))
        }
        PlannerRepository(db, app).completeReminder(id)
        val r = withContext(Dispatchers.IO) { db.reminderDao().getById(id)!! }
        assertFalse(r.isCompleted)
        assertTrue("next due ${r.dueAtMillis} should be after now", r.dueAtMillis!! > System.currentTimeMillis())
    }
}
