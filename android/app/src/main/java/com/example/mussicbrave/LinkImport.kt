package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Playlists y discos públicos de Deezer y Apple Music, por su enlace. Como con Spotify, de ellos solo se lee la
 * lista (título, artista y duración) y cada canción se busca en YouTube Music. El mismo archivo en el móvil y en el PC.
 */
object LinkImport {
    private val deezer = Regex("""deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(playlist|album)/(\d+)""", RegexOption.IGNORE_CASE)
    private val deezerShort = Regex("""https?://(?:link\.deezer\.com/s|deezer\.page\.link)/[A-Za-z0-9]+""", RegexOption.IGNORE_CASE)
    private val apple = Regex("""https?://(?:embed\.)?music\.apple\.com/([a-z]{2})/(playlist|album)/(?:[^/\s?]+/)?((?:pl\.)?[A-Za-z0-9.\-]+)""", RegexOption.IGNORE_CASE)
    private const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    private const val MOST = 5000

    fun isDeezer(text: String) = deezer.containsMatchIn(text) || deezerShort.containsMatchIn(text)
    fun isApple(text: String) = apple.containsMatchIn(text)
    fun isLink(text: String) = isDeezer(text) || isApple(text)

    /** Lo leído: su nombre, sus canciones y cuántas dice tener. */
    internal class Found(val name: String, val tracks: List<SpotifyImporter.SpotifyTrack>, val total: Int)

