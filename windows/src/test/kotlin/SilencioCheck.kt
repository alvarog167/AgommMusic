import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait
import kotlinx.coroutines.runBlocking

/** Los silencios del principio y del final, y un ecualizador para cada altavoz. Muda y con datos aparte. args: ffmpeg y, si se quiere, una carpeta con canciones de verdad. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    /** Silencio, tono y silencio, en segundos; [gap]: un hueco callado en medio. */
    fun make(id: String, before: Double, tone: Double, after: Double, gap: Double = 0.0): File {
        val f = File(AppDirs.audio, "$id.m4a"); f.parentFile.mkdirs()
        val on = if (gap > 0) "between(t,$before,${before + tone})*not(between(t,${before + 2},${before + 2 + gap}))" else "between(t,$before,${before + tone})"
        ProcessBuilder(args[0], "-y", "-loglevel", "error", "-f", "lavfi", "-i", "aevalsrc='0.3*sin(2*PI*440*t)*$on+0.2*sin(2*PI*3100*t)*$on':s=44100:d=${before + tone + after}", "-c:a", "aac", "-b:a", "160k", f.path).inheritIO().start().waitFor()
        return f
    }
    fun near(a: Long, b: Long, by: Long = 120) = kotlin.math.abs(a - b) <= by
    val a = make("silencioAAAA", 3.0, 6.0, 5.0); val b = make("silencioBBBB", 2.0, 6.0, 4.0, gap = 1.5); val c = make("silencioCCCC", 0.2, 6.0, 0.3)
    val ea = EdgeSilence.listen(a)!!; ok("mide el principio y el final", near(ea.start, 2900) && near(ea.end, 9300), ea)
    val eb = EdgeSilence.listen(b)!!; ok("el hueco de en medio no cuenta", near(eb.start, 1900) && near(eb.end, 8300), eb)
    val ec = EdgeSilence.listen(c)!!; ok("un silencio corto se queda", ec.start == 0L && ec.end > 6300, ec)
    ok("una toda en silencio se queda entera", EdgeSilence.edges(-1, 0, 9000) == EdgeSilence.Edges(0, 9000)); ok("y un final de un minuto callado, también", EdgeSilence.edges(0, 100_000, 160_000).end == 160_000L)
    ok("un archivo roto no molesta", File(AppDirs.audio, "roto.m4a").let { it.writeBytes(ByteArray(20_000)); EdgeSilence.listen(it) == null })

    // Con el reproductor de verdad
    val sa = Song("silencioAAAA", "A", "x", ""); val sb = Song("silencioBBBB", "B", "x", ""); val sc = Song("silencioCCCC", "C", "x", "")
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false); Settings.changeCrossfade(0) }
    class Seen(val song: String, val first: Long, var last: Long)
    fun play(list: List<Song>, limit: Long): List<Seen> {
        val out = ArrayList<Seen>(); invokeAndWait { Player.play(list) }
        val end = System.currentTimeMillis() + limit; var stopped = 0
        while (System.currentTimeMillis() < end && stopped < 15) {
            invokeAndWait {
                val s = Player.current?.id ?: ""; val at = Player.positionMs
                if (!Player.isLoading && at > 0) { if (out.lastOrNull()?.song != s) out += Seen(s, at, at) else out.last().last = at }
                if (!Player.isPlaying && out.isNotEmpty()) stopped++ else stopped = 0
            }
            Thread.sleep(50)
        }
        return out
    }
    fun show(l: List<Seen>) = l.joinToString { it.song.last() + " " + it.first + "→" + it.last }
    val t0 = System.currentTimeMillis(); val on = play(listOf(sa, sb), 30_000); val took = System.currentTimeMillis() - t0
    ok("se salta los dos principios", on.size == 2 && on[1].first in 1500..2800 && on[0].last >= 8800, show(on))
    ok("y los dos finales", on.all { it.last < 9900 } && took < 20_000, "$took ms")
    invokeAndWait { Settings.changeSkipSilence(false) }
    val off = play(listOf(sa), 20_000); ok("apagado suena entera", off[0].first < 1500 && off[0].last > 13_000, show(off))
    invokeAndWait { Settings.changeSkipSilence(true); Settings.changeCrossfade(2) }
    val mix = play(listOf(sa, sb), 25_000); ok("el fundido mezcla lo que se oye, no el silencio", mix.size == 2 && mix[0].last in 6500..8000 && mix[1].first < 2900, show(mix))
    invokeAndWait { if (Player.isPlaying) Player.toggle() }

    // Ecualizador de cada altavoz
    val now = AudioOutput.now(); ok("sabe por dónde suena el PC", now != null && now.key.isNotEmpty() && now.name.isNotEmpty(), now?.name ?: "")
    val desk = AudioOutput("{1}", "Altavoces"); val cans = AudioOutput("{2}", "Cascos")
    invokeAndWait {
        Equalizer.outputChanged(desk); Equalizer.choose("Graves"); Equalizer.changeEnabled(true)
        Equalizer.outputChanged(cans); ok("apagado, el mismo para todos", Equalizer.preset == "Graves")
        Equalizer.outputChanged(desk); Equalizer.changePerDevice(true)
        Equalizer.outputChanged(cans); ok("uno nuevo empieza igual", Equalizer.preset == "Graves" && Equalizer.enabled)
        Equalizer.choose("Voces"); Equalizer.setBand(0, 9f); val mine = Equalizer.gains
        Equalizer.outputChanged(desk); ok("al volver al altavoz, el suyo", Equalizer.preset == "Graves" && Equalizer.gains == Equalizer.presets["Graves"])
        Equalizer.changeEnabled(false); Equalizer.outputChanged(cans); ok("y los cascos, el suyo", Equalizer.gains == mine && Equalizer.enabled)
        Equalizer.outputChanged(desk); ok("encendido o apagado también se recuerda", !Equalizer.enabled)
    }
    args.getOrNull(1)?.let { dir ->
        val files = File(dir).listFiles { f -> f.name.endsWith(".m4a") && f.length() in 1_000_000..12_000_000 }!!.sortedBy { it.name }.take(25)
        val t = System.currentTimeMillis(); val all = files.map { EdgeSilence.listen(it) }; val each = (System.currentTimeMillis() - t) / files.size
        println("canciones de verdad: ${files.size}, sin leer ${all.count { it == null }}, con principio callado ${all.count { it != null && it.start > 0 }}, $each ms cada una; principios ${all.mapNotNull { it?.start }.filter { it > 0 }}")
        ok("las de verdad se leen", all.count { it == null } <= 1)
    }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
