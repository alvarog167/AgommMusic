package com.example.mussicbrave.playback

import android.content.Context
import com.example.mussicbrave.Song
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.recommend.YouTubeMusic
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
import java.nio.ByteBuffer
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

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("cover_motion", Context.MODE_PRIVATE)

    /** El vídeo de [song] que ya está guardado en el móvil: no hay que esperar a nada. */
    suspend fun ready(c: Context, song: Song, big: Boolean = false): File? = withContext(Dispatchers.IO) {
        prefs(c).getString(key(song, big), null)?.let { JSONObject(it).getString("v") }?.ifEmpty { null }
            ?.let { saved(c, it) }?.takeIf { it.exists() }?.also { it.setLastModified(System.currentTimeMillis()) }
    }

    /**
     * El vídeo (sin sonido) de la portada animada de [song], guardado en el móvil, o null si su disco no la tiene. Solo
     * se busca y se baja con Wi-Fi; lo ya guardado vale siempre. [big]: para llenar la pantalla; es el alto (3:4) que
     * tienen casi todos o, si no, el cuadrado más grande.
     */
    suspend fun file(c: Context, song: Song, big: Boolean = false): File? = withContext(Dispatchers.IO) {
        try {
            ready(c, song, big)?.let { return@withContext it }
            if (!OfflineDownloads.isOnWifi()) return@withContext null
            YouTubeMusic.init(c)
            val artist = primaryArtist(song.artist)
            lock.withLock {
                val url = remember(c, key(song, big), 14 * DAY) {
                    search(c, artist, song.title, runBlocking { YouTubeMusic.albumsOf(song.title, artist) }, big).orEmpty()
                }
                if (url.isEmpty()) null else saved(c, url).also { if (!it.exists()) download(url, it) }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("CoverMotion", "${song.id}: $e"); null }
    }

    /** El vídeo guardado no se puede ver: la próxima vez se vuelve a buscar. */
    fun forget(c: Context, song: Song, big: Boolean = false) {
        val p = prefs(c)
        val url = p.getString(key(song, big), null)?.let { JSONObject(it).getString("v") }.orEmpty()
        if (url.isNotEmpty()) saved(c, url).delete()
        p.edit().remove(key(song, big)).apply()
    }

    private fun key(song: Song, big: Boolean) = (if (big) "tall:" else "canvas:") + song.id

    private fun saved(c: Context, url: String) = File(File(c.applicationContext.cacheDir, "covers"), plain(url.substringAfterLast('/')) + "_" + url.hashCode().toUInt() + ".mp4")

    private fun download(url: String, to: File) {
        val dir = to.parentFile!!.apply { mkdirs() }
        val data = http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            if (r.body!!.contentLength() > 25_000_000) throw IOException("size")
            r.body!!.bytes()
        }
        fromZero(data)
        val part = File(dir, to.name + ".part")
        part.writeBytes(data)
        if (!part.renameTo(to)) throw IOException("rename")
        // Las últimas vistas, hasta 150 MB
        var room = 150_000_000L
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach { room -= it.length(); if (room < 0) it.delete() }
    }

    /**
     * En estos vídeos la primera imagen no va en el segundo 0 sino, por ejemplo, en el 10, y el reproductor se
     * quedaría esperando en cada vuelta. Se restan esos segundos en cada trozo del MP4 (cajas moof → traf → tfdt).
     */
    internal fun fromZero(data: ByteArray) {
        val b = ByteBuffer.wrap(data)
        var first = -1L
        fun walk(from: Int, to: Int) {
            var at = from
            while (at + 8 <= to) {
                val size = b.getInt(at).toLong() and 0xFFFFFFFFL
                val end = if (size == 0L) to.toLong() else at + size
                if (size == 1L || end > to || end < at + 8) return
                when (String(data, at + 4, 4, Charsets.ISO_8859_1)) {
                    "moof", "traf" -> walk(at + 8, end.toInt())
                    "tfdt" -> {
                        val long = data[at + 8].toInt() == 1
                        val time = if (long) b.getLong(at + 12) else b.getInt(at + 12).toLong() and 0xFFFFFFFFL
                        if (first < 0) first = time
                        val moved = (time - first).coerceAtLeast(0)
                        if (long) b.putLong(at + 12, moved) else b.putInt(at + 12, moved.toInt())
                    }
                }
                at = end.toInt()
            }
        }
        walk(0, data.size)
    }

    private fun search(c: Context, artist: String, title: String, names: List<String>, big: Boolean): String? {
        val wanted = names.map(::plain); val seen = HashSet<String>()
        fun first(pages: List<String>) = pages.filter { seen.add(it.substringAfterLast('/')) }.take(3).firstNotNullOfOrNull { page ->
            remember(c, (if (big) "tallalbum:" else "album:") + page.substringAfterLast('/'), 30 * DAY) { video(page, big) }.ifEmpty { null }
        }
        // De una canción que salió antes sola, YouTube solo dice el single, y el vídeo suele estar en el disco
        return first(albums(c, artist).filter { plain(it.first) in wanted }.map { it.second }) ?: first(others(artist, title))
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
    private fun albums(c: Context, artist: String): List<Pair<String, String>> {
        val raw = remember(c, "artist:" + plain(artist), 7 * DAY) {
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
    private fun video(page: String, big: Boolean): String {
        val html = get(page); val tall = if (big) master(html, "Tall") else null
        val master = tall ?: master(html, "Square") ?: return ""
        val list = pick(get(master), if (big) 1080 else 800, tall != null) ?: return ""
        val base = master.toHttpUrl().resolve(list) ?: return ""
        // Es un solo archivo, partido en trozos: se lee entero, como un vídeo normal
        val file = mapUri.find(get(base.toString()))?.groupValues?.get(1) ?: return ""
        return base.resolve(file)?.toString()?.takeIf { it.startsWith("https://") }.orEmpty()
    }

    /** En los datos de la página, la lista del vídeo cuadrado (Square) o del alto (Tall). */
    internal fun master(html: String, shape: String) = Regex("\"motionDetail$shape\":.{0,1500}?\"video\":\"(https://[^\"]+\\.m3u8[^\"]*)\"").find(html)?.groupValues?.get(1)

    /** De las calidades de una lista HLS, la H.264 más grande sin pasar de [max] de ancho y, de esas, la que menos ocupa. [tall]: la alta. */
    internal fun pick(master: String, max: Int = 800, tall: Boolean = false): String? {
        val lines = master.lines()
        return lines.indices.mapNotNull { i ->
            val l = lines[i]
            if (!l.startsWith("#EXT-X-STREAM-INF:") || "avc1" !in l || "VIDEO-RANGE=PQ" in l) return@mapNotNull null
            val (w, h) = size.find(l)?.destructured?.let { (w, h) -> w.toInt() to h.toInt() } ?: return@mapNotNull null
            val rate = rate.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val uri = lines.getOrNull(i + 1)?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("#") } ?: return@mapNotNull null
            if ((if (tall) h > w else w == h) && w <= max) Triple((w + 5) / 10, rate, uri) else null // 1078 y 1080 son lo mismo
        }.maxWithOrNull(compareBy({ it.first }, { -it.second }))?.third
    }

    private const val PAGES = "https://music.apple.com/"
    private val guests = Regex("""\s*[(\[](feat|ft|with|con|part)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val mapUri = Regex("#EXT-X-MAP:URI=\"([^\"]+)\"")
    private val size = Regex("RESOLUTION=(\\d+)x(\\d+)")
    private val rate = Regex("AVERAGE-BANDWIDTH=(\\d+)")
    private val edition = Regex("\\s+-\\s+(single|ep)$", RegexOption.IGNORE_CASE)
    private val marks = Regex("\\p{M}+")

    internal fun plain(s: String) = Normalizer.normalize(s.replace(edition, "").lowercase(), Normalizer.Form.NFD).replace(marks, "").filter { it.isLetterOrDigit() }

    /** Lo guardado con ese nombre o, si no hay o es viejo, lo que dé [load] (los fallos no se guardan). */
    private fun remember(c: Context, key: String, maxAge: Long, load: () -> String): String {
        val p = prefs(c); val now = System.currentTimeMillis()
        p.getString(key, null)?.let { s -> JSONObject(s).let { if (now - it.getLong("t") < maxAge) return it.getString("v") } }
        val v = load()
        val edit = p.edit()
        // Que no crezca sin fin: fuera lo caducado
        if (p.all.size > 800) p.all.forEach { (k, s) -> if (runCatching { now - JSONObject(s.toString()).getLong("t") > 7 * DAY }.getOrDefault(true)) edit.remove(k) }
        edit.putString(key, JSONObject().put("t", now).put("v", v).toString()).apply()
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
