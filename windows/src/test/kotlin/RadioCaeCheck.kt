import com.agomm.music.*
import com.agomm.music.ui.Nav
import java.net.ServerSocket
import java.net.Socket
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait
import kotlin.concurrent.thread

/** Una emisora de mentira que se corta, se queda muda y vuelve. Sin volumen. Uso: RadioCaeCheckKt <mp3>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0; fun ok(b: Boolean, t: String) { println((if (b) "OK   " else "MAL  ") + t); if (!b) bad++ }
    val mp3 = File(args[0]).readBytes(); val open = CopyOnWriteArrayList<Socket>()
    var up = true; var mute = false; var served = 0
    val server = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
    thread(isDaemon = true) { while (true) { val c = server.accept(); if (!up) { c.close(); continue }; open.add(c); served++
        thread(isDaemon = true) { runCatching {
            val r = c.getInputStream().bufferedReader(); while (r.readLine().orEmpty().isNotEmpty()) Unit
            val o = c.getOutputStream(); o.write("HTTP/1.0 200 OK\r\nContent-Type: audio/mpeg\r\n\r\n".toByteArray())
            var at = 0; o.write(mp3, 0, 160_000); at = 160_000
            while (true) { if (!mute) { val n = minOf(4600, mp3.size - at); o.write(mp3, at, n); o.flush(); at = (at + n) % mp3.size }; Thread.sleep(250) }
        }; c.close() } } }
    fun drop() { open.forEach { runCatching { it.close() } }; open.clear() }
    fun wait(s: Int, until: () -> Boolean): Int { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < s * 1000L && !until()) Thread.sleep(100); return ((System.currentTimeMillis() - t) / 1000).toInt() }
    fun sounding(): Boolean { val a = Player.preciseMs; Thread.sleep(700); return Player.isPlaying && !Player.isLoading && Player.preciseMs > a }
    var net = true; Online.probe = { net }
    val s = Station("00000000-0000-0000-0000-000000000001", "Radio de prueba", "http://127.0.0.1:${server.localPort}/a.mp3", "", "Madrid", "", false)
    invokeAndWait { Player.init(); Player.changeVolume(0f); Player.playStation(listOf(s), s) }
    wait(15) { sounding() }; ok(sounding(), "suena"); Thread.sleep(11_000)
    up = false; drop(); var t = wait(40) { Player.waiting }; ok(Player.waiting && Player.isPlaying, "se corta y espera ($t s)")
    Thread.sleep(6000); up = true; t = wait(40) { sounding() }; ok(sounding(), "vuelve sola ($t s)"); Thread.sleep(11_000)
    net = false; mute = true; t = wait(50) { Player.waiting }; ok(Player.waiting, "sin red y muda: se da cuenta ($t s)")
    Thread.sleep(8000); ok(Player.waiting && Player.current?.id == s.song.id, "sigue esperando")
    net = true; mute = false; t = wait(25) { sounding() }; ok(sounding(), "vuelve sola por segunda vez ($t s)"); Thread.sleep(11_000)
    up = false; drop(); wait(40) { Player.waiting }; invokeAndWait { Player.toggle() }; up = true; val before = served; Thread.sleep(8000)
    ok(!Player.isPlaying && !Player.waiting && served == before, "si la pausas mientras espera, no vuelve")
    invokeAndWait { Player.toggle() }; wait(15) { sounding() }; ok(sounding(), "y al darle al play, suena")
    Thread.sleep(11_000); invokeAndWait { Nav.toast("nada"); Player.toggle() }; Thread.sleep(1000); drop(); val told = HashSet<String>(); wait(16) { Nav.toast?.let { told += it }; false }
    ok(!Player.isPlaying && !Player.isLoading && !Player.waiting && (told - "nada").isEmpty(), "cortada en pausa: callada y sin avisos $told")
    invokeAndWait { Player.toggle() }; wait(15) { sounding() }; ok(sounding(), "y al darle al play, vuelve")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
