import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Emisoras del directorio, una a una y sin volumen: ¿arrancan? ¿cuánto tardan? Uso: RadioRealCheckKt <desde> <cuántas>, o nombres. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    invokeAndWait { Player.init(); Player.changeVolume(0f) }
    val from = args[0].toIntOrNull()
    val some = runBlocking { if (from != null) Stations.top().orEmpty().drop(from).take(args[1].toInt()) else args.mapNotNull { Stations.search(it)?.firstOrNull() } }
    var no = 0
    some.forEach { s ->
        invokeAndWait { Player.playStation(listOf(s), s) }
        val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < 40_000 && Player.isPlaying && (Player.isLoading || Player.preciseMs < 300)) Thread.sleep(100)
        val on = Player.isPlaying && !Player.isLoading; val took = (System.currentTimeMillis() - t) / 1000.0; val a = Player.preciseMs; Thread.sleep(2500)
        val ok = on && Player.preciseMs > a; if (!ok) no++
        println("r= p=${Player.isPlaying} l=${Player.isLoading} w=${Player.waiting} a=$a b=${Player.preciseMs} ${if (ok) "suena" else "NO   "} ${"%.1f".format(took)} s | ${s.name} | ${s.url.take(70)}")
    }
    println("r= ${some.size - no} de ${some.size}"); Runtime.getRuntime().halt(0)
}
