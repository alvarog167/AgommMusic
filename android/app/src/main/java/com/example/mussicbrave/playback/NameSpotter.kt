package com.example.mussicbrave.playback

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Lo que se sabe de cómo dice su nombre quien le habla. [weights]: en qué fijarse para distinguirlo. [takes]: las veces que
 * se lo enseñó, en huellas; las de antes de la 3.15 no las tienen.
 */
class VoicePrint(val name: String, val weights: FloatArray, val takes: List<Array<FloatArray>> = emptyList())

/**
 * Reconoce el nombre. Junta tres cosas: cuánto se parecen las últimas [WIDTH] huellas a las grabadas y no a todo lo demás,
 * cuánto se parecen a ese nombre dicho por cualquiera ([Voices], que ya viene sabiéndolo) y cuánto a como lo dice esa
 * persona. Cómo suena «todo lo demás» (gente hablando de otras cosas, música, y las dos juntas) va en «voz/nombre.bin».
 */
class NameSpotter private constructor(private val weights: FloatArray, private val voices: Voices?, private val own: FloatArray?, val limit: Float) {
    /** Lo lejos que están [WIDTH] huellas seguidas de sonar como cualquier otra cosa: si pasa de [limit], es el nombre. */
    fun score(prints: List<FloatArray>): Float {
        var s = -weights.last()
        prints.forEachIndexed { i, p -> val at = i * SIZE; for (k in 0 until SIZE) s += weights[at + k] * p[k] }
        val v = voices ?: return s
        val h = v.inside(prints)
        s += SURE * v.verdict(h).coerceIn(-12f, 12f)
        if (own != null) for (k in h.indices) s += OWN * (h[k] - v.usual[k]) * own[k]
        return s
    }

    /** Una red muy pequeña que ya ha oído ese nombre a muchas voces, y muchas otras cosas que no lo son. */
    class Voices(private val b: ByteBuffer) {
        private val size = b.int
        private val mean = row(SIZE); private val spread = row(SIZE)
        private val look: FloatArray = run { val s = b.float; FloatArray(size * WIDTH * SIZE) { b.short * s } }
        private val base = row(size); private val out = row(size); private val last = b.float
        /** Cómo está por dentro cuando no es el nombre, y lo que varía. */
        val usual = row(size)
        private val vary = row(size * size)
        private fun row(n: Int) = FloatArray(n) { b.float }

        /** Lo que ve en diez huellas seguidas. */
        fun inside(prints: List<FloatArray>): FloatArray {
            val x = FloatArray(WIDTH * SIZE); prints.forEachIndexed { i, p -> for (k in 0 until SIZE) x[i * SIZE + k] = (p[k] - mean[k]) / spread[k] }
            return FloatArray(size) { h -> var s = base[h]; val at = h * x.size; for (k in x.indices) s += look[at + k] * x[k]; max(s, 0f) }
        }

        fun verdict(h: FloatArray): Float { var s = last; for (k in h.indices) s += out[k] * h[k]; return s }

        /** En qué se nota, por dentro, que es esa persona quien lo dice. */
        fun learn(takes: List<Array<FloatArray>>): FloatArray {
            val goal = DoubleArray(size); val n = takes.size * 3
            for (t in takes) for (late in 0..2) inside(t.asList().subList(late, late + WIDTH)).forEachIndexed { k, v -> goal[k] += (v - usual[k]).toDouble() / n }
            var trace = 0.0; for (i in 0 until size) trace += vary[i * size + i]
            val m = Array(size) { r -> DoubleArray(r + 1) { q -> vary[r * size + q] + if (r == q) .3 * trace / size else 0.0 } }
            val w = solve(m, goal); var s = 0.0
            for (r in 0 until size) for (q in 0 until size) s += w[r] * w[q] * vary[r * size + q]
            return FloatArray(size) { (w[it] / sqrt(s)).toFloat() }
        }
    }

