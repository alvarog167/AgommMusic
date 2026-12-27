package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.NoSignal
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

/** Sin cobertura la canción espera en su sitio, y al volver sigue sola (solo emulador, con internet). */
@RunWith(AndroidJUnit4::class)
class SinRedTest {
    private fun plane(on: Boolean) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cmd connectivity airplane-mode " + if (on) "enable" else "disable").close()

    @Test
    fun espera() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("SinRedTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ms: Long = 25_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("SinRedTest", "$what: ${ok()} en ${System.currentTimeMillis() - t} ms")
                    assertTrue(what, ok())
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    player.volume = 0f; c.shuffle = false
                    // Canciones de verdad que no estén ya guardadas de otras veces
                    val songs = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        YouTubeRepository.radio("p_sf9DFRgBE").shuffled().filter { com.example.mussicbrave.playback.AudioCache.streaming(context).getCachedSpans(it.id).isEmpty() }.take(6)
                    }
                    val ids = songs.map { it.id }
                    assertEquals(6, ids.size)
                    c.playFrom(songs, 0, "prueba")
                    until("suena") { player.isPlaying }
                    plane(true); until("sin red") { !NoSignal.online(context) }
                    player.seekToDefaultPosition(3)
                    delay(14_000)
                    assertEquals("sigue en la misma", ids[3], player.currentMediaItem?.mediaId)
                    assertTrue("esperando, no parada", player.playWhenReady && !player.isPlaying)
                    plane(false); until("sigue sola") { player.isPlaying }
                    assertEquals(ids[3], player.currentMediaItem?.mediaId)
                } finally { plane(false); PlaybackService.privateSession = privada; player.stop() }
            }
            scenario.onActivity { player.release() }
        }
    }
}
