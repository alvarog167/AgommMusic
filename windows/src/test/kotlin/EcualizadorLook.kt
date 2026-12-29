import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** El ecualizador con «Uno para cada altavoz». args: carpeta. */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { Equalizer.outputChanged(AudioOutput.now()!!); Equalizer.changePerDevice(true); Equalizer.choose("Rock"); Equalizer.changeEnabled(true); Nav.showEqualizer = true
        scene = ImageComposeScene(1200, 900, Density(1f)) { AgommTheme(Green) { AmbientBackground { Box(Modifier.fillMaxSize()) { App() } } } } }
    val end = System.currentTimeMillis() + 2000; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(20) }
    invokeAndWait { File(args[0], "ecualizador.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    println("TODO BIEN"); Runtime.getRuntime().halt(0)
}
