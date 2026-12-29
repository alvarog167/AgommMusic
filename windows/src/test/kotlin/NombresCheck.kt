import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/**
 * El @usuario y el nombre visible, contra wrangler dev en :8799: se eligen, se ven en las playlists y las Jam, y se entra con él.
 * args: carpeta para los PNG. Con pc.sh (datos aparte) y U=http://127.0.0.1:8799.
 */
fun main(args: Array<String>) {
    check(AppRelease.url.startsWith("http://127.0.0.1") && "MemoryPrefs" in Preferences.userRoot().javaClass.name) { "solo contra el servidor local" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    fun fails(block: () -> Unit) = runCatching(block).exceptionOrNull()?.message
    ok("de un nombre sale una idea", Names.from("  Ana María ") == "ana.maria" && Names.from("Iñaki!! 3") == "inaki.3" && Names.from("..a..") == "a")
    ok("se escribe ya limpio", Names.typed("@Ána Peña-1.x") == "anapena1.x" && Names.login(" @Ana.1 ") == "ana.1" && Names.login("a") == null)
    ok("reglas", !Names.valid("ana.") && !Names.valid("1234") && !Names.valid("a..b") && Names.valid("_ana_"))

    Player.init()
    val n = System.currentTimeMillis().toString(36).takeLast(6); val mail = "pc$n@prueba.local"; val pass = "clave-larga-ñ"
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true); put("jam_name", "Escrito aquí") }
    Account.register(mail, pass)
    Names.refresh()
    ok("cuenta nueva: se le ofrece", Names.offer && Names.user.isEmpty() && Names.direct)
    ok("sin elegir, la Jam usa el de antes", JamPc.name == "Escrito aquí")

    val t0 = System.nanoTime()
    lateinit var scene: ImageComposeScene
    fun shot(name: String, ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    invokeAndWait {
        Nav.go(Screen.Settings); Nav.settingsPage = SettingsPage.entries.first()
        scene = ImageComposeScene(1200, 760, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    shot("nombre-pc-1", 3500)
    ok("la ventana sale sola", Names.open)
    ok("mal escrito", Names.check("ab").problem != null && Names.save("admin", null) == tr("Ese nombre no se puede usar"))
    ok("guardado", Names.save("pc.$n", "Ana María") == null && Names.user == "pc.$n" && Names.shown == "Ana María" && !Names.offer)
    invokeAndWait { Names.open = false }
    ok("no se cambia enseguida", Names.save("otro.$n", null)?.contains(Names.day(Names.next)) == true)
    ok("la Jam usa el de la cuenta", JamPc.name == "Ana María")
    shot("nombre-pc-2", 1500)
    invokeAndWait { Names.open = true }; shot("nombre-pc-3", 1200); invokeAndWait { Names.open = false }

    val song = Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
    val link = PlaylistShare.list("Mi lista", listOf(song))?.url
    val got = PlaylistShare.parse(link)?.let { PlaylistShare.fetch(it.id) }
    ok("la playlist dice de quién es", got?.by == "pc.$n" && got.songs.size == 1)

    Account.logout()
    ok("al salir no queda nada", Names.user.isEmpty() && Names.shown.isEmpty() && !File(AppDirs.data, "names.json").exists() && JamPc.name == "Escrito aquí")
    ok("con la contraseña mal no entra", fails { Account.login("@pc.$n", "otra-clave") } == tr("@usuario o contraseña incorrectos. Prueba con tu correo") && Account.email == null)
    ok("ni con algo que no es nada", fails { Account.login("a b", pass) } == tr("Escribe tu correo o tu @usuario"))
    shot("nombre-pc-4", 700)
    Account.login(" @PC.$n ", pass); Names.refresh()
    ok("entra con el @usuario", Account.email == mail && Names.user == "pc.$n" && !Names.offer)
    Account.changePassword("clave-nueva-1"); Account.logout()
    ok("cambia la contraseña: la vieja no vale", fails { Account.login("pc.$n", pass) } != null)
    Thread.sleep(61_000) // el servidor deja entrar pocas veces por minuto
    Account.login("pc.$n", "clave-nueva-1"); ok("y la nueva sí", Account.email == mail)
    Account.logout(); Account.login(mail, "clave-nueva-1"); ok("y con el correo, como siempre", Account.email == mail)
    Account.deleteAccount("clave-nueva-1")
    ok("cuenta de prueba borrada", Account.email == null && Names.user.isEmpty())
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
