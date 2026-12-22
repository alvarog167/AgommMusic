package com.example.mussicbrave

import com.example.mussicbrave.playback.VoiceTrack
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Ajusta la letra a lo que de verdad suena, con la voz de la canción ([VoiceTrack]): de todas las
 * letras que hay de una canción se queda con la que mejor encaja, la coloca si la grabación lleva
 * una introducción distinta y la mueve unas centésimas si va adelantada o atrasada.
 */
object LyricsFit {
    private const val R = VoiceTrack.RATE
    /** Hasta dónde se busca (un minuto). */
    private const val FAR = 60 * R

    /** Una letra posible. [seconds]: lo que dura la grabación para la que se hizo (0 = no se sabe). [trust]: lo buena que es su fuente. */
    class Option(val lyrics: Lyrics, val seconds: Float, val trust: Double)

    /** La primera de [options] es la que se está enseñando. */
    fun fit(options: List<Option>, voice: Array<FloatArray>): Lyrics {
        val shown = options.first().lyrics
        if (!shown.isSynced || voice[0].size < 20 * R) return shown
        val flux = flux(voice)
        val (pick, move) = choose(options, voice, flux)
        val best = options[pick].lyrics
        if (abs(move) > NEAR) return best.shift(move * 1000L / R)
        return best.shift(offset(best.synced.filter { it.text.isNotBlank() }.let { l -> if (best.byWord) l else guessed(l) }, voice, flux, best.check) * 1000L / R)
    }

    // ------------------------------------------------------------------ Qué letra y dónde

    /** Lo que se puede mover sin necesidad de más pruebas: 0,35 s. */
    private const val NEAR = 35

    /** Las líneas con el tiempo de cada palabra a ojo. */
    private fun guessed(lines: List<LyricLine>) = lines.mapIndexed { i, l -> l.copy(words = words(l, lines.getOrNull(i + 1)?.timeMs ?: (l.timeMs + 6000)), endAt = 0) }

    /** Cuál encaja mejor con la voz y cuánto hay que moverla, en centésimas. */
    internal fun choose(options: List<Option>, voice: Array<FloatArray>, flux: FloatArray): Pair<Int, Int> {
        val n = flux.size; val lines = options.map { o -> o.lyrics.synced.filter { it.text.isNotBlank() }.let { if (o.lyrics.byWord) it else guessed(it) } }
        if (lines[0].size < 6) return 0 to 0
        val hear = Heard(voice, flux)
        val curves = lines.map { if (it.size < 6) null else hear.curve(it) }
        // Cuánto va cada una por detrás de la primera, por las frases que son iguales
        val gaps = lines.mapIndexed { j, l -> if (j == 0) 0 else if (curves[j] == null) null else gap(lines[0], l) }
        val seconds = n / R.toFloat()

        // Todas a la vez, cada una en su sitio: el error de cada una se compensa con las demás
        val all = DoubleArray(2 * FAR + 1)
        for (j in curves.indices) { val c = curves[j] ?: continue; val g = gaps[j] ?: continue; for (o in all.indices) all[o] += c.getOrElse(o - g) { 0.0 } }
        val top = all.indices.maxBy { all[it] } - FAR
        val known = options.indices.filter { gaps[it] != null }.map { options[it].seconds }.filter { it > 0 }
        val from = (min(0f, seconds - (known.maxOrNull() ?: seconds)) - 2) * R; val to = (max(0f, seconds - (known.minOrNull() ?: seconds)) + 2) * R
        // Un vídeo con introducción: solo si no hay duda
        val intro = if (abs(top) > NEAR && top >= from && top <= to && clear(all, top, 1.25) && all[top + FAR] >= 9 && all[top + FAR] >= peak(all, 0, NEAR).second + 4) top else 0

        var best = 0 to intro; var most = Double.NEGATIVE_INFINITY
        for (j in options.indices) {
            val c = curves[j] ?: continue
            val center = if (intro == 0) 0 else intro - (gaps[j] ?: continue)
            var (at, score) = peak(c, center, NEAR)
            val (further, more) = peak(c, center, 2 * R)
            if (more >= score + 3 && clear(c, further, 1.2)) { at = further; score = more }
            if (intro == 0 && options[j].seconds > 0 && abs(options[j].seconds - seconds) > 8) score -= 2
            score += options[j].trust
            if (score > most) { most = score; best = j to at }
        }
        return best
    }

    private fun peak(c: DoubleArray, center: Int, reach: Int): Pair<Int, Double> {
        val at = (max(0, center - reach + FAR)..min(c.lastIndex, center + reach + FAR)).maxByOrNull { c[it] } ?: return center to 0.0
        return at - FAR to c[at]
    }

