import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import javax.swing.SwingUtilities

/**
 * Prueba de la cuenta en el PC contra el servidor local (AGOMM_TEST=1, AGOMM_RELEASE_URL, AGOMM_RELEASE_KEY
 * y otro LOCALAPPDATA). args: carpeta de salida, correo, contraseña.
 */
fun main(args: Array<String>) {
    val out = File(args[0]); val mail = args[1]; val pw = args[2]
    fun ok(c: Boolean, m: String) = println((if (c) "OK   " else "FAIL ") + m)
    YouTubeMusic.init(AppDirs.base)
    println("antes: " + LibraryStore.playlists.map { it.name + ":" + it.songs.size } + " likes=" + LibraryStore.liked.size + " pendientes=" + LibraryStore.pendingCount)
    var scene: ImageComposeScene? = null
    SwingUtilities.invokeAndWait {
        Player.init()
        scene = ImageComposeScene(1320, 860, Density(1f)) {
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) {
                if (Account.email == null || Account.mustChange) AccountGate() else App()
            } } } }
        }
    }
    val t0 = System.nanoTime()
    fun shot(ms: Long, name: String) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { SwingUtilities.invokeAndWait { scene!!.render(System.nanoTime() - t0) }; Thread.sleep(40) }
        SwingUtilities.invokeAndWait { File(out, "$name.png").writeBytes(scene!!.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    shot(1500, "pc_gate")
    Account.login(mail, pw)
    AccountSync.afterLogin()
    Thread.sleep(500)
    while (AccountSync.syncing) Thread.sleep(200)
    Thread.sleep(500)
    println("tras entrar: " + LibraryStore.playlists.map { it.name + ":" + it.songs.size } + " likes=" + LibraryStore.liked.size + " hist=" + LibraryStore.history.size + " pendientes=" + LibraryStore.pendingCount)
    ok(LibraryStore.merged, "fusión hecha")
    ok(LibraryStore.playlists.count { it.name.equals("verano", true) } == 1, "Verano no se duplica")
    val id = LibraryStore.createPlaylist("Creada en PC")
    LibraryStore.addManyToPlaylist(id, listOf(Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"), Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", "https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg")))
    LibraryStore.playlists.firstOrNull { it.name == "Desde el PC" }?.let { LibraryStore.renamePlaylist(it.id, "Desde el PC (renombrada)") }
    PlayLog.record(Song("kJQP7kiw5Fk", "Despacito", "Luis Fonsi", "https://i.ytimg.com/vi/kJQP7kiw5Fk/hqdefault.jpg"), 120_000)
    ok(LibraryStore.pendingCount == 3, "3 cambios pendientes: " + LibraryStore.pendingCount)
    val r = AccountSync.syncNow()
    ok(r == AccountSync.OK && LibraryStore.pendingCount == 0, "sincronizar ahora: $r")
    println("después: " + LibraryStore.playlists.map { it.name + ":" + it.songs.size })
    SwingUtilities.invokeAndWait { Nav.go(Screen.Settings) }
    shot(2500, "pc_settings")
    SwingUtilities.invokeAndWait { Nav.go(Screen.Home) }
    shot(2500, "pc_home")
    // Cerrar sesión: vacía el PC y vuelve la pantalla de entrar
    Account.logout()
    Thread.sleep(500)
    ok(Account.email == null && LibraryStore.playlists.isEmpty(), "cerrar sesión vacía el PC")
    shot(1000, "pc_gate_after")
    Account.login(mail, pw); AccountSync.afterLogin(); Thread.sleep(500); while (AccountSync.syncing) Thread.sleep(200); Thread.sleep(500)
    ok(LibraryStore.playlists.any { it.name == "Creada en PC" }, "al volver a entrar vuelve todo: " + LibraryStore.playlists.map { it.name })
    println("fin"); Runtime.getRuntime().halt(0)
}
