package com.example.mussicbrave

import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.EdgeSilence
import com.example.mussicbrave.playback.SoundTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** «Voz baja» en el reproductor de verdad: 1000 Hz en el centro (la voz) y 600 Hz a los lados, mientras suena. */
class VozBajaVivoTest {
    @Test fun bajaMientrasSuena() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext; val rate = 44100; val n = rate * 20
        val b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
        for (i in 0 until n) { val v = 8000 * sin(2 * PI * 1000 * i / rate); val s = 5000 * sin(2 * PI * 600 * i / rate); b.putShort((v + s).toInt().toShort()); b.putShort((v - s).toInt().toShort()) }
        val f = File(c.cacheDir, "vozbaja.wav").apply { writeBytes(b.array()) }
        SoundTap.wanted = true; Practice.clear()
        try {
            withContext(Dispatchers.Main) {
                val p = ExoPlayer.Builder(c, EdgeSilence.renderers(c)).build(); p.volume = 0f
                p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); p.prepare(); p.play(); kotlinx.coroutines.withTimeout(15_000) { while (!p.isPlaying) delay(5) }
                suspend fun levels(): Pair<Double, Double> {
                    delay(2_000); val tap = SoundTap.playing(null)!!; val k = 4000; val l = FloatArray(k); val r = FloatArray(k); tap.read(tap.count - k, k, l, r)
                    fun at(hz: Int): Double { var a = 0.0; var d = 0.0; for (i in 0 until k) { a += l[i] * cos(2 * PI * hz * i / SoundTap.RATE); d += l[i] * sin(2 * PI * hz * i / SoundTap.RATE) }; return hypot(a, d) / k }
                    return at(1000) to at(600)
                }
                val before = levels(); Practice.quiet("x", true); val quiet = levels(); Practice.quiet("x", false); val after = levels()
                Log.e("VozBajaVivoTest", "antes $before · baja $quiet · después $after")
                p.release()
                assertTrue(before.first > .05 && quiet.first < before.first / 10 && quiet.second > before.second * .95 && after.first > before.first * .95)
            }
        } finally { SoundTap.wanted = false; Practice.clear(); f.delete() }
    }
}
