package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Pone la letra de la canción a los tiempos de su videoclip, que suele llevar una intro o escenas
 * de más. Se escuchan los dos audios (solo su energía por bandas, 25 veces por segundo) y se busca
 * en qué segundo del videoclip suena cada parte de la canción.
 */
object AudioSync {
    private const val RATE = 25 // medidas por segundo
    private const val BANDS = 6

    private val dir by lazy { File(AppDirs.base, "letra-video").apply { mkdirs() } }
    private val lock = kotlinx.coroutines.sync.Mutex()

    /**
     * La letra con los tiempos del videoclip, o null si no se parecen lo bastante para fiarse.
     * Tarda 1-2 s la primera vez; el resultado se guarda.
     */
    suspend fun align(lyrics: Lyrics, song: Song, video: VideoStreams.Video): Lyrics? = offsetsFor(song, video)?.let { shift(lyrics, it) }

    suspend fun offsetsFor(song: Song, video: VideoStreams.Video): DoubleArray? = lock.withLock {
        withContext(Dispatchers.IO) {
            val saved = File(dir, "${song.id}-${video.id}.txt")
            if (saved.exists()) return@withContext saved.readText().split(' ').mapNotNull { it.toDoubleOrNull() }.toDoubleArray().takeIf { it.isNotEmpty() }
            try {
                val (a, b) = Player.audioOf(song, video) ?: return@withContext null
                val found = offsets(features(a) ?: return@withContext null, features(b) ?: return@withContext null)
                saved.writeText(found?.joinToString(" ") ?: "no")
                dir.listFiles()?.takeIf { it.size > 500 }?.sortedBy { it.lastModified() }?.take(100)?.forEach { it.delete() }
                found
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                System.err.println("AudioSync ${song.id}: $e")
                null
            }
        }
    }

    /** Un punto cada [STEP] segundos de la canción: cuántos segundos hay que sumarle. */
    internal const val STEP = 4

    private fun shift(lyrics: Lyrics, offsets: DoubleArray): Lyrics {
        val lines = lyrics.synced.map { l ->
            val i = (l.timeMs / 1000.0 / STEP).toInt().coerceIn(0, offsets.lastIndex)
            l.shift((offsets[i] * 1000).toLong())
        }
        return Lyrics(lines.sortedBy { it.timeMs }, lyrics.plain)
    }

    /** Para cada punto de [a], el desfase con el que mejor encaja en [b]; null si no está claro. */
    internal fun offsets(a: Array<FloatArray>, b: Array<FloatArray>): DoubleArray? {
        val window = 14 * RATE
        val n = a[0].size; val m = b[0].size
        if (n < window * 2 || m < window * 2) return null
        val starts = (0..(n / RATE / STEP)).map { (it * STEP * RATE - window / 3).coerceIn(0, n - window) }
        val lags = m + n // desfase = índice − n
        val scores = arrayOfNulls<FloatArray>(starts.size)
        java.util.stream.IntStream.range(0, starts.size).parallel().forEach { i -> scores[i] = match(a, b, starts[i], window, lags, n) }
        // El camino que mejor encaja, sin cambiar de desfase más que cuando compensa (escenas añadidas)
        val change = 0.8f
        var best = scores[0]!!.copyOf()
        val from = Array(starts.size) { IntArray(0) }
        for (i in 1 until starts.size) {
            val top = best.indices.maxBy { best[it] }
            val s = scores[i]!!
            val next = FloatArray(lags); val back = IntArray(lags)
            for (l in 0 until lags) {
                var prev = l; var v = best[l]
                if (l > 0 && best[l - 1] - 0.02f > v) { prev = l - 1; v = best[l - 1] - 0.02f }
                if (l < lags - 1 && best[l + 1] - 0.02f > v) { prev = l + 1; v = best[l + 1] - 0.02f }
                if (best[top] - change > v) { prev = top; v = best[top] - change }
                next[l] = v + s[l]; back[l] = prev
            }
            best = next; from[i] = back
        }
        var l = best.indices.maxBy { best[it] }
        val path = IntArray(starts.size)
        for (i in starts.indices.reversed()) { path[i] = l; if (i > 0) l = from[i][l] }
        val good = path.indices.count { scores[it]!![path[it]] > 0.45f }
        if (System.getenv("AGOMM_TEST") != null) println("encaje: $good de ${path.size} · " + path.toList().map { (it - n) / RATE.toDouble() }.let { o -> o.indices.filter { it == 0 || abs(o[it] - o[it - 1]) > 0.3 }.joinToString { "${it * STEP}s:${o[it]}" } })
        if (good < path.size * 0.65) return null
        // Donde no se reconoce (silencios, el final) vale el desfase del trozo bueno más cercano
        val sure = path.indices.filter { scores[it]!![path[it]] > 0.45f }
        // Un montaje muy distinto encaja a saltos, adelante y atrás: mejor la letra sin tiempos
        var reached = -1_000_000; var wrong = 0
        for (i in sure) { val at = i * STEP * RATE + path[i]; if (at < reached - 6 * RATE) wrong++ else reached = maxOf(reached, at) }
        if (wrong > sure.size * 0.1) return null
        return DoubleArray(path.size) { i -> (path[sure.minBy { abs(it - i) }] - n) / RATE.toDouble() }
    }

