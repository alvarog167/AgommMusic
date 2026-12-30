@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Ctrl + K: encuentra álbumes, playlists inteligentes, emisoras y secciones, y va a ellos. Uso: SaltarLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    var id = ""
    ui {
        Extras.init(File(AppDirs.data, "extras.json"), { false }) { 0 to null }
        Discs.save(Discs.Disc("MPREb_YeI8d1Vpryw", "Radio Futura en vivo", "Radio Futura", null)); Smart.new("Mi radio de siempre").let { id = it.id; Smart.save(it) }; LibraryStore.createPlaylist("Radios raras")
    }
    fun look(q: String, down: Int, name: String, n: Int = 5): Screen {
        ui { Nav.go(Screen.Home); Nav.switcherQuery = q; Nav.showSwitcher = true }
        val scene = ImageComposeScene(1280, 860, Density(1f)) { App() }; var t = 0L
        fun run(n: Int) = repeat(n) { Snapshot.sendApplyNotifications(); t += 40_000_000L; ui { scene.render(t) }; Thread.sleep(15) }
        run(25); File(args[0], "saltar-$name.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        val p = Offset(640f, 430f - (83 + 60 * n) / 2f + 93 + 60 * down)
        ui { scene.sendPointerEvent(PointerEventType.Move, p); scene.sendPointerEvent(PointerEventType.Press, p); scene.sendPointerEvent(PointerEventType.Release, p) }; run(8); scene.close(); return Nav.screen
    }
    look("radio", 1, "1").let { check(it is Screen.AlbumView) { it } }
    look("radio", 2, "2").let { check(it == Screen.SmartView(id)) { it } }
    look("radio", 3, "3").let { check(it == Screen.Radio) { it } }
    look("ajustes", 0, "4", 2).let { check(it == Screen.Settings) { it } }
    println("bien"); Runtime.getRuntime().halt(0)
}
