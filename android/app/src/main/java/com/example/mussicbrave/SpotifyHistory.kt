package com.example.mussicbrave

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream

/**
 * Tu historial de escuchas de Spotify, del archivo que ellos te mandan si lo pides (el .zip tal cual o sus .json). Se busca
 * cada canción aquí y sus escuchas pasan a las tuyas, con su fecha: el resumen, las recomendaciones y las playlists
 * inteligentes ya te conocen el primer día. Del archivo solo se leen canción, artista, hora y duración (lleva más cosas,
 * como direcciones IP, que ni se miran) y no sale del aparato. El mismo archivo en el PC y en el móvil.
 */
object SpotifyHistory {
    /** Donde se pide el archivo. */
    const val ASK = "https://www.spotify.com/account/privacy/"
    /** El archivo con lo ya encontrado, para no buscarlo dos veces. */
    const val MEMORY = "spotify_known.jsonl"
    /** El móvil guarda tres años de escuchas: lo de antes se borraría al día siguiente. */
    private const val AGE = 1095L * 86_400_000
    /** Con menos, la pasaste. */
    private const val LEAST = 30_000L
    /** Un archivo de verdad no llega ni de lejos: es por si no lo es. */
    private const val HUGE = 1_500_000_000L

    class Heard(val title: String, val artist: String, val at: Long, val ms: Long)
    class Track(val key: String, val title: String, val artist: String, val plays: List<Heard>)

    /** Lo que trae el archivo: sus canciones, las más escuchadas primero. */
    class Found(val tracks: List<Track>) {
        val plays = tracks.sumOf { it.plays.size }
        val hours = tracks.sumOf { t -> t.plays.sumOf { it.ms } } / 3_600_000
        val first = tracks.minOfOrNull { t -> t.plays.minOf { it.at } } ?: 0
        /** Qué parte de tus escuchas son las [n] primeras canciones, de 0 a 100. */
        fun share(n: Int) = if (plays == 0) 0 else tracks.take(n).sumOf { it.plays.size } * 100 / plays
    }

    /** Lee los archivos elegidos. Vacío si no son de Spotify. */
    fun read(files: List<() -> InputStream?>, now: Long = System.currentTimeMillis()): Found {
        val seen = HashSet<String>(); val by = LinkedHashMap<String, MutableList<Heard>>()
        fun take(json: String) {
            val h = one(json) ?: return
            if (h.ms < LEAST || h.at !in now - AGE..now) return
            val key = key(h.title, h.artist)
            if (seen.add(key + "@" + h.at / 60_000)) by.getOrPut(key) { ArrayList() } += h // los dos archivos de Spotify traen lo mismo, uno sin los segundos
        }
        files.forEach { open -> runCatching { open()?.use { raw ->
            val s = BufferedInputStream(raw); s.mark(4); val zip = s.read() == 'P'.code && s.read() == 'K'.code; s.reset()
            if (!zip) return@use objects(s.reader(), ::take)
            val z = ZipInputStream(s)
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name.substringAfterLast('/')
                if (name.endsWith(".json", true) && (name.startsWith("StreamingHistory") && "podcast" !in name || name.startsWith("Streaming_History_Audio"))) objects(z.reader(), ::take)
            }
        } } }
        return Found(by.map { (k, l) -> Track(k, l[0].title, l[0].artist, l) }.sortedWith(compareByDescending<Track> { it.plays.size }.thenByDescending { t -> t.plays.maxOf { it.at } }))
    }

    fun key(title: String, artist: String) = title.trim().lowercase() + "\n" + artist.trim().lowercase()

    /** Cada {…} de una lista, de uno en uno: el archivo entero no cabría en la memoria de un móvil. */
    internal fun objects(r: Reader, each: (String) -> Unit) {
        val buf = CharArray(16_384); val one = StringBuilder(); var deep = 0; var quoted = false; var escaped = false; var read = 0L
        while (true) {
            val n = r.read(buf); if (n < 0) return
            read += n; if (read > HUGE) return
            for (i in 0 until n) {
                val c = buf[i]
                if (deep > 0) { one.append(c); if (one.length > 50_000) return }
                when {
                    escaped -> escaped = false
                    quoted -> if (c == '\\') escaped = true else if (c == '"') quoted = false
                    c == '"' -> quoted = true
                    c == '{' -> if (deep++ == 0) { one.setLength(0); one.append(c) }
                    c == '}' -> if (deep > 0 && --deep == 0) each(one.toString())
                }
            }
        }
    }

    private val short = format("yyyy-MM-dd HH:mm"); private val long = format("yyyy-MM-dd'T'HH:mm:ss'Z'")
    private fun format(p: String) = SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }

    private fun one(json: String): Heard? = runCatching {
        val o = JSONObject(json); fun s(k: String) = if (o.isNull(k)) "" else o.optString(k).trim()
        val old = o.has("trackName")
        val title = s(if (old) "trackName" else "master_metadata_track_name"); val artist = s(if (old) "artistName" else "master_metadata_album_artist_name")
        if (title.isEmpty() || artist.isEmpty() || title == "Unknown Track") return null
        val at = synchronized(short) { if (old) short.parse(s("endTime")) else long.parse(s("ts")) }?.time ?: return null
        Heard(title, artist, at, o.optLong(if (old) "msPlayed" else "ms_played").coerceIn(0, 6 * 3_600_000L))
    }.getOrNull()

    class Result(val songs: Int, val plays: Int, val missing: Int, /** Se paró porque dejó de haber conexión. */ val cut: Boolean)

    /**
     * Busca las [most] primeras y guarda sus escuchas según van apareciendo: si se corta, lo hecho queda. [memory]: lo ya
     * encontrado otras veces, para no volver a buscarlo al pedir más.
     */
    suspend fun import(found: Found, most: Int, memory: File, find: suspend (Track) -> Song?, save: (List<SongStory.Play>) -> Unit, progress: (Int) -> Unit): Result {
        val known = HashMap<String, Song>()
        runCatching { memory.forEachLine { l -> runCatching { val o = JSONObject(l); known[o.getString("k")] = Song(o.getString("id"), o.getString("t"), o.getString("a"), o.getString("c")) } } }
        val todo = found.tracks.take(most); var songs = 0; var plays = 0; var missing = 0; var row = 0; var done = 0
        for (part in todo.chunked(8)) {
            val got = coroutineScope { part.map { t -> async { t to (known[t.key] ?: runCatching { find(t) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }) } }.awaitAll() }
            val ok = got.mapNotNull { (t, s) -> s?.let { t to it } }
            // Ni una de cuarenta seguidas no es mala suerte: es que no hay internet
            if (ok.isEmpty()) { row++; if (row == 5) return Result(songs, plays, missing - 32, true) } else row = 0
            if (ok.isNotEmpty()) {
                save(ok.flatMap { (t, s) -> t.plays.map { SongStory.Play(s, it.at, it.ms) } })
                val new = ok.filter { (t, _) -> t.key !in known }
                if (new.isNotEmpty()) runCatching { memory.appendText(new.joinToString("") { (t, s) -> JSONObject().put("k", t.key).put("id", s.id).put("t", s.title).put("a", s.artist).put("c", s.thumbnailUrl).toString() + "\n" }) }
            }
            songs += ok.size; plays += ok.sumOf { it.first.plays.size }; missing += got.size - ok.size; done += part.size
            progress(done)
        }
        return Result(songs, plays, missing, false)
    }
}
