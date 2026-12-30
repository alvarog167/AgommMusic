package com.example.mussicbrave

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.playback.SleepTimer
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Las canciones recortadas, con música de verdad: empiezan y acaban en su sitio, con y sin fundido, repitiendo una y con el temporizador. */
@RunWith(AndroidJUnit4::class)
class RecorteTest {
    private val songs = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "kJQP7kiw5Fk" to "Despacito", "9bZkp7q19f0" to "Gangnam Style").map { (id, t) -> Song(id, t, "Prueba", "") }

    @Test
    fun empiezaYAcaba() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val fade = settings.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("RecorteTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                fun now() = player.currentMediaItem!!.mediaId
                suspend fun until(what: String, ms: Long = 25_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("RecorteTest", "$what: ${ok()} (${System.currentTimeMillis() - t} ms, ${player.currentMediaItemIndex}, ${player.currentPosition}/${player.duration})")
                    assertTrue(what, ok())
                }
                val (a, b) = songs.map { it.id }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0).apply()
                    player.shuffleModeEnabled = false; player.repeatMode = Player.REPEAT_MODE_OFF
                    Cuts.set(a, 30_000, 60_000, 213_000); Cuts.set(b, 45_000, 80_000, 281_000)
                    c.playFrom(songs, 0, "prueba")
                    until("empieza en su sitio") { now() == a && player.isPlaying && player.duration != C.TIME_UNSET && player.currentPosition in 29_900..32_000 }
                    player.seekTo(5_000); until("lo de antes no suena", 3_000) { player.currentPosition in 29_900..32_000 }
                    player.seekTo(100_000); delay(1_500); assertTrue("más allá, adrede, sigue sonando", now() == a && player.currentPosition in 100_000..103_000)
                    player.seekTo(56_000); until("acaba en su sitio y pasa", 8_000) { now() == b }
                    until("la segunda, en su sitio", 8_000) { player.isPlaying && player.currentPosition in 44_900..47_000 }
                    // Repitiendo una
                    player.repeatMode = Player.REPEAT_MODE_ONE; player.seekTo(76_000); delay(1_000)
                    until("se repite desde su principio", 8_000) { now() == b && player.isPlaying && player.currentPosition in 44_900..47_000 }
                    player.repeatMode = Player.REPEAT_MODE_OFF
                    // Con el temporizador al acabar la canción
                    SleepTimer.setSongs(1); player.seekTo(77_000); until("para al acabar", 8_000) { !player.playWhenReady }; assertEquals(b, now()); SleepTimer.cancel()
                    // Con fundido: se mezcla antes del corte y la siguiente entra por el suyo
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, 5).apply()
                    Runtime.getRuntime().exec(arrayOf("logcat", "-c")).waitFor()
                    c.playFrom(songs, 0, "prueba dos"); until("otra vez la primera") { now() == a && player.isPlaying && player.currentPosition in 29_900..32_000 }
                    player.seekTo(52_000); until("pasa con fundido", 12_000) { now() == b }
                    until("por donde iba el fundido", 6_000) { player.isPlaying && player.currentPosition in 47_000..54_000 }; delay(2_500)
                    val log = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-s", "Crossfade:D")).inputStream.bufferedReader().readText(); Log.e("RecorteTest", log)
                    assertTrue("se funde", "empieza fundido" in log && "relevo hecho" in log)
                    // Quitarlo se nota al momento
                    Cuts.remove(b); player.seekTo(10_000); delay(1_500); assertTrue("suena entera", player.currentPosition in 10_000..13_000)
                } finally {
                    listOf(a, b).forEach { Cuts.remove(it) }; SleepTimer.cancel(); player.pause(); player.repeatMode = Player.REPEAT_MODE_OFF; PlaybackService.privateSession = privada
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, fade).apply()
                }
            }
        }
    }
}
