package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.alarm.ClockAlarm
import com.example.ui.viewmodel.FocusViewModel
import com.example.ui.viewmodel.PlannerViewModel
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreW4StateTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val repo by lazy { PlannerRepository(AppDatabase.getDatabase(app), app) }

    private fun awaitToast(vm: PlannerViewModel, message: String) {
        repeat(400) {
            shadowOf(Looper.getMainLooper()).idle()
            if (vm.chrome.value.toast?.message == message) return
            Thread.sleep(20)
        }
        throw AssertionError("Missing toast $message")
    }

    @Test fun reminderWritesPreserveNextDraft() {
        val vm = PlannerViewModel(app, repo)
        try {
            val original = ReminderEntity(title = "First")
            val next = ReminderEntity(title = "Second")
            vm.editReminder(original)
            vm.saveReminder(original)
            vm.editReminder(null)
            vm.editReminder(next)
            awaitToast(vm, "Reminder added")
            assertSame(next, vm.chrome.value.editingReminder)

            val saved = original.copy(id = runBlocking { repo.saveReminder(original) })
            vm.editReminder(saved)
            vm.deleteReminder(saved)
            vm.editReminder(null)
            vm.editReminder(next)
            awaitToast(vm, "Reminder deleted")
            assertSame(next, vm.chrome.value.editingReminder)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test fun blockWritesPreserveNextDraft() {
        val vm = PlannerViewModel(app, repo)
        try {
            val original = TaskBlockEntity(title = "First", dateString = "2030-01-01",
                startTimeMinutes = 600, durationMinutes = 30, isBacklog = true)
            val next = original.copy(title = "Second")
            vm.editTask(original)
            vm.saveTask(original)
            vm.editTask(next)
            awaitToast(vm, "Block added")
            assertSame(next, vm.chrome.value.editingTask)

            val saved = original.copy(id = runBlocking { repo.insertTask(original) })
            vm.editTask(saved)
            vm.deleteTask(saved)
            vm.editTask(next)
            awaitToast(vm, "Block deleted")
            assertSame(next, vm.chrome.value.editingTask)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test fun pauseKeepsFractionalTimeAndHonorsDeadline() {
        val vm = FocusViewModel(repo)
        vm.setDuration(1)
        vm.start()
        ShadowSystemClock.advanceBy(Duration.ofMillis(1500))
        vm.pause()
        assertEquals(59, vm.state.value.remainingSeconds)
        vm.start()
        ShadowSystemClock.advanceBy(Duration.ofMillis(58500))
        vm.pause()
        assertTrue(vm.state.value.finished)
        assertEquals(1, vm.state.value.completedIntervals)
    }

    @Test fun endAtDeadlineCountsCompletedInterval() {
        val vm = FocusViewModel(repo)
        vm.setDuration(1)
        vm.start()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        vm.end()
        assertEquals(1, vm.state.value.completedIntervals)
        assertTrue(vm.state.value.finished)
    }

    @Test fun repeatedStartKeepsOriginalDeadline() {
        val vm = FocusViewModel(repo)
        vm.setDuration(1)
        vm.start()
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        vm.start()
        ShadowSystemClock.advanceBy(Duration.ofMillis(59500))
        vm.onResume()
        assertTrue(vm.state.value.finished)
        vm.reset()
    }

    @Test fun alarmInSecondRepeatedHourRingsToday() {
        val now = ZonedDateTime.parse("2026-11-01T01:10-05:00[America/New_York]")
        assertEquals(now.plusMinutes(20).toInstant().toEpochMilli(), ClockAlarm(minute = 90).next(now))
    }
}
