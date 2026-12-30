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

/** Las filas de Inicio: los episodios a medias, tus emisoras y elegir cuáles salen. Uso: InicioLookKt <carpeta>. */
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
    fun click(x: Float, y: Float) { listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release).forEach { t -> invokeAndWait { scene.sendPointerEvent(t, Offset(x, y)) }; wait(60) } }
    val show = Podcast("MPSPprueba", "Pódcast de prueba", "Alguien", "")
    val list = (1..3).map { Episode(Song("inicioaaaa$it", "Episodio número $it", "Pódcast de prueba", ""), 3600, "") }
    invokeAndWait { Podcasts.know(list, show); list.forEachIndexed { i, e -> Podcasts.tell(e.song.id, (i + 1) * 600_000L, 3_600_000) } }
    val some = runBlocking { Stations.top() }.orEmpty().take(6)
    invokeAndWait { Stations.know(some); some.forEach { toggleLike(it.song) }; Nav.go(Screen.Home) }; wait(3000)
    repeat(12) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Scroll, Offset(700f, 500f), Offset(0f, 1f)) }; wait(60) }; wait(1500); shot("ini-1.png")
    val gone = listOf("genres", "tasting"); invokeAndWait { gone.forEach { com.agomm.music.HomeRows.show(it, false) } }; wait(1200); shot("ini-2.png"); click(812f, 696f); wait(1200); shot("ini-4.png")
    invokeAndWait { scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Escape, androidx.compose.ui.input.key.KeyEventType.KeyDown)) }; wait(500)
    ok(com.agomm.music.HomeRows.run { count(desktop) } == 2 && java.io.File(com.agomm.music.AppDirs.data, "home.txt").readLines().toSet() == gone.toSet(), "filas de Inicio quitadas y guardadas")
    invokeAndWait { com.agomm.music.HomeRows.showAll() }; ok(com.agomm.music.HomeRows.run { count(desktop) } == 0, "y puestas otra vez")
    ok(Podcasts.started.size == 3, "tres a medias"); wait(600)
    val real = runBlocking { Podcasts.search("huberman lab") }?.firstOrNull()
    if (real == null) println("---  YouTube no contesta: la página del pódcast, otro día") else {
        invokeAndWait { Nav.go(Screen.Show(real)) }; wait(6000); shot("ini-5.png"); click(900f, 336f); wait(9000); shot("ini-6.png")
        val p = runBlocking { Podcasts.page(real) }!!; val old = runBlocking { Podcasts.more(p.show, p.next!!) }!!.first.last()
        invokeAndWait { Podcasts.know(listOf(old), p.show); Podcasts.tell(old.song.id, 600_000, old.seconds * 1000L) }
        fun say(t: String) { println("     $t → " + runBlocking { withContext(Dispatchers.Main) { VoiceOrders.obey(listOf(t)) } }.let { it.say.ifEmpty { it.show } }); wait(25_000) { Player.positionMs > 1000 } }
        say("sigue con el pódcast"); ok(Player.current?.id == old.song.id && Player.positionMs in 590_000..620_000, "sigue con el antiguo («${old.song.title}») por ${Player.positionMs}")
        val parts = runBlocking { p.episodes.first { Chapters.of(it.song.id, it.seconds * 1000L).size > 3 } }; val end = Chapters.ready(parts.song.id)[1].at
        invokeAndWait { Player.playEpisode(p.episodes, parts, p.show) }; wait(25_000) { Player.current?.id == parts.song.id && Player.positionMs > 500 }
        say("para al acabar el capítulo"); ok(SleepTimer.chapter, "temporizador al capítulo"); invokeAndWait { Player.seek(end - 6000) }; wait(15_000) { !Player.isPlaying }
        ok(!Player.isPlaying && !SleepTimer.active && Player.positionMs in end - 1500..end + 1500, "para en ${Player.positionMs}; acaba en $end")
    }
    invokeAndWait { Nav.go(Screen.Settings) }; wait(1500); click(418f, 241f); wait(1200); shot("ini-3.png")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
