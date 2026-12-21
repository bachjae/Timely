package com.example

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.schedule.HabitStreaks
import com.example.domain.schedule.WorkHours
import com.example.domain.time.Dates
import com.example.ui.viewmodel.PlannerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class C3PlannerViewModelTest {

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: PlannerRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repo = PlannerRepository(db, app)
        // The repository creates the settings row in the background; wait so it can't overwrite ours.
        runBlocking { while (db.appSettingsDao().getSettings() == null) kotlinx.coroutines.delay(5) }
    }

    @After
    fun tearDown() = db.close()

    private fun idle() = repeat(5) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }

    private fun await(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Timed out waiting for $what" }
            idle()
        }
    }

    private fun viewModel() = PlannerViewModel(app, repo).also { idle() }
    private fun settings() = runBlocking { repo.getSettingsOnce() }
    private fun habit() = runBlocking { repo.getAllHabits().first().single() }
    private fun day(offset: Long) = LocalDate.now().plusDays(offset).toString()

    @Test
    fun `streaks count consecutive days`() {
        val today = LocalDate.of(2026, 3, 10)
        fun of(csv: String) = HabitStreaks.of(csv, today)
        assertEquals(HabitStreaks.Streak(0, 0), of(""))
        assertEquals(HabitStreaks.Streak(3, 3), of("2026-03-08,2026-03-10,2026-03-09"))
        assertEquals(HabitStreaks.Streak(2, 2), of("2026-03-08,2026-03-09"))
        assertEquals(HabitStreaks.Streak(0, 2), of("2026-03-07,2026-03-08"))
        assertEquals(HabitStreaks.Streak(1, 3), of("2026-02-27,2026-02-28,2026-03-01,junk,2026-03-10,2026-03-10,2026-03-11"))
    }

    @Test
    fun `ticking a habit after missed days restarts the streak, and undo restores it`() {
        runBlocking {
            repo.insertHabit(HabitEntity(title = "Run", completedDatesCsv = "${day(-6)},${day(-5)},${day(-4)}", currentStreak = 3, bestStreak = 3))
        }
        val vm = viewModel()
        vm.toggleHabitToday(habit())
        await("tick") { day(0) in habit().completedDatesCsv }
        assertEquals("current", 1, habit().currentStreak)
        assertEquals("best", 3, habit().bestStreak)
        vm.toggleHabitToday(habit())
        await("untick") { day(0) !in habit().completedDatesCsv }
        assertEquals(0, habit().currentStreak)
        assertEquals(3, habit().bestStreak)
    }

    @Test
    fun `two settings changes in a row both survive`() {
        runBlocking { repo.saveSettings(AppSettingsEntity(onboardingCompleted = true)) }
        // Real executors: the lost update needs the read and the write to interleave.
        val real = Room.databaseBuilder(app, AppDatabase::class.java, "c3-race.db").build()
        val realRepo = PlannerRepository(real, app)
        runBlocking { while (real.appSettingsDao().getSettings() == null) kotlinx.coroutines.delay(5) }
        runBlocking { realRepo.saveSettings(AppSettingsEntity(onboardingCompleted = true)) }
        val vm = PlannerViewModel(app, realRepo).also { idle() }
        repeat(10) {
            vm.updateSettings { s -> s.copy(leaveBufferMinutes = s.leaveBufferMinutes + 1) }
        }
        await("writes") { runBlocking { realRepo.getSettingsOnce() }.leaveBufferMinutes >= 11 }
        repeat(20) { idle() }
        assertEquals(20, runBlocking { realRepo.getSettingsOnce() }.leaveBufferMinutes)
        real.close()
    }

    @Test
    fun `a day that has passed gets no plan`() {
        runBlocking {
            repo.saveSettings(AppSettingsEntity(onboardingCompleted = true))
            repo.insertTask(TaskBlockEntity(title = "Later", dateString = day(0), startTimeMinutes = 0, durationMinutes = 30, isBacklog = true))
        }
        val vm = viewModel()
        vm.selectDate(day(-1))
        vm.previewAutoSchedule()
        await("toast or preview") { vm.chrome.value.toast != null || vm.chrome.value.autoPreview != null }
        assertNull(vm.chrome.value.autoPreview)
        assertEquals("That day has already passed", vm.chrome.value.toast?.message)
    }

    private fun preview(vm: PlannerViewModel, date: String): com.example.ui.viewmodel.AutoSchedulePreview {
        vm.selectDate(date)
        vm.previewAutoSchedule()
        await("preview") { vm.chrome.value.autoPreview != null }
        return vm.chrome.value.autoPreview!!
    }

    private fun backlog(title: String, category: String, date: String = day(0), completed: Boolean = false, minutes: Int = 60) =
        TaskBlockEntity(title = title, category = category, dateString = date, startTimeMinutes = 0,
            durationMinutes = minutes, isBacklog = true, isCompleted = completed)

    @Test
    fun `finishing onboarding saves the day and the work hours`() {
        val vm = viewModel()
        vm.finishOnboarding(390, 1320, 15, WorkHours(540, 1020, setOf(5, 1, 3)))
        await("onboarding") { settings().onboardingCompleted }
        val s = settings()
        assertEquals(listOf(390, 1320, 15, 540, 1020), listOf(s.dayStartMinutes, s.dayEndMinutes, s.leaveBufferMinutes, s.workStartMinutes, s.workEndMinutes))
        assertEquals("1,3,5", s.workDays)
    }

    @Test
    fun `the preview keeps work inside work hours, dates what it places and keeps ticked backlog rows`() {
        val wednesday = LocalDate.now().plusWeeks(1).with(java.time.DayOfWeek.WEDNESDAY).toString()
        runBlocking {
            repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, dayStartMinutes = 390, dayEndMinutes = 1320))
            repo.insertTask(backlog("Report", "Work"))
            repo.insertTask(backlog("Gym", "Exercise"))
            repo.insertTask(backlog("Done already", "Home", date = wednesday, completed = true))
        }
        val p = preview(viewModel(), wednesday)
        val byTitle = p.result.associateBy { it.title }
        val report = byTitle.getValue("Report")
        assertTrue("$report", report.startTimeMinutes >= 540 && report.startTimeMinutes + 60 <= 1020)
        assertEquals(wednesday, report.dateString)
        val gym = byTitle.getValue("Gym")
        assertTrue("$gym", gym.startTimeMinutes + 60 <= 540 || gym.startTimeMinutes >= 1020)
        assertEquals(true, byTitle.getValue("Done already").isBacklog)
        assertEquals(0, p.unplaced)
        assertEquals(setOf("Report", "Gym"), p.moves.map { it.second.title }.toSet())
    }

    @Test
    fun `today's plan starts no earlier than now`() {
        runBlocking {
            repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, dayStartMinutes = 0, dayEndMinutes = 1439, workDays = ""))
            repo.insertTask(backlog("Tidy", "Home", minutes = 5))
        }
        val before = Dates.nowMinutesOfDay()
        val p = preview(viewModel(), day(0))
        p.moves.forEach { assertTrue("${it.second}", it.second.startTimeMinutes >= before) }
        if (before < 1400) assertEquals(1, p.moves.size)
    }

    @Test
    fun `the ritual waits for settings to load and is offered once`() {
        // Queries are held back, as on a cold start where nothing has been read yet.
        val held = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        var holding = false
        val slow = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { if (holding) held.add(it) else it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        val slowRepo = PlannerRepository(slow, app)
        runBlocking { while (slow.appSettingsDao().getSettings() == null) kotlinx.coroutines.delay(5) }
        runBlocking { slowRepo.saveSettings(AppSettingsEntity(onboardingCompleted = true, dayStartMinutes = 0, dayEndMinutes = 1440)) }
        idle()
        holding = true
        val vm = PlannerViewModel(app, slowRepo)
        vm.maybeOfferRitual()
        assertNull(vm.settings.value)
        assertEquals(false, vm.chrome.value.kickoffOpen)
        holding = false
        while (true) held.poll()?.run() ?: break
        await("kickoff") { vm.chrome.value.kickoffOpen }
        assertEquals(day(0), runBlocking { slowRepo.getSettingsOnce() }.lastKickoffPromptDate)
        vm.setKickoffOpen(false)
        vm.maybeOfferRitual()
        repeat(3) { idle() }
        assertEquals(false, vm.chrome.value.kickoffOpen)
        slow.close()
    }

    @Test
    fun `hiding event titles is saved`() {
        val vm = viewModel()
        vm.setPrivacyMasking(true)
        await("masking") { settings().privacyMaskingEnabled && !vm.chrome.value.isSyncing }
    }

    @Test
    fun `kickoff with review opens the plan for today`() {
        runBlocking { repo.saveSettings(AppSettingsEntity(onboardingCompleted = true, dayStartMinutes = 0, dayEndMinutes = 1439)) }
        val vm = viewModel()
        vm.selectDate(day(3))
        vm.completeKickoff("Focus", review = true)
        await("preview") { vm.chrome.value.autoPreview != null }
        assertEquals(day(0), vm.chrome.value.autoPreview?.date)
    }

    @Test
    fun `a bad calendar link is reported and can be removed, and the CSV has the data`() {
        runBlocking {
            repo.insertTask(backlog("Report", "Work"))
            repo.insertHabit(HabitEntity(title = "Read"))
        }
        val vm = viewModel()
        vm.connectCalendar("not a link")
        await("sync") { vm.chrome.value.toast != null && !vm.chrome.value.isSyncing }
        val sub = runBlocking { repo.observeCalendarSubscriptions().first() }.single()
        assertTrue(vm.chrome.value.toast!!.message, !vm.chrome.value.toast!!.message.contains("connected ·"))
        vm.disconnectCalendar(sub.id)
        await("remove") { runBlocking { repo.observeCalendarSubscriptions().first() }.isEmpty() }
        val csv = vm.buildCsv()
        assertTrue(csv, "Report" in csv && "Read" in csv)
    }
}
