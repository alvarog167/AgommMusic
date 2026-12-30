import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Tus logros» en PNG, con escuchas inventadas. Uso: LogrosLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val r = java.util.Random(4); val now = System.currentTimeMillis()
    val plays = (0 until 1400).map { i -> val n = (r.nextInt(30) * r.nextInt(30)) / 3; SongStory.Play(Song("cancion%04d".format(n), "Canción $n", "Artista ${n % 60}", ""), now - i * 2_700_000L, 190_000) }
    val feats = Feats.of(plays, Taste::trackKey, { Taste.artistKey(it.artist) })
    lateinit var scene: ImageComposeScene
    invokeAndWait { scene = ImageComposeScene(1160, 460, Density(1f)) { AgommTheme(Green) { Box(Modifier.fillMaxSize().background(Color(0xFF0E0E0E)).padding(20.dp)) { FeatsView(feats, Green, 5) } } } }
    repeat(15) { invokeAndWait { scene.render(System.nanoTime()) }; Thread.sleep(25) }
    invokeAndWait { File(args[0], "pc-logros.png").writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes) }
    Runtime.getRuntime().halt(0)
}
