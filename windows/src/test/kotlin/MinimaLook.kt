import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Todas las pantallas con la ventana al mínimo. args: carpeta, ancho, alto, idioma. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    Lang.init(AppDirs.data); args.getOrNull(3)?.let { Lang.choose(it) }
    YouTubeMusic.init(AppDirs.base)
    val s = Song("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg")
    val id = LibraryStore.createPlaylist("Una playlist con el nombre bastante largo para el coche"); LibraryStore.addToPlaylist(id, s)
    LibraryStore.addToPlaylist(id, Song("bbbbbbbbbbb", "Un título larguísimo que no cabe en ninguna parte (Official Remix) [Extended Version]", "Un artista, Otro artista más, Y otro con nombre largo", s.thumbnailUrl))
    var scene: ImageComposeScene? = null
    val w = args[1].toInt(); val h = args[2].toInt()
    invokeAndWait {
        Player.init(); Player.toggleMute(); Player.play(listOf(s), startMs = 40_000)
        scene = ImageComposeScene(w, h, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    fun run(ms: Long, name: String) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime()) }; Thread.sleep(30) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData()!!.bytes) }
    }
    run(5000, "min_inicio")
    for ((n, to) in listOf("buscar" to Screen.Search, "resumen" to Screen.Stats, "ajustes" to Screen.Settings, "descargas" to Screen.Downloads, "podcasts" to Screen.Podcasts, "jam" to Screen.Jam)) { invokeAndWait { Nav.go(to) }; run(2200, "min_$n") }
    invokeAndWait { Nav.go(Screen.PlaylistView(id)) }; run(1500, "min_lista"); invokeAndWait { Nav.nowPlaying = true }; run(2500, "min_grande")
    println("hecho"); Runtime.getRuntime().halt(0)
}
