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
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Practicar una canción (con música de verdad): el trozo se repite en su sitio, también el del final, y con la siguiente todo vuelve a ser como siempre. */
@RunWith(AndroidJUnit4::class)
class PracticaTest {
    private val songs = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "kJQP7kiw5Fk" to "Despacito", "9bZkp7q19f0" to "Gangnam Style").map { (id, t) -> Song(id, t, "Prueba", "") }

    @Test
    fun trozoYVelocidad() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val fade = settings.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("PracticaTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ms: Long = 25_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("PracticaTest", "$what: ${ok()} (${System.currentTimeMillis() - t} ms, ${player.currentMediaItemIndex}, ${player.currentPosition}/${player.duration}, ×${player.playbackParameters.speed})")
                    assertTrue(what, ok())
                }
                /** Lo más lejos que llega y las veces que vuelve, en [ms]. */
                suspend fun listen(ms: Long): Pair<Long, Int> {
                    var max = 0L; var back = 0; var st = 0; var last = player.currentPosition; val t = System.currentTimeMillis()
                    while (System.currentTimeMillis() - t < ms) { val p = player.currentPosition; if (p < last - 700) { back++; Log.e("PracticaTest", "vuelve de $last a $p a los ${System.currentTimeMillis() - t} ms") }; if (player.playbackState != st) { st = player.playbackState; Log.e("PracticaTest", "estado $st en $p a los ${System.currentTimeMillis() - t} ms") }; last = p; max = maxOf(max, p); delay(15) }
                    Log.e("PracticaTest", "llega a $max, vuelve $back veces"); return max to back
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, 6).apply()
                    player.shuffleModeEnabled = false; player.repeatMode = Player.REPEAT_MODE_OFF
                    c.playFrom(songs, 0, "prueba")
                    until("suena") { player.isPlaying && player.duration != C.TIME_UNSET }
                    val id = player.currentMediaItem!!.mediaId
                    Practice.speed(id, 0.8f); until("más lenta", 2_000) { player.playbackParameters.speed == 0.8f }
                    Practice.loop(id, 20_000, 23_000); until("va al trozo", 5_000) { player.currentPosition in 19_900..23_000 }
                    delay(500)
                    listen(9_000).let { (max, back) -> assertTrue("no se pasa: $max", max in 22_500..23_250); assertTrue("vuelve: $back", back in 2..3) }
                    // El final del todo: no pasa a la siguiente ni funde
                    Practice.speed(id, 1f); Practice.loop(id, player.duration - 4_000, player.duration)
                    until("va al final", 8_000) { player.currentPosition > player.duration - 4_100 && player.isPlaying }
                    listen(9_000).let { (_, back) -> assertTrue("vuelve al final: $back", back >= 1) }
                    assertEquals(id, player.currentMediaItem!!.mediaId)
                    Practice.unloop(id); Practice.speed(id, 1.25f)
                    until("más rápida", 2_000) { player.playbackParameters.speed == 1.25f }
                    // El tono, sin tocar la velocidad ni parar la música
                    player.seekTo(60_000); until("a la mitad") { player.isPlaying && player.currentPosition > 60_200 }
                    Practice.tone(id, 3); until("más aguda", 2_000) { player.playbackParameters.let { it.speed == 1.25f && it.pitch in 1.18f..1.20f } }
                    player.currentPosition.let { at -> delay(2_000); assertTrue("sigue sonando", player.isPlaying && player.currentPosition in at + 1_800..at + 3_200) }
                    Practice.tone(id, -20); until("tope", 2_000) { player.playbackParameters.pitch in 0.70f..0.71f }
                    player.seekToNextMediaItem()
                    until("la siguiente, normal") { player.currentMediaItem!!.mediaId != id && player.isPlaying && player.playbackParameters.speed == 1f && player.playbackParameters.pitch == 1f }
                    assertEquals(null, Practice.state.value)
                } finally {
                    Practice.clear(); player.pause(); PlaybackService.privateSession = privada
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, fade).apply()
                }
            }
        }
    }
}
