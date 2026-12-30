import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.File
import java.net.URL
import java.util.prefs.Preferences

/** Chromecast y Discord contra unos de mentira (scratchpad/cast/falso.js). Suena callado. CastCheckKt <id1> <id2>: dos canciones ya bajadas. */
fun main(args: Array<String>) = runBlocking(Dispatchers.Default) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && "scratchpad" in AppDirs.base.path)
    var bad = 0
    fun ok(n: String, c: Boolean, x: Any = "") { println((if (c) "OK   " else "MAL  ") + n + "  " + x); if (!c) bad++ }
    suspend fun <T> main(b: suspend () -> T): T = withContext(Dispatchers.Main) { b() }
    suspend fun until(ms: Long, c: () -> Boolean) = withTimeoutOrNull(ms) { while (!c()) delay(50); true } == true
    // La respuesta de un Chromecast de verdad a la pregunta de la red
    fun nm(s: String) = s.split(".").fold(ByteArray(0)) { a, p -> a + p.length.toByte() + p.toByteArray() } + 0
    fun rec(n: ByteArray, t: Int, d: ByteArray) = n + byteArrayOf(0, t.toByte(), 0, 1, 0, 0, 0, 120, (d.size shr 8).toByte(), d.size.toByte()) + d
    val txt = listOf("id=abc123", "md=Google Home Mini", "fn=Salón ñ").fold(ByteArray(0)) { a, s -> val b = s.toByteArray(); a + b.size.toByte() + b }
    val answer = byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 2) + rec(nm("_googlecast._tcp.local"), 12, nm("Google-Home-1._googlecast._tcp.local")) +
        rec(nm("Google-Home-1._googlecast._tcp.local"), 16, txt) + rec(nm("Google-Home-1._googlecast._tcp.local"), 33, byteArrayOf(0, 0, 0, 0, 0x1F, 0x49) + nm("abc.local"))
    val d = CastFinder.read(answer, "192.168.1.9")
    ok("reconoce un aparato de la red", d == CastDevice("abc123", "Salón ñ", "Google Home Mini", "192.168.1.9", 8009), d ?: "")
    ok("ignora lo que no es", CastFinder.read(ByteArray(40), "x") == null)

    main { Player.init(); Player.changeVolume(0.01f) }
    // Con una carpeta en vez de dos canciones, tus archivos
    val songs = File(args[0]).takeIf { it.isDirectory }?.let { LocalMusic.choose(it); LocalMusic.load().filter { s -> s.title != "roto" }.sortedBy { s -> s.title != "bajada" } } ?: args.mapIndexed { i, id -> Song(id, "Tema $i", "Grupo $i", "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
    main { Player.play(songs) }
    ok("suena en el PC", until(15_000) { !Player.isLoading && Player.positionMs > 500 })
    main { Player.seek(30_000) }; delay(600)
    val dev = CastDevice("f", "Falso", "Prueba", "127.0.0.1", 8009)
    main { Casting.connect(dev) }
    ok("conecta", until(8000) { Casting.active })
    ok("lee el volumen del aparato", until(2000) { Casting.volume == 0.4f }, Casting.volume)
    delay(3500)
    ok("el PC calla", Player.javaClass.getDeclaredField("player").apply { isAccessible = true }.get(Player).let { (it as javafx.scene.media.MediaPlayer).volume } == 0.0)
    main { Player.toggle() }; delay(500); main { Player.toggle() }; delay(500)
    main { Player.seek(60_000) }; delay(800)
    main { Player.changeVolume(0.7f) }; delay(500)
    ok("el volumen del PC no cambia", Player.volume == 0.01f, Player.volume); ok("sube el del aparato", Casting.volume == 0.7f)
    delay(1500)
    URL("http://127.0.0.1:8010/pausa").readText(); ok("pausa desde la tele", until(2000) { !Player.isPlaying })
    delay(1700); URL("http://127.0.0.1:8010/sigue").readText(); ok("sigue desde la tele", until(2000) { Player.isPlaying })
    main { Player.next() }; ok("pasa de canción", until(10_000) { Player.current?.id == songs[1].id && !Player.isLoading }); delay(3000)
    ok("van a la par", Player.positionMs in 1000..3500, Player.positionMs)
    URL("http://127.0.0.1:8010/otra").readText()
    ok("si ponen otra cosa en la tele, se desconecta en pausa", until(3000) { !Casting.active && !Player.isPlaying })
    // Discord
    val p = Discord.Pipe.open("123456789", "agomm-prueba-")
    ok("Discord: conecta", p != null)
    ok("Discord: lo enseña", p!!.show(Discord.activity(songs[0], 1000, 200_000))); ok("Discord: lo quita", p.show(null)); p.close()
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
