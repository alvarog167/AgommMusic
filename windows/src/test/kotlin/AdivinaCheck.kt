@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Una partida de «Adivina la canción» en el PC, con música de verdad y sin volumen, y sus pantallas en PNG. Uso: AdivinaCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val songs = listOf(Triple("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), Triple("djV11Xbc914", "Take On Me", "a-ha"), Triple("9jK-NcRmVcw", "The Final Countdown", "Europe"), Triple("PIb6AZdTr-A", "Girls Just Want to Have Fun", "Cyndi Lauper"), Triple("kJQP7kiw5Fk", "Despacito", "Luis Fonsi"),
        Triple("9bZkp7q19f0", "Gangnam Style", "PSY"), Triple("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"), Triple("hTWKbfoikeg", "Smells Like Teen Spirit", "Nirvana"), Triple("zzzzzzzzzzz", "La que no existe", "Nadie")).map { (id, t, a) -> Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); LibraryStore.addManyToPlaylist(LibraryStore.createPlaylist("Clásicos"), songs) }
    // Las reglas, deprisa: tres rondas, una con una canción que no suena
    val rounds = Quiz.rounds(emptyList(), songs.take(8), key = Taste::trackKey)
    ok("preguntas", rounds.size == 8 && rounds.all { it.options.size == 4 })
    val scope = CoroutineScope(Dispatchers.Main); var sound: YearSound? = null; var game: QuizGame? = null
    class Fake : YearDeck { override val durationMs = 200_000L; override val positionMs = 0L; override fun play() {}; override fun pause() {}; override fun level(v: Float) {}; override fun close() {} }
    invokeAndWait {
        sound = YearSound(scope, false, emptyMap(), { s, _ -> if (s.id == rounds[1].song.id) null else Fake() }, { _, _ -> emptyList() }) {}
        game = QuizGame(rounds, time = 600); scope.launch { game!!.play(sound!!) }
    }
    fun until(ms: Long, f: () -> Boolean): Boolean { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { var r = false; invokeAndWait { Snapshot.sendApplyNotifications(); r = f() }; if (r) return true; Thread.sleep(15) }; return false }
    val g = game!!
    ok("suena la primera", until(3_000) { !g.waiting }); invokeAndWait { g.pick(g.round.song); g.pick(g.round.options.first { it.id != g.round.song.id }) }; ok("acertada, y no se puede cambiar", until(500) { g.results.size == 1 } && g.results[0].right && g.results[0].points in 900..1000, g.score)
    invokeAndWait { g.next() }; ok("la que no suena se salta", until(14_000) { g.at == 2 && !g.waiting }); ok("sin tiempo, fallada", until(1_500) { g.shown } && g.picked == null && until(500) { g.results.size == 2 } && !g.results[1].right)
    invokeAndWait { g.next() }; until(2_000) { g.at == 3 && !g.waiting }; invokeAndWait { g.paused = true }; val l = g.left; Thread.sleep(700); ok("en pausa no corre el tiempo", !g.shown && g.left == l)
    invokeAndWait { g.paused = false; g.pick(g.round.options.first { it.id != g.round.song.id }) }
    repeat(5) { until(1_000) { g.shown && g.results.isNotEmpty() }; invokeAndWait { g.next() }; until(1_500) { !g.shown && !g.waiting || g.done }; invokeAndWait { if (!g.done) g.pick(g.round.song) } }
    ok("acaba", until(5_000) { invokeLaterNext(g); g.done } && g.results.size == 7, "${g.results.count { it.right }} de ${g.results.size}, ${g.score}")

    ok("bastan para jugar con ellas", Quiz.enough(songs.take(8)) && !Quiz.enough(songs.take(7)) && !Quiz.enough(List(9) { songs[0].copy(id = "r$it") }))
    // La de verdad, en su ventana, con una playlist
    invokeAndWait { Nav.quizFrom = Quiz.From("Clásicos", songs) }
    val scene = ImageComposeScene(520, 760, Density(1f)) { Box { QuizView {} } }; val t0 = System.nanoTime()
    fun run(ms: Long, f: () -> Boolean = { false }): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { var r = false; invokeAndWait { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - t0); r = f() }; if (r) return true; Thread.sleep(25) }; return false }
    fun shot(n: String) = invokeAndWait { File(args[0], "$n.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    ok("suena de verdad", run(25_000) { YearSound.last?.song != null }, YearSound.last?.song?.title); run(900); shot("pc-adivina")
    // Con el teclado: la que es
    fun key(k: androidx.compose.ui.input.key.Key) = invokeAndWait { scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(k, androidx.compose.ui.input.key.KeyEventType.KeyDown)) }
    key(androidx.compose.ui.input.key.Key.One); run(900); shot("pc-adivina-ya")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
private fun invokeLaterNext(g: QuizGame) = g.next()
