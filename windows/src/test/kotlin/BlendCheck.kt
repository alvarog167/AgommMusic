@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Blend en el PC contra el servidor en local con cuentas inventadas. args: carpeta de los PNG, @usuario, código de una amiga y de un amigo. */
fun main(args: Array<String>) {
    check(AppRelease.url.startsWith("http://127.0.0.1") && "MemoryPrefs" in Preferences.userRoot().javaClass.name) { "solo contra el servidor local" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun problem(f: suspend () -> Unit) = runBlocking { runCatching { f() }.exceptionOrNull()?.message }
    val (out, user, lucia, mateo) = args
    ok("enlaces", Blend.codeFromLink("mira https://music.gomezcloud.es/b/ABCD1234 ya") == "ABCD1234" && Blend.codeFromLink("agomm://b/abcd1234") == "ABCD1234" && Blend.codeFromLink("https://music.gomezcloud.es/p/ABCD1234") == null)
    ok("sin cuenta lo dice", problem { Blend.list() } == tr("Inicia sesión para usar Blend"))
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    ui { Player.init(); Player.changeVolume(0f) }
    Account.login("@$user", "demo-local-1"); Names.refresh(); Friends.refresh()
    ok("sin Blends", runBlocking { Blend.list() }.isEmpty())
    ok("código que no existe", problem { Blend.join("ZZZZ9999") } == tr("Ese código no existe o ya se ha usado"))
    ok("código corto", problem { Blend.join("ABC") } == tr("El código tiene que tener 8 letras o números"))
    val own = runBlocking { Blend.invite() }
    ok("invitar", own.first.length == 8 && Blend.codeFromLink(own.second) == own.first, own.second)
    ok("no vale el tuyo", problem { Blend.join(own.first) } == tr("Ese código es tuyo: mándaselo a tu amigo"))
    val gift = Friends.box.firstOrNull { it.kind == Friends.Kind.BLEND }
    ok("llega la invitación de una amiga", gift?.code == lucia)

    lateinit var scene: ImageComposeScene
    fun shot(n: String, ms: Long) { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()); Thread.sleep(40) }; File(out, n).writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    ui { ok("el enlace abre la app en su sitio", AppLinks.open("agomm://b/$lucia") && Nav.screen == Screen.Blend) }
    scene = ImageComposeScene(1280, 900, Density(1f)) { App() }; shot("pc-blend-1.png", 3500)
    runBlocking { Blend.join(lucia); Blend.join(mateo) }
    val l = runBlocking { Blend.list() }; val b = l.first { it.friend.startsWith("Luc") }; val m = Blend.mix(b)
    ok("dos Blends con nombre", l.size == 2 && b.user.startsWith("lucia."), l.map { it.friend })
    ok("coincidencia y artistas", (m.match ?: 0) in 1..99 && "Queen" in m.sharedArtists, "${m.match} % ${m.sharedArtists}")
    ok("la de los dos, la primera", m.songs.first().id == "fJ9rUzIMcZQ" && m.from[m.songs.first().id] == Blend.From.BOTH)
    ok("de cada uno, y sin repetir", m.from.values.toSet().size == 3 && m.songs.distinctBy { it.id }.size == m.songs.size && m.songs.size == 10, m.songs.size)
    ok("el mismo día, la misma", Blend.mix(b).songs == m.songs && Blend.mix(b, day = 1).songs != Blend.mix(b, day = 2).songs)
    val none = l.first { it.friend == "Mateo" }; ok("quien aún no tiene escuchas", none.theirs.isEmpty && Blend.mix(none).match == null)
    ui { Nav.go(Screen.Home) }; shot("x.png", 500); ui { Nav.go(Screen.Blend) }; shot("pc-blend-2.png", 5000)
    // Tocar el primero (el último creado va delante): se busca el de Lucía por su sitio en la lista
    fun click(x: Float, y: Float) { val p = androidx.compose.ui.geometry.Offset(x, y); for (e in listOf(androidx.compose.ui.input.pointer.PointerEventType.Move, androidx.compose.ui.input.pointer.PointerEventType.Press, androidx.compose.ui.input.pointer.PointerEventType.Release)) { scene.sendPointerEvent(e, p); scene.render(System.nanoTime()) } }
    args.getOrNull(4)?.split(",")?.let { (x, y) -> click(x.toFloat(), y.toFloat()); shot("pc-blend-3.png", 8000) }
    ui { Nav.go(Screen.Friends) }; shot("x.png", 800); ui { Nav.blendWith = Friends.list.first { it.user.startsWith("mateo") }; Nav.go(Screen.Blend) }; shot("pc-blend-4.png", 3500)
    runBlocking { Blend.leave(b.id) }; ok("salir", runBlocking { Blend.list() }.map { it.friend } == listOf("Mateo"))
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
