package com.example.mussicbrave

import com.example.mussicbrave.playback.NewPipeDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.soundcloud.SoundcloudParsingHelper
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * SoundCloud: remixes, maquetas y artistas que no están en YouTube, y de respaldo cuando YouTube falla (ver [Spare]).
 * Solo lo que SoundCloud deja oír entero y sin proteger: lo demás no se enseña.
 */
object SoundCloud {
    private const val PREFIX = "soundcloud-"
    private const val API = "https://api-v2.soundcloud.com"
    /** Las de menos de este tiempo suelen ser muestras de 30 segundos. */
    private const val MIN = 45

    /** [by]: quién la publica, si no es quien la ha subido. */
    class Track internal constructor(val song: Song, val seconds: Int, val plays: Long, val by: String, val link: String, internal val streams: List<Stream>, internal val key: String)
    internal class Stream(val url: String, val mime: String, val whole: Boolean, val light: Boolean)

    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val known = ConcurrentHashMap<String, Track>()
    private val twins = ConcurrentHashMap<String, String>()

    fun isOne(id: String?) = id != null && id.startsWith(PREFIX)

    /** null: no se ha podido buscar. */
    suspend fun search(query: String, limit: Int = 20): List<Track>? = withContext(Dispatchers.IO) { runCatching { find(query, limit) }.getOrNull() }

    /** Bloqueante, como todo lo que sigue. */
    fun find(query: String, limit: Int = 20): List<Track> =
        api("/search/tracks", "q" to query, "limit" to "$limit").optJSONArray("collection").objects().mapNotNull(::track).distinctBy { it.song.id }

    fun track(id: String): Track = known[id] ?: api("/tracks/" + id.removePrefix(PREFIX)).let(::track) ?: throw IOException("SoundCloud no deja oír $id")

    /** La página de la canción, para compartirla. */
    fun link(id: String): String = known[id]?.link ?: "https://w.soundcloud.com/player/?url=https%3A//api.soundcloud.com/tracks/" + id.removePrefix(PREFIX)

    /** La canción de YouTube Music que más se le parece: con ella se hace su radio. */
    suspend fun twin(id: String, search: suspend (String) -> List<Song>): String? {
        twins[id]?.let { return it }
        val t = withContext(Dispatchers.IO) { runCatching { track(id) }.getOrNull() } ?: return null
        return (search(t.song.title + " " + t.song.artist).firstOrNull() ?: search(t.song.artist).firstOrNull())?.id?.also { twins[id] = it }
    }

    /** Guarda en [out] el audio entero de [t]. */
    fun save(t: Track, out: File) {
        // Las sesiones largas, en la versión ligera: se baja entera antes de sonar
        val s = t.streams.takeIf { t.seconds > 20 * 60 }?.firstOrNull { it.light } ?: t.streams.first()
        val url = JSONObject(text(s.url.toHttpUrl().newBuilder().addQueryParameter("client_id", clientId()).apply { if (t.key.isNotEmpty()) addQueryParameter("track_authorization", t.key) }.build().toString())).getString("url")
        val tmp = File(out.path + ".part")
        tmp.outputStream().use { o -> if (s.whole) read(url) { it.copyTo(o) } else join(url, s.mime.startsWith("audio/mp4"), o, File(out.path + ".body")) }
        if (tmp.length() < 10_000) { tmp.delete(); throw IOException("audio vacío") }
        out.delete()
        if (!tmp.renameTo(out)) throw IOException("no se pudo guardar")
    }

    // ------------------------------------------------------------------ Audio

