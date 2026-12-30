package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * El silencio del principio y del final de las canciones (los de los vídeos, sobre todo), como en el móvil.
 * Los de en medio no se tocan: son parte de la canción.
 */
object EdgeSilence {
    /** Dónde empieza y dónde acaba lo que se oye, en milisegundos. */
    data class Edges(val start: Long, val end: Long)

    private const val START_MS = 15_000L
    private const val END_MS = 25_000L
    private const val MIN_MS = 700L
    private const val QUIET = 100 // de 32 768: no se oye nada
    private const val MAX_BYTES = 30_000_000L // un mix de horas no se mira entero

    private val lock = Mutex()
    private val known = object : LinkedHashMap<String, Edges>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Edges>) = size > 300
    }

    fun known(id: String?): Edges? = synchronized(known) { known[id] }

    /** Escucha el archivo (menos de un segundo) y lo recuerda. */
    suspend fun learn(id: String, file: File) {
        if (known(id) != null || file.length() > MAX_BYTES || !file.name.endsWith(".m4a", true)) return
        lock.withLock { // de uno en uno: descodificar ocupa memoria
            if (known(id) != null) return
            withContext(Dispatchers.IO) { listen(file) }?.let { synchronized(known) { known[id] = it } }
        }
    }

    internal fun listen(file: File): Edges? = try {
        MediaFoundation.session {
            MediaFoundation.audio(MediaFoundation.plain(file.readBytes())).use { r ->
                val rate = r.rate; val channels = r.channels
                var first = -1L; var last = 0L; var all = 0L
                while (r.next { at, data, size ->
                        val pcm = data.getByteBuffer(0, size.toLong()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val from = (at * 1000).toLong(); val n = size / 2
                        fun ms(i: Int) = from + i / channels * 1000L / rate
                        if (first < 0) for (i in 0 until n) if (abs(pcm.get(i).toInt()) > QUIET) { first = ms(i); break }
                        for (i in n - 1 downTo 0) if (abs(pcm.get(i).toInt()) > QUIET) { last = ms(i); break }
                        all = ms(n)
                    } != null) Unit
                edges(first, last, all)
            }
        }
    } catch (e: Throwable) { // si no se puede escuchar, suena entera: nunca es motivo para no ponerla
        System.err.println("EdgeSilence ${file.name}: $e")
        null
    }

    /** Lo que se salta de verdad: silencios de más de [MIN_MS] pegados al borde, y dejando un respiro. */
    internal fun edges(first: Long, last: Long, all: Long): Edges = if (first < 0) Edges(0, all) else Edges(
        if (first in MIN_MS..START_MS) first - 100 else 0,
        if (all - last in MIN_MS..END_MS) last + 300 else all
    )
}
