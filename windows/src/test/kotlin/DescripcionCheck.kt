@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La descripción de una playlist (también al recuperarla), dejarla en otro orden, y que escribiendo el espacio no pause. Uso: DescripcionCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0; fun ok(b: Boolean, t: String) { println((if (b) "OK   " else "MAL  ") + t); if (!b) bad++ }
    val songs = listOf("Zeta", "Alfa", "Mar", "Bosque", "Cielo", "Luna", "Tren").mapIndexed { i, t -> Song("descripcio$i", t, "Grupo $i", "") }
    var id = 0L
    invokeAndWait { Settings.changePrivate(true); id = LibraryStore.createPlaylist("Viaje"); LibraryStore.addManyToPlaylist(id, songs) }; invokeAndWait {}
    val uid = LibraryStore.cloudId(id)!!
    invokeAndWait { Notes.set(Notes.key(uid), "Para el viaje a Lisboa con la furgo") }
    ok(Notes.ofList(uid) == "Para el viaje a Lisboa con la furgo" && Notes.of(uid) == null, "se guarda, y no como nota de una canción")
    invokeAndWait { LibraryStore.reorderPlaylist(id, SongList.sort(songs, SongList.TITLE)) }; invokeAndWait {}
    ok(LibraryStore.playlist(id)!!.songs.map { it.title } == listOf("Alfa", "Bosque", "Cielo", "Luna", "Mar", "Tren", "Zeta"), "se queda por título")
    var back = {}; invokeAndWait { back = LibraryStore.removePlaylist(id) }; invokeAndWait {}; invokeAndWait { back() }; invokeAndWait {}
    val again = LibraryStore.playlists.single { it.name == "Viaje" }
    ok(Notes.ofList(LibraryStore.cloudId(again.id)) == "Para el viaje a Lisboa con la furgo", "vuelve con su descripción al deshacer")
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime(); var open by androidx.compose.runtime.mutableStateOf(true)
    invokeAndWait { Nav.go(Screen.PlaylistView(again.id)); scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App(); if (open) AboutListDialog(LibraryStore.cloudId(again.id)!!) { open = false } } } } } } }
    fun wait(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) } }
    fun shot(n: String) = invokeAndWait { File(args[0], n).writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    wait(2500); shot("pc-desc1.png")
    ok(!Nav.textFocused, "sin escribir, el espacio es pausa")
    val at = androidx.compose.ui.geometry.Offset(620f, 430f)
    invokeAndWait { scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at); scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at); scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at) }; wait(400)
    ok(Nav.textFocused, "escribiendo, el espacio es un espacio")
    invokeAndWait { open = false }; wait(600); shot("pc-desc2.png")
    ok(!Nav.textFocused, "al cerrar con el cursor dentro, vuelve a ser pausa")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
