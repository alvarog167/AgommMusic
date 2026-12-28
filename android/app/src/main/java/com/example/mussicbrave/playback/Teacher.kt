package com.example.mussicbrave.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Le enseña su nombre al asistente: se dice unas cuantas veces y se queda con las que se parecen entre sí, por si alguna
 * sale mal o se cuela un ruido.
 */
class Teacher(context: Context) {
    /** Las veces que ya valen. */
    var count by mutableIntStateOf(0)
        private set
    /** Ya lo ha aprendido. */
    var done by mutableStateOf(false)
        private set
    /** Se está oyendo a alguien. */
    var hearing by mutableStateOf(false)
        private set
    /** La última no se parece a las demás. */
    var again by mutableStateOf(false)
        private set
    /** No hay micrófono: lo tiene otra app. */
    var broken by mutableStateOf(false)
        private set

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val takes = ArrayList<Array<FloatArray>>()
    private var best: List<Array<FloatArray>> = emptyList()
    private var wasPlaying = false
    @Volatile private var going = false

    fun start() {
        // Con música sonando se grabaría también la música
        wasPlaying = PlaybackService.live?.isPlaying == true
        if (wasPlaying) PlaybackService.live?.pause()
        going = true
        Thread({ run() }, "asistente-nombre").start()
    }

    fun stop() { going = false; if (wasPlaying) PlaybackService.live?.play(); wasPlaying = false }

    private fun run() {
        try {
            Thread.sleep(300) // que lo suelte quien lo tuviera
            SpeechPrint(app).use { print ->
                Mic().use { mic -> val phrases = Phrases(); while (going && best.size < NEEDED) { val b = ShortArray(SpeechPrint.BLOCK); if (!mic.read(b)) break; heard(phrases, b, print) } }
            }
            if (!going) return
            if (best.size < NEEDED) { main.post { broken = true }; return }
            val takes = best; val weights = NameSpotter.teach(app, takes)
            main.post { if (going) { Assistant.learn(app, weights, takes); done = true } }
        } catch (e: Exception) { android.util.Log.e("Asistente", "enseñar", e); main.post { broken = true } }
    }

    /** Un trozo más del micrófono. */
    internal fun heard(phrases: Phrases, block: ShortArray, print: SpeechPrint) {
        val phrase = phrases.feed(block)
        val now = phrases.talking
        main.post { hearing = now }
        val take = NameSpotter.learn(phrase ?: return, print) ?: return
        takes.add(take)
        // El grupo más grande de las que se parecen entre sí
        val group = takes.map { t -> takes.filter { it === t || NameSpotter.same(app, t, it) } }.maxBy { it.size }.takeLast(NEEDED)
        val more = group.size > best.size
        best = group
        main.post { if (going) { again = !more; count = best.size } }
    }

    /** Separa lo que se dice de los silencios. */
    class Phrases {
        var talking = false
            private set
        private val blocks = ArrayList<ShortArray>()
        private val floor = Floor()
        private var quiet = 0
        private var from = 0

        /** La frase entera, con un poco de antes y de después, cuando se acaba de decir. */
        fun feed(block: ShortArray): List<ShortArray>? {
            val db = Mic.loud(block)
            blocks.add(block)
            val loud = db > maxOf(floor.feed(db) + 9, -55f)
            if (!talking) { if (loud) { talking = true; quiet = 0; from = blocks.size } else while (blocks.size > BEFORE) blocks.removeAt(0); return null }
            quiet = if (loud) 0 else quiet + 1
            if (quiet < AFTER && blocks.size < LONGEST) return null
            talking = false
            return blocks.toList().also { blocks.clear() }.takeIf { it.size < LONGEST && it.size - AFTER - from >= SHORTEST }
        }

        private companion object { const val BEFORE = 12; const val AFTER = 7; const val SHORTEST = 4; const val LONGEST = 50 }
    }

    companion object { const val NEEDED = 4 }
}
