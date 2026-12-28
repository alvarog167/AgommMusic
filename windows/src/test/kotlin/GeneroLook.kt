import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La página de un género, como se ve. Muda y con datos aparte. args: carpeta. */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    YouTubeMusic.init(AppDirs.base)
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false); Nav.go(Screen.Search) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun run(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(20) } }
    fun shot(n: String) = invokeAndWait { File(args[0], "genero-$n.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    run(6000); shot("buscar")
    invokeAndWait { Nav.go(Screen.GenreView("Reggaeton", "reggaeton exitos", 0xFFE1118C)) }
    run(6000); shot("lista")
    println("en pantalla: ${Nav.screen}")
    kotlin.system.exitProcess(0)
}
