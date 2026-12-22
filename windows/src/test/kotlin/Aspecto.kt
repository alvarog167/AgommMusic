import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Dibuja en PNG el inicio y el reproductor con una canción sonando en silencio, sin ventanas y con datos aparte (ver ClipAudio.kt). */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base)
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute()
        Player.play(listOf(Song("d-4hcL6S57s", "Caminando por la vida", "Melendi", "https://i.ytimg.com/vi/d-4hcL6S57s/hqdefault.jpg")), startMs = 40_000)
        scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    val t0 = System.nanoTime()
    fun run(ms: Long, name: String) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime() - t0) }; Thread.sleep(30) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    run(7000, "inicio"); invokeAndWait { Nav.nowPlaying = true }; run(4000, "letra1"); run(700, "letra2")
    Runtime.getRuntime().halt(0)
}
