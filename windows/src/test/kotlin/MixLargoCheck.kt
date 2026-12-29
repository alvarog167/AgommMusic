import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Un mix largo sigue por donde ibas; una canción normal, desde el principio. Muda y con datos aparte. args: ffmpeg. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun until(s: Int, f: () -> Boolean): Boolean { val end = System.currentTimeMillis() + s * 1000; while (System.currentTimeMillis() < end) { if (f()) return true; Thread.sleep(50) }; return false }
    fun song(id: String, seconds: Int): Song {
        val f = File(AppDirs.audio, "$id.m4a"); f.parentFile.mkdirs()
        ProcessBuilder(args[0], "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=300:r=22050:d=$seconds", "-c:a", "aac", "-b:a", "24k", f.path).inheritIO().start().waitFor()
        return Song(id, id, "x", "")
    }
    val mix = song("mezclalarga1", 25 * 60); val short = song("cancioncorta", 200)
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false); Settings.changeCrossfade(0) }
    fun play(s: Song): Long { invokeAndWait { Player.play(listOf(s)) }; until(10) { Player.current?.id == s.id && !Player.isLoading && Player.positionMs > 300 }; Thread.sleep(700); return Player.positionMs }
    fun at(ms: Long) { invokeAndWait { Player.seek(ms) }; until(5) { Player.positionMs in ms..ms + 3000 }; Thread.sleep(900) }
    ok("la primera vez, desde el principio", play(mix) < 5000, Player.positionMs)
    at(10 * 60_000); ok("la corta, desde el principio", play(short) < 5000, Player.positionMs)
    at(100_000); val again = play(mix)
    ok("el mix sigue por donde ibas", again in 595_000..606_000, again)
    ok("la corta no se recuerda", play(short) < 5000, Player.positionMs)
    play(mix); at(24 * 60_000 + 30_000L); play(short)
    ok("casi acabado, vuelve a empezar", play(mix) < 5000, Player.positionMs)
    // Lo mismo tras cerrar la app
    val f = File(AppDirs.data, "mixes.json"); at(5 * 60_000); play(short)
    ok("queda guardado", f.readText().contains("mezclalarga1") && !f.readText().contains("cancioncorta"), f.readText())
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
