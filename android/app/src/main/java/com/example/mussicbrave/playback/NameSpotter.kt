package com.example.mussicbrave.playback

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Reconoce el nombre con unas pocas grabaciones de quien lo va a decir. Mira las últimas [WIDTH] huellas y mide cuánto
 * se parecen a las grabadas y no a todo lo demás. Cómo suena «todo lo demás» (gente hablando de otras cosas, música, y
 * las dos juntas) va resumido en «voz/nombre.bin», y también cómo cambia una voz cuando hay música detrás.
 */
class NameSpotter(private val weights: FloatArray, private val limit: Float) {
    private val recent = ArrayDeque<FloatArray>()

    /** Una huella más: lo lejos que está de sonar como cualquier otra cosa. */
    fun score(print: FloatArray): Float {
        if (recent.isEmpty()) repeat(WIDTH) { recent.addLast(print) } else { recent.removeFirst(); recent.addLast(print) }
        var s = -weights.last()
        recent.forEachIndexed { i, p -> val at = i * SIZE; for (k in 0 until SIZE) s += weights[at + k] * p[k] }
        return s
    }

    fun hear(print: FloatArray): Boolean = score(print) > limit

    fun forget() = recent.clear()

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

/** Qué hacer con cada trozo del micrófono: en silencio, casi nada; si se oye algo, mirar si es el nombre. */
class NameWatch(private val print: SpeechPrint, private val spotter: NameSpotter) {
    private val before = ArrayDeque<ShortArray>()
    private val floor = Floor()
    private var quiet = QUIET

    fun hear(block: ShortArray): Boolean {
        val db = Mic.loud(block)
        quiet = if (db > floor.feed(db) + 5) 0 else quiet + 1
        if (quiet >= QUIET) { before.addLast(block.copyOf()); if (before.size > QUIET) before.removeFirst(); return false }
        // Vuelve a haber algo: primero lo que acaba de pasar, para no perder el principio
        if (before.isNotEmpty()) { print.forget(); spotter.forget(); for (b in before) print.feed(b)?.let(spotter::score); before.clear() }
        return print.feed(block)?.let(spotter::hear) ?: false
    }

    private companion object { const val QUIET = 12 }
}
