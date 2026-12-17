package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.alarm.Alarms
import com.example.domain.alarm.ClockAlarm
import com.example.domain.focus.FocusRule
import com.example.domain.focus.FocusRules
import com.example.domain.focus.protectedPackages
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelyStorageTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun firstLaunchAndConcurrentEditsPreserveTheProfile() = runBlocking {
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        coroutineScope {
            launch { repo.updateSettings { it.copy(displayName = "Jae") } }
            launch { repo.updateSettings { it.copy(onboardingCompleted = true) } }
        }
        val saved = repo.getSettingsOnce()
        assertEquals("Jae", saved.displayName)
        assertTrue(saved.onboardingCompleted)
    }

    @Test fun replacementKeepsBookmarkIdAndOtherPlaces() = runBlocking {
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        val initial = SavedPlaceEntity(name = "Home", address = "First", latitude = 10.0, longitude = 20.0)
        val id = repo.savePlace(initial)
        repo.savePlace(initial.copy(name = "Work"))
        repo.savePlace(initial.copy(name = "home", address = "New", latitude = 12.0))
        val places = repo.observePlaces().first()
        assertEquals(2, places.size)
        assertEquals("New", places.single { it.id == id }.address)
        assertEquals("First", places.single { it.name == "Work" }.address)
    }

    @Test fun alarmSurvivesRestartAndCanBeRemoved() {
        val alarm = ClockAlarm(enabled = false, days = 31, label = "Morning")
        assertTrue(Alarms.save(context, alarm))
        Alarms.restore(context)
        assertEquals(listOf(alarm), Alarms.all(context))
        Alarms.remove(context, alarm)
        assertTrue(Alarms.all(context).isEmpty())
    }

    @Test fun focusRulesRoundTripWithoutBlockingControls() {
        val blocked = protectedPackages(context)
        assertTrue(context.packageName in blocked)
        assertTrue("com.android.settings" in blocked)
        val rule = FocusRule(packages = setOf("example.social", "example.video"), days = 127)
        FocusRules.save(context, rule)
        assertEquals(rule, FocusRules.read(context).single())
        FocusRules.remove(context, rule)
        assertTrue(FocusRules.read(context).isEmpty())
    }

    @Test fun undoRestoresAPlaceWithoutDeletingSameNamedPlaces() = runBlocking {
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        val dao = AppDatabase.getDatabase(context).savedPlaceDao()
        val first = SavedPlaceEntity(id = 41, name = "Gym", address = "North", latitude = 1.0, longitude = 1.0)
        val second = SavedPlaceEntity(id = 42, name = "Gym", address = "South", latitude = 2.0, longitude = 2.0)
        dao.upsert(first)
        dao.upsert(second)
        repo.deletePlace(first.id)
        repo.savePlace(first)
        val gyms = repo.observePlaces().first().filter { it.name == "Gym" }.sortedBy { it.id }
        assertEquals(listOf(first, second), gyms)
        gyms.forEach { repo.deletePlace(it.id) }
    }

    @Test fun applyingAPlanKeepsBlocksThePlannerNeverSaw() = runBlocking {
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        val date = "2026-12-15"
        val done = TaskBlockEntity(id = 501, title = "Filed taxes", dateString = date, startTimeMinutes = 0, durationMinutes = 30,
            isBacklog = true, isCompleted = true)
        val moving = TaskBlockEntity(id = 502, title = "Write", dateString = date, startTimeMinutes = 540, durationMinutes = 60)
        repo.insertTasks(listOf(done, moving))
        repo.applySchedule(listOf(moving.copy(startTimeMinutes = 600)), setOf(moving.id))
        val day = repo.getAllTasks().first().filter { it.dateString == date }.associateBy { it.id }
        assertEquals(done, day[done.id])
        assertEquals(600, day[moving.id]?.startTimeMinutes)
    }

    @Test fun undoingAPlanRestoresBlocksAndRemovesNewOnes() = runBlocking {
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        val date = "2026-12-16"
        val long = TaskBlockEntity(id = 601, title = "Essay", dateString = date, startTimeMinutes = 0, durationMinutes = 240, isBacklog = true)
        repo.insertTasks(listOf(long))
        // A split: part 1 keeps the id, part 2 is a new row.
        val plan = listOf(
            long.copy(title = "Essay (Part 1)", startTimeMinutes = 540, durationMinutes = 110, isBacklog = false),
            long.copy(id = 0, title = "Essay (Part 2)", startTimeMinutes = 780, durationMinutes = 130, isBacklog = false)
        )
        val applied = repo.applyPlan(date, listOf(long), plan)!!
        assertEquals(1, applied.created.size)
        assertEquals(2, repo.getAllTasks().first().count { it.dateString == date })
        assertTrue(repo.undoPlan(applied))
        val after = repo.getAllTasks().first().filter { it.dateString == date }
        assertEquals(listOf(long), after)
        repo.deleteTask(long)
    }

    @Test fun `a stale plan or undo changes nothing`() = runBlocking {
        val repo = PlannerRepository(AppDatabase.getDatabase(context), context)
        val date = "2026-12-17"
        val a = TaskBlockEntity(id = 701, title = "Read", dateString = date, startTimeMinutes = 540, durationMinutes = 30)
        repo.insertTasks(listOf(a))
        val inputs = AppDatabase.getDatabase(context).taskBlockDao().planInputs(date)
        // Completed after the plan was made: the plan is refused.
        repo.insertTasks(listOf(a.copy(isCompleted = true)))
        assertNull(repo.applyPlan(date, inputs, listOf(a.copy(startTimeMinutes = 600))))
        assertEquals(true, repo.getAllTasks().first().first { it.id == a.id }.isCompleted)
        // Applied, then edited: undo is refused and keeps the edit.
        val fresh = AppDatabase.getDatabase(context).taskBlockDao().planInputs(date)
        val applied = repo.applyPlan(date, fresh, fresh.map { if (it.id == a.id) it.copy(startTimeMinutes = 600) else it })!!
        repo.insertTasks(listOf(a.copy(isCompleted = true, startTimeMinutes = 600, notes = "done early")))
        assertFalse(repo.undoPlan(applied))
        assertEquals("done early", repo.getAllTasks().first().first { it.id == a.id }.notes)
        repo.deleteTask(a)
    }

    @Test fun alarmsLiveInDeviceProtectedStorageAndMigrate() {
        val legacy = ClockAlarm(id = "legacy", minute = 390, days = 127, enabled = false)
        context.getSharedPreferences("clock_alarms", Context.MODE_PRIVATE).edit()
            .putString(legacy.id, Alarms.encode(legacy)).commit()
        Alarms.migrated = null
        assertEquals(listOf(legacy), Alarms.all(context))
        val stored = context.createDeviceProtectedStorageContext().getSharedPreferences("clock_alarms", Context.MODE_PRIVATE)
        assertTrue(stored.contains(legacy.id))
        Alarms.remove(context, legacy)
    }
}
