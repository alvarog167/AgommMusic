@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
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
import javax.swing.SwingUtilities.invokeAndWait

/** «Eliminadas hace poco» en el PC: borrar, deshacer, recuperar y vaciar. Uso: PapeleraCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val songs = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "djV11Xbc914" to "Take On Me", "9jK-NcRmVcw" to "The Final Countdown", "kJQP7kiw5Fk" to "Despacito", "9bZkp7q19f0" to "Gangnam Style").map { (i, t) -> Song(i, t, "Artista", "https://i.ytimg.com/vi/$i/hqdefault.jpg") }
    Trash.init(File(AppDirs.data, "trash.json")); Trash.clear()
    fun make(n: String, s: List<Song>) = LibraryStore.createPlaylist(n).also { LibraryStore.addManyToPlaylist(it, s) }
    fun names() = LibraryStore.playlists.map { it.name }.toSet()
    val a = make("Verano", songs); val b = make("Correr", songs.take(2)); val c = LibraryStore.createPlaylist("Vacía")
    val undo = LibraryStore.removePlaylist(a); ok("borrada y guardada", "Verano" !in names() && Trash.all.map { it.name } == listOf("Verano"))
    undo(); ok("deshacer", "Verano" in names() && Trash.all.isEmpty())
    LibraryStore.removePlaylist(LibraryStore.playlists.first { it.name == "Verano" }.id); LibraryStore.removePlaylist(b); LibraryStore.removePlaylist(c)
    ok("las vacías no", Trash.all.map { it.name } == listOf("Correr", "Verano"))
    var closed = false; val scene = ImageComposeScene(600, 300, Density(1f)) { TrashView { closed = true } }; val t0 = System.nanoTime()
    fun run(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - t0) }; Thread.sleep(16) } }
    fun click(x: Float, y: Float) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, Offset(x, y)); scene.sendPointerEvent(PointerEventType.Press, Offset(x, y)); scene.sendPointerEvent(PointerEventType.Release, Offset(x, y)) }; run(400) }
    run(2_500); invokeAndWait { File(args[0], "pc-papelera.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    click(445f, 185f); ok("recuperar", LibraryStore.playlists.firstOrNull { it.name == "Verano" }?.songs == songs && Trash.all.map { it.name } == listOf("Correr"), Trash.all.map { it.name })
    click(502f, 125f); ok("eliminar del todo", Trash.all.isEmpty() && "Correr" !in names()); run(200); ok("y se cierra sola", closed)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
