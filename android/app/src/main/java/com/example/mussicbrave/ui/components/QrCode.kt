package com.example.mussicbrave.ui.components

import com.example.mussicbrave.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Códigos QR con los puntos redondeados y el logo en el centro.
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 *
 * Usan la corrección de errores más alta (H): se leen aunque el logo tape el centro.
 */
object QrCode {
    // Por versión (1 a 10), con corrección H: bytes de corrección por bloque y número de bloques
    private val ECC = intArrayOf(0, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28)
    private val BLOCKS = intArrayOf(0, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8)

    private fun rawModules(v: Int): Int {
        var r = (16 * v + 128) * v + 64
        if (v >= 2) { val n = v / 7 + 2; r -= (25 * n - 10) * n - 55; if (v >= 7) r -= 36 }
        return r
    }
    private fun dataBytes(v: Int) = rawModules(v) / 8 - ECC[v] * BLOCKS[v]

    /** La cuadrícula del código: true = punto oscuro. */
    fun encode(text: String): Array<BooleanArray> {
        val data = text.toByteArray(Charsets.UTF_8)
        val v = (1..10).firstOrNull { 4 + (if (it < 10) 8 else 16) + data.size * 8 <= dataBytes(it) * 8 } ?: throw IllegalArgumentException(tr("Texto demasiado largo para el QR"))
        val bits = ArrayList<Boolean>()
        fun put(x: Int, n: Int) { for (i in n - 1 downTo 0) bits += (x shr i) and 1 == 1 }
        put(4, 4); put(data.size, if (v < 10) 8 else 16)
        data.forEach { put(it.toInt() and 255, 8) }
        val cap = dataBytes(v) * 8
        put(0, minOf(4, cap - bits.size)); put(0, (8 - bits.size % 8) % 8)
        var pad = 0xEC
        while (bits.size < cap) { put(pad, 8); pad = pad xor 0xEC xor 0x11 }
        val bytes = IntArray(bits.size / 8) { i -> (0 until 8).fold(0) { a, b -> (a shl 1) or (if (bits[i * 8 + b]) 1 else 0) } }
        return Grid(v, interleave(v, bytes)).best()
    }

    private fun mul(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) { z = (z shl 1) xor ((z ushr 7) * 0x11D); z = z xor (((y ushr i) and 1) * x) }
        return z
    }

    private fun interleave(v: Int, data: IntArray): IntArray {
        val n = BLOCKS[v]; val ecc = ECC[v]; val raw = rawModules(v) / 8
        val short = n - raw % n; val len = raw / n
        val div = IntArray(ecc).also { it[ecc - 1] = 1 }
        var root = 1
        repeat(ecc) { for (j in div.indices) { div[j] = mul(div[j], root); if (j + 1 < div.size) div[j] = div[j] xor div[j + 1] }; root = mul(root, 2) }
        var k = 0
        val parts = List(n) { i ->
            val d = data.copyOfRange(k, k + len - ecc + if (i < short) 0 else 1); k += d.size
            val rem = IntArray(ecc)
            for (b in d) { val f = b xor rem[0]; System.arraycopy(rem, 1, rem, 0, ecc - 1); rem[ecc - 1] = 0; for (j in rem.indices) rem[j] = rem[j] xor mul(div[j], f) }
            d to rem
        }
        val out = ArrayList<Int>()
        for (i in 0..len - ecc) parts.forEach { (d, _) -> if (i < d.size) out += d[i] }
        for (i in 0 until ecc) parts.forEach { (_, e) -> out += e[i] }
        return out.toIntArray()
    }

    private class Grid(val v: Int, val words: IntArray) {
        val n = v * 4 + 17
        val m = Array(n) { BooleanArray(n) } // [y][x]
        val fixed = Array(n) { BooleanArray(n) }

        private fun set(x: Int, y: Int, on: Boolean) { m[y][x] = on; fixed[y][x] = true }
        private fun bit(x: Int, i: Int) = (x ushr i) and 1 == 1

        private fun format(mask: Int) {
            val d = (2 shl 3) or mask // 2 = corrección H
            var r = d
            repeat(10) { r = (r shl 1) xor ((r ushr 9) * 0x537) }
            val b = ((d shl 10) or r) xor 0x5412
            for (i in 0..5) set(8, i, bit(b, i))
            set(8, 7, bit(b, 6)); set(8, 8, bit(b, 7)); set(7, 8, bit(b, 8))
            for (i in 9..14) set(14 - i, 8, bit(b, i))
            for (i in 0..7) set(n - 1 - i, 8, bit(b, i))
            for (i in 8..14) set(8, n - 15 + i, bit(b, i))
            set(8, n - 8, true)
        }

        private fun draw() {
            for (i in 0 until n) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
            for ((cx, cy) in listOf(3 to 3, n - 4 to 3, 3 to n - 4)) for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx; val y = cy + dy; val d = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                if (x in 0 until n && y in 0 until n) set(x, y, d != 2 && d != 4)
            }
            if (v >= 2) {
                val c = v / 7 + 2
                val step = (v * 4 + c * 2 + 1) / (c * 2 - 2) * 2
                val pos = IntArray(c).also { it[0] = 6; var p = n - 7; for (i in c - 1 downTo 1) { it[i] = p; p -= step } }
                for (i in pos.indices) for (j in pos.indices) {
                    if ((i == 0 && j == 0) || (i == 0 && j == c - 1) || (i == c - 1 && j == 0)) continue
                    for (dy in -2..2) for (dx in -2..2) set(pos[i] + dx, pos[j] + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
                }
            }
            format(0)
            if (v >= 7) {
                var r = v
                repeat(12) { r = (r shl 1) xor ((r ushr 11) * 0x1F25) }
                val b = (v shl 12) or r
                for (i in 0..17) { val a = n - 11 + i % 3; val c = i / 3; set(a, c, bit(b, i)); set(c, a, bit(b, i)) }
            }
            var i = 0
            var right = n - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (t in 0 until n) for (j in 0..1) {
                    val x = right - j
                    val y = if ((right + 1) and 2 == 0) n - 1 - t else t
                    if (!fixed[y][x] && i < words.size * 8) { m[y][x] = bit(words[i ushr 3], 7 - (i and 7)); i++ }
                }
                right -= 2
            }
        }

        private fun mask(k: Int) {
            for (y in 0 until n) for (x in 0 until n) if (!fixed[y][x]) {
                val f = when (k) {
                    0 -> (x + y) % 2 == 0; 1 -> y % 2 == 0; 2 -> x % 3 == 0; 3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0; 5 -> x * y % 2 + x * y % 3 == 0; 6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                if (f) m[y][x] = !m[y][x]
            }
        }

        /** Cuanto menos, más fácil de leer: sin manchas grandes ni dibujos que se confundan con las esquinas. */
        private fun penalty(): Int {
            var p = 0
            fun line(g: (Int) -> Boolean) {
                var run = 1
                for (i in 1..n) if (i < n && g(i) == g(i - 1)) run++ else { if (run >= 5) p += run - 2; run = 1 }
                for (i in 0..n - 11) {
                    val a = (0..10).joinToString("") { if (g(i + it)) "1" else "0" }
                    if (a == "10111010000" || a == "00001011101") p += 40
                }
            }
            for (i in 0 until n) { line { m[i][it] }; line { m[it][i] } }
            for (y in 0 until n - 1) for (x in 0 until n - 1) if (m[y][x] == m[y][x + 1] && m[y][x] == m[y + 1][x] && m[y][x] == m[y + 1][x + 1]) p += 3
            val dark = m.sumOf { r -> r.count { it } }
            return p + (kotlin.math.abs(dark * 20 - n * n * 10) / (n * n)) * 10
        }

        fun best(): Array<BooleanArray> {
            draw()
            val k = (0..7).minByOrNull { format(it); mask(it); val p = penalty(); mask(it); p }!!
            format(k); mask(k)
            return m
        }
    }
}

