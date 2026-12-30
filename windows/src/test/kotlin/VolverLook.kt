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

/** Al volver atrás, la lista sigue por donde ibas; entrando de nuevas, desde arriba. Uso: VolverLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    var id = 0L; var other = 0L
    ui { id = LibraryStore.createPlaylist("Larga"); LibraryStore.addManyToPlaylist(id, (1..150).map { Song("prueba%05d".format(it), "Canción $it", "Alguien", "") }); other = LibraryStore.createPlaylist("Otra") }
    val scene = ImageComposeScene(1280, 860, Density(1f)) { App() }; var t = 0L
    fun run(n: Int = 30) = repeat(n) { Snapshot.sendApplyNotifications(); t += 40_000_000L; ui { scene.render(t) }; Thread.sleep(15) }
    fun spot(): Places.Spot? { val f = Places.javaClass.getDeclaredField("spots").apply { isAccessible = true }; @Suppress("UNCHECKED_CAST") val m = f.get(Places) as Map<Pair<Any, Any>, Places.Spot>; return m.entries.firstOrNull { it.key.first == Screen.PlaylistView(id) }?.value }
    ui { Nav.go(Screen.PlaylistView(id)) }; run()
    repeat(12) { ui { scene.sendPointerEvent(PointerEventType.Scroll, Offset(700f, 600f), Offset(0f, 5f)) }; run(4) }; run(40)
    ui { Nav.go(Screen.PlaylistView(other)) }; run()
    val left = spot(); println("dejada en $left"); check(left != null && left.index > 3)
    ui { Nav.back() }; run(60); File(args[0], "volver.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    ui { Nav.go(Screen.PlaylistView(other)) }; run(); println("al volver $left -> ${spot()}"); check(spot()?.index == left.index && spot()?.offset == left.offset)
    ui { Nav.go(Screen.PlaylistView(id)) }; run(); ui { Nav.go(Screen.PlaylistView(other)) }; run(); println("de nuevas ${spot()}"); check(spot() == null)
    println("bien"); Runtime.getRuntime().halt(0)
}
