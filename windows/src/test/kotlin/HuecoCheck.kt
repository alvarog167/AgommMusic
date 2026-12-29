import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import javafx.scene.media.MediaPlayer
import javax.swing.SwingUtilities.invokeAndWait

/** Cuánto silencio queda entre una canción y la siguiente. Muda y con datos aparte. args: ffmpeg. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val songs = (1..5).map { n ->
        val f = File(AppDirs.audio, "huecoooo00$n.m4a"); f.parentFile.mkdirs()
        ProcessBuilder(args[0], "-y", "-loglevel", "error", "-f", "lavfi", "-i", "aevalsrc=0.3*sin(2*PI*${300 + n * 50}*t)+0.2*sin(2*PI*3100*t):s=44100:d=7", "-c:a", "aac", "-b:a", "160k", f.path).inheritIO().start().waitFor()
        Song("huecoooo00$n", "$n", "x", "")
    }
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false); Settings.changeCrossfade(0) }
    val field = Player::class.java.getDeclaredField("player").apply { isAccessible = true }
    invokeAndWait { Player.play(songs) }
    // De cada reproductor, cuándo empezó y cuándo acabó de sonar, según su propio reloj
    class Run(val p: MediaPlayer) { var from = 0L; var to = 0L; var id = "" }
    val runs = ArrayList<Run>(); val end = System.currentTimeMillis() + 45_000; var last = -1.0
    while (System.currentTimeMillis() < end && !(runs.size == 5 && !Player.isPlaying)) {
        val p = field.get(Player) as MediaPlayer?
        if (p != null) {
            val at = p.currentTime.toMillis(); val now = System.currentTimeMillis()
            if (at > 30 && p.status == MediaPlayer.Status.PLAYING) {
                if (runs.lastOrNull()?.p !== p) { runs += Run(p).also { it.from = now - at.toLong(); it.id = Player.current?.title ?: "" }; last = -1.0 }
                if (at != last) { runs.last().to = now + (p.totalDuration.toMillis() - at).toLong(); last = at }
            }
        }
        Thread.sleep(5)
    }
    ok("suenan las cinco en orden", runs.map { it.id } == listOf("1", "2", "3", "4", "5"), runs.map { it.id })
    val gaps = runs.zipWithNext { a, b -> b.from - a.to }
    ok("sin hueco entre canciones", gaps.size == 4 && gaps.max() < 200, "$gaps ms")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
