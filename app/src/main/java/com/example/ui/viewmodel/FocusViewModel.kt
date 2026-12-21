package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.TaskBlockEntity
import com.example.data.repository.PlannerRepository
import com.example.domain.engine.FocusAudioSynthesizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class FocusMode(val label: String) { FOCUS("Focus"), SHORT_BREAK("Short break"), LONG_BREAK("Long break") }

data class FocusState(
    val mode: FocusMode = FocusMode.FOCUS,
    val durationMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val running: Boolean = false,
    val started: Boolean = false,
    /** Completed focus intervals in the current cycle of four. */
    val completedIntervals: Int = 0,
    val linkedTask: TaskBlockEntity? = null,
    val sound: FocusAudioSynthesizer.SoundType? = null,
    val finished: Boolean = false
) {
    val totalSeconds: Int get() = durationMinutes * 60
    val progress: Float get() = if (totalSeconds == 0) 0f else remainingSeconds / totalSeconds.toFloat()
    val sessionLabel: String get() = "Session ${(completedIntervals % 4) + 1} of 4"
}

/**
 * Pomodoro timer. The deadline is kept as a wall-clock time, so backgrounding the app and coming
 * back shows the right remaining time instead of a paused countdown.
 */
class FocusViewModel(
    private val repository: PlannerRepository,
    private val clock: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private val _state = MutableStateFlow(FocusState())
    val state: StateFlow<FocusState> = _state.asStateFlow()

    private var endsAtMillis: Long = 0
    private var ticker: Job? = null

    /** The focus length last used, restored after a break. */
    private var focusMinutes = 25

    /** Seconds of this session already credited to a previously linked task. */
    private var creditedSeconds = 0
    private val logLock = Mutex()

    fun setMode(mode: FocusMode) {
        if (_state.value.started) return
        val minutes = when (mode) {
            FocusMode.FOCUS -> focusMinutes
            FocusMode.SHORT_BREAK -> 5
            FocusMode.LONG_BREAK -> 15
        }
        _state.update { it.copy(mode = mode, durationMinutes = minutes, remainingSeconds = minutes * 60, finished = false) }
    }

    fun setDuration(minutes: Int) {
        if (_state.value.started || minutes <= 0) return
        if (_state.value.mode == FocusMode.FOCUS) focusMinutes = minutes
        _state.update { it.copy(durationMinutes = minutes, remainingSeconds = minutes * 60, finished = false) }
    }

    /**
     * Changes the task being worked on. Mid-session, the time spent so far stays with the task that
     * was linked while it passed.
     */
    fun link(task: TaskBlockEntity?) {
        val s = _state.value
        if (s.started && s.mode == FocusMode.FOCUS && s.linkedTask?.id != task?.id) {
            val left = if (s.running) secondsLeft() else s.remainingSeconds
            val elapsed = s.totalSeconds - left
            logFocus((elapsed - creditedSeconds) / 60)
            creditedSeconds = elapsed
        }
        _state.update { it.copy(linkedTask = task) }
    }

    fun start() {
        val s = _state.value
        if (s.running) return
        if (!s.started) creditedSeconds = 0
        // Starting again from a finished 00:00 begins a fresh interval.
        val seconds = if (s.remainingSeconds > 0) s.remainingSeconds else s.totalSeconds
        endsAtMillis = clock() + seconds * 1000L
        _state.update { it.copy(remainingSeconds = seconds, running = true, started = true, finished = false) }
        s.sound?.let { FocusAudioSynthesizer.startSound(viewModelScope, it) }
        tick()
    }

    fun pause() {
        if (!_state.value.running) return
        ticker?.cancel()
        val left = secondsLeft()
        _state.update { it.copy(remainingSeconds = left) }
        if (left == 0) {
            finish()
            return
        }
        FocusAudioSynthesizer.stopSound()
        _state.update { it.copy(running = false) }
    }

    fun reset() {
        ticker?.cancel()
        FocusAudioSynthesizer.stopSound()
        creditedSeconds = 0
        _state.update { it.copy(running = false, started = false, remainingSeconds = it.totalSeconds, finished = false) }
    }

    /** Ends the interval early, logging the focus time actually spent. */
    fun end() {
        val s = _state.value
        if (!s.started) return
        val left = if (s.running) secondsLeft() else s.remainingSeconds
        if (left == 0) {
            ticker?.cancel()
            _state.update { it.copy(remainingSeconds = 0) }
            finish()
            return
        }
        if (s.mode == FocusMode.FOCUS) logFocus((s.totalSeconds - left - creditedSeconds) / 60)
        reset()
    }

    fun setSound(sound: FocusAudioSynthesizer.SoundType?) {
        _state.update { it.copy(sound = sound) }
        FocusAudioSynthesizer.stopSound()
        if (sound != null && _state.value.running) FocusAudioSynthesizer.startSound(viewModelScope, sound)
    }

    /** After a focus interval: start the right break (long after four), never automatically. */
    fun startBreak() {
        val long = _state.value.completedIntervals % 4 == 0 && _state.value.completedIntervals > 0
        setModeForce(if (long) FocusMode.LONG_BREAK else FocusMode.SHORT_BREAK)
        start()
    }

    fun skipBreak() {
        setModeForce(FocusMode.FOCUS)
    }

    private fun setModeForce(mode: FocusMode) {
        _state.update { it.copy(started = false, running = false) }
        setMode(mode)
    }

    /** Re-syncs the countdown when the app returns to the foreground. */
    fun onResume() {
        if (_state.value.running) tick()
    }

    private fun secondsLeft(): Int = ((endsAtMillis - clock() + 999) / 1000).toInt().coerceAtLeast(0)

    private fun tick() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                val left = secondsLeft()
                _state.update { it.copy(remainingSeconds = left) }
                if (left == 0) {
                    finish()
                    break
                }
                delay(250)
            }
        }
    }

    private fun finish() {
        FocusAudioSynthesizer.stopSound()
        val s = _state.value
        if (!s.started) return
        if (s.mode == FocusMode.FOCUS) {
            logFocus((s.totalSeconds - creditedSeconds) / 60)
            _state.update { it.copy(running = false, started = false, finished = true, completedIntervals = it.completedIntervals + 1) }
        } else {
            // A finished break leads straight back to focusing.
            _state.update { it.copy(running = false, started = false) }
            setMode(FocusMode.FOCUS)
        }
    }

    private fun logFocus(minutes: Int) {
        val task = _state.value.linkedTask ?: return
        if (minutes <= 0) return
        viewModelScope.launch {
            logLock.withLock {
                // A block deleted mid-session has nowhere to log to.
                val fresh = repository.getAllTasks().firstOrNull()?.firstOrNull { it.id == task.id } ?: return@withLock
                repository.updateTask(fresh.copy(actualMinutesSpent = fresh.actualMinutesSpent + minutes))
            }
        }
    }

    override fun onCleared() {
        FocusAudioSynthesizer.stopSound()
    }
}
