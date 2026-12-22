package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Lo que se aprende escuchando el audio de una canción (medio segundo): por dónde va la voz, para ajustar la letra. */
object SongSound {
    private val lock = Mutex()
    private var last: Pair<String, Array<FloatArray>>? = null

    /** La voz del audio [id]. */
    suspend fun voice(id: String, file: suspend () -> File?): Array<FloatArray>? = lock.withLock {
        last?.takeIf { it.first == id }?.second ?: withContext(Dispatchers.IO) {
            file()?.let { AudioSync.listen(it) }?.bands()?.also { last = id to it }
        }
    }
}
