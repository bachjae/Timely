package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.SavedPlaceEntity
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
}
