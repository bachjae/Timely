package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyContractEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.data.repository.SampleDataProvider
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.CsvExportManager
import com.example.domain.engine.DeviceCalendarReader
import com.example.domain.engine.FocusAudioSynthesizer
import com.example.domain.gamification.AccessoryCatalog
import com.example.domain.gamification.GamificationEngine
import com.example.domain.onboarding.HabitChoice
import com.example.domain.onboarding.HabitPresets
import com.example.domain.onboarding.OnboardingDraft
import com.example.domain.onboarding.OnboardingStep
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** Immutable snapshot of the persisted sources this ViewModel reacts to. */
private data class CoreSnapshot(
    val allTasks: List<TaskBlockEntity>,
    val habits: List<HabitEntity>,
    val rituals: List<DailyRitualEntity>,
    val mascotProfile: MascotProfileEntity,
    val todaysContractRow: DailyContractEntity?
)

/** Persisted preferences and connected calendar feeds, observed alongside [CoreSnapshot].
 *  [settings] is null until the row exists -- see [PlannerUiState.settingsLoaded]. */
private data class ConfigSnapshot(
    val settings: AppSettingsEntity?,
    val subscriptions: List<CalendarSubscriptionEntity>
)

private const val TAG = "PlannerViewModel"

class PlannerViewModel(
    application: Application,
    private val repository: PlannerRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlannerUiState(selectedDate = SampleDataProvider.getTodayDateString()))
    val uiState: StateFlow<PlannerUiState> = _uiState.asStateFlow()

    /**
     * Keeps a failed background action from taking the app down with it.
     *
     * Everything here runs in `viewModelScope`, where an uncaught exception cancels the scope and
     * crashes the process. A disk-full write, a database lock, or a malformed row would therefore
     * turn a single failed save into a hard crash. Now the action fails, the user is told, and the
     * rest of the session carries on.
     *
     * Cancellation is excluded deliberately: that is the scope shutting down normally, not a fault.
     */
    private val errorHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable is CancellationException) return@CoroutineExceptionHandler
        Log.e(TAG, "Background action failed", throwable)
        _uiState.update {
            it.copy(userMessage = "Something went wrong saving that. Nothing was lost — try again.")
        }
    }

    /** Launches work that must not be able to crash the app. */
    private fun launchSafely(block: suspend () -> Unit): Job =
        viewModelScope.launch(errorHandler) { block() }

    private var timerJob: Job? = null

    /** Ticks once a minute so mood/energy/harmony re-evaluate against the real clock even with no DB writes. */
    private val _nowTick = MutableStateFlow(System.currentTimeMillis())

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                _nowTick.value = System.currentTimeMillis()
            }
        }

        // Observe tasks, habits, rituals, and Timmy's profile reactively; recompute every derived
        // gamification value (mood, harmony, contract, energy) from the real live state each tick.
        viewModelScope.launch {
            val todayDateForContract = SampleDataProvider.getTodayDateString()
            combine(
                repository.getAllTasks(),
                repository.getAllHabits(),
                repository.getAllRituals(),
                repository.observeMascotProfile(),
                repository.observeContract(todayDateForContract)
            ) { allTasks, habits, rituals, mascotProfile, contractRow ->
                CoreSnapshot(allTasks, habits, rituals, mascotProfile ?: MascotProfileEntity(id = 0), contractRow)
            }.combine(
                combine(repository.observeSettings(), repository.observeCalendarSubscriptions()) {
                    settings, subscriptions -> ConfigSnapshot(settings, subscriptions)
                }
            ) { core, config -> core to config }
                .combine(_uiState) { (core, config), state -> Triple(core, config, state) }
                .combine(_nowTick) { triple, now -> triple to now }
                .collect { (triple, now) ->
                    val (core, config, state) = triple
                    val dateFiltered = core.allTasks.filter { it.dateString == state.selectedDate && !it.isBacklog }
                    val backlog = core.allTasks.filter { it.isBacklog }
                    val currentRitual = core.rituals.find { it.dateString == state.selectedDate }
                        ?: DailyRitualEntity(dateString = state.selectedDate)

                    val todayDateString = SampleDataProvider.getTodayDateString()
                    val nowMinutes = SampleDataProvider.getNowMinutesOfDay()
                    val todayTasks = core.allTasks.filter { it.dateString == todayDateString && !it.isBacklog }
                    val todayRitual = core.rituals.find { it.dateString == todayDateString }

                    // Only defensively lock imminent blocks when actually viewing today's schedule.
                    val evalMinutes = if (state.selectedDate == todayDateString) nowMinutes else -1
                    val defensivelyLocked = AutoSchedulerEngine.evaluateDefensiveLocks(dateFiltered, evalMinutes)

                    val mood = GamificationEngine.evaluateMood(todayTasks, core.mascotProfile, nowMinutes, now)
                    val moodContext = GamificationEngine.buildMoodContext(todayTasks, nowMinutes)
                    val harmony = GamificationEngine.computeHarmonyScore(todayTasks, todayRitual)
                    val contract = GamificationEngine.evaluateContract(todayTasks, todayRitual)
                    val energy = GamificationEngine.currentEnergy(core.mascotProfile, now)

                    _uiState.value = state.copy(
                        allTasks = core.allTasks,
                        scheduledTasks = defensivelyLocked,
                        backlogTasks = backlog,
                        habits = core.habits,
                        allRituals = core.rituals,
                        currentRitual = currentRitual,
                        todayDateString = todayDateString,
                        currentMinuteOfDay = nowMinutes,
                        mascotProfile = core.mascotProfile,
                        mascotMood = mood,
                        moodContext = moodContext,
                        currentEnergy = energy,
                        harmony = harmony,
                        contractProgress = contract,
                        todaysContractRow = core.todaysContractRow,
                        settings = config.settings ?: state.settings,
                        settingsLoaded = state.settingsLoaded || config.settings != null,
                        calendarSubscriptions = config.subscriptions
                    )
                }
        }
    }

    fun setSelectedDate(dateString: String) {
        _uiState.update { it.copy(selectedDate = dateString) }
    }

    fun setSelectedTimeFilter(filter: String) {
        _uiState.update { it.copy(selectedTimeFilter = filter) }
    }

    fun setActiveTab(tab: NavigationTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleBacklogDrawer() {
        _uiState.update { it.copy(isBacklogDrawerOpen = !it.isBacklogDrawerOpen) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(userMessage = message) }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    // --- Task Actions ---

    fun toggleTaskCompletion(task: TaskBlockEntity) {
        launchSafely {
            val completingNow = !task.isCompleted
            val updated = task.copy(
                isCompleted = completingNow,
                actualMinutesSpent = if (completingNow && task.actualMinutesSpent == 0) task.durationMinutes else task.actualMinutesSpent
            )
            repository.updateTask(updated)
            if (completingNow) {
                awardSeeds(1, "Nice work! +1 seed for finishing '${task.title}' 🌻")
            } else {
                showSnackbar("Marked pending: ${task.title}")
            }
        }
    }

    fun toggleTaskPin(task: TaskBlockEntity) {
        launchSafely {
            val updated = task.copy(isPinned = !task.isPinned)
            repository.updateTask(updated)
            showSnackbar(if (updated.isPinned) "Task pinned to slot 📌" else "Task unpinned (flexible)")
        }
    }

    fun toggleDefensiveLock(task: TaskBlockEntity) {
        launchSafely {
            val updated = task.copy(isDefensiveLocked = !task.isDefensiveLocked)
            repository.updateTask(updated)
            showSnackbar(if (updated.isDefensiveLocked) "Slot hard-locked as Busy 🔒" else "Slot set to flexible Free 🔓")
        }
    }

    fun saveTask(task: TaskBlockEntity) {
        launchSafely {
            if (task.id == 0L) {
                repository.insertTask(task)
                showSnackbar("Added task: ${task.title}")
            } else {
                repository.updateTask(task)
                showSnackbar("Updated task: ${task.title}")
            }
            if (!task.isBacklog) {
                repository.recalculateTravelBuffersForDate(task.dateString)
            }
            _uiState.update { it.copy(isAddTaskDialogOpen = false, taskToEdit = null) }
        }
    }

    fun deleteTask(task: TaskBlockEntity) {
        launchSafely {
            repository.deleteTask(task)
            if (!task.isBacklog) {
                repository.recalculateTravelBuffersForDate(task.dateString)
            }
            showSnackbar("Deleted: ${task.title}")
        }
    }

    fun scheduleBacklogTask(task: TaskBlockEntity, targetStartTime: Int) {
        launchSafely {
            val updated = task.copy(
                isBacklog = false,
                dateString = _uiState.value.selectedDate,
                startTimeMinutes = targetStartTime
            )
            repository.updateTask(updated)
            repository.recalculateTravelBuffersForDate(_uiState.value.selectedDate)
            showSnackbar("Scheduled '${task.title}' at ${formatMinutesToTime(targetStartTime)}")
        }
    }

    fun moveTaskToBacklog(task: TaskBlockEntity) {
        launchSafely {
            val updated = task.copy(isBacklog = true)
            repository.updateTask(updated)
            repository.recalculateTravelBuffersForDate(_uiState.value.selectedDate)
            showSnackbar("Moved '${task.title}' to backlog dock")
        }
    }

    fun snoozeTaskToTomorrow(task: TaskBlockEntity) {
        launchSafely {
            val tomorrow = SampleDataProvider.getDateOffset(1)
            val updated = task.copy(dateString = tomorrow)
            repository.updateTask(updated)
            repository.recalculateTravelBuffersForDate(_uiState.value.selectedDate)
            repository.recalculateTravelBuffersForDate(tomorrow)
            // Anti-Guilt Protection: proactively rescheduling instead of ghosting a block is rewarded, not punished.
            awardSeeds(1, "Responsible reschedule — +1 seed. '${task.title}' moved to tomorrow.")
        }
    }

    // --- Auto Scheduling & Rescheduling Engine Actions ---

    fun runAutoSchedule() {
        launchSafely {
            val currentDate = _uiState.value.selectedDate
            repository.runAutoScheduleForDate(currentDate)
            awardSeeds(1, "✨ Auto-scheduled with circadian windows & travel buffers! +1 seed")
        }
    }

    fun autoCalculateAndInsertTravelBuffers() {
        launchSafely {
            val currentDate = _uiState.value.selectedDate
            repository.recalculateTravelBuffersForDate(currentDate)
            awardSeeds(1, "🚗 Travel buffers auto-inserted! +1 seed")
        }
    }

    fun handleMeetingRanLong(task: TaskBlockEntity, extraMinutes: Int = 30) {
        launchSafely {
            repository.shiftDelayedEvent(task.id, extraMinutes, _uiState.value.selectedDate)
            showSnackbar("⚡ Extended '${task.title}' & auto-reflowed afternoon schedule!")
        }
    }

    // --- Habits ---

    fun toggleHabitToday(habit: HabitEntity) {
        launchSafely {
            val today = SampleDataProvider.getTodayDateString()
            val completedDates = habit.completedDatesCsv.split(",").filter { it.isNotBlank() }.toMutableList()
            val isCompletedToday = completedDates.contains(today)

            val updatedDates = if (isCompletedToday) {
                completedDates.filter { it != today }
            } else {
                completedDates + today
            }

            val newStreak = if (!isCompletedToday) habit.currentStreak + 1 else kotlin.math.max(0, habit.currentStreak - 1)
            val newBest = kotlin.math.max(habit.bestStreak, newStreak)

            val updated = habit.copy(
                completedDatesCsv = updatedDates.joinToString(","),
                currentStreak = newStreak,
                bestStreak = newBest
            )
            repository.updateHabit(updated)
            showSnackbar(if (!isCompletedToday) "Completed habit: ${habit.title}! 🔥 Streak $newStreak" else "Unchecked habit")
        }
    }

    fun saveHabit(habit: HabitEntity) {
        launchSafely {
            if (habit.id == 0L) {
                repository.insertHabit(habit)
                showSnackbar("Created habit: ${habit.title}")
            } else {
                repository.updateHabit(habit)
                showSnackbar("Updated habit: ${habit.title}")
            }
            _uiState.update { it.copy(isAddHabitDialogOpen = false) }
        }
    }

    // --- Daily Rituals ---

    fun approveMorningKickoff(intention: String) {
        launchSafely {
            val today = _uiState.value.selectedDate
            val current = _uiState.value.currentRitual ?: DailyRitualEntity(dateString = today)
            val updated = current.copy(
                morningKickoffCompleted = true,
                morningNotes = intention
            )
            repository.saveRitual(updated)
            _uiState.update { it.copy(isMorningKickoffOpen = false) }
            awardSeeds(1, "☀️ Morning plan locked in — +1 seed. Let's conquer the day! ⚡")
        }
    }

    fun completeEveningWrapup(reflection: String) {
        launchSafely {
            val today = _uiState.value.selectedDate
            val current = _uiState.value.currentRitual ?: DailyRitualEntity(dateString = today)
            val completedCount = _uiState.value.scheduledTasks.count { it.isCompleted }
            val totalCount = _uiState.value.scheduledTasks.size
            val calcScore = if (totalCount > 0) ((completedCount.toDouble() / totalCount) * 100).toInt() else 85

            val updated = current.copy(
                eveningWrapupCompleted = true,
                eveningReflection = reflection,
                productivityScore = calcScore
            )
            repository.saveRitual(updated)
            _uiState.update { it.copy(isEveningWrapupOpen = false) }
            showSnackbar("🌙 Evening Wrap-up complete! Score: $calcScore%")
        }
    }

    // --- Focus / Pomodoro Mode (contextual: launched from a task, not a nav tab) ---

    fun startFocusSession(task: TaskBlockEntity? = null, durationMinutes: Int? = null) {
        timerJob?.cancel()
        val totalSecs = (durationMinutes ?: _uiState.value.settings.defaultFocusMinutes) * 60
        _uiState.update {
            it.copy(
                activeFocusTask = task,
                focusTotalSeconds = totalSecs,
                focusRemainingSeconds = totalSecs,
                focusTimerRunning = true,
                isFocusSessionVisible = true
            )
        }

        if (_uiState.value.isFocusSoundPlaying) {
            FocusAudioSynthesizer.startSound(viewModelScope, _uiState.value.focusSoundType)
        }

        startTimerCountdown()
    }

    fun closeFocusSession() {
        timerJob?.cancel()
        FocusAudioSynthesizer.stopSound()
        _uiState.update { it.copy(isFocusSessionVisible = false, focusTimerRunning = false) }
    }

    private fun startTimerCountdown() {
        timerJob?.cancel()
        timerJob = launchSafely {
            while (_uiState.value.focusTimerRunning && _uiState.value.focusRemainingSeconds > 0) {
                delay(1000)
                _uiState.update { it.copy(focusRemainingSeconds = it.focusRemainingSeconds - 1) }
            }
            if (_uiState.value.focusRemainingSeconds <= 0) {
                _uiState.update { it.copy(focusTimerRunning = false) }
                showSnackbar("🎉 Focus Sprint Complete! Take a 5-minute breather.")
                FocusAudioSynthesizer.stopSound()
            }
        }
    }

    fun toggleFocusTimer() {
        val isRunning = !_uiState.value.focusTimerRunning
        // Always retire the previous job first. Resuming without cancelling left two countdown
        // coroutines decrementing the same counter, so a timer that had been paused and resumed
        // ran at double speed -- and each extra resume added another.
        timerJob?.cancel()
        _uiState.update { it.copy(focusTimerRunning = isRunning) }
        if (isRunning) {
            startTimerCountdown()
        }
    }

    fun resetFocusTimer(minutes: Int? = null) {
        timerJob?.cancel()
        val totalSecs = (minutes ?: _uiState.value.settings.defaultFocusMinutes) * 60
        _uiState.update {
            it.copy(
                focusTotalSeconds = totalSecs,
                focusRemainingSeconds = totalSecs,
                focusTimerRunning = false
            )
        }
    }

    fun toggleFocusAudio(soundType: FocusAudioSynthesizer.SoundType? = null) {
        val type = soundType ?: _uiState.value.focusSoundType
        val isCurrentlyPlaying = _uiState.value.isFocusSoundPlaying

        if (isCurrentlyPlaying && (soundType == null || soundType == _uiState.value.focusSoundType)) {
            FocusAudioSynthesizer.stopSound()
            _uiState.update { it.copy(isFocusSoundPlaying = false) }
        } else {
            FocusAudioSynthesizer.startSound(viewModelScope, type)
            _uiState.update { it.copy(isFocusSoundPlaying = true, focusSoundType = type) }
        }
    }

    fun finishFocusBlock(logActualMinutes: Int) {
        val activeTask = _uiState.value.activeFocusTask
        if (activeTask != null) {
            launchSafely {
                val updated = activeTask.copy(
                    isCompleted = true,
                    actualMinutesSpent = activeTask.actualMinutesSpent + logActualMinutes
                )
                repository.updateTask(updated)
                awardSeeds(1, "Logged $logActualMinutes mins to '${activeTask.title}' — +1 seed 🌻")
            }
        }
        resetFocusTimer()
        FocusAudioSynthesizer.stopSound()
        _uiState.update { it.copy(isFocusSessionVisible = false) }
    }

    // --- Connected calendars ---

    /**
     * Subscribes to a calendar by its published .ics feed URL -- the one export format Google,
     * Outlook, Apple Calendar, Notion, Fastmail and the rest all offer, so any calendar app works
     * with no OAuth and no account to sign into. The feed is stored, so it keeps re-syncing.
     */
    fun connectCalendar(url: String, label: String? = null) {
        launchSafely {
            _uiState.update { it.copy(isSyncing = true) }
            val outcome = repository.connectCalendar(url, label)
            _uiState.update { it.copy(isSyncing = false, lastSyncSummary = describe(listOf(outcome))) }
            showSnackbar(
                if (outcome.isSuccess) {
                    "📅 Connected ${outcome.label} — ${outcome.added} event${plural(outcome.added)} imported."
                } else {
                    outcome.errorMessage ?: "Couldn't reach that calendar."
                }
            )
        }
    }

    /**
     * Loads the calendars this phone already syncs. Safe to call before the permission is granted
     * -- it simply finds nothing, and the UI keeps showing the "Allow" prompt.
     */
    fun hasDeviceCalendarPermission(): Boolean = repository.hasDeviceCalendarPermission()

    fun scanDeviceCalendars() {
        launchSafely {
            val found = repository.listDeviceCalendars()
            _uiState.update { it.copy(deviceCalendars = found, deviceCalendarsScanned = true) }
        }
    }

    /** Imports one of the phone's own calendars. Read-only: Timely never writes back to it. */
    fun connectDeviceCalendar(calendar: DeviceCalendarReader.DeviceCalendar) {
        launchSafely {
            _uiState.update { it.copy(isSyncing = true) }
            val outcome = repository.connectDeviceCalendar(calendar)
            _uiState.update { it.copy(isSyncing = false, lastSyncSummary = describe(listOf(outcome))) }
            showSnackbar(
                if (outcome.isSuccess) {
                    "📅 ${outcome.label} added — ${outcome.added} event${plural(outcome.added)} imported."
                } else {
                    outcome.errorMessage ?: "Couldn't read that calendar."
                }
            )
        }
    }

    /** Re-fetches every connected calendar and reconciles it against what's already on the schedule. */
    fun syncAllCalendars() {
        launchSafely {
            if (_uiState.value.calendarSubscriptions.isEmpty()) {
                showSnackbar("No calendars connected yet — add one from Settings.")
                return@launchSafely
            }
            _uiState.update { it.copy(isSyncing = true) }
            val outcomes = repository.syncAllCalendars()
            val summary = describe(outcomes)
            _uiState.update { it.copy(isSyncing = false, lastSyncSummary = summary) }
            showSnackbar(summary)
        }
    }

    fun disconnectCalendar(subscriptionId: Long) {
        launchSafely {
            repository.disconnectCalendar(subscriptionId)
            showSnackbar("Calendar disconnected — its imported events were removed.")
        }
    }

    fun setCalendarEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) {
        launchSafely {
            _uiState.update { it.copy(isSyncing = true) }
            repository.setCalendarEnabled(subscription, enabled)
            _uiState.update { it.copy(isSyncing = false) }
        }
    }

    private fun plural(n: Int) = if (n == 1) "" else "s"

    private fun describe(outcomes: List<CalendarSyncService.SyncOutcome>): String {
        val failed = outcomes.filter { !it.isSuccess }
        if (failed.isNotEmpty() && failed.size == outcomes.size) {
            return failed.first().errorMessage ?: "Calendar sync failed."
        }
        val added = outcomes.sumOf { it.added }
        val updated = outcomes.sumOf { it.updated }
        val removed = outcomes.sumOf { it.removed }
        val parts = buildList {
            if (added > 0) add("$added new")
            if (updated > 0) add("$updated updated")
            if (removed > 0) add("$removed removed")
        }
        val base = if (parts.isEmpty()) "Calendars up to date ✅" else "Synced: ${parts.joinToString(", ")}"
        return if (failed.isEmpty()) base else "$base · ${failed.size} feed${plural(failed.size)} failed"
    }

    // --- First-run setup ---
    //
    // The draft is held in memory and written once, at the end. Nothing is persisted mid-flow, so
    // abandoning setup leaves no half-configured state behind -- the only exception is the calendar,
    // which has to be fetched to be validated and so is connected at the moment it is entered.

    private fun updateDraft(transform: (OnboardingDraft) -> OnboardingDraft) {
        _uiState.update { it.copy(onboarding = transform(it.onboarding)) }
    }

    fun onboardingNext() {
        val draft = _uiState.value.onboarding
        when (draft.step) {
            OnboardingStep.CALENDAR ->
                if (draft.selectedDeviceCalendarIds.isNotEmpty() || draft.hasCalendarUrl) {
                    return connectOnboardingCalendars()
                }
            OnboardingStep.SUMMARY -> return finishOnboarding()
            else -> Unit
        }
        updateDraft { it.copy(step = it.step.next(), calendarError = "") }
    }

    fun onboardingBack() {
        updateDraft { it.copy(step = it.step.previous(), calendarError = "") }
    }

    /** Skip on the welcome screen abandons setup entirely; elsewhere it just moves on. */
    fun onboardingSkip() {
        val draft = _uiState.value.onboarding
        if (draft.step == OnboardingStep.WELCOME) {
            finishOnboarding(skipped = true)
        } else {
            updateDraft { it.copy(step = it.step.next(), calendarError = "") }
        }
    }

    fun setOnboardingCalendarUrl(url: String) = updateDraft { it.copy(calendarUrl = url, calendarError = "") }

    /**
     * Accepts any pair of times. The old version forced the end to be at least an hour after the
     * start, which quietly rewrote the answer of anyone working nights, an early shift, or a
     * split day -- so the picker appeared to ignore what they chose.
     */
    fun setOnboardingHours(startMinutes: Int, endMinutes: Int) = updateDraft {
        it.copy(
            dayStartMinutes = startMinutes.coerceIn(0, 1439),
            dayEndMinutes = endMinutes.coerceIn(0, 1439)
        )
    }

    fun toggleOnboardingDeviceCalendar(calendarId: Long) = updateDraft { draft ->
        val next = if (calendarId in draft.selectedDeviceCalendarIds) {
            draft.selectedDeviceCalendarIds - calendarId
        } else {
            draft.selectedDeviceCalendarIds + calendarId
        }
        draft.copy(selectedDeviceCalendarIds = next)
    }

    fun toggleOnboardingLinkEntry() = updateDraft {
        it.copy(showLinkEntry = !it.showLinkEntry, calendarError = "")
    }

    fun setOnboardingReminders(enabled: Boolean) = updateDraft { it.copy(remindersEnabled = enabled) }
    fun setOnboardingNudges(enabled: Boolean) = updateDraft { it.copy(nudgesEnabled = enabled) }
    fun setOnboardingReminderLead(minutes: Int) = updateDraft { it.copy(reminderLeadMinutes = minutes) }

    fun setOnboardingTaskTitle(title: String) = updateDraft { it.copy(firstTaskTitle = title) }
    fun setOnboardingTaskCategory(category: String) = updateDraft { it.copy(firstTaskCategory = category) }
    fun setOnboardingTaskDuration(minutes: Int) = updateDraft { it.copy(firstTaskDurationMinutes = minutes) }

    fun toggleOnboardingHabit(presetId: String) = patchHabitChoice(presetId) { it.copy(selected = !it.selected) }

    fun setOnboardingHabitFrequency(presetId: String, perWeek: Int) =
        patchHabitChoice(presetId) { it.copy(frequencyPerWeek = perWeek) }

    fun setOnboardingHabitDuration(presetId: String, minutes: Int) =
        patchHabitChoice(presetId) { it.copy(durationMinutes = minutes) }

    private fun patchHabitChoice(presetId: String, transform: (HabitChoice) -> HabitChoice) {
        updateDraft { draft ->
            val existing = draft.habitChoices[presetId] ?: return@updateDraft draft
            draft.copy(habitChoices = draft.habitChoices + (presetId to transform(existing)))
        }
    }

    /**
     * Connects whatever the calendar step selected: the ticked device calendars, and the pasted
     * feed if one was typed.
     *
     * A device calendar that fails is reported but does not hold up setup -- it is already on the
     * phone and can be retried from Settings. A pasted link that fails does hold up the step, so
     * the user can fix a typo while they still have it in front of them.
     */
    private fun connectOnboardingCalendars() {
        launchSafely {
            updateDraft { it.copy(isWorking = true, calendarError = "") }
            val draft = _uiState.value.onboarding

            var connected = 0
            val deviceCalendars = _uiState.value.deviceCalendars
                .filter { it.id in draft.selectedDeviceCalendarIds }
            for (calendar in deviceCalendars) {
                if (repository.connectDeviceCalendar(calendar).isSuccess) connected++
            }

            if (draft.calendarUrl.isNotBlank()) {
                val outcome = repository.connectCalendar(draft.calendarUrl)
                if (!outcome.isSuccess) {
                    updateDraft {
                        it.copy(
                            isWorking = false,
                            connectedCalendarCount = connected,
                            calendarError = outcome.errorMessage ?: "Couldn't reach that calendar."
                        )
                    }
                    return@launchSafely
                }
                connected++
            }

            updateDraft {
                it.copy(
                    isWorking = false,
                    step = it.step.next(),
                    calendarError = "",
                    connectedCalendarCount = connected
                )
            }
        }
    }

    /**
     * Writes everything setup collected, then flips the flag that retires the flow. Skipping writes
     * only the flag, so a skipped setup leaves the app on its defaults rather than on half a draft.
     */
    fun finishOnboarding(skipped: Boolean = false) {
        launchSafely {
            val draft = _uiState.value.onboarding
            updateDraft { it.copy(isWorking = true) }

            if (!skipped) {
                if (draft.hasFirstTask) {
                    repository.insertTask(
                        TaskBlockEntity(
                            title = draft.firstTaskTitle.trim(),
                            category = draft.firstTaskCategory,
                            dateString = SampleDataProvider.getTodayDateString(),
                            startTimeMinutes = draft.dayStartMinutes,
                            durationMinutes = draft.firstTaskDurationMinutes,
                            energyLevel = energyLevelForCategory(draft.firstTaskCategory),
                            // Left in the backlog so Auto-Schedule gets to place it -- which is the
                            // first thing the app should be seen doing.
                            isBacklog = true
                        )
                    )
                }
                HabitPresets.toHabitEntities(draft.habitChoices).forEach { repository.insertHabit(it) }
            }

            repository.updateSettings { current ->
                if (skipped) {
                    current.copy(onboardingCompleted = true)
                } else {
                    current.copy(
                        dayStartMinutes = draft.dayStartMinutes,
                        dayEndMinutes = draft.dayEndMinutes,
                        taskRemindersEnabled = draft.remindersEnabled,
                        moodNudgesEnabled = draft.nudgesEnabled,
                        notificationsEnabled = draft.notificationsRequested,
                        reminderLeadMinutes = draft.reminderLeadMinutes,
                        onboardingCompleted = true
                    )
                }
            }

            // Setup is real work -- it is where the schedule, the habits and the calendars come
            // from -- so it pays like any other finished block. Skipping it does not, because
            // nothing was set up.
            if (!skipped) {
                awardSeeds(
                    ONBOARDING_SEED_REWARD,
                    "🌻 +$ONBOARDING_SEED_REWARD seeds for getting Timmy set up. Go feed him."
                )
            }

            updateDraft { it.copy(isWorking = false) }
        }
    }

    private fun energyLevelForCategory(category: String): String = when (category) {
        "Deep Work" -> "HIGH_DEEP"
        "Work" -> "MEDIUM_COLLAB"
        "Health" -> "EVENING_ROUTINE"
        else -> "LOW_SHALLOW"
    }

    // --- Preferences (all persisted to the database, all change real behaviour) ---

    /**
     * Stores the working day exactly as chosen. The old clamp forced the end at least an hour
     * after the start, which silently rewrote the window for anyone on a night shift or an early
     * start -- the picker looked like it had ignored them.
     */
    fun setWorkdayWindow(startMinutes: Int, endMinutes: Int) {
        launchSafely {
            repository.updateSettings {
                it.copy(
                    dayStartMinutes = startMinutes.coerceIn(0, 1439),
                    dayEndMinutes = endMinutes.coerceIn(0, 1439)
                )
            }
        }
    }

    fun setDefaultFocusMinutes(minutes: Int) {
        launchSafely { repository.updateSettings { it.copy(defaultFocusMinutes = minutes) } }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        launchSafely { repository.updateSettings { it.copy(notificationsEnabled = enabled) } }
    }

    fun setMoodNudgesEnabled(enabled: Boolean) {
        launchSafely { repository.updateSettings { it.copy(moodNudgesEnabled = enabled) } }
    }

    fun setTaskRemindersEnabled(enabled: Boolean) {
        launchSafely { repository.updateSettings { it.copy(taskRemindersEnabled = enabled) } }
    }

    fun setReminderLeadMinutes(minutes: Int) {
        launchSafely { repository.updateSettings { it.copy(reminderLeadMinutes = minutes) } }
    }

    fun setAutoSyncCalendarsEnabled(enabled: Boolean) {
        launchSafely { repository.updateSettings { it.copy(autoSyncCalendarsEnabled = enabled) } }
    }

    /** Masks imported event titles on the schedule so private details aren't on show. */
    fun setPrivacyMaskingEnabled(enabled: Boolean) {
        launchSafely { repository.updateSettings { it.copy(privacyMaskingEnabled = enabled) } }
    }

    // --- Export CSV & Encryption ---

    fun triggerExportCsv() {
        val csv = CsvExportManager.generateProductivityCsv(
            tasks = _uiState.value.allTasks,
            habits = _uiState.value.habits
        )
        _uiState.update { it.copy(generatedCsvContent = csv, isCsvExportOpen = true) }
    }

    fun setCsvExportVisible(visible: Boolean) {
        _uiState.update { it.copy(isCsvExportOpen = visible) }
    }

    fun openAddTaskDialog(task: TaskBlockEntity? = null) {
        _uiState.update { it.copy(isAddTaskDialogOpen = true, taskToEdit = task) }
    }

    fun openAddTaskDialogForSlot(startTimeMinutes: Int, dateString: String? = null) {
        val targetDate = dateString ?: _uiState.value.selectedDate
        val draftTask = TaskBlockEntity(
            title = "",
            dateString = targetDate,
            startTimeMinutes = startTimeMinutes,
            durationMinutes = 60,
            category = "Deep Work"
        )
        _uiState.update { it.copy(isAddTaskDialogOpen = true, taskToEdit = draftTask) }
    }

    fun closeAddTaskDialog() {
        _uiState.update { it.copy(isAddTaskDialogOpen = false, taskToEdit = null) }
    }

    fun setMorningKickoffVisible(visible: Boolean) {
        _uiState.update { it.copy(isMorningKickoffOpen = visible) }
    }

    fun setEveningWrapupVisible(visible: Boolean) {
        _uiState.update { it.copy(isEveningWrapupOpen = visible) }
    }

    fun setSyncHubVisible(visible: Boolean) {
        _uiState.update { it.copy(isSyncHubOpen = visible) }
        // Re-scan on open: the user may have granted the permission, or added an account to the
        // phone, since the last time we looked.
        if (visible) scanDeviceCalendars()
    }

    fun setAddHabitVisible(visible: Boolean) {
        _uiState.update { it.copy(isAddHabitDialogOpen = visible) }
    }

    // --- Timmy: gamification actions ---

    fun setTimmyPageTab(tab: TimmyPageTab) {
        _uiState.update { it.copy(timmyPageTab = tab) }
    }

    /** Drag-to-feed drop: spends one seed, grants XP, tops up Autopilot Energy. No-op if the dish is empty. */
    fun feedTimmy() {
        launchSafely {
            val profile = _uiState.value.mascotProfile
            if (profile.seedsAvailable <= 0) {
                showSnackbar("No seeds in the dish yet — complete a block to earn one 🌻")
                return@launchSafely
            }
            val levelBefore = profile.level
            val updated = GamificationEngine.applyFeed(profile, System.currentTimeMillis())
            repository.saveMascotProfile(updated)
            if (updated.level > levelBefore) {
                showSnackbar("🎉 ${updated.name} leveled up to ${updated.level} — ${GamificationEngine.rankTitleForLevel(updated.level)}!")
            }
        }
    }

    fun unlockAccessory(accessoryId: String) {
        launchSafely {
            val item = AccessoryCatalog.byId(accessoryId) ?: return@launchSafely
            val profile = _uiState.value.mascotProfile
            val unlocked = AccessoryCatalog.parseIdSet(profile.unlockedAccessoriesCsv)
            if (accessoryId in unlocked) {
                equipAccessory(accessoryId)
                return@launchSafely
            }
            if (profile.seedsAvailable < item.seedPrice) {
                showSnackbar("Need ${item.seedPrice - profile.seedsAvailable} more seeds for ${item.displayName} 🌻")
                return@launchSafely
            }
            val newUnlocked = unlocked + accessoryId
            val newEquipped = AccessoryCatalog.parseIdSet(profile.equippedAccessoriesCsv)
                .filterNot { AccessoryCatalog.byId(it)?.slot == item.slot }
                .toSet() + accessoryId
            val updated = profile.copy(
                seedsAvailable = profile.seedsAvailable - item.seedPrice,
                unlockedAccessoriesCsv = AccessoryCatalog.toCsv(newUnlocked),
                equippedAccessoriesCsv = AccessoryCatalog.toCsv(newEquipped)
            )
            repository.saveMascotProfile(updated)
            showSnackbar("Unlocked & equipped ${item.displayName}! ✨")
        }
    }

    fun equipAccessory(accessoryId: String) {
        launchSafely {
            val item = AccessoryCatalog.byId(accessoryId) ?: return@launchSafely
            val profile = _uiState.value.mascotProfile
            val unlocked = AccessoryCatalog.parseIdSet(profile.unlockedAccessoriesCsv)
            if (accessoryId !in unlocked) {
                unlockAccessory(accessoryId)
                return@launchSafely
            }
            val currentlyEquipped = AccessoryCatalog.parseIdSet(profile.equippedAccessoriesCsv)
            val alreadyEquipped = accessoryId in currentlyEquipped
            val newEquipped = if (alreadyEquipped) {
                currentlyEquipped - accessoryId
            } else {
                currentlyEquipped.filterNot { AccessoryCatalog.byId(it)?.slot == item.slot }.toSet() + accessoryId
            }
            repository.saveMascotProfile(profile.copy(equippedAccessoriesCsv = AccessoryCatalog.toCsv(newEquipped)))
        }
    }

    /** Claims today's "Heist Complete" reward once all 3 Daily Contract objectives are done. */
    fun claimContractReward() {
        launchSafely {
            val today = _uiState.value.todayDateString
            val progress = _uiState.value.contractProgress
            if (!progress.allDone) return@launchSafely
            val existing = repository.getContractOnce(today)
            if (existing?.rewardClaimed == true) return@launchSafely
            repository.saveContract(
                DailyContractEntity(
                    dateString = today,
                    morningAnchorDone = progress.morningAnchorDone,
                    zeroOverlapsDone = progress.zeroOverlapsDone,
                    afternoonTriageDone = progress.afternoonTriageDone,
                    rewardClaimed = true
                )
            )
            awardSeeds(3, "🏆 Heist Complete! Golden Seed Drop — +3 seeds")
        }
    }

    private fun awardSeeds(count: Int, message: String) {
        launchSafely {
            val updated = GamificationEngine.grantSeeds(_uiState.value.mascotProfile, count)
            repository.saveMascotProfile(updated)
            showSnackbar(message)
        }
    }

    override fun onCleared() {
        super.onCleared()
        FocusAudioSynthesizer.stopSound()
    }

    private fun formatMinutesToTime(minutes: Int): String {
        val hours = (minutes / 60) % 24
        val mins = minutes % 60
        val amPm = if (hours >= 12) "PM" else "AM"
        val displayHours = if (hours == 0) 12 else if (hours > 12) hours - 12 else hours
        return String.format(Locale.getDefault(), "%d:%02d %s", displayHours, mins, amPm)
    }

    companion object {
        /** Paid once, when setup is completed rather than skipped. */
        const val ONBOARDING_SEED_REWARD = 5
    }
}

class PlannerViewModelFactory(
    private val application: Application,
    private val repository: PlannerRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PlannerViewModel::class.java)) {
            return PlannerViewModel(application, repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
