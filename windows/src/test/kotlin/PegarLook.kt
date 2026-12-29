@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Pegar enlaces en el buscador del PC: el de una canción la enseña y el de una playlist abre la ventana de importar. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    YouTubeMusic.init(AppDirs.base)
    ui { Nav.searchQuery = args[1]; Nav.go(Screen.Search) }
    val scene = ImageComposeScene(1280, 800, Density(1f)) { App() }
    val start = System.nanoTime(); val end = System.currentTimeMillis() + 14_000
    while (System.currentTimeMillis() < end) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start); Thread.sleep(30) }
    File(args[0], args[2]).writeBytes(scene.render(System.nanoTime() - start).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println("importar abierto: ${Nav.showImport}, buscador: «${Nav.searchQuery}»")
    Runtime.getRuntime().halt(0)
}
