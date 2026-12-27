import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.net.URI
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/**
 * Ajustes en PNG y «Borrar toda la biblioteca», con datos aparte y el servidor de verdad en este PC (AGOMM_RELEASE_URL).
 * Uso: AjustesLookKt <carpeta>, con AGOMM_TEST=1, LOCALAPPDATA temporal y -Djava.util.prefs.PreferencesFactory=MemoryPrefs.
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    check(AppRelease.url.startsWith("http://127.0.0.1")) { "tiene que ser el servidor de prueba" }
    fun put(name: String, v: Any) = Account::class.java.getDeclaredField(name).apply { isAccessible = true }.set(Account, v)
    put("token", "1".repeat(64))
    Account::class.java.methods.plus(Account::class.java.declaredMethods).first { it.name == "setEmail" }.apply { isAccessible = true }.invoke(Account, "prueba@test.es")
    fun server(mode: String) = URI("${AppRelease.url.trimEnd('/')}/_$mode").toURL().readText()
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    fun song(i: Int) = Song("cancion$i", "Canción $i", "Artista", "")
    fun has() = Triple(LibraryStore.playlists.size, LibraryStore.liked.size, LibraryStore.pendingCount)

    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    val id = LibraryStore.createPlaylist("Mía")
    LibraryStore.addManyToPlaylist(id, (1..30).map(::song)); LibraryStore.toggleLike(song(1)); LibraryStore.recordPlay(song(2))
    ok("se sube la biblioteca", AccountSync.syncNow() == AccountSync.OK && has() == Triple(1, 1, 0))
    LibraryStore.toggleLike(song(3))
    server("off"); ok("sin conexión no se borra nada", AccountSync.clearLibraryNow() != null && has() == Triple(1, 2, 1))
    server("cut"); ok("si se corta al borrar, tampoco", AccountSync.clearLibraryNow() != null && has() == Triple(1, 2, 0))
    server("on"); ok("y no se borra más tarde sin avisar", AccountSync.syncNow() == AccountSync.OK && has() == Triple(1, 2, 0))
    LibraryStore.clearHistory(); ok("borrar el historial", AccountSync.syncNow() == AccountSync.OK && LibraryStore.history.isEmpty() && LibraryStore.liked.size == 2)

    var scene: ImageComposeScene? = null
    val t0 = System.nanoTime()
    fun shot(name: String, ms: Long = 700) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime() - t0) }; Thread.sleep(25) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    for ((w, h) in listOf(1320 to 860, 980 to 640)) {
        invokeAndWait {
            Nav.go(Screen.Settings)
            scene = ImageComposeScene(w, h, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
        }
        shot("$w-0", 1200)
        for (p in SettingsPage.entries) { invokeAndWait { Nav.settingsPage = p }; shot("$w-${p.name}", 450) }
        invokeAndWait { scene!!.close() }
    }
    ok("borrarlo todo", AccountSync.clearLibraryNow() == null && has() == Triple(0, 0, 0))
    val again = LibraryStore.createPlaylist("Nueva"); LibraryStore.addToPlaylist(again, song(5))
    ok("y se puede empezar de cero", AccountSync.syncNow() == AccountSync.OK && has() == Triple(1, 0, 0) && LibraryStore.playlists[0].songs.size == 1)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
