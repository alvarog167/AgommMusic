@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Buscar en lo tuyo y por un trozo de la letra, en el PC. Uso: PorLetraLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    val songs = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "djV11Xbc914" to "Take On Me", "kJQP7kiw5Fk" to "Despacito").zip(listOf("Rick Astley", "a-ha", "Luis Fonsi")).map { (s, a) -> Song(s.first, s.second, a, "https://i.ytimg.com/vi/${s.first}/mqdefault.jpg") }
    YouTubeMusic.init(AppDirs.data)
    ui { val id = LibraryStore.createPlaylist("Never Gonna"); LibraryStore.addManyToPlaylist(id, songs) }
    ui { Smart.save(Smart.Rule("x", "Lo de never gonna")); args.getOrNull(1)?.let { LocalMusic.choose(File(it)) } }; LocalMusic.load()
    runBlocking {
        ok("sin letras guardadas, nada", LyricFind.find("never gonna give you", songs).isEmpty())
        songs.forEach { LyricsRepository.lyricsFor(it, 213f) }
        val hit = LyricFind.find("strangers to love", songs).firstOrNull(); ok("encuentra el verso", hit?.song?.id == songs[0].id && hit.ms > 5_000, "${hit?.line} en ${hit?.ms}")
        LyricsRepository.nudge(songs[0].id, 3_000); val moved = LyricFind.find("strangers to love", songs).firstOrNull()
        ok("al ajustar la letra, el momento nuevo", hit != null && moved != null && moved.ms != hit.ms, moved?.ms)
        val many = List(4_000) { songs[it % 3].copy(id = "x$it") } + songs; val t = System.nanoTime(); LyricFind.find("strangers to love", many); ok("con miles de canciones, al momento", System.nanoTime() - t < 300_000_000, "${(System.nanoTime() - t) / 1_000_000} ms")
    }
    for ((name, q) in listOf("pc-letra" to "strangers to love", "pc-lo-tuyo" to "never gonna", "pc-archivo" to "eñe barrio")) {
        ui { Nav.go(Screen.Home); Nav.searchQuery = q; Nav.go(Screen.Search) }
        val scene = ImageComposeScene(1280, 860, Density(1f)) { App() }
        repeat(90) { Snapshot.sendApplyNotifications(); ui { scene.render(it * 60_000_000L) }; Thread.sleep(70) }
        File(args[0], "$name.png").writeBytes(scene.render(6_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
    }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
