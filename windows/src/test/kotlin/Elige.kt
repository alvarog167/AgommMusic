import com.agomm.music.*
import org.json.*
import java.io.File
import java.nio.*

/** Qué letra elige la app y dónde la pone, con las respuestas guardadas (sin internet). args: carpeta con .voz, .pal, .lrc y .lrcq */
fun main(args: Array<String>) {
    val dir = File(args[0])
    fun read(f: File) = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).let { b -> val r = b.getInt(); val n = b.getInt(); Array(r) { FloatArray(n) { b.getFloat() } } }
    val rows = File(dir, "../mias.tsv").readLines().filter { it.isNotBlank() }.map { it.split('\t') }
    rows.parallelStream().map { (id, title) ->
        val v = read(File(dir, "$id.voz")); val secs = v[0].size / 100f
        fun text(x: String) = File(dir, "$id.$x").takeIf { it.isFile }?.readText()?.takeIf { it.startsWith("{") || it.startsWith("[") }
        val words = text("pal")?.let { LyricsRepository.parseWords(JSONObject(it)) }
        val lines = listOf("lrc", "lrcq").flatMap { x -> text(x)?.let { LyricsRepository.parseSearch(JSONArray(it)) }.orEmpty() }
        val r = LyricsRepository.pick(words, lines, secs)
        if (r == null) return@map "${title.take(24).padEnd(24)} sin letra"
        val (shown, options) = r; val t = System.nanoTime()
        if (options.isEmpty()) return@map "${title.take(24).padEnd(24)} sin tiempos"
        val (k, move) = LyricsFit.choose(options, v, LyricsFit.flux(v)); val best = LyricsFit.fit(options, v); val ms = (System.nanoTime() - t) / 2_000_000
        File(dir, "$id.app").writeText(best.synced.joinToString("\n") { x -> "${x.timeMs}\t${x.text}\t" + x.words.joinToString(",") { "${it.timeMs}-${it.endMs}" } })
        "${title.take(24).padEnd(24)} ${secs.toInt()} s · elige $k de ${options.size} (${if (options[k].lyrics.byWord) "palabras" else "frases"}, ${options[k].seconds.toInt()} s)${if (k != 0) " CAMBIA" else ""} · mueve $move cs · final ${best.synced.first { it.text.isNotBlank() }.timeMs - options[k].lyrics.synced.first { it.text.isNotBlank() }.timeMs} ms · $ms ms de cálculo"
    }.toList().forEach(::println)
}
