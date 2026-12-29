package com.example.mussicbrave.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Temporizador de apagado. Lo controla la interfaz y lo ejecuta el servicio de reproducción
 * (los dos viven en el mismo proceso), así que funciona aunque se cierre la app.
 */
object SleepTimer {

    sealed class State {
        data object Off : State()
        data class At(val endsAtMs: Long) : State()
        data object EndOfSong : State()
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state

    fun setMinutes(minutes: Int) {
        _state.value = State.At(System.currentTimeMillis() + minutes * 60_000L)
    }

    /** Un rato más del que quedaba. */
    fun more(minutes: Int) {
        (_state.value as? State.At)?.let { _state.value = State.At(it.endsAtMs + minutes * 60_000L) }
    }

    fun setEndOfSong() {
        _state.value = State.EndOfSong
    }

    fun cancel() {
        _state.value = State.Off
    }
}
