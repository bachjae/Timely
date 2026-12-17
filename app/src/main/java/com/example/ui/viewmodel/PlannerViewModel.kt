package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.HabitEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.OpenStreetMapGeocodingService
import com.example.data.remote.ValhallaClient
import com.example.data.repository.PlannerRepository
import com.example.domain.ai.AiAssistant
import com.example.domain.ai.ModelManager
import com.example.domain.ai.PlanVerifier
import com.example.domain.ai.TravelAdvisor
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.CsvExportManager
import com.example.domain.engine.DeviceCalendarReader
import com.example.domain.notifications.LeaveAlertWorker
import com.example.domain.time.Dates
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Tab { TODAY, CALENDAR, MAP, FOCUS }

enum class ReminderShortcut { TIME, PLACE, REPEAT, IMAGE, CHECKLIST }
enum class ProfilePage { HABITS, INSIGHTS, EXPORT, SYNC, SETTINGS }

/** A short confirmation with an optional Undo, shown above the composer for 6 seconds. */
data class Toast(val message: String, val undo: (() -> Unit)? = null, val id: Long = System.nanoTime())

/** A request to show directions to a place, from a reminder, a block or a notification. */
data class NavigateRequest(
    val latitude: Double,
    val longitude: Double,
    val name: String,
    val mode: String = "DRIVING",
    val startNow: Boolean = false,
    val targetKey: String? = null,
    val id: Long = System.nanoTime()
)

data class AutoSchedulePreview(
    val date: String,
    val result: List<TaskBlockEntity>,
    val moves: List<Pair<TaskBlockEntity?, TaskBlockEntity>>,
    val unplaced: Int,
    /** Set when the on-device model proposed the plan, e.g. "AI placed 4 · 1 rejected by checks". */
    val aiNote: String? = null,
    /** Ids of the blocks the planner was given; only these may be replaced on apply. */
    val inputIds: Set<Long> = emptySet()
)

data class UiChrome(
    val tab: Tab = Tab.TODAY,
    val selectedDate: String = Dates.today(),
    val profileOpen: Boolean = false,
    val profilePage: ProfilePage? = null,
    val editingTask: TaskBlockEntity? = null,
    val editingReminder: ReminderEntity? = null,
    val reminderShortcut: ReminderShortcut? = null,
    val kickoffOpen: Boolean = false,
    val wrapupOpen: Boolean = false,
    val autoPreview: AutoSchedulePreview? = null,
    val toast: Toast? = null,
    val navigate: NavigateRequest? = null,
    val isSyncing: Boolean = false,
    val deviceCalendars: List<DeviceCalendarReader.DeviceCalendar> = emptyList(),
    val deviceCalendarsScanned: Boolean = false,
    val csv: String? = null,
    /** The on-device model is working on a quick-add line or a day plan. */
    val alarmsOpen: Boolean = false,
    val aiBusy: Boolean = false
)

