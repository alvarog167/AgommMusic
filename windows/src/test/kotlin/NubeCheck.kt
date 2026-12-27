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

/** SoundCloud y el respaldo cuando YouTube falla, en silencio y sin ventanas (ver ClipAudio.kt). */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    invokeAndWait { Player.init(); if (!Player.muted) Player.toggleMute() }
    val t1 = System.currentTimeMillis()
    val found = SoundCloud.find("lofi hip hop remix")
    println("  ${found.size} en ${System.currentTimeMillis() - t1} ms; primera: ${found[0].song} ${found[0].seconds}s")
    ok("busca y solo da las que se oyen enteras", found.size >= 8 && found.all { it.seconds >= 45 })
    // Cuál es la misma y cuál no
    fun s(t: String, a: String) = Song("xxxxxxxxxxx", t, a, "")
    for ((title, artist, secs) in listOf(Triple("Columbia", "Quevedo", 186), Triple("Columbia", "Quevedo", 0), Triple("Blinding Lights", "The Weeknd", 200), Triple("So Payaso", "Extremoduro", 285), Triple("Tu Calorro", "Estopa", 190), Triple("Gigante", "Leiva", 200), Triple("DtMF", "Bad Bunny", 237))) {
        val t = runCatching { Spare.onSoundCloud(s(title, artist), secs) }.getOrElse { println("  $it"); null }
        println("  $artist - $title ($secs s) → " + (t?.let { "«${it.song.title}» de ${it.song.artist}, ${it.seconds} s" } ?: "nada"))
        ok("nunca un remix, directo o versión", t == null || !Regex("remix|live|directo|cover|slowed|sped|edit|8d", RegexOption.IGNORE_CASE).containsMatchIn(t.song.title))
    }
    for (x in listOf(found[0], Spare.onSoundCloud(s("Columbia", "Quevedo"), 0))) if (x != null) { val f = File(args[0], "x.m4a"); val t = System.currentTimeMillis(); SoundCloud.save(x, f); println("  ${x.song.title}: ${f.length() / 1024} KB en ${System.currentTimeMillis() - t} ms") }
    var scene: ImageComposeScene? = null
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    val t0 = System.nanoTime()
    fun render() = scene!!.render(System.nanoTime() - t0)
    fun run(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { render().close() }; Thread.sleep(33) } }
    fun shot(name: String) { invokeAndWait { File(args[0], "$name.png").writeBytes(render().encodeToData()!!.bytes) } }
    fun play(x: Song) { File(AppDirs.audio, x.id + ".m4a").delete(); invokeAndWait { Player.play(listOf(x), source = "prueba") }; run(25_000) { Player.positionMs > 300 && Player.current?.id == x.id } }
    val c = found[0]
    play(c.song)
    ok("suena una de SoundCloud y dura lo suyo", Player.positionMs > 300 && kotlin.math.abs(Player.durationMs / 1000 - c.seconds) <= 1)
    invokeAndWait { Player.seek(100_000) }; run(4000)
    ok("salta donde le digas", Player.positionMs in 100_500..106_000)
    ok("la canción que no existe en YouTube suena desde otro sitio", run { play(s("Columbia", "Quevedo").copy(id = "AAAAAAAAAA0")); Player.current?.id == "AAAAAAAAAA0" && Player.positionMs > 300 && Player.durationMs in 150_000..220_000 })
    println("  dura ${Player.durationMs / 1000} s")
    val before = Player.current?.id
    invokeAndWait { Player.play(listOf(s("Canción inventada que nadie ha hecho", "Zxqwv Prueba").copy(id = "AAAAAAAAAA1")), source = "prueba") }; run(12_000)
    ok("si no hay ninguna igual, no pone otra", !File(AppDirs.audio, "AAAAAAAAAA1.m4a").exists())
    invokeAndWait { Nav.searchQuery = "quevedo columbia remix"; Nav.go(Screen.Search) }; run(7000)
    invokeAndWait { scene!!.sendPointerEvent(PointerEventType.Move, Offset(800f, 600f)); repeat(14) { scene!!.sendPointerEvent(PointerEventType.Scroll, Offset(800f, 600f), Offset(0f, 9f)) } }; run(2500); shot("nube-buscar")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
