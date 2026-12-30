@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Los capítulos en pantalla y por voz, con un episodio de verdad y sin sonido. Uso: CapitulosLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0; fun ok(b: Boolean, t: String) { println((if (b) "OK   " else "MAL  ") + t); if (!b) bad++ }
    YouTubeMusic.init(AppDirs.base)
    invokeAndWait { Player.init(); Player.changeVolume(0f) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun wait(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { scene.render(System.nanoTime() - t0).close() }; Thread.sleep(30) } }
    fun shot(name: String) = invokeAndWait { File(args[0], name).writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    val show = runBlocking { Podcasts.search("huberman lab") }!!.first(); val page = runBlocking { Podcasts.page(show) }!!
    val e = page.episodes.first { runBlocking { Chapters.of(it.song.id, it.seconds * 1000L) }.size > 5 }; val all = Chapters.ready(e.song.id)
    invokeAndWait { Player.playEpisode(page.episodes, e, page.show) }
    wait(40_000) { Player.positionMs > 300 }; ok(Player.durationMs > Chapters.LONG, "suena ${e.song.title}: ${all.size} partes")
    fun say(t: String) {  println("     " + Voice.orders(t, Lang.en).map { it.ask });  println("     $t → " + runBlocking { withContext(Dispatchers.Main) { VoiceOrders.obey(listOf(t)) } }.let { it.say.ifEmpty { it.show } }); wait(6000) { false } }
    say("siguiente capítulo"); val a = Player.positionMs; ok(Player.current?.id == e.song.id && Chapters.index(all, a) == 1, "«siguiente capítulo»: ${all[1].title}, en $a")
    invokeAndWait { Player.seek(all[4].at + 1000) }; wait(4000); say("vuelve al capítulo anterior"); ok(Chapters.index(all, Player.positionMs) in 3..4 && Player.positionMs < all[4].at + 7000, "«capítulo anterior»: ${Chapters.index(all, Player.positionMs)}")
    shot("cap-1.png")
    invokeAndWait { Nav.nowPlaying = true }; wait(2500); shot("cap-2.png")
    invokeAndWait { Nav.nowPlaying = false; Nav.go(Screen.Show(show)) }; wait(5000); invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, Offset(700f, 520f)) }; wait(600); shot("cap-3.png")
    val other = page.episodes.first { it.song.id != e.song.id && it.seconds > 600 }
    invokeAndWait { Podcasts.skipIntro(show.name, 45); Player.playEpisode(page.episodes, other, page.show) }; wait(20_000) { Player.current?.id == other.song.id && Player.positionMs > 45_500 }
    ok(Player.current?.id == other.song.id && Player.positionMs in 45_000..60_000, "se salta la intro: empieza en ${Player.positionMs}"); shot("cap-6.png")
    invokeAndWait { Podcasts.skipIntro(show.name, 0) }; ok(Podcasts.intro(show.name) == 0, "y se puede quitar")
    invokeAndWait { Nav.about = e.song }; wait(4000); shot("cap-4.png"); invokeAndWait { Nav.about = null }; wait(400)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
