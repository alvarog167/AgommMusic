package com.example.mussicbrave.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Lo que suena en las frecuencias de la voz, [RATE] veces por segundo. La voz va casi siempre en el
 * centro del estéreo, así que se descuenta lo que suena a los lados.
 */
class VoiceTrack(private val rate: Int, private val channels: Int) {
    private val step = (rate / 11025).coerceAtLeast(1)
    private val low = rate.toDouble() / step
    private val left = FloatArray(SIZE); private val right = FloatArray(SIZE)
    private var filled = 0; private var sumL = 0f; private var sumR = 0f; private var inStep = 0
    private var total = 0L; private var nextAt = 0.0
    private val edges = IntArray(BANDS + 1) { (200 * (4500.0 / 200).pow(it.toDouble() / BANDS) * SIZE / low).toInt() }
    private val out = Array(BANDS) { ArrayList<Float>(24_000) }

    fun add(pcm: java.nio.ShortBuffer, samples: Int) {
        var i = 0
        while (i + channels <= samples) {
            val l = pcm.get(i).toFloat(); val r = if (channels > 1) pcm.get(i + 1).toFloat() else l
            i += channels
            sumL += l; sumR += r
            if (++inStep < step) continue
            val at = (total % SIZE).toInt()
            left[at] = sumL / (step * 32768f); right[at] = sumR / (step * 32768f)
            sumL = 0f; sumR = 0f; inStep = 0; total++
            // El centro de la ventana, en su hora
            if (total >= nextAt + SIZE / 2) { frame(); nextAt += low / RATE }
        }
    }

    private val re = FloatArray(SIZE); private val im = FloatArray(SIZE)

    private fun frame() {
        val from = (total % SIZE).toInt()
        for (i in 0 until SIZE) { val j = (from + i) and (SIZE - 1); re[i] = left[j] * window[i]; im[i] = right[j] * window[i] }
        fft(re, im)
        for (b in 0 until BANDS) {
            var center = 0f; var sides = 0f
            for (k in edges[b]..max(edges[b], edges[b + 1] - 1)) {
                // Dos señales reales en una sola transformada: la izquierda y la derecha
                val n = (SIZE - k) and (SIZE - 1)
                val lr = (re[k] + re[n]) / 2; val li = (im[k] - im[n]) / 2; val rr = (im[k] + im[n]) / 2; val ri = (re[n] - re[k]) / 2
                center += (lr + rr) * (lr + rr) + (li + ri) * (li + ri); sides += (lr - rr) * (lr - rr) + (li - ri) * (li - ri)
            }
            out[b].add(ln(max(center - sides, 0f) + 1e-3f))
        }
    }

    fun bands(): Array<FloatArray> = Array(BANDS) { out[it].toFloatArray() }

    companion object {
        const val RATE = 100
        const val BANDS = 14
        private const val SIZE = 512
        private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
        private val cosines = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
        private val sines = FloatArray(SIZE / 2) { -sin(2 * PI * it / SIZE).toFloat() }

        private fun fft(re: FloatArray, im: FloatArray) {
            var j = 0
            for (i in 1 until SIZE) {
                var bit = SIZE shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val c = im[i]; im[i] = im[j]; im[j] = c }
            }
            var len = 2
            while (len <= SIZE) {
                val half = len / 2; val jump = SIZE / len
                var i = 0
                while (i < SIZE) {
                    for (k in 0 until half) {
                        val c = cosines[k * jump]; val s = sines[k * jump]
                        val xr = re[i + k + half] * c - im[i + k + half] * s; val xi = re[i + k + half] * s + im[i + k + half] * c
                        re[i + k + half] = re[i + k] - xr; im[i + k + half] = im[i + k] - xi
                        re[i + k] += xr; im[i + k] += xi
                    }
                    i += len
                }
                len *= 2
            }
        }
    }
}
