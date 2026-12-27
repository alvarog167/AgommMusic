import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Los pódcasts en el PC, en silencio y sin ventanas: buscar, poner un episodio largo, dejarlo y seguir (ver ClipAudio.kt). */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    YouTubeMusic.init(AppDirs.base)
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute(); Podcasts.clear()
        scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
        Nav.go(Screen.Podcasts)
    }
    val t0 = System.nanoTime()
    fun render() = scene!!.render(System.nanoTime() - t0)
    fun run(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { render().close() }; Thread.sleep(33) } }
    fun shot(name: String) { invokeAndWait { File(args[0], "$name.png").writeBytes(render().encodeToData()!!.bytes) } }
    ok("lo que dura un episodio", Podcasts.seconds(" • 5 h 36 min") == 20160 && Podcasts.seconds("1 hr 5 min") == 3900 && Podcasts.seconds("45 min") == 2700 && Podcasts.seconds("50 s") == 50)
    val show = runBlocking { Podcasts.search("the wild project") }!!.first()
    val page = runBlocking { Podcasts.page(show) }!!
    val more = runBlocking { Podcasts.more(page.show, page.next!!) }!!
    println("${show.name}: ${page.episodes.size} + ${more.first.size} episodios; el último, ${episodeLabel(page.episodes[0], null)}")
    ok("trae más al bajar, sin repetir", more.first.size > 50 && more.first.none { m -> page.episodes.any { it.song.id == m.song.id } })
    val e = page.episodes[2]
    val order = episodesFrom(page.episodes, e)
    ok("detrás van los que salieron después", order.map { it.song.id } == page.episodes.take(3).reversed().map { it.song.id })
    val t = System.currentTimeMillis()
    invokeAndWait { Podcasts.toggle(page.show); Player.playEpisode(page.episodes, e, page.show); Nav.go(Screen.Show(show)) }
    run(40_000) { Player.positionMs > 300 }
    println("suena a los ${System.currentTimeMillis() - t} ms; dura ${formatTime(Player.durationMs)}")
    invokeAndWait { Player.seek(3_600_000) }; run(7000)
    ok("salta a la hora y sigue", Player.positionMs in 3_602_000..3_610_000)
    shot("show")
    invokeAndWait { Player.next() }; run(40_000) { Player.positionMs > 300 }
    ok("el siguiente empieza por el principio", Player.current?.id == page.episodes[1].song.id && Player.positionMs < 5000)
    ok("se acuerda de por dónde iba", (Podcasts.heard[e.song.id]?.at ?: 0) in 3_600_000..3_612_000)
    invokeAndWait { Player.previous() }; run(20_000) { Player.positionMs > 3_500_000 }
    ok("al volver sigue por ahí", Player.current?.id == e.song.id && Player.positionMs in 3_597_000..3_612_000)
    invokeAndWait { Player.seek(Player.durationMs - 4000) }; run(20_000) { Player.current?.id != e.song.id }
    ok("al acabar queda escuchado y pasa al siguiente", Podcasts.heard[e.song.id]?.done == true && Player.current?.id == page.episodes[1].song.id)
    ok("no cuenta como música", LibraryStore.history.none { Podcasts.isEpisode(it.id) })
    run(3000); invokeAndWait { Player.seek(1_800_000) }; run(6500); invokeAndWait { Player.toggle(); Nav.go(Screen.Podcasts) }; run(2500); shot("podcasts")
    invokeAndWait { Nav.nowPlaying = true }; run(2000); shot("full")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