class PlannerViewModel(
    application: Application,
    val repository: PlannerRepository
) : AndroidViewModel(application) {

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    val settings: StateFlow<AppSettingsEntity?> = repository.observeSettings().state(null)
    val tasks: StateFlow<List<TaskBlockEntity>> = repository.getAllTasks().state(emptyList())
    val reminders: StateFlow<List<ReminderEntity>> = repository.observeReminders().state(emptyList())
    val habits: StateFlow<List<HabitEntity>> = repository.getAllHabits().state(emptyList())
    val rituals: StateFlow<List<DailyRitualEntity>> = repository.getAllRituals().state(emptyList())
    val departures: StateFlow<List<DepartureEstimateEntity>> = repository.observeDepartures().state(emptyList())
    val places: StateFlow<List<SavedPlaceEntity>> = repository.observePlaces().state(emptyList())
    val subscriptions: StateFlow<List<CalendarSubscriptionEntity>> = repository.observeCalendarSubscriptions().state(emptyList())

    private val _chrome = MutableStateFlow(UiChrome())
    val chrome: StateFlow<UiChrome> = _chrome.asStateFlow()

    /** Ticks every 30 s so countdowns ("Leave in 12 min") and the now-line stay current. */
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    val departuresByKey: StateFlow<Map<String, DepartureEstimateEntity>> =
        departures.map { list -> list.associateBy { it.targetKey } }.state(emptyMap())

    private var refreshJob: Job? = null

    // --- On-device AI ---

    val ai: ModelManager = ModelManager.get(application)
    private val assistant = AiAssistant(ai.llm, ai.offline)
    val aiState: StateFlow<ModelManager.State> = ai.state
    val aiEnabled: StateFlow<Boolean> = ai.enabled

    /**
     * Today's travel brief: engine facts, reworded by the model when it's on. Recomputed at most
     * every five minutes, and only when the facts change.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val travelBrief: StateFlow<TravelAdvisor.Brief?> =
        combine(tasks, departuresByKey, now, settings) { all, deps, nowMillis, s ->
            val today = Dates.today()
            val minute = Dates.toLocalDateTime(nowMillis).toLocalTime().let { it.hour * 60 + it.minute } / 5 * 5
            TravelAdvisor.facts(all.filter { it.dateString == today }, deps, minute, s?.leaveBufferMinutes ?: 10)
        }
            .distinctUntilChanged()
            .combine(combine(ai.state, ai.enabled) { st, on -> on && st is ModelManager.State.Ready }.distinctUntilChanged()) { f, on -> f to on }
            .mapLatest { (facts, useModel) -> assistant.travelBrief(facts, useModel) }
            .state(null)

    init {
        viewModelScope.launch {
            while (isActive) {
                _now.value = System.currentTimeMillis()
                delay(30_000)
            }
        }
        // While the app is open, keep departures fresh on the spec's cadence.
        refreshJob = viewModelScope.launch {
            while (isActive) {
                val fresh = runCatching { repository.refreshDepartures() }.getOrDefault(emptyList())
                val wait = com.example.domain.travel.LeaveAlertPlanner.nextCheckMinutes(fresh, System.currentTimeMillis())
                delay(wait.coerceAtMost(15) * 60_000)
            }
        }
    }

    // --- Chrome ---

    fun showAlarms(open: Boolean) = _chrome.update { it.copy(alarmsOpen = open) }
    fun setTab(tab: Tab) = _chrome.update { it.copy(tab = tab) }
    fun selectDate(date: String) = _chrome.update { it.copy(selectedDate = date) }
    fun openProfile(open: Boolean) = _chrome.update { it.copy(profileOpen = open, profilePage = if (open) it.profilePage else null) }
    fun openProfilePage(page: ProfilePage?) = _chrome.update { it.copy(profilePage = page) }
    fun toast(message: String, undo: (() -> Unit)? = null) = _chrome.update { it.copy(toast = Toast(message, undo)) }
    fun clearToast(id: Long) = _chrome.update { if (it.toast?.id == id) it.copy(toast = null) else it }
    fun requestNavigate(request: NavigateRequest) = _chrome.update { it.copy(navigate = request, tab = Tab.MAP) }
    fun consumeNavigate() = _chrome.update { it.copy(navigate = null) }

    fun refreshDeparturesNow() {
        viewModelScope.launch { runCatching { repository.refreshDepartures() } }
    }

    // --- Schedule blocks ---

    fun editTask(task: TaskBlockEntity?) = _chrome.update { it.copy(editingTask = task) }

    fun newTask(date: String = _chrome.value.selectedDate, startMinutes: Int? = null) {
        val start = startMinutes ?: run {
            val now = Dates.nowMinutesOfDay()
            ((now + 14) / 15) * 15
        }
        _chrome.update {
            it.copy(editingTask = TaskBlockEntity(title = "", dateString = date, startTimeMinutes = start.coerceAtMost(1425), durationMinutes = 30))
        }
    }

    fun saveTask(task: TaskBlockEntity) {
        viewModelScope.launch {
            if (task.id == 0L) repository.insertTask(task) else repository.updateTask(task)
            if (!task.isBacklog) repository.recalculateTravelBuffersForDate(task.dateString)
            _chrome.update { it.copy(editingTask = null) }
            toast(if (task.id == 0L) "Block added" else "Block updated")
            LeaveAlertWorker.enqueue(getApplication(), 0)
            refreshDeparturesNow()
        }
    }

    fun deleteTask(task: TaskBlockEntity) {
        viewModelScope.launch {
            repository.deleteTask(task)
            repository.clearDeparture(com.example.domain.travel.TravelTargets.taskKey(task.id))
            _chrome.update { it.copy(editingTask = null) }
            toast("Block deleted", undo = { viewModelScope.launch { repository.insertTask(task) } })
        }
    }

    fun toggleTask(task: TaskBlockEntity) {
        viewModelScope.launch {
            val done = !task.isCompleted
            repository.updateTask(
                task.copy(
                    isCompleted = done,
                    actualMinutesSpent = if (done && task.actualMinutesSpent == 0) task.durationMinutes else task.actualMinutesSpent
                )
            )
            if (done) {
                val key = com.example.domain.travel.TravelTargets.taskKey(task.id)
                repository.clearDeparture(key)
                LeaveAlertWorker.dismiss(getApplication(), key)
            }
        }
    }

    fun moveToBacklog(task: TaskBlockEntity) {
        viewModelScope.launch {
            repository.updateTask(task.copy(isBacklog = true))
            toast("Moved to Backlog")
        }
    }

    fun previewAutoSchedule() {
        viewModelScope.launch {
            val date = if (_chrome.value.tab == Tab.TODAY) Dates.today() else _chrome.value.selectedDate
            val s = settings.value ?: AppSettingsEntity()
            val current = tasks.value.filter { it.dateString == date && !it.isBacklog }
            val backlog = tasks.value.filter { it.isBacklog && !it.isCompleted }
            val now = if (date == Dates.today()) Dates.nowMinutesOfDay() else -1
            val earliest = maxOf(s.dayStartMinutes, ((now + 4) / 5) * 5)
            val regularDay = s.dayEndMinutes > s.dayStartMinutes
            if (regularDay && earliest >= s.dayEndMinutes) {
                toast("No working hours left today. Adjust your hours in Settings.")
                return@launch
            }
            val (fixed, movable) = current.partition { PlanVerifier.isFixed(it) || it.startTimeMinutes <= now }
            if (ai.isActive && regularDay) {
                val flexible = (movable + backlog).map { it.copy(dateString = date) }
                _chrome.update { it.copy(aiBusy = true) }
                val plan = runCatching {
                    assistant.planDay(date, fixed, flexible, habits.value, s.dayStartMinutes, s.dayEndMinutes, earliest)
                }.getOrNull()
                _chrome.update { it.copy(aiBusy = false) }
                if (plan != null) {
                    val note = buildString {
                        append("Planned on device · ${plan.aiPlaced} placed by AI")
                        if (plan.rejected > 0) append(" · ${plan.rejected} failed checks")
                    }
                    showPreview(date, current, backlog, plan.result, note)
                    return@launch
                }
            }
            val result = AutoSchedulerEngine.autoScheduleDay(
                dateString = date,
                currentScheduled = fixed.map { it.copy(isPinned = true) } + movable,
                backlogTasks = backlog.map { it.copy(dateString = date) },
                habits = habits.value,
                allowSplitting = true,
                dayStartMinutes = if (regularDay) earliest else s.dayStartMinutes,
                dayEndMinutes = s.dayEndMinutes
            )
            val original = fixed.associateBy { it.id }
            showPreview(date, current, backlog, result.map { original[it.id] ?: it }, null)
        }
    }

    private fun showPreview(
        date: String,
        current: List<TaskBlockEntity>,
        backlog: List<TaskBlockEntity>,
        result: List<TaskBlockEntity>,
        aiNote: String?
    ) {
        run {
            val before = (current + backlog).associateBy { it.id }
            val moves = result.mapNotNull { after ->
                val old = before[after.id]
                when {
                    after.isBacklog -> null
                    old == null -> null to after
                    old.isBacklog && !after.isBacklog -> old to after
                    old.startTimeMinutes != after.startTimeMinutes && !after.isBacklog -> old to after
                    else -> null
                }
            }
            // Counts pieces left in Backlog, including the unplaced half of a split block.
            val unplaced = result.count { it.isBacklog }
            _chrome.update {
                it.copy(autoPreview = AutoSchedulePreview(date, result, moves, unplaced, aiNote, (current + backlog).mapTo(hashSetOf()) { t -> t.id }))
            }
        }
    }

    fun applyAutoSchedule() {
        val preview = _chrome.value.autoPreview ?: return
        viewModelScope.launch {
            repository.applySchedule(preview.result, preview.inputIds)
            _chrome.update { it.copy(autoPreview = null) }
            val placed = preview.moves.size
            toast(
                if (preview.unplaced > 0) "$placed blocks fit. ${preview.unplaced} stay in Backlog."
                else "$placed blocks fit."
            )
        }
    }

    fun dismissAutoSchedule() = _chrome.update { it.copy(autoPreview = null) }

    // --- Reminders ---

    fun editReminder(reminder: ReminderEntity?, shortcut: ReminderShortcut? = null) =
        _chrome.update { it.copy(editingReminder = reminder, reminderShortcut = shortcut) }

    /**
     * Quick add. With the model on, it reads the line first: a plain reminder is saved at once;
     * one with a place or an appointment opens the editor, filled in, to confirm. Otherwise, or if
     * the model gives nothing usable, [fallback] (the rule-based reading) is saved.
     */
    fun quickAdd(text: String, fallback: ReminderEntity) {
        if (!ai.isActive) { saveReminder(fallback); return }
        viewModelScope.launch {
            _chrome.update { it.copy(aiBusy = true) }
            val proposal = runCatching {
                assistant.smartAdd(text) ?: ai.offline.smartAdd(text, places.value.map { it.name })
            }.getOrNull()
            if (proposal == null) {
                _chrome.update { it.copy(aiBusy = false) }
                saveReminder(fallback)
                return@launch
            }
            val zone = java.time.ZoneId.systemDefault()
            val dueMillis = proposal.dueAt?.atZone(zone)?.toInstant()?.toEpochMilli()
            val savedPlace = proposal.place?.let { name -> places.value.firstOrNull { it.name.equals(name, ignoreCase = true) } }
            val found = proposal.place?.takeIf { savedPlace == null }?.let { OpenStreetMapGeocodingService.resolveLocation(it) }
            val lat = savedPlace?.latitude ?: found?.latitude
            val lon = savedPlace?.longitude ?: found?.longitude
            val address = savedPlace?.address ?: found?.formattedAddress.orEmpty()
            _chrome.update { it.copy(aiBusy = false) }
            when {
                proposal.isEvent && proposal.dueAt != null -> {
                    val start = proposal.dueAt
                    editTask(
                        TaskBlockEntity(
                            title = proposal.title,
                            dateString = Dates.format(start.toLocalDate()),
                            startTimeMinutes = start.hour * 60 + start.minute,
                            durationMinutes = proposal.durationMinutes,
                            isPinned = true,
                            location = proposal.place.orEmpty(),
                            formattedAddress = address.ifBlank { null },
                            latitude = lat,
                            longitude = lon,
                            travelMode = proposal.travelMode
                        )
                    )
                }
                proposal.isSimple -> saveReminder(
                    fallback.copy(
                        title = proposal.title,
                        dueAtMillis = dueMillis,
                        isAllDay = proposal.isAllDay,
                        repeatRule = proposal.repeatRule,
                        repeatDetail = proposal.repeatDetail
                    )
                )
                else -> editReminder(
                    fallback.copy(
                        title = proposal.title,
                        dueAtMillis = dueMillis,
                        isAllDay = proposal.isAllDay,
                        repeatRule = proposal.repeatRule,
                        repeatDetail = proposal.repeatDetail,
                        placeName = proposal.place.orEmpty(),
                        placeAddress = address,
                        placeLatitude = lat,
                        placeLongitude = lon,
                        // No time given: remind on arrival there.
                        placeTrigger = if (dueMillis == null && lat != null) ReminderEntity.TRIGGER_ARRIVE else ReminderEntity.TRIGGER_NONE
                    )
                )
            }
        }
    }

    fun saveReminder(reminder: ReminderEntity, announce: Boolean = true) {
        viewModelScope.launch {
            val id = repository.saveReminder(reminder)
            _chrome.update { it.copy(editingReminder = null) }
            if (announce && reminder.id == 0L) {
                toast("Reminder added", undo = { viewModelScope.launch { repository.deleteReminder(id) } })
            }
        }
    }

    fun completeReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            if (reminder.isCompleted) {
                repository.reopenReminder(reminder.id)
            } else {
                repository.completeReminder(reminder.id)
                toast("Completed", undo = { viewModelScope.launch { repository.saveReminder(reminder) } })
            }
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            repository.deleteReminder(reminder.id)
            _chrome.update { it.copy(editingReminder = null) }
            toast("Reminder deleted", undo = { viewModelScope.launch { repository.saveReminder(reminder.copy(id = 0)) } })
        }
    }

    fun toggleChecklistItem(reminder: ReminderEntity, index: Int) {
        val lines = reminder.checklist.lines().toMutableList()
        if (index !in lines.indices) return
        val line = lines[index]
        lines[index] = if (line.startsWith("[x] ")) line.removePrefix("[x] ") else "[x] $line"
        viewModelScope.launch { repository.saveReminder(reminder.copy(checklist = lines.joinToString("\n"))) }
    }

    /** Background location was just granted: place reminders can now arm their geofences. */
    fun viewModelScopeRearm() {
        viewModelScope.launch { repository.rearmAllReminders() }
    }

    // --- Places ---

    /** [id] updates that bookmark (Move); 0 saves a new one or replaces the newest with this name. */
    fun savePlace(name: String, address: String, lat: Double, lon: Double, id: Long = 0L) {
        viewModelScope.launch {
            repository.savePlace(SavedPlaceEntity(id = id, name = name, address = address, latitude = lat, longitude = lon))
            toast("Saved $name")
        }
    }

    fun deletePlace(place: SavedPlaceEntity) {
        viewModelScope.launch {
            repository.deletePlace(place.id)
            toast("Removed ${place.name}") {
                viewModelScope.launch { repository.savePlace(place) }
            }
        }
    }

    // --- Habits ---

    fun toggleHabitToday(habit: HabitEntity) {
        viewModelScope.launch {
            val today = Dates.today()
            val dates = habit.completedDatesCsv.split(",").filter { it.isNotBlank() }
            val done = today in dates
            val updated = if (done) dates - today else dates + today
            val streak = if (!done) habit.currentStreak + 1 else (habit.currentStreak - 1).coerceAtLeast(0)
            repository.updateHabit(
                habit.copy(
                    completedDatesCsv = updated.joinToString(","),
                    currentStreak = streak,
                    bestStreak = maxOf(habit.bestStreak, streak)
                )
            )
        }
    }

    fun saveHabit(habit: HabitEntity) {
        viewModelScope.launch {
            if (habit.id == 0L) repository.insertHabit(habit) else repository.updateHabit(habit)
            toast(if (habit.id == 0L) "Habit added" else "Habit updated")
        }
    }

    fun deleteHabit(habit: HabitEntity) {
        viewModelScope.launch {
            repository.deleteHabit(habit)
            toast("Habit deleted", undo = { viewModelScope.launch { repository.insertHabit(habit) } })
        }
    }

    // --- Daily rituals ---

    /**
     * Decides whether to offer "Plan your day" or "Wrap up your day" on opening Today. Each is
     * offered once per day, never over another sheet.
     */
    fun maybeOfferRitual() {
        val s = settings.value ?: return
        val c = _chrome.value
        if (c.alarmsOpen || c.editingTask != null || c.editingReminder != null || c.profileOpen) return
        val today = Dates.today()
        val now = Dates.nowMinutesOfDay()
        val ritual = rituals.value.firstOrNull { it.dateString == today }
        viewModelScope.launch {
            when {
                now in s.dayStartMinutes until s.dayEndMinutes &&
                    s.lastKickoffPromptDate != today && ritual?.morningKickoffCompleted != true -> {
                    repository.updateSettings { it.copy(lastKickoffPromptDate = today) }
                    _chrome.update { it.copy(kickoffOpen = true) }
                }
                now >= s.dayEndMinutes && s.lastWrapupPromptDate != today && ritual?.eveningWrapupCompleted != true -> {
                    repository.updateSettings { it.copy(lastWrapupPromptDate = today) }
                    _chrome.update { it.copy(wrapupOpen = true) }
                }
            }
        }
    }

    fun setKickoffOpen(open: Boolean) = _chrome.update { it.copy(kickoffOpen = open) }
    fun setWrapupOpen(open: Boolean) = _chrome.update { it.copy(wrapupOpen = open) }

    fun completeKickoff(intention: String, review: Boolean) {
        viewModelScope.launch {
            val today = Dates.today()
            val current = rituals.value.firstOrNull { it.dateString == today } ?: DailyRitualEntity(dateString = today)
            repository.saveRitual(current.copy(morningKickoffCompleted = true, morningNotes = intention))
            _chrome.update { it.copy(kickoffOpen = false, selectedDate = today) }
            if (review) previewAutoSchedule()
        }
    }

    fun completeWrapup(reflection: String, returnToBacklog: List<TaskBlockEntity>) {
        viewModelScope.launch {
            val today = Dates.today()
            val todays = tasks.value.filter { it.dateString == today && !it.isBacklog }
            val focusActual = todays.filter { it.isCompleted }.sumOf { it.actualMinutesSpent }
            val focusPlanned = todays.sumOf { it.durationMinutes }
            val current = rituals.value.firstOrNull { it.dateString == today } ?: DailyRitualEntity(dateString = today)
            repository.saveRitual(
                current.copy(
                    eveningWrapupCompleted = true,
                    eveningReflection = reflection,
                    actualFocusMinutes = focusActual,
                    plannedFocusMinutes = focusPlanned,
                    productivityScore = if (todays.isEmpty()) 0 else todays.count { it.isCompleted } * 100 / todays.size
                )
            )
            returnToBacklog.forEach { repository.updateTask(it.copy(isBacklog = true)) }
            _chrome.update { it.copy(wrapupOpen = false) }
        }
    }

    // --- Calendars ---

    fun hasDeviceCalendarPermission() = repository.hasDeviceCalendarPermission()

    fun scanDeviceCalendars() {
        viewModelScope.launch {
            val found = repository.listDeviceCalendars()
            _chrome.update { it.copy(deviceCalendars = found, deviceCalendarsScanned = true) }
        }
    }

    fun connectDeviceCalendar(calendar: DeviceCalendarReader.DeviceCalendar) = syncing {
        val outcome = repository.connectDeviceCalendar(calendar)
        toast(if (outcome.isSuccess) "${outcome.label} connected · ${outcome.added} events" else outcome.errorMessage ?: "Couldn't read that calendar.")
    }

    fun connectCalendar(url: String) = syncing {
        val outcome = repository.connectCalendar(url)
        toast(if (outcome.isSuccess) "${outcome.label} connected · ${outcome.added} events" else outcome.errorMessage ?: "Couldn't reach that calendar.")
    }

    fun syncAllCalendars() = syncing { toast(describe(repository.syncAllCalendars())) }

    fun disconnectCalendar(id: Long) {
        viewModelScope.launch {
            repository.disconnectCalendar(id)
            toast("Calendar removed")
        }
    }

    fun setCalendarEnabled(sub: CalendarSubscriptionEntity, enabled: Boolean) = syncing {
        repository.setCalendarEnabled(sub, enabled)
    }

    private fun syncing(block: suspend () -> Unit) {
        viewModelScope.launch {
            _chrome.update { it.copy(isSyncing = true) }
            try { block() } finally { _chrome.update { it.copy(isSyncing = false) } }
        }
    }

    private fun describe(outcomes: List<CalendarSyncService.SyncOutcome>): String {
        if (outcomes.isEmpty()) return "No calendars connected"
        val failed = outcomes.filter { !it.isSuccess }
        if (failed.size == outcomes.size) return failed.first().errorMessage ?: "Sync failed"
        val changes = outcomes.sumOf { it.changeCount }
        val base = if (changes == 0) "Calendars up to date" else "$changes changes synced"
        return if (failed.isEmpty()) base else "$base · ${failed.size} failed"
    }

    // --- Export ---

    fun buildCsv(): String = CsvExportManager.generateProductivityCsv(tasks.value, habits.value)

    // --- Settings ---

    fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        viewModelScope.launch {
            repository.updateSettings(transform)
            refreshDeparturesNow()
        }
    }

    suspend fun testRoutingServer(url: String): Boolean = ValhallaClient.testServer(url)

    fun finishOnboarding(dayStart: Int, dayEnd: Int, buffer: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(dayStartMinutes = dayStart, dayEndMinutes = dayEnd, leaveBufferMinutes = buffer, onboardingCompleted = true,
                    lastKickoffPromptDate = Dates.today(), lastWrapupPromptDate = Dates.today())
            }
        }
    }
}

class PlannerViewModelFactory(
    private val application: Application,
    private val repository: PlannerRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(PlannerViewModel::class.java) -> PlannerViewModel(application, repository) as T
        modelClass.isAssignableFrom(FocusViewModel::class.java) -> FocusViewModel(repository) as T
        modelClass.isAssignableFrom(MapViewModel::class.java) -> MapViewModel(application, repository) as T
        else -> throw IllegalArgumentException("Unknown ViewModel ${modelClass.name}")
    }
}
