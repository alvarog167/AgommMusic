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

/** Arrastrar canciones con el ratón a las playlists, a los me gusta, a una carpeta y a la cola. Muda y con datos aparte. args: carpeta. */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    val songs = (1..10).map { Song("prueba%05d".format(it), "Canción $it", "Artista $it", "") }
    var from = 0L; var to = 0L; var inner = 0L
    fun ids(l: Long) = LibraryStore.playlist(l)!!.songs.map { it.id }
    invokeAndWait {
        Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false)
        LibraryStore.playlists.forEach { LibraryStore.deletePlaylist(it.id) }
        inner = LibraryStore.createPlaylist("Dentro"); to = LibraryStore.createPlaylist("Destino"); from = LibraryStore.createPlaylist("Origen")
        LibraryStore.addManyToPlaylist(from, songs)
        val d = Folders.create("Carpeta"); Folders.put(LibraryStore.cloudId(inner)!!, d.id)
        Nav.go(Screen.PlaylistView(from))
    }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime(); val w = 1500; val h = 1300
    invokeAndWait { scene = ImageComposeScene(w, h, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun run(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(16) } }
    fun shot(n: String) = invokeAndWait { File(args[0], "arrastre-$n.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    val held = PointerButtons(isPrimaryPressed = true)
    fun hover(p: Offset) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, p, buttons = held) }; run(30) }
    fun press(p: Offset) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, p) }; run(40); invokeAndWait { scene.sendPointerEvent(PointerEventType.Press, p, buttons = held, button = PointerButton.Primary) }; run(40) }
    fun release(p: Offset) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Release, p, buttons = PointerButtons(), button = PointerButton.Primary) }; run(200) }
    fun carry(a: Offset, b: Offset) { press(a); for (i in 1..6) hover(a + (b - a) * (i / 6f)) }
    /** Busca en la barra de la izquierda dónde está el sitio [key], llevando algo cogido. */
    fun find(key: String, x: Float = 150f): Offset? { var y = 130f; while (y < 1150f) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, Offset(x, y), buttons = held) }; if (SongDrag.over == key) return Offset(x, y + 20f).also { hover(it) }; y += 12f }; return null }
    run(1500)
    val top = args.getOrNull(1)?.toFloat() ?: 398f; val x = 800f
    fun row(i: Int) = Offset(x, top + 28 + 56 * i)

    press(row(0)); hover(row(0) + Offset(3f, 2f)); ok("un clic que tiembla no arrastra", !SongDrag.active); release(row(0)); ok("ni elige nada", Nav.pick.ids.isEmpty())
    carry(row(2), Offset(150f, 130f)); ok("se coge la que se arrastra", SongDrag.songs.map { it.id } == listOf(songs[2].id))
    val dest = find("p$to"); ok("la playlist se marca al pasar", dest != null); shot("1")
    dest?.let { release(it) }
    ok("y al soltar queda dentro", ids(to) == listOf(songs[2].id)); ok("sin salir de la lista", Nav.screen == Screen.PlaylistView(from)); ok("y la de origen, igual", ids(from) == songs.map { it.id })
    shot("2")
    // Varias a la vez, en su orden
    invokeAndWait { val k = LibraryStore.cloudId(from)!!; listOf(5, 1, 3).forEach { Nav.pick.toggle(k, songs[it].id) } }; run(300)
    if (Nav.pick.list != null) { carry(row(3), Offset(150f, 130f)); ok("con varias elegidas van todas", SongDrag.songs.map { it.id } == listOf(1, 3, 5).map { songs[it].id }); find("p$to")?.let { release(it) } }
    ok("quedan las tres detrás", ids(to) == listOf(2, 1, 3, 5).map { songs[it].id }); ok("y se deja de elegir", Nav.pick.list == null)
    carry(row(4), Offset(150f, 130f)); find("liked")?.let { release(it) }; ok("a los me gusta", LibraryStore.isLiked(songs[4].id) && LibraryStore.liked.size == 1)
    carry(row(4), Offset(150f, 130f)); find("liked")?.let { release(it) }; ok("otra vez no la quita", LibraryStore.isLiked(songs[4].id))
    // Una carpeta cerrada se abre al pararse encima
    val folder = "d" + Folders.all.first().id
    carry(row(6), Offset(150f, 130f)); find(folder); run(900); ok("la carpeta se abre sola", Folders.all.first().id in Nav.openFolders)
    find("p$inner")?.let { release(it) }; ok("y se suelta en una de dentro", ids(inner) == listOf(songs[6].id))
    carry(row(7), Offset(800f, 60f)); release(Offset(800f, 60f)); ok("soltar fuera no hace nada", !SongDrag.active && ids(to).size == 4 && ids(inner).size == 1)
    // Viendo los artistas, al coger una salen las playlists
    repeat(40) { if (Nav.toast != null) run(300) } // el aviso con «Deshacer» tapa esa fila mientras se ve
    invokeAndWait { Nav.libraryFilter = 1 }; run(400); carry(row(8), Offset(150f, 130f)); run(200); ok("viendo artistas también se puede", find("p$to") != null); release(Offset(800f, 60f)); run(300)
    ok("y vuelven los artistas", Nav.libraryFilter == 1); invokeAndWait { Nav.libraryFilter = 0 }
    // Una playlist, a la carpeta
    carry(row(1), Offset(150f, 130f)); val place = find("p$to"); release(Offset(800f, 60f)); if (place != null) { carry(place, place + Offset(0f, -40f)); ok("se coge la playlist", SongDrag.list?.id == to && SongDrag.songs.isEmpty()); find("p$from"); ok("otra playlist no la acepta", SongDrag.over != "p$from"); shot("4"); find(folder)?.let { release(it) } }
    ok("la playlist entra en la carpeta", Folders.placed()[LibraryStore.cloudId(to)!!] == Folders.all.first().id && Nav.screen == Screen.PlaylistView(from))
    invokeAndWait { Nav.undo?.invoke() }; run(300); ok("y con Deshacer sale", Folders.placed()[LibraryStore.cloudId(to)!!] == null)
    // Con muchas playlists, la barra se mueve sola hasta las de abajo
    var last = 0L; invokeAndWait { repeat(25) { val n = LibraryStore.createPlaylist("Lista $it"); if (it == 0) last = n } }; run(600)
    carry(row(1), Offset(150f, 130f)); hover(Offset(150f, 1100f)); run(2500); shot("3")
    ok("la barra baja sola", find("p$to") != null || find("p$from") != null || find("p$last") != null); release(Offset(800f, 60f))
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
