package com.example.ui.viewmodel

import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.CalendarSyncManager
import com.example.domain.engine.FocusAudioSynthesizer

data class PlannerUiState(
    val selectedDate: String = "",
    val selectedTimeFilter: String = "ALL", // "ALL", "MORNING", "MID_DAY", "AFTERNOON", "EVENING"
    val scheduledTasks: List<TaskBlockEntity> = emptyList(),
    val backlogTasks: List<TaskBlockEntity> = emptyList(),
    val allTasks: List<TaskBlockEntity> = emptyList(),
    val habits: List<HabitEntity> = emptyList(),
    val currentRitual: DailyRitualEntity? = null,
    val allRituals: List<DailyRitualEntity> = emptyList(),
    val isBacklogDrawerOpen: Boolean = false,
    val activeTab: NavigationTab = NavigationTab.TODAY,
    
    // Focus Mode
    val activeFocusTask: TaskBlockEntity? = null,
    val focusTimerRunning: Boolean = false,
    val focusRemainingSeconds: Int = 25 * 60,
    val focusTotalSeconds: Int = 25 * 60,
    val focusSoundType: FocusAudioSynthesizer.SoundType = FocusAudioSynthesizer.SoundType.PINK_NOISE,
    val isFocusSoundPlaying: Boolean = false,
    val dndEnabled: Boolean = true,
    val focusNotes: String = "",
    
    // Sync & Security
    val syncStatus: CalendarSyncManager.SyncStatus = CalendarSyncManager.SyncStatus(),
    val isEncryptionEnabled: Boolean = true,
    val isBiometricLockEnabled: Boolean = false,
    val isCollaborativeWorkspace: Boolean = false,
    val isDarkMode: Boolean = false,
    val isAutoBufferEnabled: Boolean = true,
    val defaultBufferMinutes: Int = 10,
    val peakEnergyMorningStart: Int = 510, // 8:30 AM
    val peakEnergyMorningEnd: Int = 720,   // 12:00 PM

    // Dialogs & Modals
    val isMorningKickoffOpen: Boolean = false,
    val isEveningWrapupOpen: Boolean = false,
    val isAddTaskDialogOpen: Boolean = false,
    val isAddHabitDialogOpen: Boolean = false,
    val isSyncHubOpen: Boolean = false,
    val isCsvExportOpen: Boolean = false,
    val generatedCsvContent: String = "",
    val taskToEdit: TaskBlockEntity? = null,
    val searchQuery: String = "",
    val userMessage: String? = null
)

enum class NavigationTab {
    TODAY,
    CALENDAR,
    EXPLORE,
    FOCUS,
    ANALYTICS,
    SETTINGS
}
