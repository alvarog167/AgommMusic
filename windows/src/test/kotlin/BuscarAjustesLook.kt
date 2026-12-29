@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** El buscador de Ajustes del PC. args: carpeta para las capturas. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    ui { Nav.go(Screen.Settings) }
    val scene = ImageComposeScene(1200, 760, Density(1f)) { App() }
    val start = System.nanoTime()
    fun shot(name: String, ms: Int) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start); Thread.sleep(25) }
        File(args[0], name).writeBytes(scene.render(System.nanoTime() - start).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }
    shot("aj0.png", 2500)
    listOf("silencio", "youtube", "zzz").forEachIndexed { i, t -> ui { Nav.settingsFind = t }; shot("aj${i + 1}.png", 900) }
    println("TODO BIEN")
    Runtime.getRuntime().halt(0)
}
