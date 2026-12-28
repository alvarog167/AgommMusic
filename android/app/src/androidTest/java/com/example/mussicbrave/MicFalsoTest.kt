package com.example.mussicbrave

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.Mic
import com.example.mussicbrave.playback.SoundTap
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Para mirar el asistente a mano sin micrófono: abre la app y le hace oír los sonidos que se vayan pidiendo en
 * /data/local/tmp/voz/di.txt (un nombre por línea; «fin» para acabar). Con «eco 5», el micrófono oye además lo que está
 * sonando de verdad en la app, como si saliera por el altavoz, 5 dB más fuerte que la voz. Sin ese archivo, se salta.
 */
@RunWith(AndroidJUnit4::class)
class MicFalsoTest {
    @Test fun abierto() {
        val orders = File("/data/local/tmp/voz/di.txt"); assumeTrue(orders.exists())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val queue = java.util.concurrent.ConcurrentLinkedQueue<ShortArray>(); val r = java.util.Random(3)
        val room = Room(); var next = SystemClock.elapsedRealtime()
        Mic.tape = { block ->
            next = maxOf(next + 80, SystemClock.elapsedRealtime() - 400); Thread.sleep((next - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            val b = queue.poll(); val music = room.hear()
            for (i in block.indices) block[i] = ((b?.get(i) ?: 0) + music[i] + r.nextGaussian() * 25).toInt().coerceIn(-32768, 32767).toShort()
            true
        }
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var done = 0; val end = System.currentTimeMillis() + 20 * 60_000
        while (System.currentTimeMillis() < end) {
            val lines = runCatching { orders.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
            if (lines.lastOrNull() == "fin") break
            while (done < lines.size) {
                if (lines[done].startsWith("eco ")) { room.above = lines[done++].substringAfter(' ').toFloatOrNull(); continue }
                val b = ByteBuffer.wrap(File("/data/local/tmp/voz/in/${lines[done++]}.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                val all = ShortArray((b.capacity() - 44) / 2) { b.getShort(44 + it * 2) }; val top = all.toList().chunked(320).map { c -> c.sumOf { it.toDouble() * it } / c.size }.let { p -> p.filter { it > p.max() / 100 }.average() }
                val g = VOICE / Math.sqrt(top); repeat(all.size / 1280) { i -> queue.add(ShortArray(1280) { (all[i * 1280 + it] * g).toInt().coerceIn(-32768, 32767).toShort() }) }
                repeat(6) { queue.add(ShortArray(1280) { (r.nextGaussian() * 25).toInt().toShort() }) }
            }
            Thread.sleep(200)
        }
        Mic.tape = null
    }

    /** Lo que llega al micrófono de lo que suena por el altavoz: más tarde, con eco y sin graves. */
    private class Room {
        /** Los decibelios que suena por encima de la voz. null: no se oye. */
        @Volatile var above: Float? = null
        private val dice = java.util.Random(7)
        private val walls = List(2) { FloatArray(LONG) { k -> ((if (k == 0) 1.0 else dice.nextGaussian() * .25) * Math.exp(-k / 250.0)).toFloat() }.let { h -> FloatArray(LONG) { k -> h[k] - if (k > 0) .9f * h[k - 1] else 0f } } }
        private val l = FloatArray(LONG + 641); private val r = FloatArray(LONG + 641); private val low = FloatArray(641); private val out = FloatArray(1280)
        private var tap: SoundTap? = null; private var jumps = 0; private var at = 0L; private var loud = 0f; private var many = 0

        fun hear(): FloatArray {
            out.fill(0f); val db = above ?: return out; val t = SoundTap.playing(tap) ?: return out
            if (t !== tap || t.jumps != jumps) { tap = t; jumps = t.jumps; at = t.count - 1500 }
            t.read(at - LONG, LONG + 641, l, r); at += 640
            var e = 0f
            for (i in low.indices) { var s = 0f; for (k in 0 until LONG) s += l[LONG + i - k] * walls[0][k] + r[LONG + i - k] * walls[1][k]; low[i] = s }
            for (i in 0 until 640) { out[2 * i] = low[i]; out[2 * i + 1] = (low[i] + low[i + 1]) / 2; e += out[2 * i].let { it * it } + out[2 * i + 1].let { it * it } }
            e /= out.size; if (e > 1e-8f) { many++; loud += (e - loud) / minOf(many, 60) }
            val g = if (loud > 0) VOICE * Math.pow(10.0, db / 20.0).toFloat() / kotlin.math.sqrt(loud) else 0f
            for (i in out.indices) out[i] *= g
            return out
        }
    }

    private companion object { const val LONG = 600; const val VOICE = 1000f }
}
