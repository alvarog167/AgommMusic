package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** Cuánto se equivoca la posición de la canción al empezar, al saltar y al volver de una pausa, frente a la que queda al rato. */
@RunWith(AndroidJUnit4::class)
class PosicionTest {
    @Test
    fun posicion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainActivity::class.java).use {
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            runBlocking(Dispatchers.Main) {
                val c = PlayerController(player, PlaybackStore(context), {}, { Log.e("PosicionTest", "error: $it") })
                player.volume = 0f
                suspend fun watch(name: String) {
                    val began = System.nanoTime(); while (!player.isPlaying && System.nanoTime() - began < 15e9) delay(5)
                    val t0 = System.nanoTime(); val seen = ArrayList<Pair<Long, Double>>(); val old = ArrayList<Pair<Long, Double>>(); val raw = ArrayList<Pair<Long, Double>>(); val told = ArrayList<Pair<Long, Double>>(); val smooth = ArrayList<Pair<Long, Double>>(); val clock = com.example.mussicbrave.ui.player.SongClock(c)
                    while (System.nanoTime() - t0 < 9e9) { val t = System.nanoTime(); val real = PlaybackService.live!!.currentPosition; val e = (t - t0) / 1_000_000; raw += e to real - (t - t0) / 1e6; told += e to player.currentPosition - (t - t0) / 1e6; smooth += e to clock.now(t) - (t - t0) / 1e6; seen += (t - t0) / 1_000_000 to (c.currentPositionMs - real).toDouble(); old += (t - t0) / 1_000_000 to (player.currentPosition - real).toDouble(); delay(15) }
                    fun line(x: List<Pair<Long, Double>>) = listOf(50, 300, 700, 1500, 2500, 3500, 5000, 7000).joinToString { m -> "%.0f".format(x.first { it.first >= m }.second) } + " · peor ${"%.0f".format(x.maxOf { kotlin.math.abs(it.second) })}"
                    fun steady(x: List<Pair<Long, Double>>): String { val y = x.filter { it.first > 1000 }.map { it.second }.sorted(); val m = y[y.size / 2]; return "%.0f…%.0f".format(y[y.size / 20] - m, y[y.size * 19 / 20] - m) + " saltos>40ms ${x.zipWithNext().count { (a, b) -> kotlin.math.abs(a.second - b.second) > 40 }}" }
                    Log.e("PosicionTest", "$name, regularidad → reproductor ${steady(raw)} | mando ${steady(told)} | reloj de la letra ${steady(smooth)}")
                    Log.e("PosicionTest", "$name, error en ms → antes: ${line(old)} | ahora: ${line(seen)}")
                }
                c.playFrom(listOf(Song("BBUrPlgHWMo", "Sensualidad", "Bad Bunny", "")), 0, "prueba"); watch("al empezar")
                c.seek(60f); delay(30); watch("al saltar"); c.pause(); delay(800); c.togglePlayPause(); watch("al volver")
                player.stop()
            }
        }
    }
}