    /**
     * Junta los trozos de una lista HLS. Los MP4 quedan como un solo archivo con su índice, igual que los de YouTube: así se puede saltar.
     * Se van guardando según llegan ([body]: mientras tanto): una sesión de dos horas no cabe en la memoria.
     */
    private fun join(list: String, mp4: Boolean, out: java.io.OutputStream, body: File) {
        val base = list.toHttpUrl(); val lines = text(list).lines()
        if (lines.any { it.startsWith("#EXT-X-KEY") && "METHOD=NONE" !in it }) throw IOException("protegida")
        val urls = lines.filter { it.isNotBlank() && !it.startsWith("#") }.map { base.resolve(it)!!.toString() }
        if (urls.isEmpty()) throw IOException("sin trozos")
        val pool = Executors.newFixedThreadPool(12); val coming = java.util.ArrayDeque<java.util.concurrent.Future<ByteArray>>(); var asked = 0
        fun next(): ByteArray? {
            while (coming.size < 16 && asked < urls.size) { val u = urls[asked++]; coming += pool.submit(Callable { runCatching { bytes(u) }.getOrElse { bytes(u) } }) }
            return coming.poll()?.get()
        }
        try {
            if (!mp4) { while (true) out.write(next() ?: return) }
            val head = lines.firstOrNull { it.startsWith("#EXT-X-MAP") }?.let { Regex("URI=\"([^\"]+)\"").find(it)?.groupValues?.get(1) } ?: throw IOException("sin cabecera")
            val media = ArrayList<Pair<Int, Long>>() // lo que pesa y lo que dura cada trozo
            var scale = 0
            body.outputStream().buffered().use { o ->
                while (true) {
                    val p = next() ?: break
                    var length = 0L; var kept = 0
                    boxes(p) { type, from, size ->
                        if (type == "sidx") ByteBuffer.wrap(p, from, size).slice().let { b ->
                            val long = b.get(8).toInt() == 1
                            scale = b.getInt(16)
                            val at = if (long) 36 else 28 // dónde está cuántos trozos trae
                            repeat(b.getShort(at + 2).toInt()) { length += b.getInt(at + 4 + it * 12 + 4) }
                        } else if (type != "styp") { o.write(p, from, size); kept += size }
                    }
                    media += kept to length
                }
            }
            if (scale == 0 || media.any { it.second <= 0 }) throw IOException("trozos raros")
            out.write(bytes(base.resolve(head)!!.toString()))
            val index = ByteBuffer.allocate(32 + 12 * media.size)
            index.putInt(index.capacity()).put("sidx".toByteArray()).putInt(0).putInt(1).putInt(scale).putInt(0).putInt(0).putShort(0).putShort(media.size.toShort())
            media.forEach { (size, length) -> index.putInt(size).putInt(length.toInt()).putInt(0x90000000.toInt()) }
            out.write(index.array())
            body.inputStream().use { it.copyTo(out) }
        } catch (e: ExecutionException) { throw e.cause as? IOException ?: IOException(e.cause) } finally { pool.shutdownNow(); body.delete() }
    }

    private fun boxes(b: ByteArray, each: (type: String, from: Int, size: Int) -> Unit) {
        var i = 0
        while (i + 8 <= b.size) {
            val size = ByteBuffer.wrap(b, i, 4).int
            if (size < 8 || i + size > b.size) throw IOException("trozo cortado")
            each(String(b, i + 4, 4, Charsets.ISO_8859_1), i, size)
            i += size
        }
    }

    // ------------------------------------------------------------------ Red

    private fun track(o: JSONObject): Track? {
        val seconds = (o.optLong("duration") / 1000).toInt()
        if (o.optString("policy") in setOf("SNIP", "BLOCK") || seconds < MIN) return null
        val streams = o.optJSONObject("media")?.optJSONArray("transcodings").objects().filter { !it.optBoolean("snipped") }.mapNotNull { t ->
            val f = t.optJSONObject("format") ?: return@mapNotNull null
            val mime = f.optString("mime_type"); val light = "96k" in t.optString("preset")
            when (f.optString("protocol")) { // los «encrypted» están protegidos: se dejan
                "hls" -> if (mime.startsWith("audio/mp4") || mime.startsWith("audio/mpeg")) Stream(t.optString("url"), mime, false, light) else null
                "progressive" -> Stream(t.optString("url"), mime, true, light)
                else -> null
            }
        }.sortedBy { if (it.mime.startsWith("audio/mp4")) 0 else if (it.whole) 1 else 2 }
        if (streams.isEmpty()) return null
        val user = o.optJSONObject("user")
        val cover = o.optString("artwork_url").ifNull() ?: user?.optString("avatar_url").ifNull().orEmpty()
        val song = Song(PREFIX + o.optLong("id"), o.optString("title").trim().take(300), user?.optString("username").orEmpty().trim().ifEmpty { "SoundCloud" }.take(300), cover.replace("-large.", "-t500x500."))
        return Track(song, seconds, o.optLong("playback_count"), o.optJSONObject("publisher_metadata")?.optString("artist").ifNull().orEmpty(), o.optString("permalink_url"), streams, o.optString("track_authorization")).also {
            if (known.size > 500) known.clear()
            known[song.id] = it
        }
    }

