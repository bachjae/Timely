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
import com.example.data.remote.ValhallaClient
import com.example.data.repository.PlannerRepository
import com.example.data.remote.OpenStreetMapGeocodingService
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Tab { TODAY, CALENDAR, MAP, FOCUS }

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
    /** The journeys this plan leaves time for, in order. */
    val legs: List<com.example.domain.travel.TravelLeg> = emptyList()
)

data class UiChrome(
    val tab: Tab = Tab.TODAY,
    val selectedDate: String = Dates.today(),
    val profileOpen: Boolean = false,
    val profilePage: ProfilePage? = null,
    val editingTask: TaskBlockEntity? = null,
    val editingReminder: ReminderEntity? = null,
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
    private val assistant = AiAssistant(ai.llm)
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
            if (s?.autoTravelEnabled == false) emptyList()
            else TravelAdvisor.facts(all.filter { it.dateString == today }, deps, minute, s?.leaveBufferMinutes ?: 10)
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

    // --- Automatic travel ---

    /** The last position the travel engine got, for "from here" journeys. */
    val travelPosition: StateFlow<com.example.data.remote.LatLng?>
        get() = repository.lastPosition

    /** Measures and saves the travel times of [date]'s located blocks. */
    fun measureTravel(date: String) {
        viewModelScope.launch { runCatching { repository.measureTravel(date) } }
    }

    /** Sets the one place called "Home", which journeys start from. */
    fun setHome(name: String, address: String, lat: Double, lon: Double) {
        viewModelScope.launch {
            val home = com.example.domain.travel.TravelPlanner.HOME
            repository.observePlaces().first().filter { it.name.equals(home, ignoreCase = true) }
                .forEach { repository.deletePlace(it.id) }
            repository.savePlace(
                SavedPlaceEntity(name = home, address = address.ifBlank { name }, latitude = lat, longitude = lon)
            )
            // Times measured from the old Home are no longer true.
            repository.getAllTasks().first()
                .filter { it.originLocation.equals(home, ignoreCase = true) && it.travelSource != "USER" }
                .forEach { repository.updateTask(it.copy(travelTimeMinutes = 0, originLocation = "", travelSource = "")) }
            toast("Home saved")
            runCatching { repository.measureTravel(Dates.today()) }
            refreshDeparturesNow()
        }
    }

    fun setAutoTravel(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(autoTravelEnabled = enabled) }
            refreshDeparturesNow()
            runCatching { repository.measureTravel(Dates.today()) }
        }
    }

    // --- Schedule blocks ---

    fun editTask(task: TaskBlockEntity?) = _chrome.update { it.copy(editingTask = task) }

    fun newTask(date: String = _chrome.value.selectedDate, startMinutes: Int? = null) {
        val start = startMinutes ?: run {
            val now = Dates.nowMinutesOfDay()
            ((now + 14) / 15) * 15
        }
        _chrome.update {
            it.copy(
                editingTask = TaskBlockEntity(
                    title = "", dateString = date, startTimeMinutes = start.coerceAtMost(1425), durationMinutes = 30,
                    leaveAlertMinutes = settings.value?.leaveBufferMinutes ?: 10
                )
            )
        }
    }

    fun saveTask(task: TaskBlockEntity) {
        viewModelScope.launch {
            val old = if (task.id == 0L) null else repository.getAllTasks().first().firstOrNull { it.id == task.id }
            // A measured time belongs to one route: moving the place or changing the mode voids it.
            val stale = old != null && task.travelSource != "USER" &&
                (old.location != task.location || old.latitude != task.latitude ||
                    old.longitude != task.longitude || old.travelMode != task.travelMode)
            val saved = if (stale) task.copy(travelTimeMinutes = 0, originLocation = "", travelSource = "") else task
            if (saved.id == 0L) repository.insertTask(saved) else repository.updateTask(saved)
            _chrome.update { it.copy(editingTask = null) }
            toast(if (task.id == 0L) "Block added" else "Block updated")
            LeaveAlertWorker.enqueue(getApplication(), 0)
            if (!saved.isBacklog) runCatching { repository.measureTravel(saved.dateString) }
            if (old != null && !old.isBacklog && (saved.isBacklog || old.dateString != saved.dateString)) {
                runCatching { repository.measureTravel(old.dateString) }
            }
            refreshDeparturesNow()
        }
    }

    fun deleteTask(task: TaskBlockEntity) {
        viewModelScope.launch {
            repository.deleteTask(task)
            clearTravelAlert(task.id)
            _chrome.update { it.copy(editingTask = null) }
            toast("Block deleted", undo = {
                viewModelScope.launch {
                    repository.insertTask(task)
                    if (!task.isBacklog) runCatching { repository.measureTravel(task.dateString) }
                    refreshDeparturesNow()
                }
            })
            if (!task.isBacklog) runCatching { repository.measureTravel(task.dateString) }
        }
    }

    private suspend fun clearTravelAlert(taskId: Long) {
        val key = com.example.domain.travel.TravelTargets.taskKey(taskId)
        repository.clearDeparture(key)
        LeaveAlertWorker.dismiss(getApplication(), key)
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
            clearTravelAlert(task.id)
            toast("Moved to Backlog")
            if (!task.isBacklog) runCatching { repository.measureTravel(task.dateString) }
        }
    }

    fun previewAutoSchedule() {
        viewModelScope.launch {
            val date = _chrome.value.selectedDate
            val s = settings.value ?: AppSettingsEntity()
            val current = tasks.value.filter { it.dateString == date && !it.isBacklog }
            val backlog = tasks.value.filter { it.isBacklog }
            if (ai.isActive) {
                val fixed = current.filter(PlanVerifier::isFixed)
                val flexible = (current.filterNot(PlanVerifier::isFixed) + backlog.filter { !it.isCompleted })
                    .map { it.copy(dateString = date) }
                val earliest = if (date == Dates.today()) ((Dates.nowMinutesOfDay() + 4) / 5) * 5 else s.dayStartMinutes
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
                currentScheduled = current,
                backlogTasks = backlog,
                habits = habits.value,
                allowSplitting = true,
                dayStartMinutes = s.dayStartMinutes,
                dayEndMinutes = s.dayEndMinutes
            )
            showPreview(date, current, backlog, result, null)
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
                    old == null -> null to after
                    old.isBacklog && !after.isBacklog -> old to after
                    old.startTimeMinutes != after.startTimeMinutes && !after.isBacklog -> old to after
                    else -> null
                }
            }
            val unplaced = backlog.count { b -> result.none { it.id == b.id && !it.isBacklog } }
            val preview = AutoSchedulePreview(date, result, moves, unplaced, aiNote, previewLegs(date, result))
            _chrome.update { it.copy(autoPreview = preview) }
            if (settings.value?.autoTravelEnabled != false) measurePreview(preview)
        }
    }

    private fun previewLegs(date: String, result: List<TaskBlockEntity>): List<com.example.domain.travel.TravelLeg> {
        val s = settings.value
        if (s?.autoTravelEnabled == false) return emptyList()
        return com.example.domain.travel.TravelPlanner.legs(
            date,
            result.filterNot { it.isBacklog }.map { it.copy(dateString = date) },
            com.example.domain.travel.TravelPlanner.homeOf(places.value),
            travelPosition.value,
            Dates.today(),
            Dates.nowMinutesOfDay(),
            s?.leaveBufferMinutes ?: 10
        )
    }

    /** Measures the previewed day's journeys and updates the preview, if it is still the one on screen. */
    private fun measurePreview(preview: AutoSchedulePreview) {
        viewModelScope.launch {
            val day = preview.result.filterNot { it.isBacklog }.map { it.copy(dateString = preview.date) }
            val measured = runCatching { repository.withTravelTimes(day) }.getOrNull()
            if (measured == null || measured.size != day.size) return@launch
            // Merged by position, not id: new pieces all have id 0.
            val next = measured.iterator()
            val result = preview.result.map { if (it.isBacklog) it else next.next() }
            val updated = preview.copy(result = result, legs = previewLegs(preview.date, result))
            _chrome.update { if (it.autoPreview === preview) it.copy(autoPreview = updated) else it }
        }
    }

    fun applyAutoSchedule() {
        val preview = _chrome.value.autoPreview ?: return
        // Cleared before launching so a second tap can't add the same rows again.
        _chrome.update { it.copy(autoPreview = null) }
        viewModelScope.launch {
            repository.applySchedule(preview.date, preview.result)
            val placed = preview.moves.size
            toast(
                if (preview.unplaced > 0) "$placed blocks fit. ${preview.unplaced} stay in Backlog."
                else "$placed blocks fit."
            )
            LeaveAlertWorker.enqueue(getApplication(), 0)
            runCatching { repository.measureTravel(preview.date) }
            refreshDeparturesNow()
        }
    }

    fun dismissAutoSchedule() = _chrome.update { it.copy(autoPreview = null) }

    // --- Reminders ---

    fun editReminder(reminder: ReminderEntity?) = _chrome.update { it.copy(editingReminder = reminder) }

    /**
     * Quick add. With the model on, it reads the line first: a plain reminder is saved at once;
     * one with a place or an appointment opens the editor, filled in, to confirm. Otherwise, or if
     * the model gives nothing usable, [fallback] (the rule-based reading) is saved.
     */
    fun quickAdd(text: String, fallback: ReminderEntity) {
        if (!ai.isActive) { saveReminder(fallback); return }
        viewModelScope.launch {
            _chrome.update { it.copy(aiBusy = true) }
            val proposal = runCatching { assistant.smartAdd(text) }.getOrNull()
            if (proposal == null) {
                _chrome.update { it.copy(aiBusy = false) }
                saveReminder(fallback)
                return@launch
            }
            val zone = java.time.ZoneId.systemDefault()
            val dueMillis = proposal.dueAt?.atZone(zone)?.toInstant()?.toEpochMilli()
            val found = proposal.place?.let { runCatching { OpenStreetMapGeocodingService.resolveLocation(it) }.getOrNull() }
            val savedPlace = proposal.place?.let { name -> places.value.firstOrNull { it.name.equals(name, ignoreCase = true) } }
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

    fun savePlace(name: String, address: String, lat: Double, lon: Double) {
        viewModelScope.launch {
            repository.savePlace(SavedPlaceEntity(name = name, address = address, latitude = lat, longitude = lon))
            toast("Saved $name")
        }
    }

    fun deletePlace(place: SavedPlaceEntity) {
        viewModelScope.launch { repository.deletePlace(place.id) }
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
        if (c.editingTask != null || c.editingReminder != null || c.profileOpen) return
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
                it.copy(dayStartMinutes = dayStart, dayEndMinutes = dayEnd, leaveBufferMinutes = buffer, onboardingCompleted = true)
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
