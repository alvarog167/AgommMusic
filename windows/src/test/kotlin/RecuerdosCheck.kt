import com.agomm.music.*
import java.util.prefs.Preferences

/** «Hace un año» en el PC: que salga de sus escuchas y que se pida hablando. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") == "1") { "faltan los datos de prueba" }
    val y = System.currentTimeMillis() - 365 * 86_400_000L
    PlayLog.keep((0 until 40).map { PlayLog.Entry(Song("cancion%04d".format(it % 12), "Canción ${it % 12}", "Artista ${it % 12 % 5}", ""), y + it * 3_600_000L, 180_000, 200_000) })
    val m = Memories.of(PlayLog.entries().map { SongStory.Play(it.song, it.at, it.listenedMs) }, Taste::trackKey, { true })
    var bad = 0; fun ok(b: Boolean, w: String) { println((if (b) "ok   " else "MAL  ") + w); if (!b) bad++ }
    ok(m != null && m.months == 12 && m.songs.size == 12, "${m?.title}: ${m?.text}"); ok(Voice.parse("pon lo que escuchaba hace un año", false, true) == Ask(Ask.Kind.REWIND, "memory"), "hablando")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
