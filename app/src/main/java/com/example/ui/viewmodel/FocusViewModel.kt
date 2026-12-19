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
 * Pomodoro timer. The deadline is kept as an elapsed-realtime timestamp, so backgrounding the app and coming
 * back shows the right remaining time instead of a paused countdown.
 */
class FocusViewModel(private val repository: PlannerRepository) : ViewModel() {

    private val _state = MutableStateFlow(FocusState())
    val state: StateFlow<FocusState> = _state.asStateFlow()

    private var endsAtMillis: Long = 0
    private var pausedMillis = 0L
    private var ticker: Job? = null

    fun setMode(mode: FocusMode) {
        if (_state.value.started) return
        val minutes = when (mode) {
            FocusMode.FOCUS -> 25
            FocusMode.SHORT_BREAK -> 5
            FocusMode.LONG_BREAK -> 15
        }
        _state.update { it.copy(mode = mode, durationMinutes = minutes, remainingSeconds = minutes * 60, finished = false) }
    }

    fun setDuration(minutes: Int) {
        if (_state.value.started) return
        _state.update { it.copy(durationMinutes = minutes, remainingSeconds = minutes * 60, finished = false) }
    }

    fun link(task: TaskBlockEntity?) = _state.update { it.copy(linkedTask = task) }

    fun start() {
        val s = _state.value
        if (s.running) return
        // A finished interval starts again from its full length rather than ending at once.
        val seconds = if (s.remainingSeconds <= 0) s.totalSeconds else s.remainingSeconds
        // Monotonic clock: changing the phone's time must not end or stretch a session.
        endsAtMillis = android.os.SystemClock.elapsedRealtime() + (if (s.started) pausedMillis else seconds * 1000L)
        _state.update { it.copy(running = true, started = true, finished = false, remainingSeconds = seconds) }
        s.sound?.let { FocusAudioSynthesizer.startSound(viewModelScope, it) }
        tick()
    }

    fun pause() {
        if (!_state.value.running) return
        ticker?.cancel()
        pausedMillis = endsAtMillis - android.os.SystemClock.elapsedRealtime()
        if (pausedMillis <= 0) {
            finish()
            return
        }
        FocusAudioSynthesizer.stopSound()
        _state.update { it.copy(running = false, remainingSeconds = ((pausedMillis + 999) / 1000).toInt()) }
    }

    fun reset() {
        ticker?.cancel()
        FocusAudioSynthesizer.stopSound()
        _state.update { it.copy(running = false, started = false, remainingSeconds = it.totalSeconds, finished = false) }
    }

    /** Ends the interval early, logging the focus time actually spent. */
    fun end() {
        pause()
        if (!_state.value.started) return
        val s = _state.value
        val elapsedMinutes = (s.totalSeconds - s.remainingSeconds) / 60
        if (s.mode == FocusMode.FOCUS) logFocus(elapsedMinutes)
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

    private fun tick() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                val left = ((endsAtMillis - android.os.SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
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
        if (s.mode == FocusMode.FOCUS) logFocus(s.durationMinutes)
        _state.update {
            it.copy(
                running = false,
                started = false,
                finished = true,
                remainingSeconds = 0,
                completedIntervals = if (it.mode == FocusMode.FOCUS) it.completedIntervals + 1 else it.completedIntervals
            )
        }
    }

    private fun logFocus(minutes: Int) {
        val task = _state.value.linkedTask ?: return
        if (minutes <= 0) return
        viewModelScope.launch {
            val fresh = repository.getAllTasks().let { flow ->
                flow.firstOrNull()?.firstOrNull { it.id == task.id }
            } ?: task
            repository.updateTask(fresh.copy(actualMinutesSpent = fresh.actualMinutesSpent + minutes))
        }
    }

    override fun onCleared() {
        FocusAudioSynthesizer.stopSound()
    }
}
