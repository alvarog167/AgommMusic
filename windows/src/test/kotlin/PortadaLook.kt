import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La portada en movimiento, en silencio y sin ventanas: cuánto cambia en cada modo y qué procesador gasta (ver ClipAudio.kt). */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    YouTubeMusic.init(AppDirs.base)
    val songs = runBlocking { listOf("tarot bad bunny", "bohemian rhapsody queen").mapNotNull { YouTubeMusic.searchSongs(it, 3).firstOrNull()?.song } }
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute(); Player.play(songs)
        scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
        Nav.nowPlaying = true
    }
    val t0 = System.nanoTime()
    val cpu = java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
    fun render() = scene!!.render(System.nanoTime() - t0)
    fun run(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { render().close() }; Thread.sleep(33) } }
    fun shot(name: String): java.awt.image.BufferedImage {
        lateinit var b: ByteArray
        invokeAndWait { b = render().encodeToData()!!.bytes }
        File(args[0], "$name.png").writeBytes(b)
        return javax.imageio.ImageIO.read(b.inputStream())
    }
    /** Diferencia media (0-255) en el centro de la portada. */
    fun diff(a: java.awt.image.BufferedImage, b: java.awt.image.BufferedImage): Double {
        var s = 0L; var n = 0
        for (y in 200 until 480 step 3) for (x in 160 until 480 step 3) { val p = a.getRGB(x, y); val q = b.getRGB(x, y); for (k in 0..16 step 8) s += kotlin.math.abs((p shr k and 255) - (q shr k and 255)); n += 3 }
        return s.toDouble() / n
    }
    run(6000)
    if (args.getOrNull(1) == "vueltas") { // el vídeo oficial, 45 s seguidos: el mayor parón entre dos imágenes
        var last = VideoPlayer.shownFrames; var at = System.nanoTime(); var worst = 0L; val from = last; val end = System.currentTimeMillis() + 45_000; val began = System.currentTimeMillis()
        while (System.currentTimeMillis() < end) { run(1); if (VideoPlayer.shownFrames != last) { if (System.currentTimeMillis() - began > 8000) worst = maxOf(worst, System.nanoTime() - at); last = VideoPlayer.shownFrames; at = System.nanoTime() } }
        println("imágenes ${last - from}, mayor parón ${worst / 1_000_000} ms, segundo ${"%.1f".format(VideoPlayer.active?.shownAt)}"); Runtime.getRuntime().halt(0)
    }
    for (song in songs.indices) {
        if (song > 0) invokeAndWait { Player.next() }
        for (mode in CoverMode.entries) {
            invokeAndWait { Settings.changeCoverMode(mode) }
            // La oficial hay que buscarla y bajarla la primera vez
            run(if (mode == CoverMode.CANVAS) 11_000 else 1500)
            val c0 = cpu.processCpuTime; val w0 = System.nanoTime()
            val a = shot("$song-$mode-1"); run(1300); val b = shot("$song-$mode-2")
            println("${Player.current?.title} · $mode · cambia ${"%.1f".format(diff(a, b))} · oficial=${VideoPlayer.active != null} fotogramas=${VideoPlayer.shownFrames} · procesador ${"%.0f".format((cpu.processCpuTime - c0) * 100.0 / (System.nanoTime() - w0))} % de un núcleo · sonando=${Player.isPlaying} ${Player.positionMs / 1000} s")
        }
        // En pausa, quieta
        invokeAndWait { Settings.changeCoverMode(CoverMode.CANVAS); }
        run(2500); invokeAndWait { Player.toggle() }; run(700); val a = shot("$song-pausa-1"); run(700); println("  en pausa cambia ${"%.1f".format(diff(a, shot("$song-pausa-2")))}"); invokeAndWait { Player.toggle() }
    }
    Runtime.getRuntime().halt(0)
}
