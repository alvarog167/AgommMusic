import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La música de «Tu año»: suena la de cada pantalla, no cuenta como escucha y lo que sonaba vuelve al salir. En silencio y sin ventanas. */
@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    val songs = listOf(s("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd"), s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi"), s("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), s("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"), s("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson"), s("hT_nvWreIhg", "Counting Stars", "OneRepublic"))
    val year = YearRecap.current(); val log = File(AppDirs.data, "plays.jsonl")
    log.writeText(songs.flatMapIndexed { i, x -> (0 until 60 - i * 9).map { k -> x.toJson().put("at", LocalDate.of(year, 1 + k % 6, 1 + k % 28).atTime(12 + i, k % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()).put("ms", 200_000L).toString() } }.joinToString("\n") + "\n")
    val lines = log.readLines().size
    invokeAndWait { Player.init(); if (!Player.muted) Player.toggleMute() }
    var scene: ImageComposeScene? = null
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    val t0 = System.nanoTime()
    fun render() = scene!!.render(System.nanoTime() - t0)
    fun run(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { render().close() }; Thread.sleep(25) } }
    fun shot(name: String) { invokeAndWait { File(args[0], "$name.png").writeBytes(render().encodeToData()!!.bytes) } }
    invokeAndWait { Player.play(listOf(songs[5]), source = "prueba") }; run(25_000) { Player.positionMs > 1500 }
    ok("antes suena lo tuyo", Player.isPlaying)
    val saved = log.readLines().size
    invokeAndWait { Nav.go(Screen.Year) }; run(20_000) { YearSound.last?.song != null }
    val snd = YearSound.last!!
    ok("empieza la música de la historia: ${snd.song?.title}", snd.song != null && snd.song?.id != songs[0].id)
    run(1500); ok("y lo tuyo se queda en pausa", !Player.isPlaying)
    val at = Player.positionMs
    val heard = LinkedHashSet<String>(); var line = ""; var songShot = false; var guessShot = false; val began = System.currentTimeMillis(); val gaps = StringBuilder()
    run(190_000) {
        snd.song?.let { heard += it.title }
        val w = YearSound.walk
        if (w?.now == YearPage.GUESS && !guessShot && snd.song?.id == songs[0].id) { guessShot = true; run(1500); shot("m-adivina"); invokeAndWait { w.picked = songs[1].id }; run(1200); shot("m-adivinado") }
        if (w?.now == YearPage.SONG && snd.line.isNotEmpty() && !songShot && System.currentTimeMillis() - began > 5000) { line = snd.line; songShot = true; run(2500); shot("m-cancion") }
        if (w?.now == YearPage.COUNT && gaps.isEmpty()) { gaps.append("x"); run(2500); shot("m-cuenta") }
        w?.now == YearPage.END
    }
    println("  han sonado: $heard en ${(System.currentTimeMillis() - began) / 1000} s; letra: «$line»")
    ok("cada pantalla con la suya", heard.size >= 5)
    ok("en la canción del año sale lo que se canta", line.isNotEmpty())
    run(4000); shot("m-fin")
    ok("llega sola al final, con la del año", YearSound.walk?.now == YearPage.END && snd.song?.id == songs[0].id)
    ok("nada de esto cuenta como escucha", log.readLines().size == saved)
    invokeAndWait { Nav.back() }; run(3000)
    ok("al salir vuelve lo tuyo por donde iba", Player.isPlaying && Player.current?.id == songs[5].id && Player.positionMs in at..at + 4000)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