    /** El pico de [at] destaca de verdad: ningún otro sitio se le acerca. */
    private fun clear(c: DoubleArray, at: Int, times: Double): Boolean = c.indices.maxOf { if (abs(it - FAR - at) < R * 6 / 10) 0.0 else c[it] } * times <= c[at + FAR]

    /** Cuánto va [b] por detrás de [a] (centésimas), o null si no son la misma letra. */
    private fun gap(a: List<LyricLine>, b: List<LyricLine>): Int? {
        val there = b.groupBy({ plain(it.text) }, { it.timeMs })
        val all = a.flatMap { l -> plain(l.text).takeIf { it.length > 7 }?.let { there[it] }.orEmpty().map { it - l.timeMs } }
        if (all.size < 6) return null
        val center = all.maxBy { c -> all.count { abs(it - c) < 500 } }
        val near = all.filter { abs(it - center) < 600 }.sorted()
        return if (near.size >= max(6.0, a.size * 0.3)) (near[near.size / 2] * R / 1000).toInt() else null
    }

    private val marks = Regex("""\p{M}+""")
    private fun plain(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(marks, "").filter { it.isLetterOrDigit() }

    /** La canción, preparada para probar letras en cualquier sitio. */
    private class Heard(voice: Array<FloatArray>, flux: FloatArray) {
        private val n = flux.size
        private val starts: FloatArray
        private val level = DoubleArray(n + 1)

        init {
            val mean = flux.average().toFloat(); val f = FloatArray(n) { flux[it] - mean }
            starts = FloatArray(n) { f[it] + 0.5f * (f.getOrElse(it - 1) { 0f } + f.getOrElse(it + 1) { 0f }) }
            // Volumen de la voz frente a lo normal en ese rato
            val v = DoubleArray(n) { i -> var s = 0.0; for (b in 2 until voice.size - 2) s += voice[b][i]; s }
            val sum = DoubleArray(n + 1); for (i in 0 until n) sum[i + 1] = sum[i] + v[i]
            val d = DoubleArray(n) { i -> val a = max(0, i - 750); val b = min(n, i + 750); v[i] - (sum[b] - sum[a]) / (b - a) }
            val sd = sqrt(d.sumOf { it * it } / n) + 1e-9
            for (i in 0 until n) level[i + 1] = level[i] + d[i] / sd
        }

        /** Lo bien que encaja la letra movida de −1 a +1 minuto, frente a lo que saldría por casualidad. */
        fun curve(lines: List<LyricLine>): DoubleArray {
            fun at(ms: Long) = (ms * R / 1000).toInt()
            val words = lines.flatMap { l -> l.words.map { at(it.timeMs) } }.toIntArray(); val heads = IntArray(lines.size) { at(lines[it].timeMs) }
            val spans = ArrayList<IntArray>()
            for (l in lines) { val a = at(l.timeMs); val b = at(l.endMs); if (spans.isNotEmpty() && a - spans.last()[1] < R / 10) spans.last()[1] = max(spans.last()[1], b) else spans += intArrayOf(a, b) }
            fun hits(x: IntArray) = score { o -> var s = 0.0; for (i in x) { val k = i + o; if (k in 0 until n) s += starts[k] }; s }
            val a = hits(words); val b = hits(heads)
            val c = score { o -> var s = 0.0; for (p in spans) s += level[(p[1] + o).coerceIn(0, n)] - level[(p[0] + o).coerceIn(0, n)]; s }
            return DoubleArray(a.size) { a[it] + b[it] + c[it] }
        }

        private inline fun score(f: (Int) -> Double): DoubleArray {
            val x = DoubleArray(2 * FAR + 1) { f(it - FAR) }
            val mid = x.sortedArray()[x.size / 2]; val spread = DoubleArray(x.size) { abs(x[it] - mid) }.apply { sort() }[x.size / 2] * 1.4826 + 1e-9
            return DoubleArray(x.size) { (x[it] - mid) / spread }
        }
    }

    // ------------------------------------------------------------------ El ajuste fino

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

    /**
     * Para las letras que solo traen el tiempo de cada línea: se enciende entera, de lado a lado, justo
     * cuando empieza. (Repartir las palabras a ojo falla más de 0,25 s en una de cada cuatro.)
     */
    fun sweep(line: LyricLine): List<LyricWord> {
        val texts = Regex("\\S+\\s*").findAll(line.text).map { it.value }.toList()
        val all = texts.sumOf { it.length }.coerceAtLeast(1); var done = 0
        fun at(x: Int) = line.timeMs - 80 + SWEEP_MS * x / all
        return texts.map { s -> val a = at(done); done += s.length; LyricWord(a, at(done), s) }
    }
    private const val SWEEP_MS = 440L

    /** A ojo, cuándo se canta cada palabra: según sus sílabas. */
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
