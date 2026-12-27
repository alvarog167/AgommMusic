import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/**
 * Carpetas, episodios nuevos y descargados, y «Quitar solas las que no escuchas», sin ventanas y con datos aparte (ver ClipAudio.kt).
 * Uso: CarpetasLookKt <carpeta de las capturas>.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    val day = 24 * 60 * 60_000L; val now = System.currentTimeMillis()
    val ids = listOf("dQw4w9WgXcQ", "kJQP7kiw5Fk", "JGwWNGJdvx8", "RgKAFK5djSk", "OPf0YbXqDm0", "9bZkp7q19f0", "fJ9rUzIMcZQ", "hT_nvWreIhg")
    fun song(i: Int) = Song(ids[i % ids.size], "Canción $i", "Artista $i", "https://i.ytimg.com/vi/${ids[i % ids.size]}/hqdefault.jpg")

    // ---------------------------------------------------------------- Descargas que ya no se escuchan
    val all = (0..5).map(::song)
    val saved = mapOf(all[0].id to now - 400 * day, all[1].id to now - 400 * day, all[2].id to now - 20 * day, all[3].id to 0L, all[4].id to now - 400 * day, all[5].id to now - 100 * day)
    fun old(months: Int) = OldDownloads.find(all, months, mapOf(all[1].id to now - 5 * day), { saved[it]!! }, { 1000 }, setOf(all[4].id), now)
    ok("nunca: no se toca nada", old(0).songs.isEmpty())
    ok("3 meses: la vieja y la de hace 100 días", old(3).songs == listOf(all[0], all[5]) && old(3).bytes == 2000L)
    ok("1 año: solo la vieja; ni la que sonó hace poco, ni la de la cola, ni la que no se sabe", old(12).songs == listOf(all[0]))

    // ---------------------------------------------------------------- Episodios nuevos
    Podcasts.clear()
    val show = Podcast("MPSPprueba", "The Wild Project", "Jordi Wild", song(0).thumbnailUrl, "UCyo"); val other = Podcast("MPSPotro", "Otro", "Yo", song(1).thumbnailUrl)
    fun ep(i: Int, id: String = ids[i]) = Episode(Song(id, "#$i · Un episodio con un título bastante largo para ver cómo queda", "Jordi Wild", "https://i.ytimg.com/vi/$id/hqdefault.jpg"), 3600 + i * 600, "hace $i días")
    ok("de los que no sigues no se avisa", Podcasts.arrived(show, listOf(ep(3), ep(2))).isEmpty() && Podcasts.news.isEmpty())
    invokeAndWait { Podcasts.toggle(show) }
    ok("la primera vez solo se apuntan", Podcasts.arrived(show, listOf(ep(3), ep(2))).isEmpty() && Podcasts.news.isEmpty())
    val new = Podcasts.arrived(show, listOf(ep(5), ep(4), ep(3), ep(2)))
    ok("salen dos: ${new.map { it.episode.song.title.take(2) }}", new.map { it.episode } == listOf(ep(5), ep(4)) && Podcasts.news.size == 2)
    ok("y no se repite el aviso", Podcasts.arrived(show, listOf(ep(5), ep(4), ep(3))).isEmpty() && Podcasts.news.size == 2)
    println("aviso: " + newsLabel(new) + " / " + newsLabel(new.take(1)))
    Podcasts.know(listOf(ep(5)), show); Podcasts.mark(ep(5).song.id, true)
    ok("el que ya has oído deja de ser nuevo", Podcasts.news.map { it.episode } == listOf(ep(4)))

    // ---------------------------------------------------------------- Descargar un episodio de verdad y quitarlo
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute()
        scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
        Nav.go(Screen.Podcasts)
    }
    val t0 = System.nanoTime()
    fun run(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { scene!!.render(System.nanoTime() - t0).close() }; Thread.sleep(33) } }
    fun shot(name: String) { invokeAndWait { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime() - t0).encodeToData()!!.bytes) } }
    invokeAndWait { Podcasts.keep(ep(0), show); Downloads.download(listOf(ep(0).song, song(6))) }
    ok("mientras, se ve que se está bajando", Downloads.working.size == 2)
    run(60_000) { Downloads.working.isEmpty() }
    ok("bajados los dos", Downloads.ids == setOf(ids[0], ids[6]))
    ok("el episodio no sale entre las canciones", Downloads.music.map { it.id } == listOf(ids[6]))
    invokeAndWait { Podcasts.tell(ep(2).song.id, 900_000, 3_600_000); Podcasts.know(listOf(ep(2)), show); Podcasts.tell(ep(2).song.id, 900_000, 3_600_000) }
    run(2500); shot("podcasts")

    // ---------------------------------------------------------------- Limpiar
    ok("recién bajadas no se van", Downloads.old(1).songs.isEmpty())
    val file = Downloads.fileFor(ids[6])!!; file.setLastModified(now - 200 * day)
    ok("la de hace 200 días sí", Downloads.old(3).songs.map { it.id } == listOf(ids[6]) && Downloads.old(12).songs.isEmpty())
    Settings.changeCleanMonths(3)
    invokeAndWait { Nav.settingsPage = SettingsPage.STORAGE; Nav.go(Screen.Settings) }; run(1200); shot("limpiar")
    LibraryStore.toggleLike(song(6))
    runBlocking { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Downloads.cleanDaily() } }
    ok("se quita sola, y el me gusta sigue", !file.exists() && Downloads.ids == setOf(ids[0]) && LibraryStore.isLiked(ids[6]) && Downloads.lastClean()?.first == 1)
    run(600); shot("limpiar2")
    invokeAndWait { Podcasts.clear() }
    ok("aunque dejes de seguirlo todo, lo descargado se sigue viendo", Podcasts.isEpisode(ids[0]) && Podcasts.kept.size == 1)
    invokeAndWait { Downloads.remove(listOf(ep(0).song)) }
    ok("y al quitarlo, nada", Podcasts.kept.isEmpty() && Downloads.ids.isEmpty())

    // ---------------------------------------------------------------- Carpetas
    lateinit var gym: Folders.Folder
    invokeAndWait {
        LibraryStore.playlists.forEach { LibraryStore.deletePlaylist(it.id) }; Folders.all.forEach { Folders.remove(it.id) }
        val l = listOf("Pierna", "Pecho", "Viaje a Cádiz", "Fiesta", "Relax").mapIndexed { i, n -> LibraryStore.createPlaylist(n).also { id -> LibraryStore.addManyToPlaylist(id, (i..i + 4).map(::song)) } }
        gym = Folders.create("Gym"); val car = Folders.create("Coche")
        Folders.put(LibraryStore.cloudId(l[0])!!, gym.id); Folders.put(LibraryStore.cloudId(l[1])!!, gym.id); Folders.put(LibraryStore.cloudId(l[2])!!, car.id)
        Nav.toggleFolder(gym.id); Nav.go(Screen.PlaylistView(l[3]))
    }
    ok("carpetas por orden: ${Folders.all.map { it.name }}", Folders.all.map { it.name } == listOf("Coche", "Gym"))
    ok("dos en Gym y una en Coche", Folders.placed().values.groupingBy { it }.eachCount()[gym.id] == 2 && Folders.placed().size == 3)
    run(2500); shot("carpetas")
    fun click(x: Int, y: Int, right: Boolean = false) {
        val at = Offset(x.toFloat(), y.toFloat()); val b = if (right) PointerButton.Secondary else PointerButton.Primary
        invokeAndWait {
            scene!!.sendPointerEvent(PointerEventType.Move, at)
            scene!!.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = !right, isSecondaryPressed = right), button = b)
            scene!!.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = b)
        }
        run(700)
    }
    // Con el botón derecho: las opciones de la carpeta y, en una playlist, a qué carpeta va
    click(150, 501, right = true); shot("menu-carpeta"); click(700, 780)
    click(150, 633, right = true); shot("menu-playlist"); click(700, 780)
    // Pulsar la carpeta la abre y la cierra
    val open = Nav.openFolders.size; click(120, 501); ok("al pulsarla se abre", Nav.openFolders.size == open + 1); click(120, 501); ok("y se cierra", Nav.openFolders.size == open)
    // Elegir sus playlists: se pulsa una y ya está dentro
    click(150, 501, right = true); click(150, 566); shot("elegir")
    click(560, 356); ok("elegida desde la carpeta: ${Folders.placed().size}", Folders.placed().size != 3); shot("elegir2")
    invokeAndWait { val l = LibraryStore.playlists.associate { it.name to LibraryStore.cloudId(it.id)!! }; val car = Folders.all.first { it.name == "Coche" }
        l.forEach { (n, uid) -> Folders.put(uid, when (n) { "Pierna", "Pecho" -> gym.id; "Viaje a Cádiz" -> car.id; else -> null }) } }
    scene!!.let { old -> invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }; old.close() } }
    invokeAndWait { Nav.toggleSidebar() }; run(1200); shot("carpetas-plegada"); invokeAndWait { Nav.toggleSidebar() }
    lateinit var undo: () -> Unit
    invokeAndWait { undo = Folders.remove(gym.id) }
    ok("al quitar la carpeta sus playlists se quedan", LibraryStore.playlists.size == 5 && Folders.placed().size == 1 && Folders.all.size == 1)
    invokeAndWait { undo() }
    ok("y se puede deshacer", Folders.placed().size == 3 && Folders.all.size == 2)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
