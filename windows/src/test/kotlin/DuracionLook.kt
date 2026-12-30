import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Lo que dura una playlist y hasta qué hora llega la cola. Uso: DuracionLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    val s = Song("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg")
    Lengths.init(AppDirs.data)
    val more = listOf("kJQP7kiw5Fk" to "Despacito", "dQw4w9WgXcQ" to "Never Gonna Give You Up", "djV11Xbc914" to "Take On Me", "9bZkp7q19f0" to "Gangnam Style").map { Song(it.first, it.second, "Varios", "https://i.ytimg.com/vi/${it.first}/hqdefault.jpg") }
    val id = LibraryStore.createPlaylist("Para el coche"); (listOf(s) + more).forEach { LibraryStore.addToPlaylist(id, it) }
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
    invokeAndWait { Nav.go(Screen.PlaylistView(id)) }; run(9000, "pc-dura")
    println(Lengths.label(LibraryStore.playlist(id)!!.songs)); println("hecho"); Runtime.getRuntime().halt(0)
}
