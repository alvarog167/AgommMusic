import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Tú y el artista» en su página y su lista. Uso: ArtistaLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    val s = Song("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg")
    Lengths.init(AppDirs.data)
    val more = listOf("fJ9rUzIMcZQ" to "Bohemian Rhapsody", "f4Mc-NYPHaQ" to "I Want to Break Free", "HgzGwKwLmgM" to "Don't Stop Me Now").map { Song(it.first, it.second, "Queen", "https://i.ytimg.com/vi/${it.first}/hqdefault.jpg") }
    val id = LibraryStore.createPlaylist("Rock"); more.forEach { LibraryStore.addToPlaylist(id, it) }
    val now = System.currentTimeMillis(); for (n in 0 until 40) PlayLog.record(more[n % 5 % 3], 200_000L + n, 210_000)
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute(); Player.play(listOf(s) + more, startMs = 40_000, source = "Para el coche")
        scene = ImageComposeScene(1320, 860, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    val t0 = System.nanoTime()
    fun run(ms: Long, name: String) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime()) }; Thread.sleep(30) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData()!!.bytes) }
    }
    invokeAndWait { Nav.go(Screen.ArtistView("UCiMhD4jzUqG-IgPzUmmytRQ", "Queen")) }; run(7000, "pc-artista"); invokeAndWait { Nav.go(Screen.ArtistMine("Queen")) }; run(3500, "pc-artista-tuyo"); println("hecho"); Runtime.getRuntime().halt(0)
}
