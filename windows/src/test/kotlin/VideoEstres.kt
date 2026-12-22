import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.agomm.music.*
import com.agomm.music.ui.*
import com.sun.jna.Native
import com.sun.jna.platform.win32.*
import kotlinx.coroutines.*
import java.awt.image.BufferedImage
import java.io.File
import java.util.prefs.Preferences
import kotlin.math.abs

/** Foto de esta ventana y de ninguna otra, aunque esté fuera de la pantalla. */
fun photo(w: java.awt.Window, file: File) {
    val h = WinDef.HWND(Native.getWindowPointer(w)); val r = WinDef.RECT(); User32.INSTANCE.GetClientRect(h, r)
    val iw = r.right; val ih = r.bottom
    val dc = User32.INSTANCE.GetDC(h); val mem = GDI32.INSTANCE.CreateCompatibleDC(dc); val bmp = GDI32.INSTANCE.CreateCompatibleBitmap(dc, iw, ih)
    val old = GDI32.INSTANCE.SelectObject(mem, bmp)
    User32.INSTANCE.PrintWindow(h, mem, 3)
    val info = WinGDI.BITMAPINFO().apply { bmiHeader.biWidth = iw; bmiHeader.biHeight = -ih; bmiHeader.biPlanes = 1; bmiHeader.biBitCount = 32 }
    val m = com.sun.jna.Memory(iw * ih * 4L); GDI32.INSTANCE.GetDIBits(mem, bmp, 0, ih, m, info, 0)
    val im = BufferedImage(iw, ih, 1); im.setRGB(0, 0, iw, ih, m.getIntArray(0, iw * ih), 0, iw)
    GDI32.INSTANCE.SelectObject(mem, old); GDI32.INSTANCE.DeleteObject(bmp); GDI32.INSTANCE.DeleteDC(mem); User32.INSTANCE.ReleaseDC(h, dc)
    javax.imageio.ImageIO.write(im, "png", file)
}

/**
 * Vigila si el vídeo se para o se separa del audio. En silencio, fuera de la pantalla y con datos aparte.
 * Uso: VideoEstresKt "<id,título,artista;…>" [foto.png]. ESTRES=seguido (sin tocar nada) o lío (saltos, pausas, siguiente).
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base); Player.init(); Player.toggleMute()
    val all = args[0].split(';')
    val songs = all.map { it.split(',').let { (id, t, a) -> Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg") } }
    val began = System.currentTimeMillis()
    fun log(s: String) = println("${"%5.1f".format((System.currentTimeMillis() - began) / 1000.0)} $s")
    val os = java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
    // Los fallos, al registro: que nunca salga un aviso en la pantalla
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    application { CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory { _ -> WindowExceptionHandler { e -> log("FALLO $e"); e.stackTrace.filter { "agomm" in it.className }.take(4).forEach { log("   $it") } } }) {
        Window(onCloseRequest = ::exitApplication, focusable = false, state = rememberWindowState(width = 1320.dp, height = 860.dp, position = WindowPosition((-6000).dp, 100.dp)), title = "Prueba vídeo") {
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { if (System.getenv("SOLO") != null) NowPlayingScreen({}) else App() } } }
            LaunchedEffect(Unit) {
                Player.play(songs); Nav.videoMode = true; Nav.nowPlaying = true
                launch(Dispatchers.Default) {
                    var same = 0L; var lastTick = -1L; var lastPos = 0L; var worst = 0L; var total = 0L; var last = System.currentTimeMillis(); val offs = ArrayList<Double>(); var frames = 0L; var cpu = 0L; var cpuAt = 0L
                    while (true) {
                        delay(100); val now = System.currentTimeMillis(); val dt = now - last; last = now
                        if (cpuAt == 0L && now - began > 15_000) { cpu = os.processCpuTime; cpuAt = System.nanoTime(); frames = VideoPlayer.shownFrames }
                        val p = VideoPlayer.active; val pos = Player.positionMs
                        val moving = Player.isPlaying && !Player.isLoading && pos != lastPos; lastPos = pos
                        val tick = VideoPlayer.shownFrames
                        if (!moving) continue
                        if (tick == lastTick) { same += dt; if (same in 1000 until 1000 + dt || same / 5000 != (same - dt) / 5000) log("PARADO $same ms: ${Player.current?.title} canción=${pos / 1000.0} imagen=${p?.shownAt} fallo=${p?.failed}") }
                        else { if (same >= 1000) { log("  sigue tras $same ms"); total += same; worst = maxOf(worst, same) }; same = 0; if (p != null && p.hasImage) offs += p.shownAt * 1000 - p.now() * 1000 }
                        lastTick = tick
                        if (now - began > 55_000) {
                            val s = offs.map { abs(it) }.sorted()
                            log("FIN parado ${total + same} ms, lo peor ${maxOf(worst, same)} ms · separación del audio: normal ${s[s.size / 2].toInt()} ms, 95 % ${s[s.size * 95 / 100].toInt()} ms, máx ${s.last().toInt()} ms · ${"%.1f".format((VideoPlayer.shownFrames - frames) * 1e9 / (System.nanoTime() - cpuAt))} fps · CPU ${"%.0f".format((os.processCpuTime - cpu) * 100.0 / (System.nanoTime() - cpuAt))} %")
                            args.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { f -> java.awt.EventQueue.invokeAndWait { photo(window, File(f)) } }; Runtime.getRuntime().halt(0)
                        }
                    }
                }
                if (System.getenv("ESTRES") == "lío") {
                    delay(8000); val r = java.util.Random(all.hashCode().toLong())
                    while (true) {
                        when (r.nextInt(5)) {
                            0 -> { log("saltar"); Player.seek((Player.durationMs * r.nextDouble() * 0.9).toLong()) }
                            1 -> { log("siguiente"); if (Player.index < songs.size - 1) Player.next() else Player.play(songs) }
                            2 -> { log("pausa"); Player.toggle(); delay(1000L + r.nextInt(2000)); Player.toggle() }
                            3 -> { log("canción y vídeo"); Nav.videoMode = false; Player.useSong(); delay(r.nextInt(1500).toLong()); Nav.videoMode = true }
                            4 -> { log("cerrar y abrir"); Nav.nowPlaying = false; delay(500L + r.nextInt(1500)); Nav.nowPlaying = true }
                        }
                        delay(4500)
                    }
                }
            }
        }
    } }
}
