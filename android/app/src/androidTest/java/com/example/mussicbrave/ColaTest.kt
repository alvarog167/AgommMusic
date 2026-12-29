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

/** La cola con el aleatorio puesto: suenan todas, «a continuación» es la siguiente, y repetir la cola (solo emulador, en modo avión: las canciones no existen). */
@RunWith(AndroidJUnit4::class)
class ColaTest {
    private fun song(id: String) = Song(id, id, "Prueba", "https://i.ytimg.com/vi/$id/hqdefault.jpg")

    @Test
    fun cola() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("ColaTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < 10_000) delay(20)
                    Log.e("ColaTest", "$what: ${ok()}")
                    assertTrue(what, ok())
                }
                player.volume = 0f
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true // que la prueba no ensucie el historial
                try {
                    c.autoplay = false
                    val ids = (0 until 30).map { "prueba%05d".format(it) }
                    fun next() = c.upcoming().map { it.id }

                    repeat(8) { k ->
                        c.playShuffled(ids.map(::song), "prueba"); player.pause(); delay(400)
                        assertEquals("vez $k: suenan todas las demás", ids.toSet() - player.currentMediaItem!!.mediaId, next().toSet())
                        assertEquals(29, next().size)
                        assertEquals("la siguiente es la que se enseña", next().first(), c.nextSong?.id)
                    }
                    c.playNext(song("nueva000001")); until("a continuación") { next().firstOrNull() == "nueva000001" && c.nextSong?.id == "nueva000001" }
                    val far = next()[20]
                    c.playNext(song(far)); until("se adelanta, sin repetirse") { next().first() == far && next().count { it == far } == 1 }
                    c.addToQueue(song("ultima00001")); until("al final") { next().last() == "ultima00001" }
                    val before = next()
                    val undo = c.clearUpcoming(); until("vaciar") { next().isEmpty() && player.mediaItemCount >= 1 }
                    undo(); until("deshacer") { next() == before }
                    c.moveInQueue(0, 5); until("mover") { next()[5] == before[0] && next()[0] == before[1] }
                    c.removeFromQueue(5); until("quitar") { before[0] !in next() }

                    // Lo puesto a mano no se pierde al tocar otra lista
                    var lost: List<Song> = emptyList(); c.onQueueLost = { lost = it }
                    player.shuffleModeEnabled = false; c.playFrom(ids.take(3).map(::song), 0, "prueba"); player.pause(); until("otra lista") { next().size == 2 }
                    c.playNext(song("mia00000001")); c.addToQueue(song("mia00000002")); until("las mías") { next().size == 4 }
                    lost = emptyList(); c.playFrom(ids.drop(5).take(3).map(::song), 0, "prueba"); player.pause()
                    assertEquals("avisa", listOf("mia00000001", "mia00000002"), lost.map { it.id })
                    until("la nueva") { next() == ids.drop(6).take(2) }
                    c.playNext(lost); until("recuperadas") { next() == listOf("mia00000001", "mia00000002") + ids.drop(6).take(2) }
                    lost = emptyList(); c.playFrom((ids.take(2) + "mia00000001" + "mia00000002").map(::song), 0, "prueba"); player.pause()
                    assertTrue("ya van en la nueva", lost.isEmpty())

                    // Aleatorio a mitad de una lista: todas menos las ya escuchadas
                    c.shuffle = false; delay(200)
                    c.playFrom(ids.map(::song), 10, "prueba"); delay(300)
                    player.pause()
                    player.seekToNextMediaItem(); delay(200); player.seekToNextMediaItem(); delay(200)
                    c.shuffle = true
                    until("a mitad") { next().size == 27 && next().toSet() == ids.toSet() - ids[10] - ids[11] - ids[12] }

                    // Repetir la cola
                    c.shuffle = false; c.autoplay = true
                    c.playFrom(ids.take(3).map(::song), 2, "prueba"); player.pause()
                    c.cycleRepeat(); until("repetir todo") { c.repeat == Player.REPEAT_MODE_ALL && player.nextMediaItemIndex == 0 }
                    delay(3000); assertEquals("no añade nada", 3, player.mediaItemCount)
                    c.cycleRepeat(); until("repetir una") { c.repeat == Player.REPEAT_MODE_ONE }
                    c.cycleRepeat(); until("sin repetir") { c.repeat == Player.REPEAT_MODE_OFF && player.nextMediaItemIndex == C.INDEX_UNSET || player.mediaItemCount > 3 }
                } finally { PlaybackService.privateSession = privada; c.autoplay = true; player.stop() }
            }
            scenario.onActivity { player.release() }
        }
    }
}
