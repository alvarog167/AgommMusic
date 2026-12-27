import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Perfiles de quien solo hace pódcasts, de quien también hace música y de músicos, en silencio y sin ventanas (ver ClipAudio.kt). */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    YouTubeMusic.init(AppDirs.base)
    val wild = "UCBYyJBCtCvgqA4NwtoPMwpQ"
    runBlocking {
        if (args[1] == "musicos") {
        // Músicos: ninguno puede salir como pódcast
        val names = args[2].toInt().let { n -> listOf("Quevedo", "Aitana", "Bad Bunny", "Rosalía", "Estopa", "Extremoduro", "Taylor Swift", "Metallica", "Bizarrap", "Duki", "Melendi", "Joaquín Sabina", "Ludovico Einaudi", "Hans Zimmer", "Lofi Girl", "Andy y Lucas",
            "Jordi Wild", "Joe Rogan", "La Ruina", "Leiva", "Snoop Dogg", "Logic", "Above & Beyond", "Oliver Heldens", "Berliner Philharmoniker", "Natos y Waor", "El Kanka", "Mozart", "Cantajuego", "Marea").drop(n * 15).take(15) }
        val music = names.chunked(6).flatMap { some -> delay(1500); some.map { n -> async { val a = YouTubeMusic.artistNamed(n); Triple(n, a, a?.let { Podcasts.channel(it.first) }) } }.awaitAll() }
        music.filter { it.third == null }.forEach { println("  sin respuesta: ${it.first} ${it.second}") }
        ok("${music.count { it.third != null }} músicos, ninguno como pódcast", music.none { it.third?.only == true } && music.count { it.third != null } == 15)
        println("  con música y pódcast: " + music.filter { it.third?.shows?.isNotEmpty() == true }.joinToString { "${it.second!!.second} (${it.third!!.shows.size})" })
        }
        if (args[1] == "canales") {
        // Quien publica los pódcasts que salen al buscar
        val found = listOf("humor", "historia", "crímenes reales", "entrevistas", "noticias", "science podcast").let { l -> l.drop(args[2].toInt() * 3).take(3) }.map { q -> async { Podcasts.search(q).orEmpty().take(8) } }.awaitAll().flatten().filter { it.channel.isNotEmpty() }.distinctBy { it.channel }
        val who = found.chunked(6).flatMap { some -> delay(1500); some.map { p -> async { p to Podcasts.channel(p.channel) } }.awaitAll() }
        println("  de ${who.size} canales de pódcast: ${who.count { it.second?.only == true }} reconocidos; los demás: " + who.filter { it.second?.only != true }.joinToString { "${it.first.author} [${it.second?.shows?.size}/${it.second?.latest?.size}]" })
        ok("reconoce a casi todos", who.count { it.second?.only == true } >= who.size * 0.7 && who.size >= 10)
        }
        if (args[1] != "perfil") return@runBlocking
        for ((q, id) in listOf("The Wild Project" to wild, "nude project" to "UCmCg86gXHnROv4ZIXbdGWlg", "Estirando el chicle" to "UCN72DKdHRzVQBWkEMlhqW7Q")) ok("se llega a $q por su nombre", YouTubeMusic.artistNamed(q)?.first == id)
        ok("«La Ruina» es un músico (hay tres) y no el pódcast", YouTubeMusic.artistNamed("La Ruina")?.first.let { it != null && Podcasts.channel(it)?.only != true })
        ok("todos los pódcasts, no los 10 primeros", Podcasts.channel("UCN72DKdHRzVQBWkEMlhqW7Q")!!.shows.size > 10)
        // Todos los episodios, hasta el final
        val p = Podcasts.page(Podcasts.channel(wild)!!.self)!!
        val all = LinkedHashMap<String, Episode>(); p.episodes.forEach { all[it.song.id] = it }
        var next = p.next; var pages = 0
        while (next != null && pages < 60) { val m = Podcasts.more(p.show, next); if (m == null) { println("  fallo en la página $pages"); break }; m.first.forEach { all.putIfAbsent(it.song.id, it) }; next = m.second; pages++; if (pages == 1) println("  al bajar la primera vez: ${all.size}") }
        println("  ${p.show.name}: ${p.shows.size} pódcasts, ${all.size} episodios en $pages páginas; el más antiguo, ${all.values.last().date} «${all.values.last().song.title}»")
        ok("llegan todos los episodios, más allá de los 180", next == null && all.size > 300)
    }
    if (args[1] != "perfil") { println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad) }
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); if (!Player.muted) Player.toggleMute(); Podcasts.clear()
        scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
        Nav.go(Screen.ArtistView(wild, "The Wild Project"))
    }
    val t0 = System.nanoTime()
    fun render() = scene!!.render(System.nanoTime() - t0)
    fun run(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { render().close() }; Thread.sleep(33) } }
    fun shot(name: String) { invokeAndWait { File(args[0], "$name.png").writeBytes(render().encodeToData()!!.bytes) } }
    run(3500); shot("perfil-podcast")
    // Poner uno desde el perfil
    val c = runBlocking { Podcasts.channel(wild)!! }
    invokeAndWait { Player.playEpisode(c.latest, c.latest[1], c.self) }
    run(30_000) { Player.positionMs > 300 }
    ok("suena desde el perfil y cuenta como episodio", Podcasts.isEpisode(Player.current?.id) && Player.positionMs > 300)
    invokeAndWait { Player.seek(1_800_000) }; run(6000)
    ok("se acuerda de por dónde iba y no cuenta como música", LibraryStore.history.none { Podcasts.isEpisode(it.id) } && Podcasts.isEpisode(c.latest[1].song.id))
    invokeAndWait { Player.toggle(); Nav.go(Screen.Home); openArtist("The Wild Project", Player.current!!.id) }
    ok("su nombre en el reproductor lleva al perfil", Nav.screen == Screen.ArtistView(wild, "The Wild Project"))
    ok("guarda el minuto", (Podcasts.heard[c.latest[1].song.id]?.at ?: 0) > 1_790_000)
    run(1500); invokeAndWait { scene!!.sendPointerEvent(PointerEventType.Move, Offset(800f, 600f)); repeat(12) { scene!!.sendPointerEvent(PointerEventType.Scroll, Offset(800f, 600f), Offset(0f, 5f)) } }
    run(2500); shot("perfil-podcast-abajo")
    invokeAndWait { Nav.go(Screen.ArtistView("UCVY2na9iDAShVRRKWYMC10g", "Leiva")) }; run(6000); shot("perfil-mixto-arriba")
    invokeAndWait { scene!!.sendPointerEvent(PointerEventType.Move, Offset(800f, 600f)); repeat(12) { scene!!.sendPointerEvent(PointerEventType.Scroll, Offset(800f, 600f), Offset(0f, 9f)) } }; run(2500); shot("perfil-mixto")
    invokeAndWait { Nav.searchQuery = "the wild project"; Nav.go(Screen.Search) }; run(6000); shot("perfil-buscar")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
