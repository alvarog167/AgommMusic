import com.agomm.music.*
import java.util.prefs.Preferences

/** Las canciones recortadas en el PC, con música de verdad y sin volumen: empiezan y acaban en su sitio, con y sin fundido. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { if (f()) return true; Thread.sleep(20) }; return f() }
    fun playing(id: String, at: LongRange) = Player.current?.id == id && Player.isPlaying && !Player.isLoading && Player.positionMs in at
    val songs = listOf(Triple("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), Triple("kJQP7kiw5Fk", "Despacito", "Luis Fonsi"), Triple("9bZkp7q19f0", "Gangnam Style", "PSY")).map { (id, t, a) -> Song(id, t, a, "") }
    val (a, b) = songs.map { it.id }
    Cuts.set(a, 30_000, 60_000, 213_000); Cuts.set(b, 45_000, 80_000, 281_000)
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Settings.changePrivate(true); Settings.changeCrossfade(0); Player.play(songs) }
    ok("empieza en su sitio", until(30) { playing(a, 29_900..33_000L) }, Player.positionMs)
    ui { Player.seek(5_000) }; Thread.sleep(700); ok("lo de antes no suena", playing(a, 29_900..33_000L), Player.positionMs)
    ui { Player.seek(100_000) }; Thread.sleep(1_500); ok("más allá, adrede, sigue sonando", playing(a, 100_000..104_000L), Player.positionMs)
    ui { Player.seek(56_000) }; ok("acaba y pasa", until(10) { Player.current?.id == b }); ok("la segunda, en su sitio", until(20) { playing(b, 44_900..48_000L) }, Player.positionMs)
    ui { while (Player.repeat.name != "ONE") Player.cycleRepeat(); Player.seek(77_000) }; Thread.sleep(1_500); ok("se repite desde su principio", until(10) { playing(b, 44_900..48_000L) }, Player.positionMs); ui { while (Player.repeat.name != "OFF") Player.cycleRepeat() }
    ui { Settings.changeCrossfade(4); Player.play(songs) }; ok("con fundido", until(20) { playing(a, 29_900..33_000L) }); ui { Player.seek(53_000) }
    ok("entra por su sitio", until(12) { playing(b, 44_900..52_000L) }, Player.positionMs)
    ui { Cuts.remove(b); Player.seek(10_000) }; Thread.sleep(1_500); ok("suena entera", playing(b, 10_000..13_000L), Player.positionMs)
    ui { Player.toggle() }; println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