    /** Lo que se sabe de antemano de las voces y la música. */
    private class World(c: Context) {
        private val b = ByteBuffer.wrap(c.assets.open("voz/nombre.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
        init { check(b.int == WIDTH) }
        val usual = row(); val from = row(); val to = row()
        /** Cómo cambia una huella con música detrás. */
        val turn = table()
        /** Cuánto tiene que ver cada huella con la de d después. */
        val lag = Array(WIDTH) { table() }
        private fun row() = FloatArray(SIZE) { b.float }
        private fun table(): FloatArray { val s = b.float; return FloatArray(SIZE * SIZE) { b.short * s } }
    }

    companion object {
        const val WIDTH = 10
        /** Lo que se guarda de cada grabación: por si el final del nombre cae un poco antes o después. */
        const val KEEP = WIDTH + 2
        private const val SIZE = SpeechPrint.SIZE
        private const val SAME = 0.45f
        private const val ENGLISH = "Hey Melody"
        private const val SURE = .5f
        private const val OWN = .5f

        /** Quien reconoce ese nombre con esa voz. [care]: 0, solo si está muy claro; 2, enseguida. */
        fun of(c: Context, who: VoicePrint, care: Int, voices: Voices? = runCatching { Voices(ByteBuffer.wrap(c.assets.open(if (who.name == ENGLISH) "voz/red-en.bin" else "voz/red-es.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)) }.getOrNull()): NameSpotter {
            val english = who.name == ENGLISH; val i = care.coerceIn(0, 2)
            val v = voices ?: return NameSpotter(who.weights, null, null, floatArrayOf(9f, 7f, 5.5f)[i])
            if (who.takes.isEmpty()) return NameSpotter(who.weights, v, null, floatArrayOf(6.5f, 5.5f, 4.7f)[i])
            // El listón, según lo claras que salen las suyas: cada voz da más o menos
            val own = v.learn(who.takes); val s = NameSpotter(who.weights, v, own, 0f)
            val clear = who.takes.map { t -> (0..2).maxOf { late -> s.score(t.asList().subList(late, late + WIDTH)) } }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
            return NameSpotter(who.weights, v, own, max(clear * floatArrayOf(.34f, .28f, .24f)[i] * if (english) 1.2f else 1f, 4.5f))
        }

        /** De lo grabado, las huellas del nombre: las que acaban cuando se deja de hablar. null si no se ha oído bien. */
        fun learn(blocks: List<ShortArray>, print: SpeechPrint): Array<FloatArray>? {
            print.forget()
            val seen = blocks.mapNotNull(print::feed); val skipped = blocks.size - seen.size
            if (seen.size < 5) return null
            val loud = FloatArray(blocks.size * 8) { i -> val b = blocks[i / 8]; var e = 0.0; for (k in i % 8 * 160 until (i % 8 + 1) * 160) e += b[k].toDouble() * b[k]; (10 * log10(e / 160 + 1)).toFloat() }
            val top = loud.max(); val quiet = loud.sorted()[loud.size / 10]
            if (top - quiet < 10) return null
            val end = loud.indexOfLast { it > maxOf(top - 24, quiet + 6) }
            val at = (end + 8) / 8 - 1 - skipped // la primera huella con el nombre entero
            return Array(KEEP) { i -> seen[(at - WIDTH + 1 + i).coerceIn(0, seen.size - 1)] }
        }

        /** Si dos grabaciones son lo mismo. */
        fun same(c: Context, a: Array<FloatArray>, b: Array<FloatArray>): Boolean { val u = world(c).usual; return (0..2).any { i -> (0..2).any { j -> alike(a, i, b, j, u) > SAME } } }

        private fun alike(a: Array<FloatArray>, i: Int, b: Array<FloatArray>, j: Int, usual: FloatArray): Float {
            var ab = 0f; var aa = 0f; var bb = 0f
            for (n in 0 until WIDTH) for (k in 0 until SIZE) { val x = a[i + n][k] - usual[k]; val y = b[j + n][k] - usual[k]; ab += x * y; aa += x * x; bb += y * y }
            return ab / (sqrt(aa * bb) + 1e-6f)
        }

        private var known: World? = null
        private fun world(c: Context) = known ?: World(c).also { known = it }

        /** Con las grabaciones, en qué hay que fijarse para distinguir el nombre. Tarda un segundo o así. */
        fun teach(c: Context, takes: List<Array<FloatArray>>): FloatArray {
            val w = world(c); val n = WIDTH * SIZE
            // Cómo sonarán con música detrás, de media
            val goal = DoubleArray(n)
            for (t in takes) for (late in 0..2) for (i in 0 until WIDTH) {
                val x = t[late + i]
                for (k in 0 until SIZE) { var v = w.to[k].toDouble(); for (j in 0 until SIZE) v += (x[j] - w.from[j]) * w.turn[j * SIZE + k]; goal[i * SIZE + k] += (v - w.usual[k]) / (takes.size * 3) }
            }
            // Lo que se mueve todo lo demás, ventana contra ventana
            val m = Array(n) { r -> DoubleArray(r + 1) { q -> val i = r / SIZE; val j = q / SIZE; w.lag[i - j][q % SIZE * SIZE + r % SIZE].toDouble() } }
            var trace = 0.0; for (i in 0 until n) trace += m[i][i]
            val plain = Array(n) { m[it].copyOf() }
            for (i in 0 until n) m[i][i] += 0.5 * trace / n
            val x = solve(m, goal)
            var spread = 0.0; for (r in 0 until n) { for (q in 0 until r) spread += 2 * x[r] * x[q] * plain[r][q]; spread += x[r] * x[r] * plain[r][r] }
            val s = sqrt(spread); var base = 0.0
            for (i in 0 until n) base += x[i] / s * w.usual[i % SIZE]
            known = null
            return FloatArray(n + 1) { if (it == n) base.toFloat() else (x[it] / s).toFloat() }
        }

        /** Un sistema de ecuaciones con una matriz simétrica (Cholesky). La gasta. */
        private fun solve(m: Array<DoubleArray>, y: DoubleArray): DoubleArray {
            val n = y.size
            for (i in 0 until n) {
                val a = m[i]
                for (j in 0..i) { val b = m[j]; var s = a[j]; for (k in 0 until j) s -= a[k] * b[k]; a[j] = if (i == j) sqrt(s) else s / b[j] }
            }
            val x = y.copyOf()
            for (i in 0 until n) { val a = m[i]; var s = x[i]; for (k in 0 until i) s -= a[k] * x[k]; x[i] = s / a[i] }
            for (i in n - 1 downTo 0) { x[i] /= m[i][i]; val a = m[i]; val v = x[i]; for (k in 0 until i) x[k] -= a[k] * v }
            return x
        }
    }
}

/** El ruido que hay siempre: lo más bajo que se ha oído en los últimos segundos. */
class Floor {
    private val last = ArrayDeque<Float>()
    fun feed(db: Float): Float { if (db > -90) { last.addLast(db); if (last.size > 40) last.removeFirst() }; return last.minOrNull() ?: db }
}

/**
 * Qué hacer con cada trozo del micrófono: en silencio, casi nada; si se oye algo, mirar si es el nombre. Para gastar menos,
 * saca una huella de cada [STEP], y solo si con esas ya se parece un poco saca las que faltan.
 */
class NameWatch(private val print: SpeechPrint, private val spotter: NameSpotter) {
    private val before = ArrayDeque<ShortArray>()
    private val floor = Floor()
    private var quiet = QUIET
    private val prints = arrayOfNulls<FloatArray>(NameSpotter.WIDTH + STEP - 1) // la última, la de ahora
    private var skipped = 0
    /** Lo último se parece un poco: hay que mirarlo todo. */
    var close = false
        private set
    /** No se oye nada: no hay prisa. */
    val idle: Boolean get() = quiet >= QUIET
    /** Lo que se parece lo último al nombre. */
    var level = 0f
        private set
    /** Hace cuántos trozos ha acabado el nombre. */
    var late = 0
        private set
    /** Las huellas que ha sacado, para las pruebas. */
    internal var work = 0
        private set

    fun hear(block: ShortArray): Boolean {
        val db = Mic.loud(block)
        quiet = if (db > floor.feed(db) + 5) 0 else quiet + 1
        if (quiet >= QUIET) { before.addLast(block.copyOf()); if (before.size > QUIET) before.removeFirst(); return false }
        // Vuelve a haber algo: primero lo que acaba de pasar, para no perder el principio
        if (before.isNotEmpty()) { start(); before.forEach(::next); before.clear() }
        next(block)
        if (!close && ++skipped < STEP) return false
        val missed = if (close) 1 else skipped; skipped = 0
        take(0) ?: return false
        close = spotter.score(window(0)) > NEAR
        if (!close) return false
        for (ago in prints.indices) take(ago)
        // También los trozos que se ha saltado
        level = Float.NEGATIVE_INFINITY
        for (ago in 0 until missed) { val s = spotter.score(window(ago)); if (s > level) { level = s; late = ago } }
        return level > spotter.limit
    }

    /** Ya lo ha oído: cuánto se parece todavía con un trozo más. Donde más, ahí acaba el nombre. */
    fun follow(block: ShortArray): Float { next(block); for (ago in prints.indices) take(ago); level = spotter.score(window(0)); return level }

    /** Ahora no espera el nombre, pero lo va apuntando (cuesta muy poco) por si lo dicen justo después. */
    fun pass(block: ShortArray) { before.clear(); quiet = 0; next(block) }

    private fun next(block: ShortArray) { print.hear(block); System.arraycopy(prints, 1, prints, 0, prints.size - 1); prints[prints.lastIndex] = null }
    private fun take(ago: Int): FloatArray? { val i = prints.lastIndex - ago; return prints[i] ?: print.print(ago)?.also { prints[i] = it; work++ } }

    /** Las huellas de un nombre que acabara hace [ago] trozos; las que faltan, entre la de antes y la de después. */
    private fun window(ago: Int): List<FloatArray> {
        val to = prints.lastIndex - ago
        return List(NameSpotter.WIDTH) { k ->
            val i = to - NameSpotter.WIDTH + 1 + k
            prints[i] ?: run {
                val a = (i - 1 downTo 0).firstNotNullOfOrNull { prints[it] }; val b = (i + 1..prints.lastIndex).firstNotNullOfOrNull { prints[it] }
                if (a == null || b == null) (a ?: b)!! else FloatArray(a.size) { (a[it] + b[it]) / 2 }
            }
        }
    }

    private fun start() { print.forget(); prints.fill(null); skipped = 0; close = false }

    /** Empezar de cero: lo de antes ya no cuenta. */
    fun forget() { before.clear(); start(); quiet = QUIET }

    internal companion object { const val QUIET = 12; const val NEAR = 1f; const val STEP = 3 }
}
