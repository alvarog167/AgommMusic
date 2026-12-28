package com.agomm.music

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/**
 * Portadas animadas: la versión en movimiento que algunos discos tienen en la página pública de su álbum en
 * Apple Music. Se pregunta una vez por artista y una por álbum, y lo que contesta se guarda.
 */
object CoverMotion {
    private const val DAY = 24 * 3600_000L
    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private val http = OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build()
    private val lock = Mutex() // de una en una: Apple corta a quien pregunta deprisa
    @Volatile private var restUntil = 0L

    /** Lo que ya se sabe (las páginas de cada artista, qué discos la tienen…), con su fecha. */
    private val known: JSONObject by lazy { runCatching { JSONObject(book.readText()) }.getOrDefault(JSONObject()) }
    private val book get() = File(AppDirs.data, "cover_motion.json")
    private val dir get() = File(AppDirs.base, "covers")

    /** El vídeo de [song] que ya está guardado en el PC: no hay que esperar a nada. */
    suspend fun ready(song: Song): File? = withContext(Dispatchers.IO) {
        synchronized(known) { known.optJSONObject("canvas:${song.id}")?.optString("v") }?.ifEmpty { null }?.let(::saved)?.takeIf { it.exists() }?.also { it.setLastModified(System.currentTimeMillis()) }
    }

