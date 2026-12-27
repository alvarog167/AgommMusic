package com.example.mussicbrave

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AudioCache
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Si YouTube no tiene una canción, suena la misma desde otro sitio; y las de SoundCloud suenan y tienen radio (solo emulador, con internet). */
@RunWith(AndroidJUnit4::class)
class RespaldoVivoTest {
    @Test
    fun suenaDesdeOtroSitio() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val moves = context.getSharedPreferences("audio_moves", Context.MODE_PRIVATE)
        val gone = Song("AAAAAAAAAA0", "Columbia", "Quevedo", "https://i.ytimg.com/vi/x/hqdefault.jpg")
        val moved = gone.copy(id = "AAAAAAAAAA2")
        val nobody = Song("AAAAAAAAAA1", "Canción inventada que nadie ha hecho", "Zxqwv Prueba", gone.thumbnailUrl)
        val fakes = listOf(gone, moved, nobody).map { it.id }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("Respaldo", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ms: Long = 40_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("Respaldo", "$what: ${ok()} en ${System.currentTimeMillis() - t} ms")
                    assertTrue(what, ok())
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    player.volume = 0f; c.shuffle = false
                    val cloud = withContext(Dispatchers.IO) { Spare.onSoundCloud(gone, 0)!!.song }
                    moves.edit().putString(moved.id, cloud.id).commit()
                    c.playFrom(listOf(gone, moved, cloud, nobody, gone), 0, "prueba")
                    until("la que YouTube no tiene") { player.isPlaying && player.currentPosition > 500 }
                    assertEquals(gone.id, player.currentMediaItem?.mediaId)
                    assertTrue("la encontró en otro sitio", moves.getString(gone.id, null) != null)
                    Log.e("Respaldo", "${gone.id} → ${moves.getString(gone.id, null)}, ${player.duration / 1000} s")
                    player.seekToDefaultPosition(1)
                    until("con el audio de SoundCloud") { player.isPlaying && player.currentMediaItem?.mediaId == moved.id && player.currentPosition > 500 }
                    player.seekTo(120_000); until("y salta") { player.isPlaying && player.currentPosition in 120_300..130_000 }
                    player.seekToDefaultPosition(2)
                    until("una de SoundCloud") { player.isPlaying && player.currentMediaItem?.mediaId == cloud.id && player.currentPosition > 500 }
                    player.seekToDefaultPosition(3)
                    until("si nadie la tiene, pasa a la siguiente") { player.isPlaying && player.currentMediaItemIndex == 4 }
                    assertEquals(null, moves.getString(nobody.id, null))
                    val radio = withContext(Dispatchers.IO) { YouTubeMusic.radio(cloud.id) }
                    assertTrue("tiene radio", radio.size > 5)
                } finally {
                    PlaybackService.privateSession = privada; player.stop(); player.clearMediaItems()
                    withContext(Dispatchers.IO) { fakes.forEach { AudioCache.forget(it) } }
                    moves.edit().apply { fakes.forEach(::remove) }.commit()
                }
            }
        }
    }
}
