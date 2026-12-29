@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Una canción en varias playlists de una vez, con los círculos de la ventana. args: carpeta. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun song(n: Int) = Song("aaaaaaaaaa$n", "Canción $n", "Alguien", "")
    val a = LibraryStore.createPlaylist("Una"); val b = LibraryStore.createPlaylist("Dos")
    LibraryStore.addManyToPlaylist(a, listOf(song(1), song(2), song(3))); LibraryStore.addManyToPlaylist(b, listOf(song(1)))
    fun ids(id: Long) = LibraryStore.playlist(id)!!.songs.map { it.title.last() }.joinToString("")
    Nav.addToPlaylist = listOf(song(2))
    val scene = ImageComposeScene(900, 700, Density(1f)) { AddToPlaylistDialog() }
    val start = System.nanoTime()
    fun run(ms: Int) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start); Thread.sleep(15) } }
    fun shot(n: String) = File(args[0], n).writeBytes(scene.render(System.nanoTime() - start).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    fun click(x: Float, y: Float) { val o = Offset(x, y); scene.sendPointerEvent(PointerEventType.Move, o); scene.sendPointerEvent(PointerEventType.Press, o, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary); run(60); scene.sendPointerEvent(PointerEventType.Release, o, buttons = PointerButtons(), button = PointerButton.Primary); run(350) }
    run(1500); shot("varias0.png")
    val x = 678f; val y1 = 398f; val y2 = 338f // los círculos de «Una» y «Dos» (ver varias0.png)
    click(x, y2); ok("metida en la otra, y sigue abierta", ids(b) == "12" && Nav.addToPlaylist != null, ids(b))
    click(x, y1); ok("sacada de la primera", ids(a) == "13", ids(a)); shot("varias1.png")
    click(x, y1); ok("y de vuelta en su sitio", ids(a) == "123", ids(a))
    // Con muchas: la fijada arriba y un buscador que ya tiene el cursor
    repeat(9) { LibraryStore.createPlaylist(if (it == 4) "Música de Navidad" else "Lista $it") }; Pins.set(LibraryStore.cloudId(b)!!, true)
    run(900); shot("varias2.png")
    fun type(c: Char) = scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Unknown, androidx.compose.ui.input.key.KeyEventType.Unknown, codePoint = c.code, nativeEvent = java.awt.event.KeyEvent(java.awt.Label(), java.awt.event.KeyEvent.KEY_TYPED, 0, 0, 0, c)))
    "musica".forEach { type(it); run(60) }; run(500); shot("varias3.png")
    val enter = { t: androidx.compose.ui.input.key.KeyEventType -> scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Enter, t)) }
    enter(androidx.compose.ui.input.key.KeyEventType.KeyDown); enter(androidx.compose.ui.input.key.KeyEventType.KeyUp); run(400)
    ok("Intro la mete en la que sale", LibraryStore.playlists.first { it.name == "Música de Navidad" }.songs.size == 1 && Nav.addToPlaylist == null)
    addSongsTo(LibraryStore.playlist(b)!!, listOf(song(2), song(3), song(4))); run(200)
    val more = ids(b); ok("añade las que faltan", more == "1234", more)
    ok("y se deshace sin tocar las que ya estaban", Nav.doUndo() && run { run(200); ids(b) } == "12", ids(b))
    addSongsTo(LibraryStore.playlist(b)!!, listOf(song(1))); ok("si ya estaba no hay nada que deshacer", !Nav.doUndo())
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
