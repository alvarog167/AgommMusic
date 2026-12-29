@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.util.prefs.Preferences

/** Importar el mismo enlace otra vez añade lo nuevo y no hace otra copia. Uso: ImportarOtraVezCheckKt <enlace de playlist de YouTube> */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    YouTubeMusic.init(AppDirs.base); LibraryStore.playlists.size; ui { Player.init() }
    val scene = ImageComposeScene(1000, 700, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { App() }
    val start = System.nanoTime()
    fun until(s: Int, f: () -> Boolean): Boolean { val end = System.currentTimeMillis() + s * 1000; while (System.currentTimeMillis() < end) { ui { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start) }; if (f()) return true; Thread.sleep(30) }; return f() }
    fun bring(): String? { ui { Nav.toast("espera"); Nav.importLink = args[0]; Nav.showImport = true }; until(40) { Nav.toast != null && Nav.toast != "espera" && !Nav.showImport }; if (Nav.showImport) java.io.File("importar.png").writeBytes(scene.render(System.nanoTime() - start).encodeToData()!!.bytes); Thread.sleep(300); return Nav.toast }
    ok("la primera vez se crea", bring()?.startsWith("Importada") == true && LibraryStore.playlists.size == 1, Nav.toast ?: "nada")
    val p = LibraryStore.playlists.first(); val all = p.songs.map { it.id }
    ok("la segunda, está al día", bring()?.contains("al día") == true && LibraryStore.playlists.size == 1, Nav.toast ?: "nada")
    ui { LibraryStore.removeManyFromPlaylist(p.id, all.take(2).toSet()) }
    until(3) { LibraryStore.playlist(p.id)!!.songs.size == all.size - 2 }
    ok("si faltan dos, se añaden", bring()?.contains("2 canciones") == true && LibraryStore.playlists.size == 1 && LibraryStore.playlist(p.id)!!.songs.map { it.id }.toSet() == all.toSet(), Nav.toast ?: "nada")
    ui { LibraryStore.renamePlaylist(p.id, "Mi nombre") }; until(3) { LibraryStore.playlist(p.id)!!.name == "Mi nombre" }
    ok("con otro nombre también la reconoce, por su enlace", bring()?.contains("«Mi nombre» y está al día") == true && LibraryStore.playlists.size == 1, Nav.toast ?: "nada")
    ui { LibraryStore.renamePlaylist(p.id, p.name) }
    val uid = LibraryStore.cloudId(p.id)!!; ok("se acuerda del enlace", Origins.of(uid) == args[0] && java.io.File(AppDirs.data, "origins.json").readText().contains("list="))
    Origins.set(uid, "https://www.youtube.com/playlist?list=PLotradistinta"); Origins.set(uid, "pegado a mano"); ok("lo que no es un enlace no se guarda", Origins.of(uid)!!.endsWith("PLotradistinta"))
    ui { LibraryStore.removeManyFromPlaylist(p.id, all.toSet()); LibraryStore.addManyToPlaylist(p.id, listOf(Song("zzzzzzzzzzz", "Mía", "Yo", ""))) }
    until(3) { LibraryStore.playlist(p.id)!!.songs.size == 1 }
    ok("otra tuya con el mismo nombre no se toca", bring()?.startsWith("Importada") == true && LibraryStore.playlists.size == 2 && LibraryStore.playlist(p.id)!!.songs.size == 1, Nav.toast ?: "nada")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
