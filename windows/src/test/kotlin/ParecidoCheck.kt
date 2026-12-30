import com.agomm.music.*
import java.util.prefs.Preferences

/** «Algo parecido a estas» de verdad, sin volumen: salen canciones nuevas mezcladas con las elegidas, y si pones otra cosa mientras busca, se queda la tuya. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base); var bad = 0; fun ok(n: String, v: Boolean, more: Any? = "") { println((if (v) "ok   " else "MAL  ") + n + " " + more); if (!v) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun wait(ms: Long, f: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (f()) return true; Thread.sleep(50) }; return f() }
    val mine = listOf(Triple("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"), Triple("djV11Xbc914", "Take On Me", "a-ha"), Triple("hTWKbfoikeg", "Smells Like Teen Spirit", "Nirvana")).map { Song(it.first, it.second, it.third, "https://i.ytimg.com/vi/${it.first}/mqdefault.jpg") }
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Player.playLike(mine) }
    ok("suena algo", wait(25_000) { Player.queue.size > 3 }, Player.queueSource); val q = Player.queue
    ok("están las tres", mine.all { m -> q.count { it.id == m.id } == 1 }); ok("y muchas nuevas", q.size >= 20, q.size); ok("sin repetir", q.distinctBy { it.id }.size == q.size); ok("empieza por una elegida", q.firstOrNull()?.id in mine.map { it.id })
    println("     " + q.take(8).joinToString(" | ") { it.title + " - " + it.artist })
    ui { Player.playLike(mine); Player.play(listOf(mine[0]), source = "Mía") }; Thread.sleep(6000); ok("lo que pongas mientras tanto manda", Player.queueSource == "Mía" && Player.queue.size == 1, Player.queueSource)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
