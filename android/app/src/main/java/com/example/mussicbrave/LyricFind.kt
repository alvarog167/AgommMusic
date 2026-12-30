package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Encontrar una canción tuya por un trozo de su letra, con las letras que ya están guardadas aquí: vale también sin conexión.
 * El mismo archivo en el PC y en el móvil.
 */
object LyricFind {
    /** [line]: el verso donde está, y [ms] cuándo se canta (-1 si no se sabe). */
    class Hit(val song: Song, val line: String, val ms: Long)

    /** La letra seguida, solo con letras y números; [starts]: dónde empieza en ella cada verso. */
    internal class Text(val all: String, val starts: IntArray, val lines: List<Pair<Long, String>>, val at: Long = 0)

    private val texts = ConcurrentHashMap<String, Text>()
    private const val MOST = 4

    /** Una palabra suelta saldría en media biblioteca: hacen falta al menos dos, y que digan algo. */
    fun enough(query: String): Boolean = bare(query).let { q -> ' ' in q && q.length >= 8 }

    suspend fun find(query: String, songs: List<Song>): List<Hit> = withContext(Dispatchers.IO) {
        if (!enough(query)) return@withContext emptyList()
        val saved = LyricsRepository.savedAt(); val out = ArrayList<Hit>()
        for (s in songs) {
            ensureActive()
            val since = saved[s.id] ?: continue
            // Si se ha corregido o cambiado desde entonces, se vuelve a leer
            val t = texts[s.id]?.takeIf { it.at == since } ?: LyricsRepository.saved(s.id)?.let { text(it, since) }?.also { texts[s.id] = it } ?: continue
            at(t, query)?.let { (ms, line) -> out += Hit(s, line, ms) }
            if (out.size >= MOST * 3) break
        }
        out.distinctBy { SongList.plain(it.song.title) }.take(MOST)
    }

    /** Lo mismo, dicho en voz alta: si no sale tal cual, puede que haya oído mal la primera palabra o la última. */
    suspend fun said(words: String, songs: List<Song>): Song? {
        val w = words.trim().split(Regex("\\s+"))
        for (n in w.size downTo maxOf(if (w.size > 4) 4 else w.size, w.size - 2)) for (from in 0..w.size - n) find(w.subList(from, from + n).joinToString(" "), songs).firstOrNull()?.let { return it.song }
        return null
    }

    internal fun text(l: Lyrics, at: Long = 0): Text {
        val lines = (if (l.isSynced) l.synced.map { it.timeMs to it.text } else l.plain.lines().map { -1L to it }).filter { it.second.isNotBlank() }
        val all = StringBuilder(" "); val starts = IntArray(lines.size)
        lines.forEachIndexed { i, (_, t) -> starts[i] = all.length; bare(t).let { if (it.isNotEmpty()) all.append(it).append(' ') } }
        return Text(all.toString(), starts, lines, at)
    }

    /** El verso donde empieza [query]; la última palabra puede estar a medio escribir. */
    internal fun at(t: Text, query: String): Pair<Long, String>? {
        val i = t.all.indexOf(" " + bare(query)).takeIf { it >= 0 } ?: return null
        val n = t.starts.indexOfLast { it <= i + 1 }.coerceAtLeast(0)
        return t.lines[n].let { it.first to it.second.trim() }
    }

    private fun bare(s: String): String = SongList.plain(s).map { if (it.isLetterOrDigit()) it else if (it == '\'' || it == '’') '\u0000' else ' ' }.joinToString("").replace("\u0000", "").replace(Regex(" +"), " ").trim()
}
