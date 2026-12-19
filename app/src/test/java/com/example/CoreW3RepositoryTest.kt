package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreW3RepositoryTest {
    private val date = "2026-08-20"
    private val task = TaskBlockEntity(title = "Read", dateString = date, startTimeMinutes = 540, durationMinutes = 30)

    private fun checkStorage(check: suspend (AppDatabase, PlannerRepository) -> Unit) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = PlannerRepository(db, context)
            repo.observeSettings().first { it != null }
            check(db, repo)
        } finally {
            db.close()
        }
    }

    @Test fun delayLeavesDatedBacklogAlone() = checkStorage { db, repo ->
        val id = repo.insertTask(task)
        val backlog = task.copy(isBacklog = true, startTimeMinutes = 580)
        val other = repo.insertTask(backlog)
        repo.shiftDelayedEvent(id, 30, date)
        assertEquals(backlog.copy(id = other), db.taskBlockDao().getTaskById(other))
    }

    @Test fun scheduleUsesTargetDateAndPreservesFinishedRows() = checkStorage { db, repo ->
        val finished = task.copy(isCompleted = true, isBacklog = true)
        val done = repo.insertTask(finished)
        val open = repo.insertTask(task.copy(dateString = "2026-08-19", isBacklog = true))
        val fixed = task.copy(isCompleted = true, startTimeMinutes = 723)
        val fixedId = repo.insertTask(fixed)
        repo.runAutoScheduleForDate(date)
        assertEquals(finished.copy(id = done), db.taskBlockDao().getTaskById(done))
        assertEquals(fixed.copy(id = fixedId), db.taskBlockDao().getTaskById(fixedId))
        assertEquals(setOf(open, fixedId), repo.getTasksForDate(date).first().map { it.id }.toSet())
    }

    @Test fun staleToggleUsesLatestEditAndCompletion() = checkStorage { db, repo ->
        val stale = task.copy(id = repo.insertTask(task))
        val edited = stale.copy(title = "Edited", durationMinutes = 45)
        repo.updateTask(edited)
        repo.toggleTask(stale)
        assertEquals(edited.copy(isCompleted = true, actualMinutesSpent = 45), db.taskBlockDao().getTaskById(stale.id))
        repo.toggleTask(stale)
        assertEquals(edited.copy(actualMinutesSpent = 45), db.taskBlockDao().getTaskById(stale.id))
    }

    @Test fun deletingTaskRemovesOnlyItsDeparture() = checkStorage { db, repo ->
        val id = repo.insertTask(task)
        val trip = DepartureEstimateEntity("task:$id", "Read", "Library", 1.0, 2.0, "WALKING",
            100L, 50L, 5, 0, false, false, 1L)
        val other = trip.copy(targetKey = "reminder:$id")
        db.departureEstimateDao().upsert(trip)
        db.departureEstimateDao().upsert(other)
        repo.deleteTask(task.copy(id = id))
        assertEquals(listOf(other), db.departureEstimateDao().getAll())
    }

    @Test fun repeatedCompletionKeepsTimestampAndSnoozeClearsIt() = checkStorage { db, repo ->
        val id = db.reminderDao().upsert(ReminderEntity(title = "Read", isCompleted = true, completedAtMillis = 42L))
        repo.completeReminder(id)
        assertEquals(42L, repo.getReminder(id)!!.completedAtMillis!!)
        repo.snoozeReminder(id, 10)
        assertFalse(repo.getReminder(id)!!.isCompleted)
        assertNull(repo.getReminder(id)!!.completedAtMillis)
    }

    @Test fun failedDepartureCleanupRollsBackReminderDeletion() = checkStorage { db, repo ->
        val id = db.reminderDao().upsert(ReminderEntity(title = "Read"))
        db.departureEstimateDao().upsert(DepartureEstimateEntity(
            "reminder:$id", "Read", "Library", 1.0, 2.0, "WALKING",
            100L, 50L, 5, 0, false, false, 1L
        ))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_cleanup BEFORE DELETE ON departure_estimates " +
                "BEGIN SELECT RAISE(ABORT, 'cleanup failed'); END"
        )
        val failure = runCatching { repo.deleteReminder(id) }.exceptionOrNull()
        assertTrue(failure.toString(), failure.toString().contains("cleanup failed"))
        assertNotNull(repo.getReminder(id))
    }
}
