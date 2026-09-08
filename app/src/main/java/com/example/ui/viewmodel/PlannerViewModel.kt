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
import com.example.data.local.BlockItemEntity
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
import com.example.domain.companion.CompanionAction
import com.example.domain.companion.FreeBusy
import com.example.domain.companion.NudgeHistory
import com.example.domain.companion.Nudges
import com.example.domain.companion.PartnerAvailability
import com.example.domain.companion.QuietHours
import com.example.domain.companion.SeedJar
import com.example.domain.companion.SharedState
import com.example.domain.companion.SharedStreak
import com.example.domain.companion.SharingLevel
import com.example.domain.companion.WeStats
import kotlinx.coroutines.flow.firstOrNull
import com.example.domain.companion.DaySummary
import com.example.domain.companion.PairingCode
import com.example.domain.companion.SharedCompanion
import com.example.domain.engine.TravelTimeManager
import com.example.domain.gamification.DailyQuests
import com.example.domain.gamification.DayWager
import com.example.domain.gamification.Encouragement
import com.example.domain.gamification.HabitatCatalog
import com.example.domain.gamification.QuestContext
import com.example.domain.gamification.SeedEconomy
import com.example.domain.gamification.StreakEngine
import com.example.domain.quickadd.QuickAddParser
import com.example.domain.schedule.DayHours
import com.example.domain.schedule.BlockItinerary
import com.example.domain.schedule.DayTemplates
import com.example.domain.schedule.Recurrence
import com.example.domain.schedule.DurationLearner
import com.example.widget.TimmyWidgetProvider
import com.example.domain.schedule.WeeklyHours
import com.example.domain.onboarding.HabitChoice
import com.example.domain.onboarding.HabitPresets
import com.example.domain.onboarding.OnboardingDraft
import com.example.domain.onboarding.OnboardingStep
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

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