    /** El vídeo (cuadrado y sin sonido) de la portada animada de [song], guardado en el PC, o null si su disco no la tiene. */
    suspend fun file(song: Song): File? = withContext(Dispatchers.IO) {
        try {
            ready(song)?.let { return@withContext it }
            val artist = primaryArtist(song.artist)
            lock.withLock {
                val url = remember("canvas:${song.id}", 14 * DAY) { search(artist, song.title, runBlocking { YouTubeMusic.albumsOf(song.title, artist) }).orEmpty() }
                if (url.isEmpty()) null else saved(url).also { if (!it.exists()) download(url, it) }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { System.err.println("CoverMotion ${song.id}: $e"); null }
    }

    /** El vídeo guardado no se puede ver: la próxima vez se vuelve a buscar. */
    fun forget(song: Song) = synchronized(known) {
        val url = known.optJSONObject("canvas:${song.id}")?.optString("v").orEmpty()
        if (url.isNotEmpty()) saved(url).delete()
        known.remove("canvas:${song.id}")
        Unit
    }

    private fun saved(url: String) = File(dir, plain(url.substringAfterLast('/')) + "_" + url.hashCode().toUInt() + ".mp4")

    private fun download(url: String, to: File) {
        dir.mkdirs()
        val data = http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            if (r.body!!.contentLength() > 25_000_000) throw IOException("size")
            r.body!!.bytes()
        }
        val part = File(dir, to.name + ".part")
        part.writeBytes(MediaFoundation.plain(data)) // viene a trozos: Windows lo quiere de una pieza
        if (!part.renameTo(to)) throw IOException("rename")
        // Las últimas vistas, hasta 200 MB
        var room = 200_000_000L
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach { room -= it.length(); if (room < 0) it.delete() }
    }

    private fun search(artist: String, title: String, names: List<String>): String? {
        val wanted = names.map(::plain); val seen = HashSet<String>()
        fun first(pages: List<String>) = pages.filter { seen.add(it.substringAfterLast('/')) }.take(3).firstNotNullOfOrNull { page ->
            remember("album:" + page.substringAfterLast('/'), 30 * DAY) { video(page) }.ifEmpty { null }
        }
        // De una canción que salió antes sola, YouTube solo dice el single, y el vídeo suele estar en el disco
        return first(albums(artist).filter { plain(it.first) in wanted }.map { it.second }) ?: first(others(artist, title))
    }

    /** Las páginas de los discos de [artist] en los que Apple tiene esa canción. */
    private fun others(artist: String, title: String): List<String> {
        val who = plain(artist); val what = plain(title.replace(guests, ""))
        return api("search", "term" to "$artist $title", "entity" to "song", "limit" to "50").filter {
            plain(primaryArtist(it.optString("artistName"))) == who && plain(it.optString("trackName").replace(guests, "")) == what &&
                it.optString("collectionArtistName").let { a -> a.isEmpty() || plain(a) == who } // ni recopilatorios ni versiones
        }.map { it.optString("collectionViewUrl").substringBefore('?') }.filter { it.startsWith(PAGES) }
    }

    /** Los álbumes de un artista: nombre y página. */
    private fun albums(artist: String): List<Pair<String, String>> {
        val raw = remember("artist:" + plain(artist), 7 * DAY) {
            val id = api("search", "term" to artist, "entity" to "musicArtist", "limit" to "10")
                .firstOrNull { plain(it.optString("artistName")) == plain(artist) }?.optLong("artistId")
            val out = JSONArray()
            if (id != null) api("lookup", "id" to "$id", "entity" to "album", "limit" to "200").forEach { a ->
                val page = a.optString("collectionViewUrl").substringBefore('?')
                if (page.startsWith(PAGES)) out.put(JSONArray().put(a.optString("collectionName")).put(page))
            }
            out.toString()
        }
        val a = JSONArray(raw)
        return (0 until a.length()).map { a.getJSONArray(it).let { x -> x.getString(0) to x.getString(1) } }
    }

    /** El MP4 de la portada animada que hay en la página de un álbum, o "" si no la tiene. */
    private fun video(page: String): String {
        val master = square.find(get(page))?.groupValues?.get(1) ?: return ""
        val list = pick(get(master)) ?: return ""
        val base = master.toHttpUrl().resolve(list) ?: return ""
        // Es un solo archivo, partido en trozos: se lee entero, como un vídeo normal
        val file = mapUri.find(get(base.toString()))?.groupValues?.get(1) ?: return ""
        return base.resolve(file)?.toString()?.takeIf { it.startsWith("https://") }.orEmpty()
    }

    /** De las calidades de una lista HLS, la H.264 cuadrada más grande sin pasarse de lo que ocupa la portada. */
    internal fun pick(master: String, max: Int = 800): String? {
        val lines = master.lines()
        return lines.indices.mapNotNull { i ->
            val l = lines[i]
            if (!l.startsWith("#EXT-X-STREAM-INF:") || "avc1" !in l || "VIDEO-RANGE=PQ" in l) return@mapNotNull null
            val (w, h) = size.find(l)?.destructured?.let { (w, h) -> w.toInt() to h.toInt() } ?: return@mapNotNull null
            val rate = rate.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val uri = lines.getOrNull(i + 1)?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapNotNull null
            if (w == h && h <= max) Triple(h, rate, uri) else null
        }.maxWithOrNull(compareBy({ it.first }, { -it.second }))?.third
    }

    private const val PAGES = "https://music.apple.com/"
    private val square = Regex("\"motionDetailSquare\":.{0,1500}?\"video\":\"(https://[^\"]+\\.m3u8[^\"]*)\"") // en los datos de la página
    private val guests = Regex("""\s*[(\[](feat|ft|with|con|part)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val mapUri = Regex("#EXT-X-MAP:URI=\"([^\"]+)\"")
    private val size = Regex("RESOLUTION=(\\d+)x(\\d+)")
    private val rate = Regex("AVERAGE-BANDWIDTH=(\\d+)")
    private val edition = Regex("\\s+-\\s+(single|ep)$", RegexOption.IGNORE_CASE)
    private val marks = Regex("\\p{M}+")

    internal fun plain(s: String) = Normalizer.normalize(s.replace(edition, "").lowercase(), Normalizer.Form.NFD).replace(marks, "").filter { it.isLetterOrDigit() }

    /** Lo guardado con ese nombre o, si no hay o es viejo, lo que dé [load] (los fallos no se guardan). */
    private fun remember(key: String, maxAge: Long, load: () -> String): String {
        val now = System.currentTimeMillis()
        synchronized(known) { known.optJSONObject(key)?.let { if (now - it.getLong("t") < maxAge) return it.getString("v") } }
        val v = load()
        synchronized(known) {
            // Que no crezca sin fin: fuera lo caducado
            if (known.length() > 1500) known.keySet().toList().forEach { k -> if (now - (known.optJSONObject(k)?.optLong("t") ?: 0) > 7 * DAY) known.remove(k) }
            known.put(key, JSONObject().put("t", now).put("v", v))
            runCatching { book.writeText(known.toString()) }
        }
        return v
    }

    private fun api(path: String, vararg q: Pair<String, String>): List<JSONObject> {
        val url = "https://itunes.apple.com/$path".toHttpUrl().newBuilder().apply { q.forEach { (k, v) -> addQueryParameter(k, v) }; addQueryParameter("country", "ES") }.build()
        val a = JSONObject(get(url.toString())).optJSONArray("results") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }

    private fun get(url: String): String {
        if (System.currentTimeMillis() < restUntil) throw IOException("HTTP 429")
        return http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            // Demasiadas preguntas: se le deja descansar un rato
            if (r.code == 429 || r.code == 403) restUntil = System.currentTimeMillis() + 30 * 60_000L
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body!!.string()
        }
    }
}
