import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Los amigos, contra wrangler dev en :8799 con las cuentas inventadas de seed.mjs. args: carpeta para los PNG y el sufijo de esas cuentas. */
fun main(args: Array<String>) {
    check(AppRelease.url.startsWith("http://127.0.0.1") && "MemoryPrefs" in Preferences.userRoot().javaClass.name) { "solo contra el servidor local" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    val x = args[1]
    ok("enlaces", Friends.codeFrom("hola https://music.gomezcloud.es/u/Ana.1 y más") == "ana.1" && Friends.codeFrom("agomm://u/ana_b") == "ana_b" && Friends.codeFrom("https://music.gomezcloud.es/u/a") == null && Friends.codeFrom("ve a …/u/ana.") == null)
    ok("un enlace con punto final", Friends.codeFrom("mira https://music.gomezcloud.es/u/ana.") == "ana")
    ok("hace cuánto", Friends.ago(0, 30_000) == tr("ahora") && Friends.ago(0, 3 * 3_600_000) == tr("hace {0} h", 3) && Friends.ago(0, 50 * 3_600_000L) == tr("hace {0} d", 2))
    ok("inicial y color fijos", Friends.letter("_ana") == "A" && Friends.tint("ana") == Friends.tint("ana"))
    Player.init()
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    Account.login("@alvaro.$x", "demo-local-1"); Names.refresh()
    ok("carga", Friends.refresh() == null && Friends.list.size == 4 && Friends.asks.size == 1 && Friends.box.size == 2 && Friends.sent.size == 1)
    ok("primero los que escuchan", Friends.list.take(3).all { it.live } && Friends.list.last().song == null)
    ok("avisa una vez", Friends.news != null && Friends.fresh == 3); Friends.news = null; Friends.refresh(); ok("y no repite", Friends.news == null)

    val t0 = System.nanoTime()
    lateinit var scene: ImageComposeScene
    fun open(w: Int, h: Int) = invokeAndWait { scene = ImageComposeScene(w, h, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun shot(name: String, ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    invokeAndWait { Nav.go(Screen.Friends) }; open(1200, 820); shot("amigos-pc-1", 3500)
    ok("visto", Friends.fresh == 1)
    val lucia = Friends.list.first { it.user == "lucia.$x" }
    val s = Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
    invokeAndWait { Nav.go(Screen.Home); Nav.friendOpen = lucia.id }; shot("inicio-pc", 2500); invokeAndWait { Nav.go(Screen.Friends) }; shot("amigos-pc-2", 1500)
    invokeAndWait { Nav.share = ToShare(s.title, listOf(s), song = s) }; shot("amigos-pc-3", 2000); invokeAndWait { Nav.share = null }
    ok("acepta", Friends.answer(Friends.asks.first(), true) == null && Friends.list.size == 5 && Friends.asks.isEmpty())
    ok("manda canción, corazón, Jam y mezcla", Friends.sendSong(Friends.list, s) == null && Friends.sendLike(lucia, s) == null && Friends.sendJam(listOf(lucia), "ABCD1234") == null && Friends.sendBlend(listOf(lucia), "ABCD1234") == null)
    val l = PlaylistShare.list("Mi lista", listOf(s)); ok("manda una playlist", l != null && Friends.sendList(listOf(lucia), "Mi lista", 1, l.url) == null && Friends.sendList(listOf(lucia), "x", 1, "nada") != null)
    ok("errores claros", Friends.add("nadie.$x") {} == tr("No hay nadie con ese @usuario") && Friends.add("alvaro.$x") {} == tr("Ese eres tú") && Friends.add("lucia.$x") {} == tr("Ya sois amigos") && Friends.add("a") {} == tr("Escribe su @usuario"))
    ok("enseñar lo que escucho", Friends.setShare(true) == null && Friends.share && Friends.setShare(false) == null && !Friends.share)
    val g = Friends.box.first(); Friends.done(g); ok("quitar uno", Friends.box.none { it.id == g.id } && Friends.box.size == 1)
    val nora = Friends.list.first { it.user == "nora.$x" }
    ok("bloquear", Friends.remove(nora, block = true) == null && Friends.list.none { it.user == nora.user } && Friends.blocked.any { it.user == nora.user })
    ok("desbloquear", Friends.unblock(Friends.blocked.first()) == null && Friends.blocked.isEmpty())
    invokeAndWait { Nav.go(Screen.Home); scene.close(); Nav.toggleSidebar(); Nav.go(Screen.Friends) }; open(860, 700); shot("amigos-pc-4", 1500)
    Account.logout(); ok("al salir no queda nada", Friends.list.isEmpty() && !Friends.loaded && !File(AppDirs.data, "friends.json").exists())
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
