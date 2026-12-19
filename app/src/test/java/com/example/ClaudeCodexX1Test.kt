package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.reminders.QuickAddParser
import com.example.domain.reminders.Repeat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Codex's cross-check of the swarm's repeat fixes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ClaudeCodexX1Test {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val db = AppDatabase.getDatabase(app)
    private val repo = PlannerRepository(db, app)
    private val zone = ZoneId.systemDefault()
    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
    private fun get(id: Long) = runBlocking { withContext(Dispatchers.IO) { db.reminderDao().getById(id)!! } }

    @Before fun clear() = runBlocking { withContext(Dispatchers.IO) { db.clearAllTables() } }

    @Test fun editorMonthlyOnThe31stKeepsThe31st() = runBlocking {
        val y = LocalDate.now().year + 1
        val id = repo.saveReminder(ReminderEntity(title = "rent", dueAtMillis = ms(LocalDateTime.of(y, 1, 31, 9, 0)), repeatRule = Repeat.MONTHLY))
        assertEquals("31", get(id).repeatDetail)
        var t = LocalDateTime.of(y, 1, 31, 9, 0)
        repeat(2) { t = Repeat.next(t, Repeat.MONTHLY, get(id).repeatDetail)!! }
        assertEquals(31, t.dayOfMonth)
    }

    @Test fun movingTheDateToThe15thDropsTheOldDay() = runBlocking {
        val y = LocalDate.now().year + 1
        val id = repo.saveReminder(ReminderEntity(title = "rent", dueAtMillis = ms(LocalDateTime.of(y, 1, 31, 9, 0)), repeatRule = Repeat.MONTHLY))
        repo.saveReminder(get(id).copy(dueAtMillis = ms(LocalDateTime.of(y, 1, 15, 9, 0))))
        assertEquals("", get(id).repeatDetail)
    }

    @Test fun snoozedAllDayReminderIsAllDayAgainAfterCompleting() = runBlocking {
        val day = LocalDate.now().plusDays(1)
        val id = withContext(Dispatchers.IO) {
            db.reminderDao().upsert(ReminderEntity(title = "water plants", dueAtMillis = ms(day.atStartOfDay()), isAllDay = true, repeatRule = Repeat.DAILY))
        }
        repo.snoozeReminder(id, 10)
        repo.completeReminder(id)
        val r = get(id)
        assertTrue(r.isAllDay)
        assertEquals(ms(day.plusDays(1).atStartOfDay()), r.dueAtMillis)
        assertNull(r.repeatAnchorMillis)
    }

    @Test fun decadesOverdueDailyLandsOnTheNextOneAhead() = runBlocking {
        val id = withContext(Dispatchers.IO) {
            db.reminderDao().upsert(ReminderEntity(title = "meds", dueAtMillis = ms(LocalDateTime.of(1990, 1, 1, 21, 0)), repeatRule = Repeat.DAILY))
        }
        repo.completeReminder(id)
        val next = Instant(get(id).dueAtMillis!!)
        val now = LocalDateTime.now()
        assertTrue(next.isAfter(now) && next.isBefore(now.plusDays(1).plusMinutes(1)))
        assertEquals(21, next.hour)
    }

    @Test fun twoSpacesInEveryTwoHoursIsNotADuration() {
        val r = QuickAddParser.parse("every  2 hours stretch", LocalDateTime.of(2026, 12, 16, 10, 0))
        assertNull(r.durationMinutes)
    }

    @Suppress("FunctionName")
    private fun Instant(ms: Long) = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), zone)
}
