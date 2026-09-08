package com.example.ui.viewmodel

import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyContractEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.DayWagerEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.engine.DeviceCalendarReader
import com.example.domain.engine.FocusAudioSynthesizer
import com.example.domain.gamification.DailyQuests
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.HamsterMood
import com.example.domain.companion.SharedGoalProgress
import com.example.domain.companion.SharedState
import com.example.domain.companion.BusySpan
import com.example.domain.companion.QuietHours
import com.example.domain.companion.SeedJar
import com.example.domain.companion.SharingLevel
import com.example.domain.companion.TranslatedSpan
import com.example.domain.companion.WeStats
import com.example.data.local.HandoffEntity
import com.example.data.local.SharedMemoryEntity
import com.example.domain.gamification.MoodContext
import com.example.data.local.BlockItemEntity
import com.example.data.local.DayTemplateEntity
import com.example.domain.onboarding.OnboardingDraft
import com.example.domain.schedule.DurationLearner
import com.example.domain.schedule.WeeklyReview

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

    // Connected calendars & persisted preferences
    val calendarSubscriptions: List<CalendarSubscriptionEntity> = emptyList(),
    val settings: AppSettingsEntity = AppSettingsEntity(),
    /** False until the settings row has actually been read, so the app can wait rather than
     *  assume defaults and flash onboarding at someone who already finished it. */
    val settingsLoaded: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncSummary: String = "",
    /** Calendars found on this phone, populated after READ_CALENDAR is granted. */
    val deviceCalendars: List<DeviceCalendarReader.DeviceCalendar> = emptyList(),
    /** True once we have actually looked, so an empty list can mean "none" rather than "not yet". */
    val deviceCalendarsScanned: Boolean = false,
    /** Places the user has named -- Home, Work, the gym -- offered wherever a location is asked for. */
    val savedPlaces: List<SavedPlaceEntity> = emptyList(),

    // First-run setup
    val onboarding: OnboardingDraft = OnboardingDraft(),

    // Timmy -- gamification state, all derived from real calendar data
    val todayDateString: String = "",
    /**
     * Minutes since local midnight, refreshed by the ViewModel's minute tick. Screens read the
     * clock from here rather than capturing a Calendar at composition, which froze "now" at
     * whatever time the screen first opened.
     */
    val currentMinuteOfDay: Int = 0,
    val mascotProfile: MascotProfileEntity = MascotProfileEntity(id = 0),
    val mascotMood: HamsterMood = HamsterMood.FLOW_HAPPY,
    val moodContext: MoodContext = MoodContext(),
    val currentEnergy: Float = 0.5f,
    val dayProgress: GamificationEngine.DayProgress = GamificationEngine.DayProgress(0, 0, 0, 0),
    val contractProgress: GamificationEngine.ContractProgress = GamificationEngine.ContractProgress(
        morningAnchorDone = false, zeroOverlapsDone = false, afternoonTriageDone = false
    ),
    val todaysContractRow: DailyContractEntity? = null,
    val timmyPageTab: TimmyPageTab = TimmyPageTab.MOOD,

    // Progression
    val questProgress: List<DailyQuests.QuestProgress> = emptyList(),
    val claimedQuestIds: Set<String> = emptySet(),
    val earnedBadgeIds: Set<String> = emptySet(),
    val ownedHabitatIds: Set<String> = emptySet(),
    /** Today's bet, placed yesterday. Read-only now -- it settles tonight. */
    val todaysWager: DayWagerEntity? = null,
    /** The bet you can still place. A wager is only ever taken on a day that has not started. */
    val tomorrowsWager: DayWagerEntity? = null,
    val tomorrowBlockCount: Int = 0,
    /** One line of encouragement for today, stable through the day. */
    val encouragement: String = "",

    // Shared Timmy. `sharedState` is null until a pairing exists.
    val pairingCode: String = "",
    val partnerName: String = "",
    val sharedState: SharedState? = null,
    val sharedGoal: SharedGoalProgress? = null,
    /** True when the partner has a run going, nothing to protect it, and a day going badly. */
    val canRescuePartner: Boolean = false,
    /** False while the only sync implementation is the on-device one -- see CompanionSync. */
    val companionSyncReachesPartner: Boolean = false,

    // --- Two people, two clocks ------------------------------------------------------------

    /** The partner's day, moved into this phone's clock. Empty unless they share their shape. */
    val partnerDay: List<TranslatedSpan> = emptyList(),
    /** Windows today when neither of them is busy. The question this feature exists to answer. */
    val bothFreeWindows: List<BusySpan> = emptyList(),
    /** "Alex is 5h 30m ahead of you." Blank when they are in the same zone. */
    val timeZoneLine: String = "",
    /** What their clock reads right now, so nobody pokes anybody at 3am by accident. */
    val partnerClockMinutes: Int = -1,
    /** How much of my day they can see. Mine to set; BUSY by default. */
    val sharingLevel: SharingLevel = SharingLevel.BUSY,
    val quietHours: QuietHours = QuietHours(),

    // --- What the two of them own together --------------------------------------------------

    val weStats: WeStats = WeStats(),
    val seedJar: SeedJar = SeedJar(),
    val sharedMemories: List<SharedMemoryEntity> = emptyList(),
    /** Offers waiting to be answered, in both directions. */
    val openHandoffs: List<HandoffEntity> = emptyList(),
    /** Why a poke is not available right now, when it is not. Null when it may be sent. */
    val nudgeBlockedReason: String? = null,
    val recentSeedGain: Int? = null, // transient -- one-shot toast/animation trigger, cleared after consumption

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
    /**
     * Whether the search bar is open.
     *
     * Held here rather than in the screen. Screen-local `remember` is destroyed when the tab
     * changes, so the bar closed itself while the query stayed in the ViewModel -- the day came
     * back filtered with nothing on screen explaining why. One owner, one lifetime.
     */
    val isSearchOpen: Boolean = false,

    // Quick add: one typed line instead of the full form.
    /**
     * Everything inside every block, keyed by the block it belongs to.
     *
     * One map rather than a query per card: a day has a handful of blocks and the cards need the
     * "3/5" immediately, and a flow per row would mean a subscription per row.
     */
    val blockItems: Map<Long, List<BlockItemEntity>> = emptyMap(),
    /** Blocks whose checklist is expanded on the card. Per-session, not persisted. */
    val expandedBlockIds: Set<Long> = emptySet(),

    val quickAddText: String = "",
    val isQuickAddOpen: Boolean = false,

    // Saved days, and the sheet for managing them.
    val dayTemplates: List<DayTemplateEntity> = emptyList(),
    val isDayTemplateSheetOpen: Boolean = false,

    /** The "how late are you" sheet. */
    val isRunningLateOpen: Boolean = false,

    /**
     * The last thing deleted, kept just long enough to put back.
     *
     * Deleting is the only action in the app that repeating does not reverse, and it now takes a
     * block's checklist with it. Held in memory only -- an undo that survives a restart is not an
     * undo, it is a bin, and a bin is a different feature.
     */
    val undoableDelete: DeletedBlock? = null,

    /**
     * What history says about how long things really take.
     *
     * Recomputed after any change to the schedule rather than held as a running total, because it
     * is a median over completed blocks and a running total cannot be un-added when one is undone.
     */
    val durationInsights: List<DurationLearner.Insight> = emptyList(),

    /** The last seven days, built on demand when the review is opened. */
    val weeklyReview: WeeklyReview.Review? = null,

    val userMessage: String? = null
)

/** A deleted block and everything that went with it, so it can be put back exactly. */
data class DeletedBlock(
    val task: TaskBlockEntity,
    val items: List<BlockItemEntity>,
    val wasSeries: Boolean
)

enum class NavigationTab {
    TODAY,
    CALENDAR,
    TIMMY,
    EXPLORE,
    ANALYTICS,
    SETTINGS
}

/**
 * The three faces of the companion screen.
 *
 * "Contract" became "Quests": the old fixed three objectives never changed and stopped being read
 * after a couple of days, so they are drawn from a pool now and the label follows.
 */
enum class TimmyPageTab { MOOD, WARDROBE, QUESTS }
