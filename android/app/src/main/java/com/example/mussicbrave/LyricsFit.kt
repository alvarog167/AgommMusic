package com.example.mussicbrave

import com.example.mussicbrave.playback.VoiceTrack

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Ajusta la letra a lo que de verdad suena, con la voz de la canción ([VoiceTrack]): la mueve entera
 * unas centésimas si va adelantada o atrasada.
 */
object LyricsFit {
    private const val R = VoiceTrack.RATE

    fun fit(lyrics: Lyrics, voice: Array<FloatArray>): Lyrics {
        if (!lyrics.isSynced || voice[0].size < 20 * R) return lyrics
        return lyrics.shift(offset(lyrics.synced, voice, flux(voice), lyrics.check) * 1000L / R)
    }

    /** Fuerza con la que empieza algo a sonar en cada instante (media 1). */
    internal fun flux(v: Array<FloatArray>): FloatArray {
        val n = v[0].size
        val f = FloatArray(n) { i -> if (i < 3 || i >= n - 3) 0f else { var s = 0f; for (b in v) s += max(0f, b[i + 1] + b[i + 2] - b[i - 1] - b[i - 2]); s } }
        // Frente a lo normal en ese rato: que una parte floja no cuente menos
        val sums = DoubleArray(n + 1); for (i in 0 until n) sums[i + 1] = sums[i] + f[i]
        return FloatArray(n) { i -> val a = max(0, i - 2 * R); val b = min(n, i + 2 * R); min(4f, (f[i] / ((sums[b] - sums[a]) / (b - a) + 0.5)).toFloat()) }
    }

    /** Cuánto hay que mover la letra, en centésimas. */
    internal fun offset(lines: List<LyricLine>, voice: Array<FloatArray>, flux: FloatArray, other: List<Long>): Int {
        val n = flux.size; val reach = R * 3 / 10
        val starts = lines.flatMap { l -> l.words.map { it.timeMs }.ifEmpty { listOf(l.timeMs) } }
        if (starts.size < 12) return 0
        val hits = scale(DoubleArray(2 * reach + 1) { k -> starts.sumOf { t -> val i = (t * R / 1000).toInt() + k - reach; if (i in 0 until n) flux[i].toDouble() else 0.0 } })
        // Voz dentro de las frases y silencio entre ellas
        val level = DoubleArray(n + 1); for (i in 0 until n) { var s = 0f; for (b in 2 until voice.size - 2) s += voice[b][i]; level[i + 1] = level[i] + s }
        val spoken = ArrayList<IntArray>()
        for (l in lines) if (l.text.isNotBlank()) {
            val from = (l.timeMs * R / 1000).toInt(); val to = (l.endMs * R / 1000).toInt()
            if (spoken.isNotEmpty() && from - spoken.last()[1] < R / 10) spoken.last()[1] = max(spoken.last()[1], to) else spoken += intArrayOf(from, to)
        }
        val presence = scale(DoubleArray(2 * reach + 1) { k -> val o = k - reach; spoken.sumOf { (a, b) -> level[(b + o).coerceIn(0, n)] - level[(a + o).coerceIn(0, n)] } })
        // Lo normal es que casi no haya que mover nada, salvo que otra letra independiente diga lo contrario
        val gap = median(other.mapNotNull { o -> lines.minByOrNull { abs(it.timeMs - o) }?.let { (o - it.timeMs).toDouble() }?.takeIf { abs(it) < 1000 } })?.let { it * R / 1000 }
        fun doubt(d: Double, center: Double) = ((d - center) / (R * 0.15)).let { it * it / 2 }
        val score = DoubleArray(hits.size) { k -> val d = (k - reach).toDouble(); hits[k] + presence[k] - min(doubt(d, 0.0), if (gap != null) doubt(d, gap) + 0.3 else 1e9) }
        val best = score.indices.maxBy { score[it] }
        return if (score[best] - score[reach] > 1.0) best - reach else 0
    }

    private fun median(x: List<Double>) = if (x.size < 8) null else x.sorted()[x.size / 2]

    private fun scale(x: DoubleArray): DoubleArray {
        val mean = x.average(); val sd = sqrt(x.sumOf { (it - mean) * (it - mean) } / x.size) + 1e-9
        return DoubleArray(x.size) { (x[it] - mean) / sd }
    }

    /** Para las letras que solo traen el tiempo de cada línea: cada palabra dura según sus sílabas. */
    fun words(line: LyricLine, nextMs: Long): List<LyricWord> {
        val texts = Regex("\\S+\\s*").findAll(line.text).map { it.value }.toList()
        val weights = texts.map { syllables(it) + 0.35 }; val sum = weights.sum()
        // El hueco hasta la línea siguiente, si no es mucho más de lo que se tarda en cantarla
        val total = min((nextMs - line.timeMs) * 0.95, sum * SYLLABLE_MS).coerceAtLeast(300.0)
        var t = 0.0
        return texts.mapIndexed { i, s -> val a = line.timeMs + (t / sum * total).toLong(); t += weights[i]; LyricWord(a, line.timeMs + (t / sum * total).toLong(), s) }
    }

    /** Lo que se tarda en cantar una sílaba, medido en canciones con el tiempo de cada palabra. */
    private const val SYLLABLE_MS = 200.0

    /** Sílabas, a ojo: grupos de vocales seguidas. */
    private fun syllables(word: String): Int {
        var n = 0; var inside = false
        for (c in word.lowercase()) { val v = c in "aeiouáéíóúüàèìòùâêîôûäëïöãõyœæ" || c.code > 0x2E80; if (v && (!inside || c.code > 0x2E80)) n++; inside = v }
        return n.coerceAtLeast(1)
    }
}
