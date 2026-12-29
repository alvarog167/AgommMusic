@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Fijar playlists y tenerlas siempre descargadas, con descargas de verdad en la carpeta de prueba. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 10) { if (f()) return true; Thread.sleep(100) }; return f() }
    val store = LibraryStore
    fun song(id: String, t: String) = Song(id, t, "Mariah Carey", "")
    val a = song("yXQViqx6GMY", "All I Want"); val b = song("aAkMkVFwAoo", "All I Want 2")
    ui { store.toString(); listOf("Uno", "Dos", "Tres", "Cuatro").forEach { store.createPlaylist(it) } }
    until(3) { store.playlists.size >= 4 }
    val by = { n: String -> store.playlists.first { it.name == n } }; val uid = { n: String -> store.cloudId(by(n).id)!! }
    ui { Pins.set(uid("Tres"), true); Thread.sleep(5); Pins.set(uid("Uno"), true) }
    ok("la última fijada, la primera", Pins.first(store.playlists) { store.cloudId(it.id) }.map { it.name }.let { it.take(2) == listOf("Uno", "Tres") && it.size == 4 }, Pins.first(store.playlists) { store.cloudId(it.id) }.map { it.name })
    val scene = ImageComposeScene(1280, 800, Density(1f)) { App() }
    fun shot(n: String) { repeat(14) { Snapshot.sendApplyNotifications(); scene.render(it * 60_000_000L); Thread.sleep(40) }; File(args[0], n).writeBytes(scene.render(2_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    ui { Nav.go(Screen.PlaylistView(by("Uno").id)) }; shot("fijar.png"); ui { Nav.go(Screen.Home) }; shot("fijarinicio.png")
    fun right(x: Float, y: Float) { val o = androidx.compose.ui.geometry.Offset(x, y); val b = androidx.compose.ui.input.pointer.PointerButtons(isSecondaryPressed = true)
        ui { scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, o); scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, o, buttons = b, button = androidx.compose.ui.input.pointer.PointerButton.Secondary)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, o, button = androidx.compose.ui.input.pointer.PointerButton.Secondary) } }
    right(1000f, 142f); shot("fijarmenu.png"); ok("el clic derecho no entra en la playlist", Nav.screen == Screen.Home)
    ui { Nav.go(Screen.Liked) }; shot("fijarmenu2.png"); ui { Nav.go(Screen.Home) }; shot("fijarmenu2.png"); right(430f, 520f); shot("fijarmenu2.png")
    ui { Settings.changeListOrder(ListOrder.NAME) }; shot("orden.png")
    ok("por nombre", Settings.listOrder.sort(store.playlists, { it.name }, { it.songs.size }).map { it.name } == listOf("Cuatro", "Dos", "Tres", "Uno"))
    ui { Settings.changeListOrder(ListOrder.RECENT) }
    ui { Pins.set(uid("Uno"), false) }
    ok("y se quita", !Pins.has(uid("Uno")) && Pins.has(uid("Tres")))

    ui { store.addToPlaylist(by("Dos").id, a) }
    until(3) { by("Dos").songs.size == 1 }
    ui { Downloads.keep(uid("Dos"), by("Dos").songs, true) }
    ok("al ponerlo se baja lo que hay", until(40) { Downloads.isDownloaded(a.id) })
    ui { store.addToPlaylist(by("Dos").id, b) }; until(3) { by("Dos").songs.size == 2 }
    ui { Downloads.keepNew() }
    ok("lo que se añade se baja solo", until(40) { Downloads.isDownloaded(b.id) })
    ui { Downloads.remove(listOf(a)); Downloads.keepNew() }; Thread.sleep(1500)
    ok("lo que quitas tú no vuelve", !Downloads.isDownloaded(a.id) && a.id !in Downloads.working)
    ui { Downloads.keep(uid("Dos"), by("Dos").songs, false) }
    ok("se puede dejar", KeepNew.on.isEmpty())
    // Portada elegida
    ui { Faces.set(uid("Dos"), by("Dos").songs[1].thumbnailUrl) }
    ok("portada elegida", until(3) { by("Dos").face.map { it.thumbnailUrl } == listOf(by("Dos").songs[1].thumbnailUrl) })
    ui { Faces.set(uid("Uno"), "https://otra.example/x.png") }
    ok("solo de los servicios de música", Faces.of(uid("Uno")) == null && by("Uno").face == by("Uno").songs)
    // Borrar una playlist y arrepentirse
    ui { Folders.put(uid("Dos"), Folders.create("Gym").id); Pins.set(uid("Dos"), true) }
    val had = by("Dos").songs.map { it.id }; var undo = {}
    ui { undo = store.removePlaylist(by("Dos").id) }
    ok("se borra", until(3) { store.playlists.none { it.name == "Dos" } })
    ui { undo() }
    ok("y vuelve igual que estaba", until(3) { store.playlists.any { it.name == "Dos" && it.songs.map { s -> s.id } == had } } && had.size == 2 && Pins.has(uid("Dos")) && by("Dos").face.size == 1 && Folders.placed()[uid("Dos")] == Folders.all.first().id)
    // El menú, diez veces seguidas en sitios distintos: siempre sale. Al cambiar de página se cierra el anterior
    fun menuOpen(x: Float, y: Float): Boolean { ui { Nav.go(Screen.Liked) }; shot("fijarmenu3.png"); ui { Nav.go(Screen.Home) }; shot("fijarmenu3.png"); right(x, y); shot("fijarmenu2.png")
        return !File(args[0], "fijarmenu2.png").readBytes().contentEquals(File(args[0], "fijarmenu3.png").readBytes()) && javax.imageio.ImageIO.read(File(args[0], "fijarmenu2.png")).let { i -> (0 until 60).any { d -> (i.getRGB(x.toInt().coerceAtMost(1100), (y + 60 + d * 4).toInt().coerceAtMost(790)) and 0xFFFFFF) == 0x282828 } } }
    val opened = (1..10).map { n -> if (n % 2 == 0) menuOpen(430f, 230f) else menuOpen(1000f, 142f) }
    ok("el menú sale siempre", opened.all { it }, opened)
    menuOpen(1000f, 142f)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
