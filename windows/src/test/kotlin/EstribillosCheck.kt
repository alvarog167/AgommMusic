import com.agomm.music.*
import java.util.prefs.Preferences

/** «Solo los estribillos» en el PC, con música y letras de verdad y sin volumen. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { if (f()) return true; Thread.sleep(20) }; return f() }
    val songs = listOf(Triple("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), Triple("djV11Xbc914", "Take On Me", "a-ha"), Triple("9jK-NcRmVcw", "The Final Countdown", "Europe")).map { (id, t, a) -> Song(id, t, a, "") }
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Settings.changeCrossfade(0); Player.playBest(songs, "Clásicos") }
    fun cut() = Best.cut(Player.current?.id, Player.durationMs)
    ok("empieza por el estribillo", until(40) { Player.current?.id == songs[0].id && Player.isPlaying && !Player.isLoading && cut() != null && Player.positionMs in cut()!!.from - 100..cut()!!.from + 6_000 }, "${cut()} en ${Player.positionMs}")
    ok("medio minuto", cut()!!.let { it.to - it.from } in 23_000L..38_000L); Thread.sleep(8_000)
    ui { Player.seek(cut()!!.to - 4_000) }; ok("pasa a la segunda", until(12) { Player.current?.id == songs[1].id })
    ok("también por el estribillo", until(10) { Player.isPlaying && !Player.isLoading && cut() != null && Player.positionMs in cut()!!.from - 100..cut()!!.from + 6_000 }, "${cut()} en ${Player.positionMs}")
    val told = PlayLog.entries(0).firstOrNull { it.song.id == songs[0].id }; ok("cuenta lo que ha sonado, no la canción entera", told != null && told.listenedMs in 10_000..30_000, told?.listenedMs)
    ui { Best.stop() }; val at = Player.positionMs; Thread.sleep(1_500); ok("enteras: sigue por donde va", Player.positionMs in at..at + 4_000 && Best.cut(Player.current?.id, 0) == null)
    ui { Player.playBest(songs, "Clásicos") }; until(15) { Best.on }; ui { Player.play(songs, 2) }
    ok("al poner otra cosa, entera", until(20) { Player.current?.id == songs[2].id && Player.isPlaying && !Player.isLoading && Player.positionMs in 1..6_000 } && !Best.on, Player.positionMs)
    ui { Player.toggle() }; println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
