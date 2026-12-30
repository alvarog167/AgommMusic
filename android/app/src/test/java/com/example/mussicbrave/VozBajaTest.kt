package com.example.mussicbrave

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.example.mussicbrave.playback.VoiceDown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** Bajar la voz: quita lo del centro, respeta los graves y lo de los lados, y apagado no toca nada. */
class VozBajaTest {
    private val rate = 44_100
    private fun tone(hz: Double, left: Double, right: Double, seconds: Double = 1.0): ShortArray =
        ShortArray((rate * seconds).toInt() * 2) { i -> (sin(2 * PI * hz * (i / 2) / rate) * 12_000 * if (i % 2 == 0) left else right).toInt().toShort() }

    private fun pass(p: VoiceDown, s: ShortArray): ShortArray {
        val out = ArrayList<Short>()
        s.toList().chunked(4096).forEach { part ->
            val b = ByteBuffer.allocateDirect(part.size * 2).order(ByteOrder.nativeOrder()); part.forEach(b::putShort); b.flip()
            p.queueInput(b); assertFalse(b.hasRemaining()); val o = p.output; while (o.remaining() >= 2) out += o.short
        }
        return out.toShortArray()
    }
    private fun make(mono: Boolean = false, on: () -> Boolean) = VoiceDown(on) { mono }.apply { configure(AudioFormat(rate, 2, C.ENCODING_PCM_16BIT)); flush() }
    /** Cuántos decibelios cambia la segunda mitad, ya asentado. */
    private fun change(hz: Double, l: Double, r: Double): Double {
        fun level(s: ShortArray) = sqrt(s.drop(s.size / 2).sumOf { it.toDouble() * it } / (s.size / 2))
        val s = tone(hz, l, r); return 20 * log10(level(pass(make { true }, s)).coerceAtLeast(1.0) / level(s))
    }

    @Test fun quitaLaVozYDejaLoDemas() {
        listOf(300.0, 500.0, 1000.0, 2000.0, 3000.0).forEach { val d = change(it, 1.0, 1.0); println("voz $it: $d dB"); assertTrue("$it: $d", d < -6) }
        listOf(50.0, 80.0).forEach { val d = change(it, 1.0, 1.0); println("grave $it: $d dB"); assertTrue("$it: $d", d > -4) }
        val side = change(1000.0, 1.0, -1.0); println("a los lados: $side dB"); assertTrue(side > -0.5)
    }

    @Test fun apagadoNoTocaNada() { val s = tone(700.0, 1.0, .6); assertTrue(s.contentEquals(pass(make { false }, s))) }

    @Test fun entraYSaleSinChasquidos() {
        var on = false; val p = make { on }; val s = tone(700.0, 1.0, 1.0, .5)
        val all = pass(p, s).toMutableList(); on = true; all += pass(p, s).toList(); on = false; all += pass(p, s).toList(); all += pass(p, s).toList()
        val jump = (2 until all.size).maxOf { kotlin.math.abs(all[it] - all[it - 2]) }; val normal = (2 until s.size).maxOf { kotlin.math.abs(s[it] - s[it - 2]) }
        println("salto mayor $jump, normal $normal"); assertTrue(jump < normal * 1.5)
        assertEquals(s.last(), all.last()) // y vuelve a sonar igual que siempre
    }

    private fun level(s: List<Short>) = sqrt(s.sumOf { it.toDouble() * it } / s.size)

    @Test fun enMonoSuenaLoMismoPorLosDosLados() {
        val s = tone(1000.0, 1.0, 0.0); val o = pass(make(true) { false }, s).toList().takeLast(rate)
        assertTrue(o.chunked(2).all { it[0] == it[1] }); assertEquals(level(s.toList().takeLast(rate)) / sqrt(2.0), level(o), 60.0)
    }

    /** Las dos cosas a la vez: se va la voz, pero no lo de los lados. */
    @Test fun enMonoYSinVoz() {
        val side = tone(600.0, 1.0, -1.0); val o = pass(make(true) { true }, side).toList().takeLast(rate)
        assertTrue(o.chunked(2).all { it[0] == it[1] }); assertTrue(level(o) > level(side.toList()) * .9)
        val voice = tone(1000.0, 1.0, 1.0); assertTrue(level(pass(make(true) { true }, voice).toList().takeLast(rate)) < level(voice.toList()) / 10)
    }

    @Test fun unTrozoVacioNoRompeNada() { listOf(true, false).forEach { on -> make { on }.apply { queueInput(androidx.media3.common.audio.AudioProcessor.EMPTY_BUFFER); assertFalse(output.hasRemaining()) } } }

    @Test fun monoNoEntra() { assertEquals(AudioFormat.NOT_SET, VoiceDown { true }.configure(AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))) }
}
