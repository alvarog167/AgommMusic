package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

/** Letra de una canción: sincronizada (con tiempos) o, si no hay, solo el texto. */
data class Lyrics(val synced: List<LyricLine>, val plain: String) {
    val isSynced get() = synced.isNotEmpty()

    /** Índice de la línea que está sonando en [positionMs] (-1 si aún no ha empezado). */
    fun currentIndex(positionMs: Long): Int {
        var low = 0
        var high = synced.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) / 2
            if (synced[mid].timeMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}

/** Letras desde LRCLIB (lrclib.net), una base de datos abierta y gratuita de letras sincronizadas. */
object LyricsRepository {

    private val cache = ConcurrentHashMap<String, Lyrics>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val timeRegex = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")

    suspend fun lyricsFor(song: Song, durationSec: Float): Lyrics? = withContext(Dispatchers.IO) {
        cache[song.id]?.let { return@withContext it }
        if (song.id in missing) return@withContext null

        val title = cleanTitle(song.title)
        val artist = primaryArtist(song.artist)
        val candidates = search("track_name=${enc(title)}&artist_name=${enc(artist)}")
            .ifEmpty { search("q=${enc("$artist $title")}") }

        // Preferimos letra sincronizada y con la duración más parecida (los vídeos a veces llevan intro)
        val best = candidates
            .filter { it.synced.isNotEmpty() || it.plain.isNotBlank() }
            .minByOrNull { c ->
                val durationPenalty = if (durationSec > 0 && c.duration > 0) abs(c.duration - durationSec) else 30f
                durationPenalty + (if (c.synced.isEmpty()) 1000f else 0f)
            }

        val lyrics = best?.let { Lyrics(it.synced, it.plain) }
        if (lyrics != null) cache[song.id] = lyrics else missing += song.id
        lyrics
    }

    private data class Candidate(val duration: Float, val synced: List<LyricLine>, val plain: String)

    private fun search(query: String): List<Candidate> = try {
        val connection = URL("https://lrclib.net/api/search?$query").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "AgommMusic (Android)")
        if (connection.responseCode != 200) {
            emptyList()
        } else {
            val array = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                if (item.optBoolean("instrumental")) return@mapNotNull null
                Candidate(
                    duration = item.optDouble("duration", 0.0).toFloat(),
                    synced = parseSynced(item.optString("syncedLyrics").takeIf { it != "null" }.orEmpty()),
                    plain = item.optString("plainLyrics").takeIf { it != "null" }.orEmpty()
                )
            }.take(10)
        }
    } catch (e: Exception) {
        e.printStackTrace()
        emptyList()
    }

    /** Convierte el formato LRC ("[01:23.45] texto") en líneas con su tiempo. */
    private fun parseSynced(lrc: String): List<LyricLine> =
        lrc.lines().flatMap { line ->
            val times = timeRegex.findAll(line).toList()
            if (times.isEmpty()) return@flatMap emptyList()
            val text = line.substring(times.last().range.last + 1).trim()
            times.map { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                LyricLine(minutes * 60_000 + seconds * 1000 + millis, text)
            }
        }.sortedBy { it.timeMs }

    /** "Despacito (feat. X) - Remastered 2011" -> "Despacito" */
    private fun cleanTitle(title: String) = title
        .replace(Regex("""\s*[(\[](feat|ft|with|con)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+-\s+.*(remaster|version|versión|live|edit|mix).*$""", RegexOption.IGNORE_CASE), "")
        .trim()

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
}