    /** Parecido (de −1 a 1) del trozo de [a] que empieza en [start] con cada sitio de [b]. */
    private fun match(a: Array<FloatArray>, b: Array<FloatArray>, start: Int, window: Int, lags: Int, n: Int): FloatArray {
        val out = FloatArray(lags)
        for (band in 0 until BANDS) {
            val x = FloatArray(window) { a[band][start + it] }
            val mean = x.average().toFloat(); for (i in x.indices) x[i] -= mean
            val nx = sqrt(x.fold(0.0) { s, v -> s + v * v })
            if (nx < 1e-3) continue
            val y = b[band]
            var sum = 0.0; var squares = 0.0
            for (i in 0 until window) { sum += y[i]; squares += y[i] * y[i] }
            for (p in 0..y.size - window) {
                if (p > 0) { val o = y[p - 1]; val e = y[p + window - 1]; sum += e - o; squares += e * e - o * o }
                val ny = sqrt((squares - sum * sum / window).coerceAtLeast(0.0))
                if (ny < 1e-3) continue
                var dot = 0f
                for (i in 0 until window) dot += x[i] * y[p + i]
                val lag = p - start + n
                if (lag in 0 until lags) out[lag] += (dot / (nx * ny)).toFloat() / BANDS
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Audio → energía por bandas

    /** Escucha un audio ya bajado (medio segundo por canción). Bloqueante. */
    fun listen(file: File): VoiceTrack? = try {
        MediaFoundation.session {
            MediaFoundation.audio(MediaFoundation.plain(file.readBytes())).use { r ->
                val track = VoiceTrack(r.rate, r.channels)
                while (r.next { _, data, size -> track.add(data.getByteBuffer(0, size.toLong()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(), size / 2) } != null) Unit
                track
            }
        }
    } catch (e: java.io.IOException) {
        System.err.println("AudioSync voz ${file.name}: $e")
        null
    }

    /** Energía (en escala logarítmica) de cada banda, [RATE] veces por segundo. */
    internal fun features(file: File): Array<FloatArray>? = try {
        val bands = Array(BANDS) { ArrayList<Float>(8000) }
        MediaFoundation.session {
            MediaFoundation.audio(MediaFoundation.plain(file.readBytes())).use { r ->
                val meter = Meter(r.rate, bands)
                while (r.next { _, data, size -> meter.add(data.getByteBuffer(0, size.toLong()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(), size / 2, r.channels) } != null) Unit
            }
        }
        if (bands[0].size > RATE * 20) Array(BANDS) { bands[it].toFloatArray() } else null
    } catch (e: java.io.IOException) {
        System.err.println("AudioSync ${file.name}: $e")
        null
    }

    private class Meter(rate: Int, val out: Array<ArrayList<Float>>) {
        // Filtros de un polo: cada banda es la diferencia entre dos pasos bajos
        private val k = floatArrayOf(120f, 300f, 700f, 1600f, 3500f, 8000f).map { 1f - kotlin.math.exp(-2 * Math.PI.toFloat() * it / rate) }.toFloatArray()
        private val low = FloatArray(BANDS); private val energy = DoubleArray(BANDS)
        private val hop = rate.toDouble() / RATE
        private var count = 0L; private var limit = hop
        fun add(pcm: java.nio.ShortBuffer, samples: Int, channels: Int) {
            var i = 0
            while (i + channels <= samples) {
                var s = 0f
                for (c in 0 until channels) s += pcm.get(i + c)
                i += channels
                s /= 32768f * channels
                var before = 0f
                for (b in 0 until BANDS) { low[b] += k[b] * (s - low[b]); val v = low[b] - before; before = low[b]; energy[b] += (v * v).toDouble() }
                if (++count >= limit) {
                    limit += hop
                    for (b in 0 until BANDS) { out[b].add(ln(energy[b] / hop + 1e-7).toFloat()); energy[b] = 0.0 }
                }
            }
        }
    }

}
