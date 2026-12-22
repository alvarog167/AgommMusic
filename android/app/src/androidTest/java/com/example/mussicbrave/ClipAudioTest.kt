package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.player.VideoSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Cambio entre el audio de la canción y el de su videoclip, con el servicio de verdad (necesita internet; solo emulador). */
@RunWith(AndroidJUnit4::class)
class ClipAudioTest {
    private var video by mutableStateOf(false)

    @Test
    fun clipAudio() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val player = MediaController.Builder(context, token).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { activity ->
                c = PlayerController(player, PlaybackStore(context), {}, { Log.e("ClipAudioTest", "error: $it") })
                activity.setContent { c.currentSong?.let { if (video) VideoSurface(it, c, Modifier.fillMaxSize()) } }
            }
            fun plays() = PlaylistDatabaseHelper(context).readableDatabase.rawQuery("SELECT COUNT(*) FROM play_events", null).use { it.moveToFirst(); it.getInt(0) }
            runBlocking(Dispatchers.Main) {
                fun state(name: String) = Log.e("ClipAudioTest", "$name: ${c.currentSong?.title} clip=${c.clip} seg=${c.currentPositionMs / 1000.0} de ${c.duration} estado=${player.playbackState} sonando=${player.isPlaying} orden=${order(player)}")
                suspend fun until(what: String, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < 20_000) delay(20)
                    Log.e("ClipAudioTest", "  $what: ${ok()} en ${System.currentTimeMillis() - t} ms")
                    assertTrue(what, ok())
                }
                player.volume = 0f
                val songs = listOf("p_sf9DFRgBE" to "Columbia", "QguqESND8pk" to "Como Camarón", "dN3y8kVNplA" to "DESPECHÁ", "d-4hcL6S57s" to "Caminando por la vida")
                    .map { (id, t) -> Song(id, t, "Prueba", "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
                player.shuffleModeEnabled = true
                c.playFrom(songs, 0, "prueba"); until("suena la canción") { player.isPlaying }
                c.seek(60f); delay(3000); state("canción en 1:00")
                val before = withContext(Dispatchers.IO) { plays() }; val turns = order(player); val at = c.currentPositionMs
                video = true; val t = System.currentTimeMillis()
                until("audio del videoclip") { c.clip != null && player.isPlaying && c.duration > 200 }
                assertTrue("mismo segundo", c.currentPositionMs - at in -500..(System.currentTimeMillis() - t + 1000))
                delay(4000); state("vídeo"); assertEquals("mismo turno en el aleatorio", turns, order(player))
                assertEquals("cuenta como otra escucha", before, withContext(Dispatchers.IO) { plays() })
                c.pause(); delay(500); video = false; c.useSongs(true); until("canción en pausa") { c.clip == null && c.duration in 180f..190f }
                assertTrue("sigue en pausa", !player.isPlaying && c.currentPositionMs > 60_000); state("canción en pausa")
                c.togglePlayPause(); until("sigue") { player.isPlaying }
                video = true; until("otra vez vídeo") { c.clip != null && player.isPlaying }; delay(4000); state("vídeo")
                repeat(3) {
                    if (!player.hasNextMediaItem()) return@repeat // le ha tocado el último turno del aleatorio
                    c.next(); until("siguiente") { player.isPlaying }; state("nada más pasar"); delay(6000); state("siguiente")
                    com.example.mussicbrave.playback.VideoFinder.known(c.currentSong!!.id).let { Log.e("ClipAudioTest", "  encontrado: ${it?.videoId} clip=${it?.clip}") }
                    assertTrue("avanza", c.currentPositionMs in 4_000..8_000)
                    // A veces YouTube da otro videoclip oficial que sí dura lo mismo: entonces no hace falta su audio
                    assertEquals(com.example.mussicbrave.playback.VideoFinder.known(c.currentSong!!.id)?.clip, c.clip)
                }
                c.seek(c.duration - 5); delay(2000); state("casi al final")
                video = false; c.useSongs(true); until("canción") { c.clip == null && player.isPlaying }; assertNull(c.clip); state("fin")
                player.stop(); player.clearMediaItems()
            }
            scenario.onActivity { c.release(); player.release() }
        }
    }

    private fun order(player: MediaController): List<String> {
        val t = player.currentTimeline
        return generateSequence(t.getFirstWindowIndex(true)) { t.getNextWindowIndex(it, androidx.media3.common.Player.REPEAT_MODE_OFF, true) }
            .takeWhile { it >= 0 }.map { player.getMediaItemAt(it).mediaId }.toList()
    }
}
