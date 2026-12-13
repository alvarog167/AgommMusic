package com.example.mussicbrave.playback

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Avisos entre el servicio de reproducción y la interfaz (mismo proceso). */
object PlaybackEvents {
    private val _libraryChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** El servicio cambió la biblioteca (p. ej. "me gusta" pulsado en la notificación): la interfaz debe recargarse. */
    val libraryChanged: SharedFlow<Unit> = _libraryChanged

    private val _carLibraryChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    /** La biblioteca cambió (desde donde sea): Android Auto debe volver a pedir sus carpetas. */
    val carLibraryChanged: SharedFlow<Unit> = _carLibraryChanged

    fun notifyLibraryChanged() {
        _libraryChanged.tryEmit(Unit)
        notifyCarLibraryChanged()
    }

    fun notifyCarLibraryChanged() {
        _carLibraryChanged.tryEmit(Unit)
    }
}
