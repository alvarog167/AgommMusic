@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Buscar en la cola: encuentra más allá de las 100 que se ven, y «Que suene la siguiente» la sube. Uso: ColaBuscarCheckKt <carpeta>. */
import kotlinx.coroutines.runBlocking

/** La radio en directo, sin sonido: rótulos, búsqueda, sonar, pasar de emisora, pausa larga y una rota. Uso: EmisorasCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0; fun ok(b: Boolean, t: String) { println((if (b) "OK   " else "MAL  ") + t); if (!b) bad++ }
    fun said(raw: String?, name: String = "LOS40") = Stations.song(name, raw, 1)?.text
    ok(said("DUA LIPA - LEVITATING") == "Dua Lipa – Levitating", "un rótulo en mayúsculas: ${said("DUA LIPA - LEVITATING")}")
    ok(said("AC/DC - T.N.T.") == "AC/DC – T.N.T." && said("Rosalía - Despechá") == "Rosalía – Despechá", "otros rótulos: ${said("AC/DC - T.N.T.")}")
    ok(listOf(null, "", "LOS40", "LOS40 - LOS40", "Publicidad - 30s", "www.radio.com - Escucha", "Anda Ya", " - ", "LOS_40 - En directo").all { said(it) == null }, "lo que no es una canción, fuera")
    ok(Stations.safe("http://a.streamtheworld.com/x") == "https://a.streamtheworld.com/x" && Stations.safe("http://radio.es/x") == null && Stations.safe("http://a.flumotion.com:8000/x") == null && Stations.safe("https://x.es") == "https://x.es", "solo direcciones seguras")
    fun st(n: String, p: String) = Station("00000000-0000-0000-0000-" + n.hashCode().toUInt().toString().padStart(12, '0').take(12), n, "https://x.es/$n", "", p, "", false)
    ok(Stations.rank(listOf(st("Mi LOS40", "Spain"), st("LOS40 Dance", "España"), st("LOS40", "México"), st("LOS40", "Madrid, España")), "los 40").map { it.name + it.place }.first() == "LOS40Madrid, España", "la de aquí con ese nombre, la primera")
    // Un rótulo en Latin-1 detrás de 100 bytes de sonido, y uno vacío antes
    val sign = "StreamTitle='Rosal\u00eda - Malamente';".toByteArray(Charsets.ISO_8859_1).let { it + ByteArray(48 - it.size) }
    ok(RadioTitles.title((ByteArray(100) + 0.toByte() + ByteArray(100) + 3.toByte() + sign).inputStream(), 100) == "Rosalía - Malamente", "lee el rótulo del chorro de sonido")

    invokeAndWait { Player.init(); Player.changeVolume(0f); Nav.go(Screen.Radio) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun wait(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(30) } }
    fun shot(n: String) = invokeAndWait { File(args[0], n).writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    val top = runBlocking { Stations.top() }.orEmpty(); ok(top.size > 20 && top.all { it.url.startsWith("https://") }, "las más oídas de ${Stations.country}: ${top.size}, ${top.take(4).map { it.name }}")
    val l40 = runBlocking { Stations.search("los 40") }.orEmpty(); ok(l40.firstOrNull()?.name?.replace(" ", "").equals("LOS40", true), "«los 40»: ${l40.take(4).map { it.name + " (" + it.place + ")" }}")
    ok(runBlocking { Stations.search("cadena dial") }.orEmpty().any { it.name.startsWith("Cadena Dial") }, "«cadena dial» sale")
    ok(runBlocking { Stations.search("zzqqxxyy") }?.isEmpty() == true, "una que no existe: vacío, no un fallo")
    val lands = runBlocking { Stations.countries() }; ok(lands.size > 60 && lands[0].first == Stations.home && lands.any { it.second == "Argentina" }, "países: ${lands.size}, ${lands.take(4)}")
    invokeAndWait { Stations.move("AR") }; val far = runBlocking { Stations.top() }.orEmpty(); ok(far.isNotEmpty() && far.all { it.place.endsWith("Argentina") }, "las de Argentina: ${far.take(3).map { it.name }}")
    wait(2500); shot("radio-ar.png"); invokeAndWait { Stations.move(Stations.home) }; ok(Stations.country == Stations.home, "y vuelta a casa")
    wait(2500); shot("radio-1.png")
    invokeAndWait { Player.playStation(l40, l40[0]) }
    val a = System.currentTimeMillis(); wait(15000) { Player.isPlaying && !Player.isLoading }
    ok(Player.isPlaying && !Player.isLoading, "suena ${Player.current?.title} a los ${System.currentTimeMillis() - a} ms")
    wait(16000) { Stations.now != null }; println("     dice: ${Stations.now?.text}")
    ok(Player.durationMs == 0L && Stations.recent.firstOrNull()?.id == l40[0].id, "sin duración, y apuntada como la última")
    invokeAndWait { toggleLike(Player.current!!) }; wait(600); ok(Stations.mine.size == 1 && LibraryStore.liked.isEmpty(), "guardada en tus emisoras y no en Tus me gusta")
    val was = Player.current!!.id; invokeAndWait { Player.next() }; wait(15000) { Player.current?.id != was && Player.isPlaying && !Player.isLoading }
    ok(Player.current?.id != was && Player.isPlaying && !Player.isLoading, "siguiente emisora: ${Player.current?.title}")
    invokeAndWait { Player.previous() }; wait(15000) { Player.current?.id == was && !Player.isLoading }; ok(Player.current?.id == was && Player.isPlaying, "y volver a la de antes")
    wait(12000) { Stations.now != null }; ok(Stations.now != null, "dice qué suena: ${Stations.now?.text}")
    val song = Stations.now?.let { runBlocking { Stations.track(it) } }; ok(song != null, "y se encuentra para guardarla: ${song?.artist} – ${song?.title}")
    shot("radio-2.png"); invokeAndWait { Nav.nowPlaying = true }; wait(2500); shot("radio-3.png"); invokeAndWait { Nav.nowPlaying = false }
    val old = Player.playing()?.first; invokeAndWait { Player.toggle() }; wait(9000); ok(!Player.isPlaying, "en pausa"); invokeAndWait { Player.toggle() }; wait(300); val back = Player.playing()?.first !== old; wait(12000) { !Player.isLoading }
    ok(back && Player.isPlaying && !Player.isLoading, "tras la pausa larga se vuelve a conectar al directo")
    val gone = st("Rota", "España").copy(url = "https://20103.live.streamtheworld.com/ESTA_NO_EXISTE_ZZ"); invokeAndWait { Player.playStation(listOf(gone), gone) }
    wait(20000) { !Player.isPlaying && !Player.isLoading }; ok(!Player.isPlaying && !Player.isLoading && Player.current?.title == "Rota", "una rota se para y no se queda cargando")
    ok(PlayLog.entries().none { Stations.isOne(it.song.id) } && LibraryStore.history.none { Stations.isOne(it.id) }, "nada de la radio en tu historial ni en tu resumen")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