    suspend fun import(text: String, onProgress: (done: Int, total: Int, reading: Boolean) -> Unit): PlaylistImportResult = withContext(Dispatchers.IO) {
        onProgress(0, 0, true)
        val found = try { read(text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
            ?: return@withContext PlaylistImportResult.Failure(tr("No se ha podido leer la playlist (¿es privada?)"))
        if (found.tracks.isEmpty()) return@withContext PlaylistImportResult.Failure(tr("La playlist está vacía o es privada"))
        val r = SpotifyImporter.importTracks(found.name, found.tracks, onProgress)
        // Si no la dan entera, se dice
        if (r is PlaylistImportResult.Success && found.total > found.tracks.size)
            PlaylistImportResult.Success(r.title, r.songs, listOfNotNull(r.note, tr("solo se han podido leer {0} de {1}", found.tracks.size, found.total)).joinToString(" · "))
        else r
    }

    internal fun read(text: String): Found? {
        apple.find(text)?.let { return readApple(it.value) }
        val link = deezer.find(text) ?: deezerShort.find(text)?.let { deezer.find(landing(it.value)) } ?: return null
        return readDeezer(link.groupValues[1].lowercase(), link.groupValues[2])
    }

    private fun readDeezer(kind: String, id: String): Found? {
        val base = "https://api.deezer.com/$kind/$id"
        val head = JSONObject(get(base))
        if (head.has("error")) return null
        val all = ArrayList<SpotifyImporter.SpotifyTrack>()
        val total = head.optInt("nb_tracks")
        while (all.size < minOf(total, MOST)) {
            val page = JSONObject(get("$base/tracks?index=${all.size}&limit=100")).optJSONArray("data") ?: break
            if (page.length() == 0) break
            for (i in 0 until page.length()) page.getJSONObject(i).let { all += SpotifyImporter.SpotifyTrack(it.optString("title"), it.optJSONObject("artist")?.optString("name").orEmpty(), it.optInt("duration")) }
        }
        return Found(head.optString("title").ifBlank { "Deezer" }, all.filter { it.title.isNotBlank() }, total)
    }

    private fun readApple(link: String): Found? = parseApple(get(link.replace("://embed.", "://")))

    /** Las canciones van dentro de la propia página, en un bloque de datos. */
    internal fun parseApple(html: String): Found? {
        val at = Regex("""<script[^>]*id="?serialized-server-data"?[^>]*>""").find(html) ?: return null
        val raw = html.substring(at.range.last + 1, html.indexOf("</script>", at.range.last).takeIf { it > 0 } ?: return null).trim()
        val pages = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("data") ?: return null
        val sections = pages.optJSONObject(0)?.optJSONObject("data")?.optJSONArray("sections") ?: return null
        var name = ""; var by = ""; var total = 0
        val tracks = ArrayList<SpotifyImporter.SpotifyTrack>()
        for (i in 0 until sections.length()) {
            val s = sections.optJSONObject(i) ?: continue; val items = s.optJSONArray("items") ?: continue
            when (s.optString("itemKind")) {
                "containerDetailHeaderLockup" -> items.optJSONObject(0)?.let { h ->
                    name = h.optString("title"); total = h.optInt("trackCount")
                    by = h.optJSONArray("subtitleLinks")?.optJSONObject(0)?.optString("title").orEmpty()
                }
                "trackLockup" -> for (n in 0 until items.length()) items.optJSONObject(n)?.let { t ->
                    val artist = if (t.isNull("artistName")) "" else t.optString("artistName")
                    if (!t.isNull("title")) tracks += SpotifyImporter.SpotifyTrack(t.optString("title"), artist.ifBlank { by }, ((t.optLong("duration") + 500) / 1000).toInt())
                }
            }
        }
        return Found(name.ifBlank { "Apple Music" }, tracks, total)
    }

    // ------------------------------------------------------------------ Una sola canción

    private val video = Regex("""(?:youtube\.com/(?:watch\?(?:[^\s#]*&)?v=|shorts/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
    private val deezerSong = Regex("""deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?track/(\d+)""", RegexOption.IGNORE_CASE)
    private val appleSong = Regex("""music\.apple\.com/([a-z]{2})/(?:song/(?:[^/\s?]+/)?|album/[^\s?]+\?(?:[^\s#]*&)?i=)(\d+)""", RegexOption.IGNORE_CASE)

    /** ¿Puede ser el enlace de una canción? De los cortos de Deezer no se sabe hasta seguirlos. */
    fun maybeSong(text: String) = SongLink.parse(text) != null || video.containsMatchIn(text) || deezerSong.containsMatchIn(text) ||
        deezerShort.containsMatchIn(text) || appleSong.containsMatchIn(text) || SpotifyImporter.oneTrack(text) != null

    /**
     * La canción de un enlace de YouTube, Spotify, Deezer, Apple Music o AgommMusic, lista para sonar.
     * null: no es de una canción, o no se ha encontrado.
     */
    suspend fun song(text: String, byId: suspend (String) -> Song?): Song? = withContext(Dispatchers.IO) {
        try {
            (SongLink.parse(text) ?: video.find(text)?.groupValues?.get(1))?.let { return@withContext byId(it) }
            SpotifyImporter.oneTrack(text)?.let { return@withContext SpotifyImporter.findOne(it) }
            appleSong.find(text)?.let { m ->
                val r = JSONObject(get("https://itunes.apple.com/lookup?id=${m.groupValues[2]}&country=${m.groupValues[1]}")).optJSONArray("results")?.optJSONObject(0) ?: return@withContext null
                return@withContext SpotifyImporter.findOne(SpotifyImporter.SpotifyTrack(r.optString("trackName"), r.optString("artistName"), (r.optLong("trackTimeMillis") / 1000).toInt()))
            }
            val id = (deezerSong.find(text) ?: deezerShort.find(text)?.let { deezerSong.find(landing(it.value)) })?.groupValues?.get(1) ?: return@withContext null
            val o = JSONObject(get("https://api.deezer.com/track/$id"))
            if (o.has("error")) null else SpotifyImporter.findOne(SpotifyImporter.SpotifyTrack(o.optString("title"), o.optJSONObject("artist")?.optString("name").orEmpty(), o.optInt("duration")))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000; readTimeout = 20_000
        setRequestProperty("User-Agent", AGENT); setRequestProperty("Accept-Language", "es-ES,es;q=0.9")
    }

    private fun get(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().decodeToString() }
        } finally { c.disconnect() }
    }

    /** A dónde lleva un enlace corto. */
    private fun landing(url: String): String {
        var at = url
        repeat(5) {
            val c = open(at).apply { instanceFollowRedirects = false }
            val next = try { if (c.responseCode in 300..399) c.getHeaderField("Location") else null } finally { c.disconnect() }
            at = next?.let { URL(URL(at), it).toString() } ?: return at
            if (deezer.containsMatchIn(at) || deezerSong.containsMatchIn(at)) return at
        }
        return at
    }
}
