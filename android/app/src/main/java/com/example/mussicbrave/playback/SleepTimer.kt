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
        /** Al acabar [left] canciones, contando la que suena (siempre dos o más: con una es [EndOfSong]). */
        data class Songs(val left: Int) : State()
        /** Al acabar el capítulo de [songId] que termina en [endMs]. */
        data class Chapter(val songId: String, val endMs: Long) : State()
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state

    fun setMinutes(minutes: Int) {
        _state.value = State.At(System.currentTimeMillis() + minutes * 60_000L)
    }

    /** A una hora. */
    fun setAt(ms: Long) {
        _state.value = State.At(ms)
    }

    /** Un rato más del que quedaba. */
    fun more(minutes: Int) {
        (_state.value as? State.At)?.let { _state.value = State.At(it.endsAtMs + minutes * 60_000L) }
    }

    fun setEndOfSong() {
        _state.value = State.EndOfSong
    }

    /** Parar cuando acaben [count] canciones, contando la que suena. */
    fun setSongs(count: Int) {
        _state.value = if (count <= 1) State.EndOfSong else State.Songs(count)
    }

    /** Parar al acabar el capítulo que suena en [position]. En el último, o si no tiene, al acabar el episodio. */
    fun setChapter(songId: String, position: Long) {
        val end = com.example.mussicbrave.Chapters.jump(com.example.mussicbrave.Chapters.ready(songId), position, 1)
        _state.value = if (end == null) State.EndOfSong else State.Chapter(songId, end)
    }

    /** Ha acabado una canción y empieza la siguiente. */
    fun songEnded() {
        (_state.value as? State.Songs)?.let { setSongs(it.left - 1) }
    }

    fun cancel() {
        _state.value = State.Off
    }
}
