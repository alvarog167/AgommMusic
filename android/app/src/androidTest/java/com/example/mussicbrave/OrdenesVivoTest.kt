package com.example.mussicbrave

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.*
import com.example.mussicbrave.ui.FloatLyrics
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.*
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Órdenes nuevas del asistente, cumplidas de verdad con una canción sonando (solo emulador, con internet y pocas búsquedas). */
@RunWith(AndroidJUnit4::class)
class OrdenesVivoTest {
    @Test
    fun lasCumple() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            lateinit var c: PlayerController
            scenario.onActivity { c = PlayerController(player, PlaybackStore(context), {}, { Log.e("OrdenesVivo", "error: $it") }) }
            var bad = 0; val private = PlaybackService.privateSession; PlaybackService.privateSession = true; val floating = FloatLyrics.on
            runBlocking(Dispatchers.Main) {
                val db = PlaylistDatabaseHelper(context); val finder = VoiceFinder(context, db); val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
                var put: VoiceFinder.Found? = null
                val hands = object : VoiceHands {
                    override fun pause() { player.pause() }
                    override fun resume() { player.play() }
                    override fun next() { player.seekToNextMediaItem() }
                    override fun previous() { player.seekToPreviousMediaItem() }
                    override fun play(found: VoiceFinder.Found) { put = found }
                    override fun tell(text: String) {}
                    override fun lost(what: String) {}
                }
                val orders = VoiceOrders(context, db, finder, scope, hands)
                suspend fun say(x: String, ok: (Reply) -> Boolean) {
                    put = null; val got = CompletableDeferred<Reply>(); orders.obey(listOf(x)) { got.complete(it) }
                    val r = withTimeoutOrNull(25_000) { got.await() }; r?.then?.invoke(); delay(500)
                    val good = r != null && ok(r); if (!good) bad++
                    Log.e("OrdenesVivo", "${if (good) "ok " else "MAL"} «$x» → ${r?.ok} «${r?.say}» «${r?.show}» puso ${put?.name} ${put?.songs?.take(3)?.map { it.title + " - " + it.artist }}")
                }
                try {
                    c.playFrom(listOf(Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", ""), Song("9bZkp7q19f0", "Gangnam Style", "PSY", "")), 0, "Prueba")
                    withTimeoutOrNull(20_000) { while (!player.isPlaying) delay(50) }
                    say("who wrote this song") { "Freddie Mercury" in it.say + it.show }
                    say("who produced it") { "Roy Thomas Baker" in it.say + it.show }
                    say("what album is this") { "Night At The Opera" in it.say + it.show }
                    say("save this album") { it.ok && Discs.all.any { d -> "Night At The Opera" in d.name && "googleusercontent" in d.cover.orEmpty() } }; say("add the album to my library") { it.ok && ("already" in it.say || "ya estaba" in it.say) }
                    Discs.all.filter { "Night At The Opera" in it.name }.forEach(Discs::remove)
                    fun quiet() = Practice.state.value?.quiet == true
                    val id = player.currentMediaItem!!.mediaId; fun key() = Practice.state.value?.tone ?: 0
                    say("raise the key") { it.ok && key() == 1 }; say("a higher key") { key() == 2 }; say("undo") { key() == 1 }; say("original key") { it.ok && key() == 0 }
                    Notes.set(id, ""); say("note that it reminds me of Paris") { it.ok && Notes.of(id) == "It reminds me of Paris" }; say("read my note") { "Paris" in it.say }
                    say("add a note saying summer of 2019") { Notes.of(id) == "It reminds me of Paris. Summer of 2019" }; say("undo") { Notes.of(id) == "It reminds me of Paris" }; say("delete my note") { Notes.of(id) == null }
                    say("karaoke mode") { it.ok && quiet() }; say("undo") { !quiet() }
                    say("remove the vocals") { it.ok && quiet() }; say("bring back the vocals") { it.ok && !quiet() }
                    say("floating lyrics") { FloatLyrics.on }
                    say("turn off floating lyrics") { !FloatLyrics.on }
                    say("play it live") { r -> r.ok && put?.songs.orEmpty().let { l -> l.isNotEmpty() && "live" in (l[0].title).lowercase() } }
                } finally { PlaybackService.privateSession = private; FloatLyrics.turn(floating); player.stop(); player.clearMediaItems(); scope.cancel() }
            }
            assertTrue("$bad mal", bad == 0)
        }
    }
}
