import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import javafx.scene.media.MediaPlayer
import javax.swing.SwingUtilities.invokeAndWait

/** La mezcla entre dos canciones: que no se hunda a la mitad. Casi muda y con datos aparte. args: ffmpeg. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val songs = (1..2).map { n ->
        val f = File(AppDirs.audio, "fundidoo00$n.m4a"); f.parentFile.mkdirs()
        ProcessBuilder(args[0], "-y", "-loglevel", "error", "-f", "lavfi", "-i", "aevalsrc=0.3*sin(2*PI*${300 + n * 50}*t):s=44100:d=14", "-c:a", "aac", f.path).inheritIO().start().waitFor()
        Song("fundidoo00$n", "$n", "x", "")
    }
    invokeAndWait { Player.init(); Player.changeVolume(0.02f); Settings.changePrivate(true); Settings.changeAutoplay(false); Settings.changeCrossfade(4) }
    if (Settings.normalize) Settings.changeNormalize(false)
    fun of(n: String) = Player::class.java.getDeclaredField(n).apply { isAccessible = true }
    val now = of("player"); val old = of("fading")
    invokeAndWait { Player.play(songs) }
    val full = 0.02 * 0.02; val power = ArrayList<Double>(); val end = System.currentTimeMillis() + 40_000
    while (System.currentTimeMillis() < end) {
        val a = old.get(Player) as MediaPlayer?; val b = now.get(Player) as MediaPlayer?
        if (a != null && b != null && b.volume > 0) { val x = a.volume / full; val y = b.volume / full; power += Math.sqrt(x * x + y * y) } else if (power.size > 5) break
        Thread.sleep(50)
    }
    ok("se mezclan", power.size > 40, power.size)
    ok("y suena igual de fuerte todo el rato", power.isNotEmpty() && power.min() > 0.85 && power.max() < 1.15, "%.2f – %.2f".format(power.minOrNull() ?: 0.0, power.maxOrNull() ?: 0.0))
    ok("la segunda se queda a su volumen", Math.abs((now.get(Player) as MediaPlayer).volume / full - 1) < 0.02)
    val d = File(AppDirs.base, "caidas").apply { mkdirs() }
    ok("sin cierres, se dibuja como siempre", !DrawingCrash.found(d))
    File(d, "hs_err_pid1.log").writeText("# A fatal error\nj  org.jetbrains.skiko.redrawer.Direct3DRedrawer.dispose()V+21\n")
    ok("tras un cierre al dibujar, de otra forma", DrawingCrash.found(d))
    ok("pasado un tiempo, se vuelve a probar", !DrawingCrash.found(d, System.currentTimeMillis() + 100L * 86400_000))
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
