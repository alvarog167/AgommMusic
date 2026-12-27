package com.example.mussicbrave

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.EdgeSilence
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** El silencio de los bordes se salta; el de en medio, no. Con un audio hecho aquí mismo. */
@RunWith(AndroidJUnit4::class)
class SilencioTest {
    /** 3 s callado, tono hasta el segundo 45 (con 2 s callado en el 18) y 4 s callado al final. */
    private fun sound(f: File) {
        val rate = 44100; val n = rate * 49
        val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) { val t = i.toDouble() / rate; val on = t in 3.0..18.0 || t in 20.0..45.0; b.putShort(if (on) (6000 * Math.sin(2 * Math.PI * 440 * t)).toInt().toShort() else 0) }
        f.writeBytes(b.array())
    }

    private suspend fun time(skip: Boolean): Triple<Long, Long, Long> {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val f = File(c.cacheDir, "silencio.wav")
        val p = ExoPlayer.Builder(c, EdgeSilence.renderers(c)).build()
        val e = EdgeSilence(p, CoroutineScope(Dispatchers.Main)).apply { enabled = skip; start() }
        p.volume = 0f; p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); p.prepare(); p.play()
        while (!p.isPlaying) delay(5)
        suspend fun until(ms: Long): Long { val t = SystemClock.elapsedRealtime(); while (p.currentPosition < ms && p.playbackState != Player.STATE_ENDED) delay(10); return SystemClock.elapsedRealtime() - t }
        val start = until(5_000)
        p.seekTo(16_500); delay(300); while (!p.isPlaying) delay(5)
        val middle = until(21_000)
        p.seekTo(43_000); delay(300); while (!p.isPlaying) delay(5)
        val t = SystemClock.elapsedRealtime(); while (p.playbackState != Player.STATE_ENDED) delay(10)
        val end = SystemClock.elapsedRealtime() - t
        e.release(); p.release()
        return Triple(start, middle, end)
    }

    /** Audios al azar, en mono y estéreo, por trozos de cualquier tamaño y cambiando el ajuste a mitad: nunca puede fallar. */
    @Test fun alAzar() {
        val r = java.util.Random(7); var cut = 0; val until = SystemClock.elapsedRealtime() + 25_000; var n = 0
        while (n < 3000 && SystemClock.elapsedRealtime() < until) {
            n++
            val ch = 1 + r.nextInt(2); val rate = intArrayOf(8000, 44100, 48000)[r.nextInt(3)]
            val p = EdgeSilence.skipper()
            p.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(rate, ch, androidx.media3.common.C.ENCODING_PCM_16BIT))
            p.setEnabled(true); p.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT)
            var inB = 0L; var outB = 0L
            fun drain() { while (true) { val o = p.output; if (!o.hasRemaining()) return; outB += o.remaining(); o.position(o.limit()) } }
            try {
                repeat(1 + r.nextInt(6)) {
                    val quiet = r.nextBoolean(); var left = (rate * (if (r.nextInt(4) == 0) r.nextInt(30) else r.nextInt(2500)) / 1000)
                    while (left > 0) {
                        val f = minOf(left, 1 + r.nextInt(4096)); left -= f
                        val b = ByteBuffer.allocateDirect(f * ch * 2).order(ByteOrder.nativeOrder())
                        repeat(f * ch) { b.putShort(if (quiet) (r.nextInt(150) - 75).toShort() else (r.nextInt(20000) - 10000).toShort()) }
                        b.flip(); inB += b.remaining()
                        while (b.hasRemaining()) { p.queueInput(b); drain() }
                    }
                }
                p.queueEndOfStream(); drain()
                assertTrue("ha salido más de lo que entró", outB <= inB)
                assertTrue("las cuentas de lo saltado", (inB - outB) / (ch * 2) == p.skippedFrames)
                if (outB < inB) cut++
            } catch (e: Exception) { throw AssertionError("caso $n: $rate Hz, $ch canales", e) }
        }
        Log.e("SilencioTest", "al azar: $n audios sin fallos, en $cut se ha saltado algo")
        assertTrue(cut > 20)
    }

    @Test fun bordes() = runBlocking(Dispatchers.Main) {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        sound(File(c.cacheDir, "silencio.wav"))
        val (no, yes) = withTimeout(60_000) { listOf(async { time(false) }, async { time(true) }).awaitAll() }
        Log.e("SilencioTest", "sin saltar $no | saltando $yes")
        // De los 3 s callados se deja 1: ahorra unos 2, décima arriba o abajo según arranque el sonido
        assertTrue("principio $no $yes", no.first - yes.first > 1_700)
        assertTrue("en medio $no $yes", Math.abs(no.second - yes.second) < 700)
        assertTrue("final $no $yes", no.third - yes.third > 2_500)
    }
}
