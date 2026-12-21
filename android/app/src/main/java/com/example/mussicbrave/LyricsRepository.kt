package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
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

/**
 * Letras desde LRCLIB (lrclib.net), una base de datos abierta y gratuita de letras sincronizadas.
 *
 * Rápido como ytm-rs: las tres consultas van a la vez y con tiempo límite, lo encontrado se guarda
 * en disco (una canción ya escuchada sale al instante, también tras reiniciar) y la letra de la
 * siguiente canción se busca mientras suena la actual ([prefetch]).
 */
object LyricsRepository {

    /** Carpeta de la app, puesta al arrancar ([init]). */
    @Volatile private var root: java.io.File? = null

    fun init(context: android.content.Context) { root = context.filesDir }

    private val cache = ConcurrentHashMap<String, Lyrics>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val timeRegex = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    /** Búsquedas en marcha: la de la pantalla y la anticipada comparten la misma. */
    private val inFlight = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<List<Candidate>?>>()
    private val dir: java.io.File by lazy { java.io.File(root ?: java.io.File(System.getProperty("java.io.tmpdir")), "lyrics").apply { mkdirs() } }
    /** «Esta canción no tiene letra» se cree 3 días; luego se vuelve a mirar. */
    private const val MISS_TTL_MS = 3L * 24 * 3600 * 1000

    suspend fun lyricsFor(song: Song, durationSec: Float): Lyrics? = withContext(Dispatchers.IO) {
        cache[song.id]?.let { return@withContext it }
        if (song.id in missing) return@withContext null
        readDisk(song.id)?.let { (found, lyrics) ->
            if (found && lyrics != null) cache[song.id] = lyrics else missing += song.id
            return@withContext lyrics
        }
        val candidates = candidates(song).await() ?: return@withContext null // sin conexión: se reintentará
        // Preferimos letra sincronizada y con la duración más parecida (los vídeos a veces llevan intro)
        val best = candidates
            .filter { it.synced.isNotEmpty() || it.plain.isNotBlank() }
            .minByOrNull { c ->
                val durationPenalty = if (durationSec > 0 && c.duration > 0) abs(c.duration - durationSec) else 30f
                durationPenalty + (if (c.synced.isEmpty()) 1000f else 0f)
            }
        val lyrics = best?.let { Lyrics(it.synced, it.plain) }
        if (lyrics != null) cache[song.id] = lyrics else missing += song.id
        // Al disco solo si se eligió sabiendo la duración (o no había dónde elegir)
        if (durationSec > 0 || candidates.size <= 1) writeDisk(song.id, lyrics)
        lyrics
    }

    /** Busca ya la letra de [song] (la siguiente de la cola) para que salga al instante. */
    fun prefetch(song: Song) {
        if (cache.containsKey(song.id) || song.id in missing) return
        scope.launch {
            if (readDisk(song.id) == null) candidates(song).await()
        }
    }

    private fun candidates(song: Song): kotlinx.coroutines.Deferred<List<Candidate>?> =
        inFlight[song.id]?.takeIf { !it.isCompleted || it.getCompleted() != null } ?: scope.async {
            val title = cleanTitle(song.title)
            val artist = primaryArtist(song.artist)
            // A la vez: por título y artista, y por texto libre (por si el título viene raro)
            val exact = async { search("track_name=${enc(title)}&artist_name=${enc(artist)}") }
            val loose = async { search("q=${enc("$artist $title")}") }
            // Y la letra de la propia YouTube Music, de reserva (sin sincronizar)
            val youtube = async { runCatching { com.example.mussicbrave.recommend.YouTubeMusic.lyrics(song.id) }.getOrNull() }
            val first = exact.await()
            if (first != null && first.any { it.synced.isNotEmpty() }) { loose.cancel(); youtube.cancel(); first }
            else {
                val second = loose.await()
                val found = first.orEmpty() + second.orEmpty()
                if (found.any { it.synced.isNotEmpty() || it.plain.isNotBlank() }) { youtube.cancel(); found }
                else {
                    val plain = youtube.await()
                    if (plain != null) listOf(Candidate(0f, emptyList(), plain))
                    else if (first == null && second == null) null else found
                }
            }
        }.also { inFlight[song.id] = it }

    private data class Candidate(val duration: Float, val synced: List<LyricLine>, val plain: String)

    /** null = no ha respondido (sin conexión o tarda demasiado). */
    private fun search(query: String): List<Candidate>? = try {
        val connection = URL("https://lrclib.net/api/search?$query").openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("User-Agent", "AgommMusic (Android)")
        if (connection.responseCode != 200) {
            if (connection.responseCode >= 500) null else emptyList()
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
        null
    }

    // ------------------------------------------------------------------ Disco

    /** (encontrada, letra) o null si no está guardada o ha caducado. */
    private fun readDisk(id: String): Pair<Boolean, Lyrics?>? = runCatching {
        val file = java.io.File(dir, "$id.json").takeIf { it.isFile } ?: return null
        val json = org.json.JSONObject(file.readText())
        if (!json.optBoolean("found")) {
            if (System.currentTimeMillis() - json.optLong("at") > MISS_TTL_MS) { file.delete(); return null }
            return false to null
        }
        val lines = json.optJSONArray("synced") ?: JSONArray()
        val synced = (0 until lines.length()).map { i -> lines.getJSONArray(i).let { LyricLine(it.getLong(0), it.getString(1)) } }
        true to Lyrics(synced, json.optString("plain"))
    }.getOrNull()

    private fun writeDisk(id: String, lyrics: Lyrics?) {
        runCatching {
            val json = org.json.JSONObject().put("found", lyrics != null).put("at", System.currentTimeMillis())
            if (lyrics != null) {
                json.put("plain", lyrics.plain)
                json.put("synced", JSONArray().apply { lyrics.synced.forEach { put(JSONArray().put(it.timeMs).put(it.text)) } })
            }
            java.io.File(dir, "$id.json").writeText(json.toString())
        }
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
