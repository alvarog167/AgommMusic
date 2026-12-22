package com.example.mussicbrave

import android.content.ComponentName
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

/** Con aleatorio, al llegar al último turno se añaden canciones parecidas y suenan después (necesita internet; solo emulador). */
@RunWith(AndroidJUnit4::class)
class ShuffleAutoplayTest {
    private fun turns(p: Player): List<String> {
        val t = p.currentTimeline
        return generateSequence(t.getFirstWindowIndex(true)) { t.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true) }
            .takeWhile { it != C.INDEX_UNSET }.map { p.getMediaItemAt(it).mediaId }.toList()
    }

    @Test
    fun keepsPlaying() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("ShuffleTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < 20_000) delay(20)
                    Log.e("ShuffleTest", "$what: ${ok()} en ${System.currentTimeMillis() - t} ms, cola ${player.mediaItemCount}")
                    assertTrue(what, ok())
                }
                player.volume = 0f
                c.autoplay = true
                val ids = listOf("p_sf9DFRgBE", "QguqESND8pk", "dN3y8kVNplA", "d-4hcL6S57s")
                player.shuffleModeEnabled = true
                // Empieza por la última de la lista: no es la última del aleatorio, no debe añadir nada todavía
                var tries = 0
                do {
                    c.playFrom(ids.map { Song(it, it, "Prueba", "https://i.ytimg.com/vi/$it/hqdefault.jpg") }, 3, "prueba"); delay(700)
                } while (!player.hasNextMediaItem() && tries++ < 15)
                until("suena") { player.isPlaying }
                delay(4000)
                assertEquals("añade antes de tiempo", 4, player.mediaItemCount)
                // Los turnos se apuntan antes de avanzar: en el último añade tan deprisa que ya no serían los de antes
                val before = turns(player)
                while (player.currentMediaItem!!.mediaId != before.last()) { player.seekToNextMediaItem(); delay(700) }
                until("añade parecidas") { player.mediaItemCount > 4 && player.hasNextMediaItem() }
                delay(500)
                val after = turns(player)
                assertEquals("las de antes, en su turno", before, after.take(4))
                assertEquals("todas después", player.mediaItemCount, after.size)
                assertEquals("sin repetir", after.size, after.toSet().size)
                // Al acabar la canción sigue sola con la primera añadida
                until("lista") { player.duration > 0 && player.isPlaying }
                player.seekTo(player.duration - 2000)
                until("sigue sola") { player.currentMediaItem?.mediaId == after[4] && player.isPlaying }
                player.stop()
            }
            scenario.onActivity { player.release() }
        }
    }
}
