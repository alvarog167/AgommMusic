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
import com.example.mussicbrave.playback.LastQueue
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

/** «Volver a lo de antes» (con música de verdad): vuelve a la lista, a su canción y a su segundo. */
@RunWith(AndroidJUnit4::class)
class AntesTest {
    private val songs = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "kJQP7kiw5Fk" to "Despacito", "9bZkp7q19f0" to "Gangnam Style").map { (id, t) -> Song(id, t, "Prueba", "") }

    @Test
    fun volver() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val fade = settings.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("AntesTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ms: Long = 25_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("AntesTest", "$what: ${ok()} (${player.mediaItemCount} en la cola, ${System.currentTimeMillis() - t} ms, ${player.currentMediaItemIndex}, ${player.currentPosition}/${player.duration}, ×${player.playbackParameters.speed})")
                    assertTrue(what, ok())
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    player.shuffleModeEnabled = false; player.repeatMode = Player.REPEAT_MODE_OFF
                    c.playFrom(songs, 1, "Mi lista"); until("suena la lista") { player.isPlaying && player.currentMediaItemIndex == 1 && player.duration != C.TIME_UNSET }
                    c.seek(70f); until("va al 70") { player.isPlaying && player.currentPosition > 70_500 }
                    c.playFrom(listOf(songs[0]), 0, "Búsqueda"); until("suena otra") { player.isPlaying && player.currentMediaItem!!.mediaId == songs[0].id }
                    c.playFrom(listOf(songs[2]), 0, "Búsqueda"); until("y otra") { player.isPlaying && player.currentMediaItem!!.mediaId == songs[2].id }
                    assertEquals("Mi lista", LastQueue.was!!.source); assertEquals(songs[1].id, LastQueue.was!!.song.id)
                    c.playBefore()
                    until("vuelve") { player.isPlaying && player.mediaItemCount == 3 && player.currentMediaItemIndex == 1 && player.currentPosition in 70_000..78_000 }
                    assertEquals("Mi lista", c.source); assertEquals(null, LastQueue.was)
                } finally {
                    player.pause(); PlaybackService.privateSession = privada
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, fade).apply()
                }
            }
        }
    }
}
