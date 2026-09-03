package com.example.ui.viewmodel

import com.example.data.local.DailyContractEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.CalendarSyncManager
import com.example.domain.engine.FocusAudioSynthesizer
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.HamsterMood
import com.example.domain.gamification.MoodContext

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

    // Focus Mode (contextual -- launched from a task, not a nav tab)
    val activeFocusTask: TaskBlockEntity? = null,
    val focusTimerRunning: Boolean = false,
    val focusRemainingSeconds: Int = 25 * 60,
    val focusTotalSeconds: Int = 25 * 60,
    val focusSoundType: FocusAudioSynthesizer.SoundType = FocusAudioSynthesizer.SoundType.PINK_NOISE,
    val isFocusSoundPlaying: Boolean = false,
    val dndEnabled: Boolean = true,
    val focusNotes: String = "",
    val isFocusSessionVisible: Boolean = false,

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

    // Timmy the Butler -- gamification state, all derived from real calendar data
    val todayDateString: String = "",
    val mascotProfile: MascotProfileEntity = MascotProfileEntity(id = 0),
    val mascotMood: HamsterMood = HamsterMood.FLOW_HAPPY,
    val moodContext: MoodContext = MoodContext(),
    val currentEnergy: Float = 0.5f,
    val harmony: GamificationEngine.HarmonyBreakdown = GamificationEngine.HarmonyBreakdown(0, 0, 0, 0),
    val contractProgress: GamificationEngine.ContractProgress = GamificationEngine.ContractProgress(
        morningAnchorDone = false, zeroOverlapsDone = false, afternoonTriageDone = false
    ),
    val todaysContractRow: DailyContractEntity? = null,
    val timmyPageTab: TimmyPageTab = TimmyPageTab.MOOD,
    val recentSeedGain: Int? = null, // transient -- one-shot toast/animation trigger, cleared after consumption

    // Dialogs & Modals
    val isMorningKickoffOpen: Boolean = false,
    val isEveningWrapupOpen: Boolean = false,
    val isAddTaskDialogOpen: Boolean = false,
    val isAddHabitDialogOpen: Boolean = false,
    val isSyncHubOpen: Boolean = false,
    val isIcsImporting: Boolean = false,
    val isCsvExportOpen: Boolean = false,
    val generatedCsvContent: String = "",
    val taskToEdit: TaskBlockEntity? = null,
    val searchQuery: String = "",
    val userMessage: String? = null
)

enum class NavigationTab {
    TODAY,
    CALENDAR,
    TIMMY,
    EXPLORE,
    ANALYTICS,
    SETTINGS
}

enum class TimmyPageTab { MOOD, WARDROBE, CONTRACT }
