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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** «Solo los estribillos» con música y letras de verdad. */
@RunWith(AndroidJUnit4::class)
class EstribillosMusicaTest {
    private val songs = listOf(Triple("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), Triple("djV11Xbc914", "Take On Me", "a-ha"), Triple("9jK-NcRmVcw", "The Final Countdown", "Europe")).map { (id, t, a) -> Song(id, t, a, "") }

    @Test
    fun empiezaYAcaba() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val fade = settings.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("EstribillosMusicaTest", "error: $it") }, scope = kotlinx.coroutines.MainScope()) }
            runBlocking(Dispatchers.Main) {
                fun now() = player.currentMediaItem!!.mediaId
                suspend fun until(what: String, ms: Long = 25_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("EstribillosMusicaTest", "$what: ${ok()} (${System.currentTimeMillis() - t} ms, ${player.currentMediaItemIndex}, ${player.currentPosition}/${player.duration})")
                    assertTrue(what, ok())
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = false
                val db = PlaylistDatabaseHelper(context); val t0 = System.currentTimeMillis()
                fun cut() = Best.cut(now(), player.duration.coerceAtLeast(0))
                fun atHook() = player.isPlaying && player.duration != C.TIME_UNSET && cut()?.let { player.currentPosition in it.from - 100..it.from + 6_000 } == true
                try {
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0).apply()
                    player.shuffleModeEnabled = false; player.repeatMode = Player.REPEAT_MODE_OFF
                    c.playBest(songs, "prueba")
                    until("empieza por el estribillo") { Best.on && now() == songs[0].id && atHook() }
                    assertTrue(cut()!!.let { it.to - it.from } in 23_000L..38_000L); delay(3_000)
                    Runtime.getRuntime().exec(arrayOf("logcat", "-c")).waitFor()
                    player.seekTo(cut()!!.to - 5_000); until("pasa a la segunda", 12_000) { now() == songs[1].id }; until("por su estribillo", 6_000) { atHook() }; delay(3_000)
                    val log = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-s", "Crossfade:D")).inputStream.bufferedReader().readText()
                    assertTrue("se funden un poco: $log", "empieza fundido" in log && "relevo hecho" in log)
                    val told = db.getPlayEvents(t0, 10).firstOrNull { it.song.id == songs[0].id }; Log.e("EstribillosMusicaTest", "escucha: ${told?.listenedMs}")
                    assertTrue("cuenta lo que ha sonado", told != null && told.listenedMs in 3_000..20_000)
                    val at = player.currentPosition; Best.stop(); delay(1_500); assertTrue("enteras: sigue por donde va", player.currentPosition in at..at + 4_000 && cut() == null)
                    // La misma lista puesta de otra forma suena entera
                    c.playBest(songs, "prueba"); until("otra vez") { Best.on && atHook() }
                    c.playFrom(songs, 1, "prueba dos"); until("entera", 15_000) { now() == songs[1].id && player.isPlaying && player.currentPosition in 1..5_000 }; assertTrue(!Best.on)
                } finally {
                    Best.stop(); player.pause(); player.repeatMode = Player.REPEAT_MODE_OFF; PlaybackService.privateSession = privada
                    settings.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, fade).apply()
                }
            }
        }
    }
}
