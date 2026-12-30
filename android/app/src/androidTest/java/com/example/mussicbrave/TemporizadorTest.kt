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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** El temporizador por canciones con el fundido puesto: suenan dos, para al acabar la segunda y la tercera no llega a oírse (con música de verdad). */
@RunWith(AndroidJUnit4::class)
class TemporizadorTest {
    @Test
    fun dosCanciones() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val fade = settings.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0)
        val songs = PlaylistDatabaseHelper(context).use { it.getRecentHistory(40) }.filter { it.id.length == 11 && !Podcasts.isEpisode(it.id) }.take(6)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("TemporizadorTest", "error: $it") }) }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ms: Long = 25_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("TemporizadorTest", "$what: ${ok()} (${System.currentTimeMillis() - t} ms, canción ${player.currentMediaItemIndex}, ${player.currentPosition}/${player.duration})")
                    assertTrue(what, ok())
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, 5).apply()
                    player.shuffleModeEnabled = false; player.repeatMode = Player.REPEAT_MODE_OFF
                    c.playFrom(songs, 0, "prueba")
                    until("suena la primera") { player.isPlaying && player.duration != C.TIME_UNSET }
                    val first = player.currentMediaItem!!.mediaId
                    SleepTimer.setSongs(2)
                    player.seekTo(player.duration - 9_000)
                    until("pasa a la segunda") { player.currentMediaItem!!.mediaId != first }
                    assertEquals(SleepTimer.State.EndOfSong, SleepTimer.state.value)
                    delay(3_000); until("suena la segunda") { player.isPlaying && player.duration != C.TIME_UNSET }
                    val second = player.currentMediaItem!!.mediaId
                    Runtime.getRuntime().exec(arrayOf("logcat", "-c")).waitFor()
                    player.seekTo(player.duration - 9_000)
                    until("para al acabar") { !player.playWhenReady }
                    assertEquals(second, player.currentMediaItem!!.mediaId)
                    val log = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-s", "Crossfade:D")).inputStream.bufferedReader().readText()
                    assertFalse("la tercera no se oye: $log", "empieza fundido" in log)
                    until("queda quitado") { SleepTimer.state.value == SleepTimer.State.Off }
                } finally {
                    SleepTimer.cancel(); player.pause(); PlaybackService.privateSession = privada
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, fade).apply()
                }
            }
        }
    }
}