    private fun String?.ifNull(): String? = this?.takeIf { it.isNotBlank() && it != "null" }

    private fun clientId(): String {
        if (NewPipe.getDownloader() == null) NewPipe.init(NewPipeDownloader.instance)
        return try { SoundcloudParsingHelper.clientId() } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException(e) }
    }

    private fun api(path: String, vararg params: Pair<String, String>): JSONObject =
        JSONObject(text((API + path).toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.addQueryParameter("client_id", clientId()).build().toString()))

    private fun text(url: String) = String(bytes(url), Charsets.UTF_8)
    private fun bytes(url: String): ByteArray = read(url) { it.readBytes() }
    private fun <T> read(url: String, use: (java.io.InputStream) -> T): T = client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)").build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("SoundCloud: HTTP ${r.code}")
        use(r.body!!.byteStream())
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

/** Cuando YouTube no da una canción: la misma en otro sitio. Si no hay ninguna que sea claramente la misma, nada. */
object Spare {
    /** Otros vídeos de YouTube con la misma canción, y lo que dura (0 si no se sabe). */
    class Same(val ids: List<String>, val seconds: Int)

    /** Sin internet no hay nada que buscar en otro lado. */
    fun offline(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any { it is java.net.UnknownHostException || it is java.net.ConnectException || it is java.net.NoRouteToHostException || it is java.net.SocketTimeoutException }

    suspend fun onYouTube(song: Song, search: suspend (String) -> List<Pair<Song, Int>>): Same {
        val same = search(primaryArtist(song.artist) + " " + song.title).filter { LibraryCleaner.key(it.first) == LibraryCleaner.key(song) }
        return Same(same.map { it.first.id }.filter { it != song.id }.distinct().take(2), same.firstOrNull { it.second > 0 }?.second ?: 0)
    }

    fun onSoundCloud(song: Song, seconds: Int): SoundCloud.Track? = best(song, seconds, SoundCloud.find(primaryArtist(song.artist) + " " + song.title))

    private val changes = Regex("""\b(8d|16d|remix|rmx|edit|mashup|bootleg|slowed|sped|speed ?up|nightcore|reverb|reverbed|bass ?boost(ed)?|karaoke|instrumental|acapella|a cappella|cover|versi[oó]n|live|en vivo|directo|ac[uú]stic[ao]|acoustic|loop|1 hour|preview|snippet|tutorial|type beat)\b""", RegexOption.IGNORE_CASE)

    /** Está tocada: a cámara lenta, en directo, para cantar encima… y la que se busca no lo dice. */
    private fun altered(title: String, wanted: String): Boolean = changes.findAll(title).any { !wanted.contains(it.value, true) }

    /** La de [found] que es [song]: mismo título (un remix o un directo es otra), mismo artista y casi lo mismo de larga. */
    internal fun best(song: Song, seconds: Int, found: List<SoundCloud.Track>): SoundCloud.Track? {
        val (who, title) = LibraryCleaner.key(song).split("|", limit = 2)
        if (who.isEmpty() || title.isEmpty()) return null
        val artist = primaryArtist(song.artist)
        return found.filter { t ->
            val halves = t.song.title.split(" - ", " – ", limit = 2)
            val names = listOf(t.song.title) + if (halves.size == 2 && SongList.plain(halves[1]).filter(Char::isLetterOrDigit) == who) listOf(halves[0]) else emptyList()
            val signed = listOf(t.by, t.song.artist, t.song.title).any { who in LibraryCleaner.key(Song("", it, "", "")).substringAfter('|') }
            signed && !altered(t.song.title, song.title) && names.any { LibraryCleaner.key(Song("", it, artist, "")).substringAfter('|') == title } && if (seconds > 0) kotlin.math.abs(t.seconds - seconds) <= maxOf(6, seconds / 25) else t.seconds in 60..900
        }.maxByOrNull { it.plays }
    }
}
