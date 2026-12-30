package com.example.mussicbrave.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Practice
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Baja la voz para cantarla tú. Quien canta suele sonar igual por los dos lados: se quita lo que tienen en común, menos los
 * graves (bajo y bombo) y lo más agudo (platillos). En una canción mono, o con la voz a un lado, no hace milagros.
 * Y el sonido en mono ([mono]): lo mismo por los dos lados, para oírlo todo con un solo auricular.
 */
@OptIn(UnstableApi::class)
class VoiceDown(private val on: () -> Boolean = { Practice.state.value?.quiet == true }, private val single: () -> Boolean = { mono }) : BaseAudioProcessor() {
    private val low = Filter(); private val high = Filter()
    /** Cuánto se quita ahora, de 0 a 1: entra y sale poco a poco, sin chasquidos. */
    private var amount = 0f
    private var joined = 0f
    private var step = 0f

    override fun onConfigure(format: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (format.encoding != C.ENCODING_PCM_16BIT || format.channelCount != 2) return AudioProcessor.AudioFormat.NOT_SET
        low.low(LOW, format.sampleRate); high.high(minOf(HIGH, format.sampleRate * 0.45), format.sampleRate)
        step = 1f / (format.sampleRate * RAMP)
        return format
    }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return // el reproductor manda trozos vacíos, y ese no se puede copiar
        val out = replaceOutputBuffer(input.remaining())
        val goal = if (on()) 1f else 0f
        val join = if (single()) 1f else 0f
        if (goal == 0f && amount == 0f && join == 0f && joined == 0f) { out.put(input).flip(); return } // lo normal: se copia y ya
        while (input.remaining() >= 4) {
            val l = input.short.toDouble(); val r = input.short.toDouble()
            amount = near(amount, goal); joined = near(joined, join)
            val both = (l + r) / 2
            val voice = (both - low.next(both) - high.next(both)) * amount
            val a = l - voice; val b = r - voice
            // Sin la voz, un lado es el otro al revés: sumarlos lo borraría todo, así que se queda con uno
            val one = both + (a - both) * amount
            out.putShort(short(a + (one - a) * joined)); out.putShort(short(b + (one - b) * joined))
        }
        input.position(input.limit()); out.flip()
        if (amount == 0f) { low.clear(); high.clear() }
    }

    private fun near(v: Float, goal: Float) = if (goal > v) minOf(goal, v + step) else maxOf(goal, v - step)
    private fun short(v: Double): Short = v.coerceIn(-32768.0, 32767.0).toInt().toShort()

    /** Un filtro sencillo de segundo orden (Butterworth). */
    private class Filter {
        private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
        private var z1 = 0.0; private var z2 = 0.0

        fun low(hz: Double, rate: Int) = set(hz, rate) { c -> (1 - c) / 2 to 1 - c }
        fun high(hz: Double, rate: Int) = set(hz, rate) { c -> (1 + c) / 2 to -(1 + c) }
        private fun set(hz: Double, rate: Int, b: (Double) -> Pair<Double, Double>) {
            val w = 2 * PI * hz / rate; val c = cos(w); val alpha = sin(w) / sqrt(2.0); val a0 = 1 + alpha
            val (edge, middle) = b(c)
            b0 = edge / a0; b1 = middle / a0; b2 = edge / a0; a1 = -2 * c / a0; a2 = (1 - alpha) / a0; clear()
        }
        fun next(x: Double): Double { val y = b0 * x + z1; z1 = b1 * x - a1 * y + z2; z2 = b2 * x - a2 * y; return y }
        fun clear() { z1 = 0.0; z2 = 0.0 }
    }

    companion object {
        /** El ajuste «Sonido en mono». */
        @Volatile var mono = false
        private const val LOW = 140.0; private const val HIGH = 9_000.0; private const val RAMP = 0.15f
    }
}
