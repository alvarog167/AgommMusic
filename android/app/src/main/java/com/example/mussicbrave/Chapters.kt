package com.example.mussicbrave

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Una parte de un episodio o de una sesión larga: desde qué milisegundo y cómo se llama. */
data class Chapter(val at: Long, val title: String)

/**
 * Las partes de los pódcasts y las sesiones largas: las que su autor apunta en la descripción («12:30 La entrevista»).
 * El mismo archivo en el PC y en el móvil.
 */
object Chapters {
    /** Más corto que esto no se mira: una canción no tiene partes. */
    const val LONG = 10 * 60_000L
    private const val MOST = 80

    /** Quien trae la descripción de un vídeo; falla si no hay conexión. */
    @Volatile var describe: (String) -> String = { "" }

    private val known = LinkedHashMap<String, List<Chapter>>()
    private var file: File? = null

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
        for (id in o.keys()) runCatching { known[id] = o.getJSONArray(id).let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { Chapter(it.getLong("t"), it.getString("n")) } } } }
    }

    /** Las que ya se saben, sin esperar. */
    @Synchronized
    fun ready(id: String?): List<Chapter> = id?.let { known[it] }.orEmpty()

    fun worth(id: String, length: Long) = length >= LONG && !Stations.isOne(id) && !SoundCloud.isOne(id)

    /** Vacío: no tiene, o ahora no se puede saber (y se vuelve a mirar otro día). */
    suspend fun of(id: String, length: Long): List<Chapter> {
        if (!worth(id, length)) return emptyList()
        synchronized(this) { known[id] }?.let { return it }
        val text = try { withContext(Dispatchers.IO) { describe(id) } } catch (e: CancellationException) { throw e } catch (_: Exception) { return emptyList() }
        val all = parse(text, length)
        synchronized(this) {
            known[id] = all
            while (known.size > MOST) known.remove(known.keys.first())
            val o = JSONObject(); known.forEach { (k, v) -> o.put(k, JSONArray(v.map { JSONObject().put("t", it.at).put("n", it.title) })) }
            file?.let { f -> runCatching { f.writeText(o.toString()) } }
        }
        return all
    }

    /** De qué va un episodio, con las palabras de su autor. Vacío: no lo cuenta; null: ahora no se puede saber. */
    suspend fun about(id: String): String? = withContext(Dispatchers.IO) { try { describe(id).trim() } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }

    /** En cuál se va por [position]; -1 si no hay. */
    fun index(all: List<Chapter>, position: Long) = all.indexOfLast { it.at <= position }

    /** A dónde saltar: con [by] 1, la siguiente; con -1, el principio de esta o, si acaba de empezar, la de antes. null: no hay más. */
    fun jump(all: List<Chapter>, position: Long, by: Int): Long? {
        val now = index(all, position); if (now < 0) return null
        return if (by > 0) all.getOrNull(now + 1)?.at else if (position - all[now].at > 4_000) all[now].at else all[(now - 1).coerceAtLeast(0)].at
    }

    private const val TIME = """(?:(\d{1,2}):)?(\d{1,3}):(\d{2})(?!\d)"""
    private val first = Regex("""^[^\p{L}\p{N}]*$TIME(.*)$""")
    private val last = Regex("""^(.*?)$TIME[^\p{L}\p{N}]*$""")
    private val range = Regex("""^\s*(?:-|–|—|a|to|→)\s*(?:\d{1,2}:)?\d{1,3}:\d{2}(?!\d)""")
    private val edges = Regex("""^[\s\-–—|:·•.,)\]→>~]+|[\s\-–—|:·•,(\[→>~]+$""")

    /**
     * Las horas sueltas de una frase no valen: tienen que ser al menos tres renglones en orden, todos con la hora delante o todos
     * detrás, y caber en [length]. Si hay varias listas, la más larga.
     */
    fun parse(text: String, length: Long): List<Chapter> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.length in 4..200 }.toList()
        val ahead = longest(lines.mapNotNull { l -> first.find(l)?.groupValues?.let { g -> ms(g[1], g[2], g[3])?.let { Chapter(it, g[4].replace(range, "")) } } }, length)
        val behind = longest(lines.mapNotNull { l -> if (first.find(l) != null) null else last.find(l)?.groupValues?.let { g -> ms(g[2], g[3], g[4])?.let { Chapter(it, g[1]) } } }, length)
        val all = (if (behind.size > ahead.size) behind else ahead).mapTo(ArrayList()) { Chapter(it.at, it.title.replace(edges, "").trim().take(120)) }
        if (all.size < 3) return emptyList()
        // Lo que va antes de la primera también se puede tocar
        if (all[0].at > 5_000) all.add(0, Chapter(0, tr("Principio"))) else all[0] = Chapter(0, all[0].title)
        return all.mapIndexed { i, c -> if (c.title.isEmpty()) Chapter(c.at, tr("Parte {0}", i + 1)) else c }
    }

    private fun longest(all: List<Chapter>, length: Long): List<Chapter> {
        var best = emptyList<Chapter>(); var run = ArrayList<Chapter>()
        for (c in all) {
            if (c.at >= length) continue
            if (run.isNotEmpty() && c.at <= run.last().at) { if (run.size > best.size) best = run; run = ArrayList() }
            run.add(c)
        }
        return if (run.size > best.size) run else best
    }

    private fun ms(h: String, m: String, s: String): Long? {
        val sec = s.toLong(); if (sec > 59 || h.isNotEmpty() && m.toLong() > 59) return null
        return ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + sec) * 1000
    }
}
