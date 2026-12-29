import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Capturas de la app entera: panel de la letra, reproductor grande, resumen y una playlist fijada. Sin ventanas ni sonido. arg: carpeta. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    val s = Song("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg")
    val id = LibraryStore.createPlaylist("Para el coche"); LibraryStore.addToPlaylist(id, s); LibraryStore.createPlaylist("Otra lista")
    Pins.set(LibraryStore.cloudId(id)!!, true)
    Player.current // carga el historial
    for (n in 0 until 60) PlayLog.record(Song("bbbbbbbbbb${n % 10}", "Tema ${n % 10}", "Artista ${n % 4}", s.thumbnailUrl), 200_000L - n, 200_000)
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute(); Player.play(listOf(s), startMs = 40_000)
        scene = ImageComposeScene(1320, 860, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    val t0 = System.nanoTime()
    fun run(ms: Long, name: String) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime()) }; Thread.sleep(30) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData()!!.bytes) }
    }
    run(4000, "pa0"); invokeAndWait { Nav.toggleSide(SidePanel.Lyrics) }; run(5000, "pa_letra")
    invokeAndWait { Nav.go(Screen.Stats) }; run(2500, "pa_resumen"); invokeAndWait { Nav.toggleSide(SidePanel.Lyrics) }; run(1500, "pa_resumen2"); invokeAndWait { Nav.nowPlaying = true }; run(3500, "pa_grande")
    println("hecho"); Runtime.getRuntime().halt(0)
}
