package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.YearPage
import com.example.mussicbrave.ui.YearSound
import com.example.mussicbrave.ui.YearStory
import com.example.mussicbrave.ui.theme.SpotifyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** La música de «Tu año»: suena la de cada pantalla, no cuenta como escucha y lo que sonaba vuelve al salir (solo emulador, con internet). */
@RunWith(AndroidJUnit4::class)
class AnoMusicaTest {
    @Test
    fun suena() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        val songs = listOf(s("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd"), s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi"), s("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), s("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"), s("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson"), s("hT_nvWreIhg", "Counting Stars", "OneRepublic"))
        val y = TasteEngine.currentYear()
        val plays = songs.flatMapIndexed { i, x -> (0 until 60 - i * 9).map { k -> PlayEvent(x, LocalDate.of(y, 1 + k % 6, 1 + k % 28).atTime(12 + i, k % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 200_000L, 0L, false) } }
        val recap = TasteEngine.yearRecap(y, plays); val db = PlaylistDatabaseHelper(context)
        val open = mutableStateOf(false)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { a -> c = PlayerController(player, PlaybackStore(context), {}, { Log.e("AnoMusica", "error: $it") }); a.setContent { SpotifyTheme { if (open.value) YearStory(recap, plays, 0, { _, _, _ -> }, { open.value = false }) } } }
            runBlocking(Dispatchers.Main) {
                suspend fun until(what: String, ms: Long = 40_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis()
                    while (!ok() && System.currentTimeMillis() - t < ms) delay(20)
                    Log.e("AnoMusica", "$what: ${ok()} en ${System.currentTimeMillis() - t} ms")
                    assertTrue(what, ok())
                }
                val privada = PlaybackService.privateSession; PlaybackService.privateSession = true
                try {
                    val before = withContext(Dispatchers.IO) { db.getPlayEvents(0L, 100_000).size }
                    c.shuffle = false; c.playFrom(listOf(songs[5]), 0, "prueba")
                    until("suena lo tuyo") { player.isPlaying && player.currentPosition > 1500 }
                    PlaybackService.privateSession = false // desde aquí, si algo contara, se vería
                    open.value = true
                    until("suena la historia") { YearSound.last?.song != null }
                    until("y lo tuyo se para") { !player.isPlaying }
                    val at = player.currentPosition; val snd = YearSound.last!!; val w = YearSound.walk!!
                    // Deprisa, adelante y atrás: nada se rompe
                    repeat(3) { repeat(w.pages.size - 1) { w.next(); delay(330) }; repeat(w.pages.size - 1) { w.back(); delay(180) } }
                    for (p in w.pages.indices) {
                        w.go(p); delay(300)
                        val first = when (w.now) { YearPage.GUESS, YearPage.SONG, YearPage.END -> songs[0].id; YearPage.COUNT -> songs[4].id; else -> null }
                        delay(700); until("${w.now}", 25_000) { if (first != null) snd.song?.id == first else snd.song != null }
                        if (w.now == YearPage.SONG) until("la letra", 15_000) { snd.line.isNotEmpty() }
                        if (w.now < YearPage.GUESS) assertTrue("${w.now}: la del año no se adelanta", snd.song?.id != songs[0].id || w.now == YearPage.ARTIST)
                    }
                    // Fuera de la app se calla, y al volver sigue
                    withContext(Dispatchers.Default) { scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED) }; delay(500); assertTrue("fuera, en pausa", w.paused)
                    withContext(Dispatchers.Default) { scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED) }; delay(500); assertTrue("vuelve", !w.paused)
                    open.value = false
                    until("al salir vuelve lo tuyo") { player.isPlaying && player.currentMediaItem?.mediaId == songs[5].id && player.currentPosition in at..at + 5000 }
                    PlaybackService.privateSession = true
                    assertEquals("nada cuenta como escucha", before, withContext(Dispatchers.IO) { db.getPlayEvents(0L, 100_000).size })
                } finally { PlaybackService.privateSession = privada; player.stop(); player.clearMediaItems() }
            }
        }
    }
}
