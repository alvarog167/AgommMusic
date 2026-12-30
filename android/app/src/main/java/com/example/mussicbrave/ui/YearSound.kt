package com.example.mussicbrave.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.mussicbrave.Song
import com.example.mussicbrave.YearTale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * La música de «Tu año»: trozos de tus canciones, por el estribillo, que se funden al pasar de pantalla.
 * Va aparte del reproductor: no toca la cola ni cuenta como escucha.
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 */

/** Una canción lista para sonar. */
interface YearDeck {
    val durationMs: Long
    val positionMs: Long
    fun play()
    fun pause()
    /** De 0 a 1. */
    fun level(v: Float)
    fun close()
}

/**
 * [lengths]: lo que duran las canciones, en milisegundos, de las que se sabe. [load]: prepara una en silencio, colocada
 * donde diga su función según lo que dure (null: no se puede). [words]: su letra con tiempos. [begin]: justo antes de la primera nota
 * (es cuando se para lo que estuviera sonando). Todo en el hilo de la pantalla.
 */
class YearSound(
    private val scope: CoroutineScope, muted: Boolean, private val lengths: Map<String, Long>,
    private val load: suspend (Song, start: (Long) -> Long) -> YearDeck?, private val words: suspend (Song, Long) -> List<Pair<Long, String>>, private val begin: () -> Unit
) {
    init { seen = java.lang.ref.WeakReference(this) }

    private class Ready(val deck: YearDeck, val lines: List<Pair<Long, String>>) { var level = 0f; var fade: Job? = null }

    /** La que se oye ahora. */
    var song by mutableStateOf<Song?>(null); private set
    /** Lo que se está cantando. */
    var line by mutableStateOf(""); private set
    var muted by mutableStateOf(muted); private set
    private var paused = false
    private var closed = false
    private var wanted: Song? = null
    private var now: Ready? = null
    private var turn: Job? = null
    private val decks = LinkedHashMap<String, Deferred<Ready?>>()

    /** Suena [s] en cuanto esté; [next]: las siguientes, para tenerlas listas. Si ya sonaba, sigue sin cortes. */
    fun play(s: Song?, next: List<Song> = emptyList()) {
        if (closed || s == null) return
        val keep = (listOf(s) + next).distinctBy { it.id }.take(4)
        if (wanted?.id != s.id) {
            wanted = s
            turn?.cancel()
            turn = scope.launch {
                val coming = ready(s)
                // Si tarda, la de la pantalla anterior se apaga ya: no pinta nada en esta
                if (withTimeoutOrNull(500) { coming.join() } == null) hush()
                val r = coming.await()
                hush()
                now = r
                song = if (r == null) null else s; line = ""
                if (r == null) { wanted = null; decks.remove(s.id) } // para poder volver a intentarlo
                if (r != null) {
                    begin()
                    if (!paused) r.deck.play()
                    fade(r, 1f, 700)
                    while (isActive) { line = r.lines.lastOrNull { it.first <= r.deck.positionMs + 150 }?.second.orEmpty(); delay(120) }
                }
            }
        }
        keep.drop(1).forEach { ready(it) }
        // Lo que ya no hace falta se suelta (la que se está yendo, cuando acabe de irse)
        decks.keys.filter { id -> keep.none { it.id == id } }.forEach { id -> decks.remove(id)?.let { d -> scope.launch { d.await()?.let { r -> while (r === now) delay(200); r.fade?.join(); r.deck.close() } } } }
    }

    private fun hush() {
        now?.let { fade(it, 0f, 900) { it.deck.pause() } }
        now = null; song = null; line = ""
    }

    private fun ready(s: Song) = decks.getOrPut(s.id) {
        scope.async {
            // Primero la letra: con ella se sabe dónde está el estribillo y se abre ya en ese punto
            val lines = withTimeoutOrNull(3_500) { runCatching { words(s, lengths[s.id] ?: 0L) }.getOrNull() }.orEmpty()
            runCatching { withTimeoutOrNull(20_000) { load(s) { ms -> YearTale.hook(lines, ms) } } }.getOrNull()?.let { Ready(it, lines) }
        }
    }

    private fun fade(r: Ready, to: Float, ms: Long, done: () -> Unit = {}) {
        r.fade?.cancel()
        r.fade = scope.launch {
            val from = r.level; val steps = (ms / 30).toInt()
            for (i in 1..steps) { r.level = from + (to - from) * i / steps; show(r); delay(30) }
            done()
        }
    }

    private fun show(r: Ready) = r.deck.level(if (muted) 0f else r.level)
    fun mute(m: Boolean) { muted = m; now?.let(::show) }

    fun pause(p: Boolean) {
        if (paused == p) return
        paused = p
        now?.deck?.let { if (p) it.pause() else it.play() }
    }

    /** Se acabó: baja y se suelta todo. [after]: cuando ya no suena nada. */
    fun close(outside: CoroutineScope, after: () -> Unit = {}) {
        if (closed) return
        closed = true; turn?.cancel()
        val all = decks.values.toList(); decks.clear(); val last = now; now = null; song = null
        outside.launch {
            last?.let { r -> r.fade?.cancel(); val from = r.level; for (i in 9 downTo 0) { r.level = from * i / 10; show(r); delay(30) }; r.deck.close() }
            after()
            all.forEach { d -> if (d.isCompleted && !d.isCancelled) d.await()?.takeIf { it !== last }?.deck?.close() else d.cancel() }
        }
    }

    /** Solo para las pruebas. */
    internal companion object {
        private var seen = java.lang.ref.WeakReference<YearSound>(null)
        var story = java.lang.ref.WeakReference<YearWalk>(null)
        val last: YearSound? get() = seen.get()
        val walk: YearWalk? get() = story.get()
    }
}