/** El QR sobre blanco, con [logo] en el centro. */
@Composable
fun QrView(text: String, logo: Painter, size: Dp, modifier: Modifier = Modifier, colors: List<Color> = listOf(Color(0xFF0B5D2A), Color(0xFF111111))) {
    val grid = remember(text) { QrCode.encode(text) }
    Box(modifier.size(size).clip(RoundedCornerShape(size / 12)).background(Color.White).padding(size / 13), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val n = grid.size
            val u = this.size.width / n
            val ink = Brush.linearGradient(colors, Offset.Zero, Offset(this.size.width, this.size.height))
            // Hueco del logo: algo menos de una cuarta parte del ancho
            val hole = (n * 0.24f).toInt().let { if (it % 2 == n % 2) it else it + 1 }
            val from = (n - hole) / 2
            fun eye(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
            fun on(x: Int, y: Int) = x in 0 until n && y in 0 until n && grid[y][x] && !eye(x, y) && !(x in from until from + hole && y in from until from + hole)
            for (y in 0 until n) for (x in 0 until n) if (on(x, y)) {
                drawCircle(ink, u * 0.46f, Offset((x + 0.5f) * u, (y + 0.5f) * u))
                // Los que se tocan se unen: queda en trazos redondeados y se lee mejor
                if (on(x + 1, y)) drawRect(ink, Offset((x + 0.5f) * u, (y + 0.04f) * u), Size(u, u * 0.92f))
                if (on(x, y + 1)) drawRect(ink, Offset((x + 0.04f) * u, (y + 0.5f) * u), Size(u * 0.92f, u))
            }
            for ((ex, ey) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
                val o = Offset(ex * u, ey * u)
                drawRoundRect(ink, o, Size(7 * u, 7 * u), CornerRadius(2.2f * u))
                drawRoundRect(Color.White, o + Offset(u, u), Size(5 * u, 5 * u), CornerRadius(1.4f * u))
                drawRoundRect(ink, o + Offset(2 * u, 2 * u), Size(3 * u, 3 * u), CornerRadius(1f * u))
            }
        }
        Image(logo, null, Modifier.size(size * 0.17f).clip(RoundedCornerShape(size / 24)))
    }
}
