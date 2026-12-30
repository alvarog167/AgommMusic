@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** «Volver a lo de antes» con música de verdad (sin volumen) y las canciones recomendadas al final de una playlist, en PNG. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { if (f()) return true; Thread.sleep(20) }; return f() }
    fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/mqdefault.jpg")
    val songs = listOf(s("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), s("djV11Xbc914", "Take On Me", "a-ha"), s("9jK-NcRmVcw", "The Final Countdown", "Europe"), s("PIb6AZdTr-A", "Girls Just Want to Have Fun", "Cyndi Lauper"))
    val other = s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi")
    fun sounds(id: String) = Player.current?.id == id && Player.isPlaying && !Player.isLoading && Player.durationMs > 0
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Settings.changePrivate(true); Player.play(songs, 1, "Ochenteras") }
    ok("suena la lista", until(30) { sounds(songs[1].id) && Player.positionMs > 300 })
    ui { Player.seek(70_000) }; until(5) { Player.positionMs > 70_000 }
    ui { Player.play(listOf(other), source = "Búsqueda") }
    ok("se guarda lo de antes", Player.was?.let { it.song.id == songs[1].id && it.ms >= 70_000 && it.source == "Ochenteras" && it.queue.size == 4 } == true, Player.was?.ms ?: -1)
    ok("suena la otra", until(25) { sounds(other.id) })
    ui { Player.play(listOf(songs[3]), source = "Búsqueda") }
    ok("de una a otra, lo de antes es la lista", Player.was?.source == "Ochenteras")
    ui { Player.playBefore() }
    ok("vuelve por donde iba", until(25) { sounds(songs[1].id) && Player.positionMs in 69_900..76_000 } && Player.queue.size == 4 && Player.queueSource == "Ochenteras", Player.positionMs)
    ok("una canción suelta recién puesta no cuenta", Player.was == null)
    ui { Player.play(songs, 1, "Ochenteras") }; ok("la misma lista tampoco", Player.was == null)
    ui { Player.play(songs.reversed(), 0, "Aleatoria", shuffled = true) }; val order = Player.queue.map { it.id }
    until(20) { !Player.isLoading }
    Player::class.java.getDeclaredField("wasSince").apply { isAccessible = true }.setLong(Player, 0) // como si llevara un rato sonando
    ui { Player.play(listOf(other)) }; ui { Player.playBefore() }
    ok("con aleatorio, en el mismo orden", Player.shuffle && Player.queue.map { it.id } == order, Player.queueSource)

    lateinit var scene: ImageComposeScene
    ui { val id = LibraryStore.createPlaylist("Ochenteras"); LibraryStore.addManyToPlaylist(id, songs); Player.play(listOf(other)); Nav.side = SidePanel.Queue; Nav.go(Screen.PlaylistView(id)) }
    scene = ImageComposeScene(1280, 1500, Density(1f)) { App() }
    fun shot(n: String) { repeat(20) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()); Thread.sleep(40) }; File(args[0], n).writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    shot("x.png"); val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < 7_000) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()); Thread.sleep(50) }
    shot("pc-recomendadas.png")
    val l = kotlinx.coroutines.runBlocking { Recommender.suggestions(songs, 0).let { it to Recommender.suggestions(songs, 1, it.map { s -> s.id }.toSet()) } }
    ok("recomendadas", l.first.size >= 6 && l.second.size >= 6 && l.first.none { a -> songs.any { it.id == a.id } } && l.second.none { a -> l.first.any { it.id == a.id } } && (l.first + l.second).none { Taste.forDjs(it.title) } && Taste.forDjs("[126] BON JOVI - LIVIN (INTRO - CLEAN)") && !Taste.forDjs("Dirty Diana") && !Taste.forDjs("Intro") && !Taste.forDjs("Clean Bandit - Symphony"), (l.first + l.second).map { it.title })
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
