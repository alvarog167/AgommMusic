import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Una lista en la pantalla de verdad: buscar, ordenar, elegir varias con el ratón y lo que se hace con ellas. Muda y con datos aparte. args: carpeta. */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    YouTubeMusic.init(AppDirs.base)
    val songs = kotlinx.coroutines.runBlocking { YouTubeMusic.searchSongs("coldplay", 12).map { it.song } }.distinctBy { it.id }.take(10)
    var id = 0L
    fun list() = LibraryStore.playlist(id)!!.songs.map { it.id }
    invokeAndWait {
        Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false)
        LibraryStore.playlists.forEach { LibraryStore.deletePlaylist(it.id) }
        id = LibraryStore.createPlaylist("Prueba"); LibraryStore.addManyToPlaylist(id, songs)
        Nav.go(Screen.PlaylistView(id))
    }
    val order = list()
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime(); val w = 1320; val h = 1000
    invokeAndWait { scene = ImageComposeScene(w, h, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun run(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(20) } }
    fun shot(n: String) = invokeAndWait { File(args[0], "lista-$n.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    fun click(x: Float, y: Float, ctrl: Boolean = false, shift: Boolean = false) {
        val m = PointerKeyboardModifiers(isCtrlPressed = ctrl, isShiftPressed = shift); val at = Offset(x, y)
        invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, at, keyboardModifiers = m) }; run(60)
        invokeAndWait { scene.sendPointerEvent(PointerEventType.Press, at, keyboardModifiers = m, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary) }; run(40)
        invokeAndWait { scene.sendPointerEvent(PointerEventType.Release, at, keyboardModifiers = m, buttons = PointerButtons(), button = PointerButton.Primary) }; run(500)
    }
    run(3000); shot("0")
    // Las filas miden 56 px y la primera empieza bajo la cabecera
    val top = args.getOrNull(1)?.toFloat() ?: 398f; val x = 700f
    fun row(i: Int) = top + 28 + 56 * i
    click(x, row(1), ctrl = true)
    ok("Ctrl+clic empieza a elegir", Nav.pick.ids == setOf(order[1]))
    click(x, row(4), shift = true)
    ok("Mayús+clic, hasta ahí", Nav.pick.ids == order.subList(1, 5).toSet())
    click(x, row(2))
    ok("clic normal quita una", Nav.pick.ids == setOf(order[1], order[3], order[4]))
    shot("1")
    val picked = songs.filter { it.id in Nav.pick.ids }
    invokeAndWait { Nav.pickAll?.invoke() }; ok("Ctrl+A, todas", Nav.pick.ids == order.toSet())
    invokeAndWait { Nav.pick.clear() }; run(500)
    invokeAndWait { Player.play(songs.take(2)); Player.playNext(picked) }
    ok("varias a continuación, en su orden y sin repetir", Player.queue.map { it.id } == listOf(order[0]) + picked.map { it.id })
    invokeAndWait { Player.addToQueue(songs.takeLast(2)) }
    ok("y al final de la cola", Player.queue.map { it.id }.takeLast(2) == order.takeLast(2))
    lateinit var undo: () -> Unit
    invokeAndWait { undo = LibraryStore.removeManyFromPlaylist(id, setOf(order[0], order[4], order[5], order[9])) }
    ok("quita varias", list() == order.filterIndexed { i, _ -> i !in setOf(0, 4, 5, 9) })
    invokeAndWait { undo() }; ok("deshacer las deja en su sitio", list() == order)
    // El orden se recuerda al salir y volver
    val key = LibraryStore.cloudId(id)!!
    invokeAndWait { Settings.changeListSort(key, SongList.TITLE); Nav.go(Screen.Home) }; run(1500)
    invokeAndWait { Nav.back() }; run(1500); shot("2")
    click(x, row(0), ctrl = true)
    ok("la lista vuelve ordenada por título", Nav.pick.ids == setOf(SongList.sort(songs, SongList.TITLE)[0].id))
    invokeAndWait { Nav.go(Screen.Home) }; run(1000); ok("al salir de la lista se deja de elegir", Nav.pick.list == null)
    invokeAndWait { Player.changeVolume(0.02f); if (Player.isPlaying) Player.toggle() }; run(200)
    invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, Offset(1175f, 943f)); scene.sendPointerEvent(PointerEventType.Scroll, Offset(1175f, 943f), scrollDelta = Offset(0f, -1f)) }; run(100)
    ok("la rueda sube el volumen", Player.volume in 0.06f..0.08f)
    invokeAndWait { repeat(3) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(1175f, 943f), scrollDelta = Offset(0f, 1f)) } }; run(100)
    ok("y lo baja sin pasarse", Player.volume == 0f)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
