package com.tiktuz.player.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SleepTimerState(
    val active: Boolean = false,
    val remainingSeconds: Long = 0L,
    val stopAfterCurrentTrack: Boolean = false
)

class SleepTimerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    var onTimerExpired: (suspend () -> Unit)? = null

    fun startMinutes(minutes: Int) {
        cancel()
        val totalSeconds = minutes.toLong() * 60L
        _state.value = SleepTimerState(
            active = true,
            remainingSeconds = totalSeconds,
            stopAfterCurrentTrack = false
        )
        countdownJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0L) {
                delay(1000L)
                remaining -= 1L
                _state.value = SleepTimerState(
                    active = true,
                    remainingSeconds = remaining,
                    stopAfterCurrentTrack = false
                )
            }
            _state.value = SleepTimerState()
            onTimerExpired?.invoke()
        }
    }

    fun startEndOfTrack() {
        cancel()
        _state.value = SleepTimerState(
            active = true,
            remainingSeconds = 0L,
            stopAfterCurrentTrack = true
        )
    }

    fun notifyTrackTransition() {
        if (_state.value.active && _state.value.stopAfterCurrentTrack) {
            _state.value = SleepTimerState()
            scope.launch {
                onTimerExpired?.invoke()
            }
        }
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        _state.value = SleepTimerState()
    }
}