@OptIn(ExperimentalCoroutinesApi::class)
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

    /** Ticks once a minute so mood, energy and the day's remaining time re-read the real clock even with no DB writes. */
    private val _nowTick = MutableStateFlow(System.currentTimeMillis())

    /**
     * The date the past-day settle has already run for.
     *
     * Settling once at startup was not enough. A phone keeps a process alive for days, so someone
     * who never force-quits the app crossed midnight with yesterday's blocks still sitting there
     * unticked -- the very thing settling exists to prevent. The minute tick re-runs it the moment
     * the date rolls over.
     */
    private var settledForDate: String? = null

    /**
     * The day the per-day observers are pointed at.
     *
     * Quests, the wager and the daily contract are each one row keyed on a date. Reading that date
     * once, when the ViewModel was built, meant an app left open past midnight went on showing --
     * and letting you claim -- yesterday's. The minute tick moves this, and the observers follow.
     */
    private val observedDayFor = MutableStateFlow(SampleDataProvider.getTodayDateString())

    /**
     * Closes out every day that has finished, in the order the two halves depend on.
     *
     * Settling marks a passed day's leftovers done; closing reads those days to advance the
     * streak. Fired as two independent coroutines, the order was undefined -- and since settling
     * also awards badges off the same data, so was the result. One sequence, once.
     */
    private suspend fun rollOverFinishedDays() {
        // Before settling: an occurrence generated onto a day that has already passed would be
        // settled in the same pass, which is the right order to do it in.
        repository.materialiseRecurrences()
        repository.settlePastDays()
        repository.closeFinishedDays().forEach { showSnackbar(it) }
        repository.awardNewBadges().forEach { badge ->
            showSnackbar("${badge.emoji} ${badge.title} — ${badge.detail}. +${badge.goldenSeeds} golden 🌟")
        }
    }

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                _nowTick.value = System.currentTimeMillis()
            }
        }

        // Observe tasks, habits, rituals, and Timmy's profile reactively; recompute every derived
        // gamification value (mood, progress, contract, energy) from the real live state each tick.
        viewModelScope.launch {
            combine(
                repository.getAllTasks(),
                repository.getAllHabits(),
                repository.getAllRituals(),
                repository.observeMascotProfile(),
                observedDayFor.flatMapLatest { repository.observeContract(it) }
            ) { allTasks, habits, rituals, mascotProfile, contractRow ->
                CoreSnapshot(allTasks, habits, rituals, mascotProfile ?: MascotProfileEntity(id = 0), contractRow)
            }.combine(
                combine(repository.observeSettings(), repository.observeCalendarSubscriptions()) {
                    settings, subscriptions -> ConfigSnapshot(settings, subscriptions)
                }
            ) { core, config -> core to config }
                .combine(_nowTick) { pair, now -> pair to now }
                .collect { (pair, now) ->
                    val (core, config) = pair
                    val todayDateString = SampleDataProvider.getTodayDateString()
                    val nowMinutes = SampleDataProvider.getNowMinutesOfDay()

                    // A new day has begun since the last pass: settle whatever yesterday left open.
                    if (settledForDate != todayDateString) {
                        settledForDate = todayDateString
                        launchSafely { rollOverFinishedDays() }
                        // Quests, the wager and the contract are per-day rows. Re-point them or an
                        // app left running overnight keeps showing yesterday's.
                        observedDayFor.value = todayDateString
                    }

                    val todayTasks = core.allTasks.filter { it.dateString == todayDateString && !it.isBacklog }
                    val todayRitual = core.rituals.find { it.dateString == todayDateString }

                    val mood = GamificationEngine.evaluateMood(todayTasks, core.mascotProfile, nowMinutes, now)
                    val moodContext = GamificationEngine.buildMoodContext(todayTasks, nowMinutes)
                    val dayProgress = GamificationEngine.computeDayProgress(todayTasks, nowMinutes)
                    val contract = GamificationEngine.evaluateContract(todayTasks)
                    val energy = GamificationEngine.currentEnergy(core.mascotProfile, now)
                    val quests = DailyQuests.evaluate(
                        todayDateString,
                        QuestContext(
                            tasks = todayTasks,
                            ritual = todayRitual,
                            nowMinutes = nowMinutes,
                            travelMinutes = TravelTimeManager.getTotalTravelMinutes(todayTasks)
                        )
                    )

                    // Timmy's face on the home screen tracks the same data as his face in the
                    // app. Without this the launcher would only catch up on its own half-hourly
                    // poll, so ticking a block off left the widget visibly stale.
                    TimmyWidgetProvider.refresh(getApplication())

                    // Merged into whatever the state is *now*, rather than into a snapshot taken
                    // when this emission was assembled.
                    //
                    // This used to `combine` with `_uiState` and write back `state.copy(...)`. Any
                    // UI-state change made while a database emission was in flight was silently
                    // undone by that write -- which is why saving a task cleared the form but left
                    // it on screen: `saveTask` closed the dialog, and the insert's own emission,
                    // carrying a snapshot from before the close, immediately reopened it.
                    _uiState.update { state ->
                        val dateFiltered = core.allTasks
                            .filter { it.dateString == state.selectedDate && !it.isBacklog }
                        // Only defensively lock imminent blocks when actually viewing today.
                        val evalMinutes = if (state.selectedDate == todayDateString) nowMinutes else -1
                        state.copy(
                            allTasks = core.allTasks,
                            scheduledTasks = AutoSchedulerEngine.evaluateDefensiveLocks(dateFiltered, evalMinutes),
                            backlogTasks = core.allTasks.filter { it.isBacklog },
                            habits = core.habits,
                            allRituals = core.rituals,
                            currentRitual = core.rituals.find { r -> r.dateString == state.selectedDate }
                                ?: DailyRitualEntity(dateString = state.selectedDate),
                            todayDateString = todayDateString,
                            currentMinuteOfDay = nowMinutes,
                            mascotProfile = core.mascotProfile,
                            mascotMood = mood,
                            moodContext = moodContext,
                            currentEnergy = energy,
                            dayProgress = dayProgress,
                            contractProgress = contract,
                            todaysContractRow = core.todaysContractRow,
                            tomorrowBlockCount = core.allTasks.count {
                                it.dateString == SampleDataProvider.getDateOffset(1) && !it.isBacklog
                            },
                            questProgress = quests,
                            encouragement = Encouragement.forDate(todayDateString),
                            settings = config.settings ?: state.settings,
                            settingsLoaded = state.settingsLoaded || config.settings != null,
                            calendarSubscriptions = config.subscriptions
                        )
                    }
                }
        }

        // What lives inside each block. One subscription for the lot; the cards read the map.
        viewModelScope.launch {
            repository.observeBlockItems().collect { items ->
                val grouped = items.groupBy { it.parentTaskId }
                _uiState.update { it.copy(blockItems = grouped) }
            }
        }

        // Saved days, observed separately for the same reason as places.
        viewModelScope.launch {
            repository.observeDayTemplates().collect { templates ->
                _uiState.update { it.copy(dayTemplates = templates) }
            }
        }

        // What history says about how long things take. Recomputed whenever the schedule changes,
        // since a median cannot be maintained incrementally -- undoing a completion has to be able
        // to take its evidence back out again.
        viewModelScope.launch {
            repository.getAllTasks().collect { tasks ->
                val insights = DurationLearner.highlights(tasks)
                _uiState.update { state -> state.copy(durationInsights = insights) }
            }
        }

        // Saved places, observed separately: they change rarely and nothing derived depends on them.
        viewModelScope.launch {
            repository.observeSavedPlaces().collect { places ->
                _uiState.update { it.copy(savedPlaces = places) }
            }
        }

        // Settle any day that finished while the app was closed, then roll those days into the
        // streak. The observer re-runs the same sequence whenever the date changes underneath a
        // running app.
        launchSafely { rollOverFinishedDays() }

        // Progression: badges, the habitat, quest claims and today's wager.
        viewModelScope.launch {
            repository.observeEarnedBadges().collect { badges ->
                _uiState.update { state -> state.copy(earnedBadgeIds = badges.map { it.badgeId }.toSet()) }
            }
        }
        viewModelScope.launch {
            repository.observeHabitat().collect { items ->
                _uiState.update { state -> state.copy(ownedHabitatIds = items.map { it.itemId }.toSet()) }
            }
        }
        // Per-day rows, re-pointed when the date rolls over rather than fixed at construction.
        // These used to capture today's date once, so a phone left running overnight went on
        // showing yesterday's quests and yesterday's wager -- the same class of bug the settle
        // pass already guards against.
        viewModelScope.launch {
            observedDayFor.flatMapLatest { repository.observeQuests(it) }.collect { row ->
                _uiState.update {
                    it.copy(
                        claimedQuestIds = row?.claimedIdsCsv
                            ?.split(",")?.filter { id -> id.isNotBlank() }?.toSet().orEmpty()
                    )
                }
            }
        }
        viewModelScope.launch {
            observedDayFor.flatMapLatest { repository.observeWager(it) }.collect { wager ->
                _uiState.update { it.copy(todaysWager = wager) }
            }
        }
        // Tomorrow's, because that is the only day a bet may be placed on -- see DayWager.
        viewModelScope.launch {
            observedDayFor
                .flatMapLatest { repository.observeWager(SampleDataProvider.getDateOffset(1, it)) }
                .collect { wager -> _uiState.update { it.copy(tomorrowsWager = wager) } }
        }


        // A shared Timmy, if one is paired.
        viewModelScope.launch {
            repository.observeCompanionPairing().collect { pairing ->
                _uiState.update {
                    it.copy(
                        pairingCode = pairing?.pairingCode.orEmpty(),
                        partnerName = pairing?.partnerName.orEmpty(),
                        companionSyncReachesPartner = repository.canReachCompanionPartner
                    )
                }
                if (pairing != null) refreshSharedCompanion()
            }
        }

        // The shelf and the offers, straight off the database, so both survive a flight. The
        // network fills them in when it can; neither waits for it to draw.
        viewModelScope.launch {
            repository.observeSharedMemories().collect { memories ->
                _uiState.update {
                    it.copy(
                        sharedMemories = memories,
                        weStats = it.weStats.copy(memoriesKept = memories.size)
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.observeOpenHandoffs().collect { offers ->
                _uiState.update { it.copy(openHandoffs = offers) }
            }
        }
    }

    /**
     * Moves the schedule to another day.
     *
     * The day's blocks are re-derived here rather than waiting for the database to emit again.
     * The observer no longer re-runs when UI state changes -- that feedback loop is what let a
     * stale snapshot reopen the task form -- so nothing else would refresh the list, and tapping
     * a different date showed the previous day's blocks until the next write happened to land.
     */
    fun setSelectedDate(dateString: String) {
        _uiState.update { state ->
            val forDay = state.allTasks.filter { it.dateString == dateString && !it.isBacklog }
            val evalMinutes = if (dateString == state.todayDateString) state.currentMinuteOfDay else -1
            state.copy(
                selectedDate = dateString,
                scheduledTasks = AutoSchedulerEngine.evaluateDefensiveLocks(forDay, evalMinutes),
                currentRitual = state.allRituals.find { it.dateString == dateString }
                    ?: DailyRitualEntity(dateString = dateString)
            )
        }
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

    /**
     * Clears the search term.
     *
     * Closing the search bar used to leave the query in state, so the list stayed filtered to a
     * term with nothing on screen still showing it -- the day looked half-empty with no visible
     * cause. Dismissing the search dismisses the filter.
     */
    fun clearSearch() {
        _uiState.update { it.copy(searchQuery = "") }
    }

    /** Opens or closes the search bar. Closing always drops the term with it. */
    fun setSearchOpen(open: Boolean) {
        _uiState.update { it.copy(isSearchOpen = open, searchQuery = if (open) it.searchQuery else "") }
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
                // Ticking a block the clock had already settled makes it genuine work: the user
                // is telling us they did it, so it stops being excluded from the streak.
                wasAutoSettled = false,
                actualMinutesSpent = if (completingNow && task.actualMinutesSpent == 0) task.durationMinutes else task.actualMinutesSpent
            )
            repository.updateTask(updated)

            // Finishing a block pays once. Ticking, unticking and re-ticking used to pay every
            // time round, which made the seed economy a tap-counter. Unticking gives the seed
            // back and clears the ledger entry, so genuinely doing the work later still earns --
            // the accounting follows the block's state rather than the number of taps.
            val key = SeedEconomy.taskCompleted(task.id)
            if (completingNow) {
                awardSeeds(key, SeedEconomy.Payout.TASK_COMPLETED, "Nice work! +1 seed for finishing '${task.title}' 🌻")
            } else {
                val refunded = repository.revokeSeeds(key)
                showSnackbar(
                    if (refunded > 0) "Marked pending: ${task.title} (seed returned)"
                    else "Marked pending: ${task.title}"
                )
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

    /**
     * @param note appended to the confirmation. Quick add uses it to say why a block got the
     *   length it did; without it the note raced this method's own snackbar and one of the two
     *   silently won.
     */
    fun saveTask(
        task: TaskBlockEntity,
        note: String = "",
        blockItems: List<BlockItemEntity>? = null
    ) {
        val suffix = if (note.isBlank()) "" else " — $note"
        launchSafely {
            // Closed first. Saving is the user's last act in this form, and everything after this
            // is bookkeeping they should not have to watch -- the dialog used to stay up through a
            // geocode and a buffer recalculation, looking like the save had not taken.
            _uiState.update { it.copy(isAddTaskDialogOpen = false, taskToEdit = null) }

            val saved = if (task.id == 0L) {
                task.copy(id = repository.insertTask(task))
            } else {
                repository.updateTask(task)
                task
            }

            // Written after the block, because a new block has no id until it exists. Only when
            // the editor actually passed a list -- every other caller leaves the items alone.
            if (blockItems != null) repository.saveBlockItems(saved.id, blockItems)

            if (saved.isBacklog) {
                showSnackbar("Saved '${saved.title}' to your unscheduled list.")
                return@launchSafely
            }

            if (!saved.hasFixedTime) {
                // The user asked Timely to find the time. Doing it now, on save, is what makes
                // "no time" a real option rather than a promise redeemed on some later button press.
                val placedAt = repository.placeTaskOnDay(saved, saved.dateString)
                showSnackbar(
                    if (placedAt != null) "Added '${saved.title}' at ${formatMinutesToTime(placedAt)}$suffix"
                    else "'${saved.title}' saved — no room left on ${friendlyDay(saved.dateString)}, so it's in your unscheduled list."
                )
                if (placedAt == null) repository.updateTask(saved.copy(isBacklog = true))
                return@launchSafely
            }

            repository.recalculateTravelBuffersForDate(saved.dateString)
            showSnackbar((if (task.id == 0L) "Added '${saved.title}'" else "Updated '${saved.title}'") + suffix)
        }
    }



    // --- What lives inside a block ---

    fun toggleBlockExpanded(taskId: Long) {
        _uiState.update { state ->
            state.copy(
                expandedBlockIds = if (taskId in state.expandedBlockIds) {
                    state.expandedBlockIds - taskId
                } else {
                    state.expandedBlockIds + taskId
                }
            )
        }
    }

    /**
     * Ticks one item inside a block.
     *
     * Pays nothing and touches no streak. The parent block is the unit of work -- a block with
     * eight checkboxes must not be worth eight times one without, or the way to farm seeds is to
     * write longer lists.
     */
    fun setBlockItemDone(item: BlockItemEntity, done: Boolean) {
        launchSafely {
            repository.setBlockItemDone(item, done)

            // An offer, not an action. A block is usually more than its checklist.
            val siblings = repository.blockItemsFor(item.parentTaskId)
                .map { if (it.id == item.id) it.copy(isDone = done) else it }
            if (done && BlockItinerary.allItemsDone(siblings)) {
                val parent = _uiState.value.allTasks.firstOrNull { it.id == item.parentTaskId }
                if (parent != null && !parent.isCompleted) {
                    showSnackbar("That's everything inside '${parent.title}'. Tick the block when you're done with it.")
                }
            }
        }
    }

    // --- Quick add: one typed line instead of the whole form ---

    fun setQuickAddText(text: String) {
        _uiState.update { it.copy(quickAddText = text) }
    }

    fun setQuickAddOpen(open: Boolean) {
        _uiState.update { it.copy(isQuickAddOpen = open, quickAddText = if (open) it.quickAddText else "") }
    }

    /** A live reading of what is currently typed, so the user sees the interpretation before committing. */
    fun previewQuickAdd(text: String): QuickAddParser.Parsed = QuickAddParser.parse(
        input = text,
        todayDateString = SampleDataProvider.getTodayDateString(),
        nowMinutes = SampleDataProvider.getNowMinutesOfDay()
    )

    /**
     * Commits whatever is in the quick-add box.
     *
     * A line with no time is saved without one and handed to the scheduler, exactly as the form's
     * "let Timely pick" does -- the parser never invents a time it was not given, because a wrong
     * time is much harder to spot than a missing one.
     */
    fun submitQuickAdd() {
        val text = _uiState.value.quickAddText
        val parsed = previewQuickAdd(text)
        if (!parsed.isUsable) {
            showSnackbar("Give it a name — \"gym 7pm 1h\", say.")
            return
        }

        launchSafely {
            _uiState.update { it.copy(quickAddText = "", isQuickAddOpen = false) }

            val category = parsed.category ?: "Work"
            // A learned duration is only used when the line did not state one. The user's own
            // number always wins over the app's guess about them.
            val learned = repository.durationInsightFor(parsed.title, category)
            val duration = parsed.durationMinutes
                ?: learned?.adjust(defaultDurationFor(category))
                ?: defaultDurationFor(category)

            val task = TaskBlockEntity(
                title = parsed.title,
                category = category,
                dateString = parsed.dateString,
                startTimeMinutes = parsed.startMinutes ?: 9 * 60,
                durationMinutes = duration,
                hasFixedTime = parsed.startMinutes != null,
                isDurationEstimated = parsed.durationMinutes == null
            )
            saveTask(
                task = task,
                note = if (parsed.durationMinutes == null && learned?.isWorthSaying == true) {
                    "gave it ${duration}m, since ${learned.describe().replaceFirstChar { c -> c.lowercase() }}"
                } else {
                    ""
                }
            )
        }
    }

    private fun defaultDurationFor(category: String): Int = when (category) {
        "Deep Work" -> 90
        "Exercise" -> 60
        "Health" -> 45
        "Relationship" -> 60
        "Home" -> 30
        else -> 60
    }

    // --- Saved days ---

    fun setDayTemplateSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isDayTemplateSheetOpen = open) }
    }

    /**
     * Saves the day on screen, or a slice of it.
     *
     * A slice is the more useful of the two in practice: a morning routine is four things in an
     * order with gaps between them, and it belongs on any morning rather than only on the hours it
     * happened to occupy the day it was captured.
     */
    fun saveCurrentDayAsTemplate(name: String, fromMinutes: Int = 0, toMinutes: Int = 24 * 60) {
        launchSafely {
            val date = _uiState.value.selectedDate
            val id = repository.saveDayAsTemplate(date, name, fromMinutes, toMinutes)
            showSnackbar(
                if (id == null) "Nothing on ${friendlyDay(date)} to save."
                else "Saved \"${name.trim()}\" — apply it to any day."
            )
        }
    }

    /** A name for the current day, so saving one is a single tap for anybody who does not care. */
    fun suggestedTemplateName(): String = DayTemplates.suggestName(
        dayBlocks = _uiState.value.scheduledTasks,
        weekdayLabel = weekdayLabel(_uiState.value.selectedDate)
    )

    /**
     * Lays a saved day down on the day on screen.
     *
     * @param anchorMinutes where the first block should land, for a partial template. Null keeps
     *   the hours it was saved with, which is what a whole-day template means.
     */
    fun applyDayTemplate(templateId: Long, anchorMinutes: Int? = null) {
        launchSafely {
            val date = _uiState.value.selectedDate
            val template = _uiState.value.dayTemplates.firstOrNull { it.id == templateId }
            val applied = repository.applyDayTemplate(templateId, date, anchorMinutes)
            if (applied == null) {
                showSnackbar("That saved day is gone.")
                return@launchSafely
            }
            _uiState.update { it.copy(isDayTemplateSheetOpen = false) }
            repository.recalculateTravelBuffersForDate(date)
            showSnackbar(applied.describe(template?.name ?: "that day"))
        }
    }

    fun deleteDayTemplate(templateId: Long) {
        launchSafely {
            val name = _uiState.value.dayTemplates.firstOrNull { it.id == templateId }?.name
            repository.deleteDayTemplate(templateId)
            showSnackbar(if (name != null) "Deleted \"$name\"." else "Deleted.")
        }
    }

    // --- Fill the gaps ---

    /**
     * Slots the backlog into today's free space.
     *
     * Nothing already scheduled is moved, and on today nothing is placed into a time that has
     * already gone -- putting a task at 9am at four in the afternoon is how an app teaches someone
     * to stop trusting it.
     */
    fun fillGapsOnSelectedDay() {
        launchSafely {
            val date = _uiState.value.selectedDate
            val notBefore = if (date == _uiState.value.todayDateString) {
                SampleDataProvider.getNowMinutesOfDay()
            } else {
                -1
            }
            val plan = repository.fillGaps(date, notBefore)
            if (plan.placed.isNotEmpty()) repository.recalculateTravelBuffersForDate(date)
            showSnackbar(plan.describe())
        }
    }

    // --- The weekly review ---

    fun openWeeklyReview() {
        launchSafely {
            val review = repository.weeklyReview(SampleDataProvider.getTodayDateString())
            _uiState.update { it.copy(weeklyReview = review) }
        }
    }

    fun closeWeeklyReview() {
        _uiState.update { it.copy(weeklyReview = null) }
    }

    private fun weekdayLabel(dateString: String): String = runCatching {
        val parsed = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateString)!!
        java.text.SimpleDateFormat("EEEE", Locale.getDefault()).format(parsed)
    }.getOrDefault("day")

    /**
     * Deletes one block, keeping enough to put it back.
     *
     * A deletion is the only action here that repeating does not reverse, and since blocks gained
     * checklists it takes those with it too. The snapshot is held in memory until the next one
     * replaces it.
     */
    fun deleteTask(task: TaskBlockEntity) {
        launchSafely {
            val items = repository.blockItemsFor(task.id)
            val partOfSeries = Recurrence.isPartOfSeries(task)

            if (partOfSeries) {
                repository.deleteOccurrence(task)
            } else {
                repository.deleteTask(task)
            }
            if (!task.isBacklog && task.dateString.isNotBlank()) {
                repository.recalculateTravelBuffersForDate(task.dateString)
            }

            _uiState.update {
                it.copy(
                    undoableDelete = DeletedBlock(task, items, partOfSeries),
                    userMessage = if (partOfSeries) {
                        "Deleted this ${task.title}. The rest of the series stays."
                    } else {
                        "Deleted: ${task.title}"
                    }
                )
            }
        }
    }

    /** Puts back whatever was deleted last, with its checklist. */
    fun undoDelete() {
        val snapshot = _uiState.value.undoableDelete ?: return
        launchSafely {
            repository.restoreTask(snapshot.task, snapshot.items)
            _uiState.update { it.copy(undoableDelete = null) }
            showSnackbar("Put '${snapshot.task.title}' back.")
        }
    }

    fun clearUndo() {
        _uiState.update { it.copy(undoableDelete = null) }
    }

    /** Ends a repeating block here: this one and every later occurrence, and no regeneration. */
    fun deleteSeriesFromHere(task: TaskBlockEntity) {
        launchSafely {
            repository.deleteSeriesFrom(task)
            if (!task.isBacklog && task.dateString.isNotBlank()) {
                repository.recalculateTravelBuffersForDate(task.dateString)
            }
            // Deliberately not undoable: this removes an unbounded number of rows across future
            // dates, and an "undo" that silently regenerates dozens of blocks is not an undo.
            showSnackbar("Stopped '${task.title}' repeating from here on.")
        }
    }

    // --- Running late ---

    fun setRunningLateOpen(open: Boolean) {
        _uiState.update { it.copy(isRunningLateOpen = open) }
    }

    /**
     * Pushes the rest of today back by [lateMinutes].
     *
     * Only ever today: a day you are not living cannot be running late, and offering it on a
     * future date would just be a clumsy way of moving blocks.
     */
    fun pushDayBack(lateMinutes: Int) {
        launchSafely {
            _uiState.update { it.copy(isRunningLateOpen = false) }
            val today = SampleDataProvider.getTodayDateString()
            val outcome = repository.pushDayBack(
                dateString = today,
                lateMinutes = lateMinutes,
                nowMinutes = SampleDataProvider.getNowMinutesOfDay()
            )
            if (outcome.changedAnything) repository.recalculateTravelBuffersForDate(today)
            showSnackbar(outcome.describe())
        }
    }

    /**
     * Places a backlog item onto the selected day.
     *
     * [targetStartTime] is a preference, not an instruction. The drawer's Schedule button used to
     * hard-code 9:00 AM for every task, which dropped it on top of whatever was already there --
     * so it appeared to vanish, and the next Auto-Schedule found no room and returned it to the
     * backlog. The repository now finds the nearest genuinely open slot to the requested time,
     * and says so if the day is full rather than pretending it worked.
     */
    fun scheduleBacklogTask(task: TaskBlockEntity, targetStartTime: Int? = null) {
        launchSafely {
            val date = _uiState.value.selectedDate
            val placedAt = repository.placeTaskOnDay(task, date, targetStartTime)
            if (placedAt == null) {
                showSnackbar("No room left on ${friendlyDay(date)} — try another day or shorten it.")
                return@launchSafely
            }
            showSnackbar("Scheduled '${task.title}' at ${formatMinutesToTime(placedAt)}")
        }
    }

    /**
     * Moves a block to a new time on the same day, from a drag on the calendar.
     *
     * The block becomes fixed-time by definition: the user has just said, with their finger,
     * exactly when they want it. Travel is re-fitted afterwards, since moving a block changes
     * whether the journey to it still fits.
     */
    fun rescheduleTaskTo(task: TaskBlockEntity, startMinutes: Int) {
        launchSafely {
            repository.updateTask(
                task.copy(startTimeMinutes = startMinutes.coerceIn(0, 1439), hasFixedTime = true)
            )
            repository.recalculateTravelBuffersForDate(task.dateString)
            showSnackbar("Moved '${task.title}' to ${formatMinutesToTime(startMinutes)}")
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
            // Anti-Guilt Protection: proactively rescheduling instead of ghosting a block is
            // rewarded, not punished -- but keyed on block-and-destination, so bouncing the same
            // task back and forth between two days does not print seeds.
            awardSeeds(
                SeedEconomy.taskRescheduled(task.id, tomorrow),
                SeedEconomy.Payout.RESCHEDULED,
                "Responsible reschedule — +1 seed. '${task.title}' moved to tomorrow."
            )
        }
    }

    // --- Auto Scheduling & Rescheduling Engine Actions ---

    fun runAutoSchedule() {
        launchSafely {
            val currentDate = _uiState.value.selectedDate
            val outcome = repository.runAutoScheduleForDate(currentDate)
            if (outcome.wasDayOff) {
                showSnackbar("${outcome.dayLabel} is a day off — only personal blocks were placed.")
            }
            // Once per day, not once per press: the button used to mint a seed on every tap.
            awardSeeds(
                SeedEconomy.dayAutoScheduled(currentDate),
                SeedEconomy.Payout.DAY_AUTO_SCHEDULED,
                "✨ Day laid out around your energy and travel — +1 seed"
            )
        }
    }

    fun autoCalculateAndInsertTravelBuffers() {
        launchSafely {
            val currentDate = _uiState.value.selectedDate
            repository.recalculateTravelBuffersForDate(currentDate)
            // No seed: re-running a calculation is not an accomplishment, and paying for it was
            // one more button that minted currency on every press.
            showSnackbar("🚗 Travel time worked back into the day.")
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
            awardSeeds(
                SeedEconomy.morningKickoff(today),
                SeedEconomy.Payout.RITUAL,
                "☀️ Morning plan locked in — +1 seed."
            )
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
            awardSeeds(
                SeedEconomy.eveningWrapup(today),
                SeedEconomy.Payout.RITUAL,
                "🌙 Wrapped up — $calcScore% of the day done. +1 seed"
            )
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
                awardSeeds(
                    SeedEconomy.focusLogged(activeTask.id),
                    SeedEconomy.Payout.FOCUS_LOGGED,
                    "Logged $logActualMinutes mins to '${activeTask.title}' — +1 seed 🌻"
                )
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
        val duplicates = outcomes.sumOf { it.suppressedDuplicates }
        val parts = buildList {
            if (added > 0) add("$added new")
            if (updated > 0) add("$updated updated")
            if (removed > 0) add("$removed removed")
            // Worth saying out loud: otherwise connecting a second calendar that shares meetings
            // with the first looks like it imported nothing.
            if (duplicates > 0) add("$duplicates already on your schedule")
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
            // The name is theirs, so it is written whether or not they completed every step.
            val chosenName = _uiState.value.onboarding.companionName.trim()
            if (chosenName.isNotEmpty()) repository.nameCompanion(chosenName)

            if (!skipped) {
                awardSeeds(
                    SeedEconomy.ONBOARDING,
                    SeedEconomy.Payout.ONBOARDING,
                    "🌻 +${SeedEconomy.Payout.ONBOARDING} seeds for getting him set up. Go feed him."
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
     * Sets one window for every day of the week -- the bulk answer, used by first-run setup.
     *
     * Stored exactly as chosen. The old clamp forced the end at least an hour after the start,
     * which silently rewrote the window for anyone on a night shift. Per-day edits go through
     * [setDayHours] instead.
     */
    fun setWorkdayWindow(startMinutes: Int, endMinutes: Int) {
        applyHoursToWholeWeek(startMinutes.coerceIn(0, 1439), endMinutes.coerceIn(0, 1439))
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

    /**
     * Turns location-aware departure alerts on or off.
     *
     * The permission prompt is the screen's job -- this only records the intent. With the setting
     * on and the permission refused the feature is simply inert, and the reminder still fires on
     * the clock, which is what it did before any of this existed.
     */
    fun setLocationAwareRemindersEnabled(enabled: Boolean) {
        launchSafely { repository.updateSettings { it.copy(locationAwareRemindersEnabled = enabled) } }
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
            if (profile.goldenSeeds < item.goldenPrice) {
                showSnackbar(
                    "Need ${item.goldenPrice - profile.goldenSeeds} more golden seed" +
                        "${if (item.goldenPrice - profile.goldenSeeds == 1) "" else "s"} for ${item.displayName} 🌟"
                )
                return@launchSafely
            }
            val newUnlocked = unlocked + accessoryId
            val newEquipped = AccessoryCatalog.parseIdSet(profile.equippedAccessoriesCsv)
                .filterNot { AccessoryCatalog.byId(it)?.slot == item.slot }
                .toSet() + accessoryId
            val updated = profile.copy(
                goldenSeeds = profile.goldenSeeds - item.goldenPrice,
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

    // The "Heist Complete" claim is gone with the fixed Daily Contract it belonged to. Its three
    // objectives never changed, so nobody read them after a couple of days; rotating quests
    // replaced them and carry their own claim. The contract's progress still feeds the three chips
    // on the home hero, which are a summary rather than a reward.


    /**
     * Pays out for something that happened, at most once ever.
     *
     * [eventKey] names the event rather than the button, and the repository records it in a ledger
     * whose primary key is that name. A second call for the same key changes nothing and says
     * nothing -- so a user hammering Auto-Schedule, or toggling a checkbox, earns exactly what the
     * first press earned. See [SeedEconomy].
     */
    private suspend fun awardSeeds(eventKey: String, count: Int, message: String) {
        val granted = repository.awardSeedsOnce(eventKey, count, message)
        if (granted) showSnackbar(message)
    }

    override fun onCleared() {
        super.onCleared()
        FocusAudioSynthesizer.stopSound()
    }

    // --- Progression ---

    fun claimQuest(questId: String) {
        launchSafely {
            val seeds = repository.claimQuest(_uiState.value.todayDateString, questId)
            if (seeds > 0) {
                showSnackbar("+$seeds seed${if (seeds == 1) "" else "s"} 🌻")
                repository.awardNewBadges().forEach { badge ->
                    showSnackbar("${badge.emoji} ${badge.title} unlocked — +${badge.goldenSeeds} golden 🌟")
                }
            }
        }
    }

    fun buyStreakFreeze() {
        launchSafely {
            val bought = repository.buyStreakFreeze()
            showSnackbar(
                if (bought) "Freeze banked. One bad day won't cost you the streak."
                else "Not enough seeds — a freeze is ${StreakEngine.FREEZE_COST_SEEDS}."
            )
        }
    }

    fun buyHabitatItem(itemId: String) {
        launchSafely {
            val item = HabitatCatalog.byId(itemId) ?: return@launchSafely
            val bought = repository.buyHabitatItem(itemId)
            showSnackbar(
                if (bought) "${item.emoji} ${item.name} added to the room."
                else "${item.name} costs ${item.seedPrice} seeds."
            )
        }
    }

    /**
     * Stakes seeds on clearing tomorrow. Refuses out loud rather than adjusting the bet silently.
     *
     * Always tomorrow, never the day on screen. A bet on a day already underway is a report, not a
     * promise -- and placed in the evening, once the day has gone well, it is free money.
     */
    fun placeWager(stake: Int) {
        launchSafely {
            val date = SampleDataProvider.getDateOffset(1)
            val blocks = _uiState.value.allTasks.count { it.dateString == date && !it.isBacklog }
            when (val result = repository.placeWager(date, stake, blocks)) {
                is DayWager.PlaceResult.Placed ->
                    showSnackbar("$stake seeds staked on tomorrow. Clear it and you get ${stake * DayWager.PAYOUT_MULTIPLIER} back.")
                is DayWager.PlaceResult.Refused -> showSnackbar(result.reason)
            }
        }
    }

    /** Records the name typed on the final setup step. Written when setup completes. */
    fun setCompanionName(name: String) {
        updateDraft { it.copy(companionName = name.take(24)) }
    }

    fun nameCompanion(name: String) {
        launchSafely {
            repository.nameCompanion(name)
            showSnackbar("Say hello to ${name.trim().ifBlank { "Timmy" }}.")
        }
    }

    // --- Shared Timmy ---

    /**
     * Starts sharing, or joins someone who already has.
     *
     * Both people end up holding the same code; whoever generated it reads it out. The code is
     * normalised on the way in, because "was that an O or a zero" should never be why this fails.
     */
    fun pairCompanion(rawCode: String, myName: String) {
        launchSafely {
            val code = PairingCode.normalise(rawCode)
            if (!PairingCode.isValid(code)) {
                showSnackbar("That code needs ${PairingCode.LENGTH} characters.")
                return@launchSafely
            }
            repository.pairCompanion(code, myName.trim().ifBlank { "You" })
                .onSuccess {
                    showSnackbar("Sharing ${_uiState.value.mascotProfile.name} under $code.")
                    refreshSharedCompanion()
                }
                .onFailure { showSnackbar("Couldn't set that up. Try again.") }
        }
    }

    fun generatePairingCode(): String = PairingCode.generate()

    /**
     * Pokes the partner's companion. Costs a seed, so it cannot become spam.
     *
     * The seed is only spent if the message actually goes; with no transport built the send fails
     * and the user keeps it, which is why the failure is reported rather than swallowed.
     */
    fun nudgePartner(message: String) {
        launchSafely {
            repository.sendCompanionAction(CompanionAction.Nudge(message))
                .onSuccess { showSnackbar("Sent. ${_uiState.value.partnerName} will see it.") }
                .onFailure { showSnackbar(it.message ?: "Couldn't send that.") }
        }
    }

    /** Spends your own seeds to hand the partner a streak freeze. */
    fun rescuePartner() {
        launchSafely {
            repository.sendCompanionAction(CompanionAction.Rescue)
                .onSuccess {
                    showSnackbar("You covered ${_uiState.value.partnerName}'s day. They'll know.")
                }
                .onFailure { showSnackbar(it.message ?: "Couldn't send that.") }
        }
    }

    fun unpairCompanion() {
        launchSafely {
            val code = _uiState.value.pairingCode
            if (code.isBlank()) return@launchSafely
            repository.unpairCompanion(code)
            _uiState.update { it.copy(sharedState = null, pairingCode = "", partnerName = "") }
            showSnackbar("${_uiState.value.mascotProfile.name} is yours alone again.")
        }
    }

    /**
     * Publishes today's progress and reads back the partner's.
     *
     * The summary carries counts and a score, never titles: sharing a companion should not mean
     * sharing a calendar.
     */
    fun refreshSharedCompanion() {
        launchSafely {
            val state = _uiState.value
            if (state.pairingCode.isBlank()) return@launchSafely

            val pairing = repository.observeCompanionPairing().firstOrNull()
            val todayTasks = state.allTasks.filter {
                it.dateString == state.todayDateString && !it.isBacklog
            }
            val level = SharingLevel.entries.find { it.name == pairing?.sharingLevel }
                ?: SharingLevel.BUSY
            val quiet = QuietHours(
                enabled = pairing?.quietHoursEnabled ?: true,
                startMinutes = pairing?.quietStartMinutes ?: (22 * 60),
                endMinutes = pairing?.quietEndMinutes ?: (7 * 60)
            )

            val mine = DaySummary(
                displayName = "You",
                dateString = state.todayDateString,
                streakDays = state.mascotProfile.currentStreakDays,
                streakFreezes = state.mascotProfile.streakFreezes,
                completedCount = todayTasks.count { it.isCompleted },
                totalCount = todayTasks.size,
                overdueCount = todayTasks.count {
                    !it.isCompleted &&
                        (it.startTimeMinutes + it.durationMinutes) < state.currentMinuteOfDay - 30
                },
                progressPercent = (state.dayProgress.fraction * 100).roundToInt(),
                updatedAtMillis = System.currentTimeMillis(),
                // My own offset, read here and sent, so the other phone never has to guess where
                // I am. Half-hour zones are real, hence minutes.
                utcOffsetMinutes = localUtcOffsetMinutes(),
                sharingLevel = level,
                busy = repository.busySpansFor(todayTasks, level),
                quietHours = quiet,
                // Only the minute it ends, and only while one is running. What they are focusing
                // on is never sent.
                focusUntilMinutes = if (state.focusTimerRunning) {
                    state.currentMinuteOfDay + (state.focusRemainingSeconds / 60)
                } else -1
            )

            repository.syncCompanion(mine)
                .onSuccess { partner ->
                    val goal = repository.sharedGoalProgress()
                    repository.refreshPairLedger()
                    val ledger = repository.observeCompanionPairing().firstOrNull()
                    val shared = SharedCompanion.evaluate(
                        mine = mine,
                        partner = partner,
                        nowMillis = System.currentTimeMillis(),
                        carriedDaysRunning = ledger?.carriedDays ?: 0
                    )
                    settleYesterdayTogether(ledger, shared)

                    val myOffset = mine.utcOffsetMinutes
                    val theirOffset = partner?.utcOffsetMinutes ?: myOffset
                    val theirDay = partner?.let {
                        FreeBusy.translate(it.busy, theirOffset, myOffset)
                    }.orEmpty()

                    _uiState.update {
                        it.copy(
                            sharedState = shared,
                            sharedGoal = goal,
                            canRescuePartner = SharedCompanion.canRescue(
                                partner, it.mascotProfile.seedsAvailable
                            ),
                            sharingLevel = level,
                            quietHours = quiet,
                            partnerDay = theirDay,
                            bothFreeWindows = FreeBusy.bothFree(
                                mine = mine.busy,
                                theirsTranslated = theirDay,
                                windowStart = it.settings.dayStartMinutes,
                                windowEnd = it.settings.dayEndMinutes
                            ),
                            timeZoneLine = if (partner == null || theirOffset == myOffset) "" else {
                                FreeBusy.describeDifference(theirOffset, myOffset, partner.displayName)
                            },
                            partnerClockMinutes = if (partner == null) -1 else {
                                FreeBusy.theirClockNow(it.currentMinuteOfDay, myOffset, theirOffset)
                            },
                            seedJar = SeedJar(
                                total = ledger?.jarSeeds ?: 0,
                                myContribution = ledger?.myJarContribution ?: 0,
                                partnerContribution = ledger?.partnerJarContribution ?: 0
                            ),
                            weStats = WeStats(
                                blocksDoneTogether = todayTasks.count { task -> task.isCompleted } +
                                    (partner?.completedCount ?: 0),
                                jointStreakDays = ledger?.sharedStreakDays ?: 0,
                                daysSharedTogether = ledger?.sharedDays ?: 0,
                                memoriesKept = it.sharedMemories.size,
                                seedsInJar = ledger?.jarSeeds ?: 0
                            ),
                            nudgeBlockedReason = nudgeBlockedReason(ledger, partner, myOffset, it.currentMinuteOfDay)
                        )
                    }
                }
                .onFailure { showSnackbar("Couldn't reach your partner's companion.") }
        }
    }

    /**
     * This device's offset from UTC, in minutes.
     *
     * Read at the moment of publishing rather than stored, so it follows someone who travels --
     * and it is what the other phone uses to work out what time it is here. Minutes because
     * half-hour and 45-minute zones are real places.
     */
    private fun localUtcOffsetMinutes(): Int =
        java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000

    /**
     * Rolls yesterday into the joint streak, once both sides have published it.
     *
     * Yesterday rather than today, because a run you are still in the middle of is not a day you
     * kept. The partner's half is reconstructed from what they last sent; when that is not
     * yesterday, the day waits rather than being scored as a miss -- breaking a shared streak
     * because someone's phone was in a tunnel is exactly the unfairness that makes a joint number
     * untrustworthy.
     */
    private suspend fun settleYesterdayTogether(
        pairing: com.example.data.local.CompanionPairingEntity?,
        state: SharedState
    ) {
        if (pairing == null) return
        val yesterday = SampleDataProvider.getDateOffset(-1)
        if (pairing.sharedStreakLastDate == yesterday) return
        if (pairing.partnerDateString != yesterday) return

        val current = _uiState.value
        val myBlocks = current.allTasks.filter { it.dateString == yesterday && !it.isBacklog }
        val mine = DaySummary(
            displayName = "You",
            dateString = yesterday,
            completedCount = myBlocks.count { it.isCompleted },
            totalCount = myBlocks.size,
            overdueCount = 0,
            progressPercent = if (myBlocks.isEmpty()) 0 else {
                myBlocks.count { it.isCompleted } * 100 / myBlocks.size
            },
            updatedAtMillis = System.currentTimeMillis()
        )
        val theirs = DaySummary(
            displayName = pairing.partnerName.ifBlank { "Them" },
            dateString = pairing.partnerDateString,
            completedCount = pairing.partnerCompleted,
            totalCount = pairing.partnerTotal,
            overdueCount = pairing.partnerOverdue,
            progressPercent = pairing.partnerProgress,
            updatedAtMillis = pairing.partnerUpdatedAtMillis
        )

        val rolled = repository.closeSharedDay(yesterday, mine, theirs, state) ?: return
        val line = SharedStreak.describe(rolled.outcome, mine, theirs, rolled.state.days)
        when (rolled.outcome) {
            SharedStreak.Outcome.EXTENDED,
            SharedStreak.Outcome.FROZEN,
            SharedStreak.Outcome.BROKEN -> showSnackbar(line)
            else -> Unit
        }
    }

    /** Why a poke cannot go right now, or null when it can. See [Nudges]. */
    private fun nudgeBlockedReason(
        pairing: com.example.data.local.CompanionPairingEntity?,
        partner: DaySummary?,
        myOffsetMinutes: Int,
        myMinutesOfDay: Int
    ): String? {
        if (pairing == null || partner == null) return null
        val verdict = Nudges.verdict(
            action = CompanionAction.Nudge(""),
            partnerName = partner.displayName,
            availability = PartnerAvailability(
                quietHours = QuietHours(
                    pairing.partnerQuietEnabled,
                    pairing.partnerQuietStartMinutes,
                    pairing.partnerQuietEndMinutes
                ),
                utcOffsetMinutes = pairing.partnerUtcOffsetMinutes,
                focusUntilMinutes = pairing.partnerFocusUntilMinutes
            ),
            history = NudgeHistory(
                sentToday = if (pairing.nudgesSentOnDate == _uiState.value.todayDateString) {
                    pairing.nudgesSentToday
                } else 0,
                lastSentAtMillis = pairing.lastNudgeAtMillis
            ),
            nowMillis = System.currentTimeMillis(),
            myMinutesOfDay = myMinutesOfDay,
            myUtcOffsetMinutes = myOffsetMinutes
        )
        return (verdict as? Nudges.Verdict.Blocked)?.reason
    }

    /**
     * A tap that says nothing except that you thought of them.
     *
     * Free, and limited by time rather than seeds: a nudge is about the plan and should cost
     * something, this is not about the plan at all.
     */
    fun sendThinkingOfYou() {
        launchSafely {
            val blocked = _uiState.value.nudgeBlockedReason
            if (blocked != null) {
                showSnackbar(blocked)
                return@launchSafely
            }
            repository.sendCompanionAction(CompanionAction.Thinking)
                .onSuccess {
                    recordNudgeSent()
                    showSnackbar("Sent. No reply needed.")
                }
                .onFailure { showSnackbar(it.message ?: "Couldn't send that.") }
        }
    }

    /** Offers to take something off the partner's day. They accept it or they don't. */
    fun offerHandoff(title: String, durationMinutes: Int, dateString: String, note: String = "") {
        launchSafely {
            val clean = title.trim()
            if (clean.isEmpty()) {
                showSnackbar("Say what you're asking for.")
                return@launchSafely
            }
            repository.sendCompanionAction(
                CompanionAction.HandOver(
                    title = clean,
                    category = "Home",
                    durationMinutes = durationMinutes,
                    dateString = dateString,
                    note = note.trim()
                )
            )
                .onSuccess { showSnackbar("Asked. They can say no.") }
                .onFailure { showSnackbar(it.message ?: "Couldn't ask right now.") }
        }
    }

    fun acceptHandoff(id: String) {
        launchSafely {
            repository.acceptHandoff(id)
                .onSuccess { showSnackbar("Taken on. It's on your day now.") }
                .onFailure { showSnackbar(it.message ?: "Couldn't accept that.") }
        }
    }

    fun declineHandoff(id: String) {
        launchSafely {
            repository.declineHandoff(id)
                .onSuccess { showSnackbar("Passed. Nothing more is said about it.") }
                .onFailure { showSnackbar(it.message ?: "Couldn't answer that.") }
        }
    }

    /** Puts seeds in the jar the two of them spend from. */
    fun contributeToJar(seeds: Int) {
        launchSafely {
            repository.contributeToJar(seeds)
                .onSuccess { total -> showSnackbar("In the jar. $total between you.") }
                .onFailure { showSnackbar(it.message ?: "Couldn't add those.") }
            refreshSharedCompanion()
        }
    }

    fun setSharingLevel(level: SharingLevel) {
        launchSafely {
            repository.setSharingLevel(level)
            _uiState.update { it.copy(sharingLevel = level) }
            showSnackbar(
                when (level) {
                    SharingLevel.COUNTS -> "They'll see how the day's going, nothing else."
                    SharingLevel.BUSY -> "They'll see when you're free, not what you're doing."
                    SharingLevel.TITLES -> "They'll see what's on your day."
                }
            )
            refreshSharedCompanion()
        }
    }

    fun setQuietHours(hours: QuietHours) {
        launchSafely {
            repository.setQuietHours(hours)
            _uiState.update { it.copy(quietHours = hours) }
            refreshSharedCompanion()
        }
    }

    /** Counts a sent poke against today's allowance, so the cap is real rather than advisory. */
    private suspend fun recordNudgeSent() {
        val pairing = repository.observeCompanionPairing().firstOrNull() ?: return
        val today = _uiState.value.todayDateString
        repository.recordNudgeSent(
            pairing = pairing,
            dateString = today,
            nowMillis = System.currentTimeMillis()
        )
    }

    // --- Saved places ---

    /**
     * Adds or renames a place the user goes often. Geocoding happens once, here, rather than on
     * every block that mentions it -- which is what makes "Home" usable as a travel origin.
     */
    fun saveSavedPlace(label: String, address: String, existingId: Long = 0L) {
        launchSafely {
            val cleanLabel = label.trim()
            if (cleanLabel.isEmpty()) {
                showSnackbar("Give the place a name, like Home or Gym.")
                return@launchSafely
            }
            val outcome = repository.saveSavedPlace(cleanLabel, address.trim(), existingId)
            showSnackbar(
                if (outcome.wasGeocoded) "Saved $cleanLabel — Timely can measure travel from here."
                else "Saved $cleanLabel. Couldn't find that address on the map, so travel times need entering by hand."
            )
        }
    }

    fun deleteSavedPlace(id: Long) {
        launchSafely {
            repository.deleteSavedPlace(id)
            showSnackbar("Place removed.")
        }
    }

    // --- Working hours ---

    /** Sets one weekday's window, leaving the rest of the week alone. */
    fun setDayHours(dayKey: String, startMinutes: Int, endMinutes: Int) {
        launchSafely {
            repository.updateWeeklyHours { hours ->
                hours + (dayKey to DayHours.Working(startMinutes, endMinutes))
            }
        }
    }

    /** Marks a weekday off, or back on. A day off still takes personal blocks -- see [WeeklyHours]. */
    fun setDayOff(dayKey: String, isOff: Boolean) {
        launchSafely {
            repository.updateWeeklyHours { hours ->
                val current = hours[dayKey] ?: return@updateWeeklyHours hours
                hours + (dayKey to if (isOff) {
                    DayHours.Off(current.start, current.end)
                } else {
                    DayHours.Working(current.start, current.end)
                })
            }
        }
    }

    /** Applies one window to every day of the week, for people who genuinely keep the same hours. */
    fun applyHoursToWholeWeek(startMinutes: Int, endMinutes: Int) {
        launchSafely {
            repository.updateWeeklyHours { hours ->
                hours.mapValues { (_, day) ->
                    if (day.isDayOff) DayHours.Off(startMinutes, endMinutes)
                    else DayHours.Working(startMinutes, endMinutes)
                }
            }
        }
    }

    /** "Saturday", or the raw date if it cannot be parsed. */
    private fun friendlyDay(dateString: String): String =
        WeeklyHours.dayKeyFor(dateString)?.let { WeeklyHours.DAY_LABELS[it] } ?: dateString

    private fun formatMinutesToTime(minutes: Int): String {
        val hours = (minutes / 60) % 24
        val mins = minutes % 60
        val amPm = if (hours >= 12) "PM" else "AM"
        val displayHours = if (hours == 0) 12 else if (hours > 12) hours - 12 else hours
        return String.format(Locale.getDefault(), "%d:%02d %s", displayHours, mins, amPm)
    }

    companion object {
        /** Paid once, when setup is completed rather than skipped. See [SeedEconomy]. */
        const val ONBOARDING_SEED_REWARD = SeedEconomy.Payout.ONBOARDING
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
