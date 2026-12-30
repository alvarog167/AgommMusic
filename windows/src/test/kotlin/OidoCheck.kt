import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** El asistente entero con el oído mejorado: lo descarga, oye las grabaciones de args[0] y luego pone de verdad lo que se le pide. args[1]: carpeta con el oído ya bajado. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null)
    val dir = File(args[0]); var bad = 0
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true); putBoolean("voice", true); putBoolean("voice_talks", false) }
    File(args.getOrElse(1) { "no" }).takeIf { it.isDirectory }?.copyRecursively(File(AppDirs.base, "oido"), true)
    YouTubeMusic.init(AppDirs.data); States.create()
    invokeAndWait {
        Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false)
        val l = File(dir, "lista.txt").readLines(); var n = 0
        LibraryStore.likeAll(l.filter { it.startsWith("+S") }.mapIndexed { i, s -> Song("tst%08d".format(i), s.drop(3).trim(), l.filter { it.startsWith("+A") }.let { a -> a[i % a.size].drop(3).trim() }, "") } +
            l.filter { it.startsWith("+A") }.map { Song("tsa%08d".format(n++), "Tema $n", it.drop(3).trim(), "") })
        l.filter { it.startsWith("+P") }.forEach { LibraryStore.createPlaylist(it.drop(3).trim()) }
    }
    if (!BetterEar.ready) { val t = System.currentTimeMillis(); BetterEar.get(); while (!BetterEar.ready && !BetterEar.failed) Thread.sleep(200); println("descarga: ${if (BetterEar.ready) "bien" else "MAL"} en ${(System.currentTimeMillis() - t) / 1000} s, ${File(AppDirs.base, "oido").listFiles()!!.map { it.name }}"); check(BetterEar.ready) }
    val key = File(dir, "frases.txt").readLines().map { it.split("|") }.associate { it[0] to Voice.plain(it[2]).replace(" ", "") }
    var got: List<String>? = null; Assistant.trial = { got = it }
    val good = IntArray(2); val all = IntArray(2); var spent = 0L
    File(dir, "w").listFiles()!!.sorted().forEach { f ->
        got = null; val t = System.currentTimeMillis(); invokeAndWait { Assistant.wav = f.path; Assistant.press() }
        while (got == null && System.currentTimeMillis() - t < 20_000) { Thread.sleep(20); if (Assistant.state == Assistant.State.OFF && System.currentTimeMillis() - t > 4_000) break }
        spent += System.currentTimeMillis() - t
        val i = if (f.name[0] == 'd') 0 else 1; all[i]++
        if (key.getValue(f.name.take(3)) in Voice.plain(got?.first().orEmpty()).replace(" ", "").replace("raphael", "rafael")) good[i]++ else println("  ${f.name}  $got")
        invokeAndWait { Assistant.stop() }
    }
    println("tuyos ${good[0]}/${all[0]}, de fuera ${good[1]}/${all[1]}, ${spent / all.sum()} ms por frase"); if (good.sum() < 74) bad++
    Assistant.trial = null
    listOf("f02-Pablo" to "fary", "f13-Helena" to "extremoduro", "f05-Laura" to "estopa").forEach { (w, who) ->
        invokeAndWait { Assistant.wav = File(dir, "w/$w.wav").path; Assistant.press() }
        val t = System.currentTimeMillis(); while (Assistant.state != Assistant.State.ANSWER && System.currentTimeMillis() - t < 30_000) Thread.sleep(50)
        val a = Assistant.answer; val u = System.currentTimeMillis(); while (Player.current == null && System.currentTimeMillis() - u < 5_000) Thread.sleep(50)
        val ok = who in Voice.plain(Player.current?.artist.orEmpty()); println((if (ok) "ok   " else "MAL  ") + "$w → $a · ${Player.current?.title} · ${Player.current?.artist}"); if (!ok) bad++
        invokeAndWait { Assistant.stop() }; Thread.sleep(300)
    }
    check(!BetterEar.take.exists()) { "ha quedado la grabación" }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
