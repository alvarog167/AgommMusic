import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La barra de abajo con «Repetir» y la cola abierta, en PNG (ver AjustesLook.kt). args: carpeta. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    YouTubeMusic.init(AppDirs.base)
    val songs = kotlinx.coroutines.runBlocking { YouTubeMusic.searchSongs("coldplay", 12).map { it.song } }
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Player.play(songs, 1, "Mis favoritas"); Player.cycleRepeat(); Nav.toggleSide(SidePanel.Queue) }
    for ((w, h) in listOf(1320 to 860, 980 to 640)) {
        lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
        invokeAndWait { scene = ImageComposeScene(w, h, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
        val end = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) }
        invokeAndWait { File(args[0], "cola-$w.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
        invokeAndWait { Player.cycleRepeat() }
    }
    Runtime.getRuntime().halt(0)
}
