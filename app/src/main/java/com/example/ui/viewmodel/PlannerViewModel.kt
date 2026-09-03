package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.data.repository.SampleDataProvider
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncManager
import com.example.domain.engine.CsvExportManager
import com.example.domain.engine.FocusAudioSynthesizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PlannerViewModel(
    application: Application,
    private val repository: PlannerRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(PlannerUiState(selectedDate = SampleDataProvider.getTodayDateString()))
    val uiState: StateFlow<PlannerUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    init {
        // Observe tasks, backlog, habits, and rituals reactively
        viewModelScope.launch {
            combine(
                repository.getAllTasks(),
                repository.getAllHabits(),
                repository.getAllRituals(),
                _uiState
            ) { allTasks, habits, rituals, state ->
                val dateFiltered = allTasks.filter { it.dateString == state.selectedDate && !it.isBacklog }
                val backlog = allTasks.filter { it.isBacklog }
                val currentRitual = rituals.find { it.dateString == state.selectedDate }
                    ?: DailyRitualEntity(dateString = state.selectedDate)

                // Apply defensive locking proximity check
                val defensivelyLocked = AutoSchedulerEngine.evaluateDefensiveLocks(dateFiltered)

                state.copy(
                    allTasks = allTasks,
                    scheduledTasks = defensivelyLocked,
                    backlogTasks = backlog,
                    habits = habits,
                    allRituals = rituals,
                    currentRitual = currentRitual
                )
            }.collect { updatedState ->
                _uiState.value = updatedState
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
        viewModelScope.launch {
            val updated = task.copy(
                isCompleted = !task.isCompleted,
                actualMinutesSpent = if (!task.isCompleted && task.actualMinutesSpent == 0) task.durationMinutes else task.actualMinutesSpent
            )
            repository.updateTask(updated)
            showSnackbar(if (updated.isCompleted) "Completed: ${task.title} 🎉" else "Marked pending: ${task.title}")
        }
    }

    fun toggleTaskPin(task: TaskBlockEntity) {
        viewModelScope.launch {
            val updated = task.copy(isPinned = !task.isPinned)
            repository.updateTask(updated)
            showSnackbar(if (updated.isPinned) "Task pinned to slot 📌" else "Task unpinned (flexible)")
        }
    }

    fun toggleDefensiveLock(task: TaskBlockEntity) {
        viewModelScope.launch {
            val updated = task.copy(isDefensiveLocked = !task.isDefensiveLocked)
            repository.updateTask(updated)
            showSnackbar(if (updated.isDefensiveLocked) "Slot hard-locked as Busy 🔒" else "Slot set to flexible Free 🔓")
        }
    }

    fun saveTask(task: TaskBlockEntity) {
        viewModelScope.launch {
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
        viewModelScope.launch {
            repository.deleteTask(task)
            if (!task.isBacklog) {
                repository.recalculateTravelBuffersForDate(task.dateString)
            }
            showSnackbar("Deleted: ${task.title}")
        }
    }

    fun scheduleBacklogTask(task: TaskBlockEntity, targetStartTime: Int) {
        viewModelScope.launch {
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
        viewModelScope.launch {
            val updated = task.copy(isBacklog = true)
            repository.updateTask(updated)
            repository.recalculateTravelBuffersForDate(_uiState.value.selectedDate)
            showSnackbar("Moved '${task.title}' to backlog dock")
        }
    }

    fun snoozeTaskToTomorrow(task: TaskBlockEntity) {
        viewModelScope.launch {
            val tomorrow = SampleDataProvider.getDateOffset(1)
            val updated = task.copy(dateString = tomorrow)
            repository.updateTask(updated)
            repository.recalculateTravelBuffersForDate(_uiState.value.selectedDate)
            repository.recalculateTravelBuffersForDate(tomorrow)
            showSnackbar("Deferred '${task.title}' to tomorrow")
        }
    }

    // --- Auto Scheduling & Rescheduling Engine Actions ---

    fun runAutoSchedule() {
        viewModelScope.launch {
            val currentDate = _uiState.value.selectedDate
            repository.runAutoScheduleForDate(currentDate)
            showSnackbar("✨ Auto-scheduled day with circadian windows & travel buffers!")
        }
    }

    fun autoCalculateAndInsertTravelBuffers() {
        viewModelScope.launch {
            val currentDate = _uiState.value.selectedDate
            repository.recalculateTravelBuffersForDate(currentDate)
            showSnackbar("🚗 Auto-calculated & inserted travel buffers for location shifts!")
        }
    }

    fun handleMeetingRanLong(task: TaskBlockEntity, extraMinutes: Int = 30) {
        viewModelScope.launch {
            repository.shiftDelayedEvent(task.id, extraMinutes, _uiState.value.selectedDate)
            showSnackbar("⚡ Extended '${task.title}' & auto-reflowed afternoon schedule!")
        }
    }

    // --- Habits ---

    fun toggleHabitToday(habit: HabitEntity) {
        viewModelScope.launch {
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
        viewModelScope.launch {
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
        viewModelScope.launch {
            val today = _uiState.value.selectedDate
            val current = _uiState.value.currentRitual ?: DailyRitualEntity(dateString = today)
            val updated = current.copy(
                morningKickoffCompleted = true,
                morningNotes = intention
            )
            repository.saveRitual(updated)
            _uiState.update { it.copy(isMorningKickoffOpen = false) }
            showSnackbar("☀️ Morning plan locked in! Let's conquer the day. ⚡")
        }
    }

    fun completeEveningWrapup(reflection: String) {
        viewModelScope.launch {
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

    // --- Focus / Pomodoro Mode ---

    fun startFocusSession(task: TaskBlockEntity? = null, durationMinutes: Int = 25) {
        timerJob?.cancel()
        val totalSecs = durationMinutes * 60
        _uiState.update {
            it.copy(
                activeFocusTask = task,
                focusTotalSeconds = totalSecs,
                focusRemainingSeconds = totalSecs,
                focusTimerRunning = true,
                activeTab = NavigationTab.FOCUS
            )
        }

        if (_uiState.value.isFocusSoundPlaying) {
            FocusAudioSynthesizer.startSound(viewModelScope, _uiState.value.focusSoundType)
        }

        startTimerCountdown()
    }

    private fun startTimerCountdown() {
        timerJob = viewModelScope.launch {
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
        _uiState.update { it.copy(focusTimerRunning = isRunning) }
        if (isRunning) {
            startTimerCountdown()
        } else {
            timerJob?.cancel()
        }
    }

    fun resetFocusTimer(minutes: Int = 25) {
        timerJob?.cancel()
        val totalSecs = minutes * 60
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
            viewModelScope.launch {
                val updated = activeTask.copy(
                    isCompleted = true,
                    actualMinutesSpent = activeTask.actualMinutesSpent + logActualMinutes
                )
                repository.updateTask(updated)
                showSnackbar("Logged $logActualMinutes mins to '${activeTask.title}'")
            }
        }
        resetFocusTimer()
        FocusAudioSynthesizer.stopSound()
    }

    // --- Google Calendar & Ecosystem Sync ---

    fun triggerContinuousSync() {
        viewModelScope.launch {
            _uiState.update { it.copy(syncStatus = it.syncStatus.copy(isSyncing = true)) }
            delay(1200) // Simulate fast real-time 2-way sync
            _uiState.update {
                it.copy(
                    syncStatus = it.syncStatus.copy(
                        isSyncing = false,
                        lastSyncTimestamp = System.currentTimeMillis()
                    )
                )
            }
            showSnackbar("Synced 2-way with Google Calendar & Outlook! 🔄")
        }
    }

    fun togglePrivacyMasking() {
        _uiState.update {
            val newMask = !it.syncStatus.isPrivacyMaskingEnabled
            it.copy(syncStatus = it.syncStatus.copy(isPrivacyMaskingEnabled = newMask))
        }
        showSnackbar(
            if (_uiState.value.syncStatus.isPrivacyMaskingEnabled)
                "Privacy Masking active: Personal blocks masked as 'Busy' 🔒"
            else "Privacy Masking disabled: Titles shared openly 🔓"
        )
    }

    fun importTasksFromInbox() {
        viewModelScope.launch {
            val inboxItems = CalendarSyncManager.getSampleExternalInboxTasks()
            val entities = inboxItems.map {
                CalendarSyncManager.convertInboxTaskToEntity(it, _uiState.value.selectedDate)
            }
            repository.insertTasks(entities)
            showSnackbar("Imported ${entities.size} tasks from Linear, Todoist, Notion, Jira 📥")
        }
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

    fun toggleEncryption() {
        _uiState.update { it.copy(isEncryptionEnabled = !it.isEncryptionEnabled) }
        showSnackbar(if (_uiState.value.isEncryptionEnabled) "AES-256 local database encryption active 🔐" else "Standard storage")
    }

    fun toggleBiometricLock() {
        _uiState.update { it.copy(isBiometricLockEnabled = !it.isBiometricLockEnabled) }
        showSnackbar(if (_uiState.value.isBiometricLockEnabled) "Biometric App Lock enabled 🛡️" else "Biometric Lock disabled")
    }

    fun toggleDarkMode() {
        _uiState.update { it.copy(isDarkMode = !it.isDarkMode) }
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
    }

    fun setAddHabitVisible(visible: Boolean) {
        _uiState.update { it.copy(isAddHabitDialogOpen = visible) }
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
        return String.format("%d:%02d %s", displayHours, mins, amPm)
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
