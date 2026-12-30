package com.example.mussicbrave

import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class ArtistSummary(
    val channelId: String,
    val name: String,
    val avatarUrl: String?,
    val subtitle: String,
    val topSongs: List<Song>
)

data class AlbumInfo(
    val playlistId: String,
    val title: String,
    val thumbnailUrl: String?,
    val subtitle: String
)

data class ArtistPage(
    val channelId: String,
    val name: String,
    val avatarUrl: String?,
    val subscribers: String,
    val latest: List<Song>,
    val albums: List<AlbumInfo>,
    val playlists: List<AlbumInfo>
)

data class SearchResult(
    val artist: ArtistSummary?,
    val songs: List<Song>,
    val playlists: List<AlbumInfo> = emptyList()
)

/** Resultado de búsqueda con datos extra para comparar (usado al importar de Spotify). */
data class SearchCandidate(val song: Song, val rawTitle: String, val durationSec: Int)

sealed class PlaylistImportResult {
    data class Success(val title: String, val songs: List<Song>, val note: String? = null) : PlaylistImportResult()
    data class Failure(val message: String) : PlaylistImportResult()
}

/**
 * Acceso a YouTube leyendo el `ytInitialData` que viene incrustado en las páginas web.
 * Se usa para buscar, ver perfiles de artista, discos/playlists y la "radio" de una canción.
 */
object YouTubeRepository {

    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
    private val dataRegex = Regex("var ytInitialData = (\\{.*?\\});</script>")

    private val radioCache = ConcurrentHashMap<String, List<Song>>()
    private val playlistCache = ConcurrentHashMap<String, List<Song>>()
    private val artistCache = ConcurrentHashMap<String, ArtistPage>()

    // ------------------------------------------------------------------ API pública

    /** Búsqueda completa: posible artista + canciones. */
    suspend fun search(query: String): SearchResult = withContext(Dispatchers.IO) {
        val data = fetchInitialData("https://www.youtube.com/results?search_query=${encode(query)}")
            ?: return@withContext SearchResult(null, emptyList())
        val primary = data.optJSONObject("contents")
            ?.optJSONObject("twoColumnSearchResultsRenderer")
            ?.optJSONObject("primaryContents") ?: data

        val artist = findAll(primary, "officialCardViewModel").firstOrNull()?.let(::parseOfficialCard)
            ?: findAll(primary, "channelRenderer").firstOrNull()?.let(::parseChannelRenderer)
        val songs = findAll(primary, "videoRenderer").mapNotNull(::parseVideoRenderer).distinctBy { it.id }
        // Playlists de los resultados (sin los "Mix" automáticos, que dependen de un vídeo concreto)
        val playlists = findAll(primary, "lockupViewModel").mapNotNull { l ->
            if (l.optString("contentType") != "LOCKUP_CONTENT_TYPE_PLAYLIST") return@mapNotNull null
            val id = l.optString("contentId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (id.startsWith("RD") && !id.startsWith("RDCLAK")) return@mapNotNull null
            AlbumInfo(
                playlistId = id,
                title = lockupTitle(l),
                thumbnailUrl = l.optJSONObject("contentImage")?.let { findAll(it, "image").firstOrNull() }
                    ?.let(::firstImageSource)?.let(::normalizeThumbnail),
                subtitle = metadataTexts(l).firstOrNull().orEmpty().ifBlank { "Playlist" }
            )
        }.distinctBy { it.playlistId }
        SearchResult(artist, songs, playlists)
    }

    /** Solo canciones (filtro de vídeos de YouTube). Se usa para los mixes por género. */
    suspend fun searchSongs(query: String): List<Song> = withContext(Dispatchers.IO) {
        val data = fetchInitialData("https://www.youtube.com/results?search_query=${encode(query)}&sp=EgIQAQ%253D%253D")
            ?: return@withContext emptyList()
        findAll(data, "videoRenderer").mapNotNull(::parseVideoRenderer).distinctBy { it.id }
    }

    /** Sugerencias de búsqueda mientras se escribe (las mismas que muestra YouTube). */
    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val connection = URL(
                "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=es&q=${encode(query)}"
            ).openConnection() as HttpURLConnection
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val list = JSONArray(body).optJSONArray(1) ?: return@withContext emptyList()
            (0 until list.length()).mapNotNull { list.optString(it).takeIf { s -> s.isNotBlank() } }.take(8)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Como [searchSongs] pero con el título original y la duración de cada vídeo. */
    suspend fun searchCandidates(query: String): List<SearchCandidate> = withContext(Dispatchers.IO) {
        val data = fetchInitialData("https://www.youtube.com/results?search_query=${encode(query)}&sp=EgIQAQ%253D%253D")
            ?: return@withContext emptyList()
        findAll(data, "videoRenderer").mapNotNull { video ->
            val song = parseVideoRenderer(video) ?: return@mapNotNull null
            SearchCandidate(
                song = song,
                rawTitle = video.optJSONObject("title")?.let(::text).orEmpty(),
                durationSec = parseDuration(video.optJSONObject("lengthText")?.let(::text).orEmpty())
            )
        }.distinctBy { it.song.id }.take(8)
    }

    /** "3:32" o "1:02:03" -> segundos */
    private fun parseDuration(text: String): Int =
        text.split(":").mapNotNull { it.trim().toIntOrNull() }.fold(0) { acc, part -> acc * 60 + part }

    /** Canal automático de YouTube ("Farruko - Tema"; en YouTube Music es el canal del artista). */
    private val topicSuffix = Regex("""\s+[-–]\s+(Tema|Topic|Thème|Thema|Tópico|Argomento)$""", RegexOption.IGNORE_CASE)
    /** Perfil de artista: últimos vídeos, discografía y playlists del canal. */
    suspend fun artist(channelId: String): ArtistPage? {
        val page = artistPageOf(channelId) ?: return null
        // Canal automático "Farruko - Tema": se enseña solo el nombre del artista
        return if (page.name.contains(topicSuffix)) page.copy(name = page.name.replace(topicSuffix, "").trim()) else page
    }

    private suspend fun artistPageOf(channelId: String): ArtistPage? = withContext(Dispatchers.IO) {
        artistCache[channelId]?.let { return@withContext it }
        val base = "https://www.youtube.com/channel/$channelId"
        val (videos, releases, playlists) = coroutineScope {
            val v = async { fetchInitialData("$base/videos") }
            val r = async { fetchInitialData("$base/releases") }
            val p = async { fetchInitialData("$base/playlists") }
            Triple(v.await(), r.await(), p.await())
        }
        val headerSource = videos ?: releases ?: playlists ?: return@withContext null
        val header = findAll(headerSource, "pageHeaderViewModel").firstOrNull()
        val metadata = findAll(headerSource, "channelMetadataRenderer").firstOrNull()

        val name = header?.optJSONObject("title")?.optJSONObject("dynamicTextViewModel")
            ?.optJSONObject("text")?.optString("content")?.takeIf { it.isNotBlank() }
            ?: metadata?.optString("title").orEmpty()
        val avatar = header?.let { findAll(it, "avatarViewModel").firstOrNull() }?.let(::lastImageSource)
            ?: metadata?.optJSONObject("avatar")?.let(::lastThumbnail)
        val subscribers = header?.let { metadataTexts(it) }?.firstOrNull { it.contains("suscript", true) || it.contains("subscri", true) }
            .orEmpty()

        val latest = videos?.let { data ->
            findAll(data, "lockupViewModel").mapNotNull { parseLockupVideo(it, name) }.distinctBy { it.id }
        }.orEmpty()

        val albums = releases?.let(::parseReleases).orEmpty().distinctBy { it.playlistId }

        val channelPlaylists = playlists?.let { data ->
            findAll(data, "lockupViewModel").mapNotNull { l ->
                if (l.optString("contentType") != "LOCKUP_CONTENT_TYPE_PLAYLIST") return@mapNotNull null
                val id = l.optString("contentId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                AlbumInfo(
                    playlistId = id,
                    title = lockupTitle(l),
                    thumbnailUrl = l.optJSONObject("contentImage")?.let { findAll(it, "image").firstOrNull() }
                        ?.let(::firstImageSource)?.let(::normalizeThumbnail),
                    subtitle = "Playlist"
                )
            }
        }.orEmpty().distinctBy { it.playlistId }

        ArtistPage(channelId, name, avatar?.let(::upscaleAvatar), subscribers, latest, albums, channelPlaylists)
            .also { artistCache[channelId] = it }
    }

    private fun parseReleases(data: JSONObject): List<AlbumInfo> =
        findAll(data, "playlistRenderer").mapNotNull { p ->
            val id = p.optString("playlistId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val count = p.optJSONObject("videoCountText")?.let(::text)
                ?: p.optString("videoCount").takeIf { it.isNotBlank() }?.let { tr("{0} vídeos", it) }
            AlbumInfo(
                playlistId = id,
                title = p.optJSONObject("title")?.let(::text).orEmpty(),
                thumbnailUrl = p.optJSONArray("thumbnails")?.optJSONObject(0)
                    ?.let(::lastThumbnail)?.let(::normalizeThumbnail),
                subtitle = count?.replace("vídeos", tr("canciones"))?.replace("vídeo", tr("canción")) ?: tr("Álbum")
            )
        } + findAll(data, "lockupViewModel").mapNotNull { l ->
            // Los canales "Artista - Tema" traen sus discos como ALBUM, no como PLAYLIST
            if (l.optString("contentType") !in setOf("LOCKUP_CONTENT_TYPE_PLAYLIST", "LOCKUP_CONTENT_TYPE_ALBUM")) return@mapNotNull null
            val id = l.optString("contentId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            AlbumInfo(
                playlistId = id,
                title = lockupTitle(l),
                thumbnailUrl = l.optJSONObject("contentImage")?.let { findAll(it, "image").firstOrNull() }
                    ?.let(::firstImageSource)?.let(::normalizeThumbnail),
                subtitle = tr("Álbum")
            )
        }

    private val allSongsCache = ConcurrentHashMap<String, List<Song>>()

    /** Toda la discografía del artista (discos y sencillos), siguiendo todas las páginas. */
    private val releasesCache = ConcurrentHashMap<String, List<AlbumInfo>>()

    suspend fun artistReleases(channelId: String): List<AlbumInfo> = withContext(Dispatchers.IO) {
        releasesCache[channelId]?.let { return@withContext it }
        val html = fetchHtml("https://www.youtube.com/channel/$channelId/releases") ?: return@withContext emptyList()
        val data = parseInitialData(html) ?: return@withContext emptyList()
        val clientVersion = clientVersionOf(html)
        val releases = LinkedHashMap<String, AlbumInfo>()
        parseReleases(data).forEach { releases.putIfAbsent(it.playlistId, it) }
        var token = nextContinuationToken(data)
        var pages = 0
        while (token != null && pages < 15) {
            val page = fetchContinuation(token, clientVersion) ?: break
            val before = releases.size
            parseReleases(page).forEach { releases.putIfAbsent(it.playlistId, it) }
            if (releases.size == before) break
            token = nextContinuationToken(page)
            pages++
        }
        releases.values.toList().also { if (it.isNotEmpty()) releasesCache[channelId] = it }
    }

    /**
     * Todas las canciones del artista: las de todos sus discos y sencillos (del más nuevo al más antiguo,
     * sin repetir la misma canción del sencillo y del disco). Si no tiene discografía publicada,
     * se usan todos los vídeos de su canal. [onProgress] recibe la lista parcial mientras se carga.
     */
    suspend fun artistAllSongs(
        channelId: String,
        onProgress: (songs: List<Song>, done: Int, total: Int) -> Unit = { _, _, _ -> }
    ): List<Song> {
        allSongsCache[channelId]?.let { return it }
        val releases = artistReleases(channelId)
        val result = if (releases.isEmpty()) {
            playlistSongs("UU" + channelId.removePrefix("UC"))
        } else {
            val perAlbum = arrayOfNulls<List<Song>>(releases.size)
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            val limiter = kotlinx.coroutines.sync.Semaphore(6)
            kotlinx.coroutines.coroutineScope {
                releases.forEachIndexed { index, album ->
                    launch {
                        val songs = limiter.withPermit { playlistSongs(album.playlistId) }
                        synchronized(perAlbum) {
                            perAlbum[index] = songs
                            onProgress(mergeUnique(perAlbum.filterNotNull()), done.incrementAndGet(), releases.size)
                        }
                    }
                }
            }
            mergeUnique(perAlbum.filterNotNull())
        }
        if (result.isNotEmpty()) allSongsCache[channelId] = result
        return result
    }

    /** Une las canciones quitando repetidas (mismo vídeo o mismo título). */
    private fun mergeUnique(lists: List<List<Song>>): List<Song> {
        val seenIds = HashSet<String>()
        val seenTitles = HashSet<String>()
        return lists.flatten().filter { song ->
            val title = song.title.lowercase().filter { it.isLetterOrDigit() }
            seenIds.add(song.id) && (title.isBlank() || seenTitles.add(title))
        }
    }

    private fun clientVersionOf(html: String) =
        Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"").find(html)?.groupValues?.get(1) ?: "2.20250101.00.00"

    private fun nextContinuationToken(node: JSONObject) = findAll(node, "continuationCommand")
        .firstNotNullOfOrNull { it.optString("token").takeIf { t -> t.isNotBlank() } }

    /** Canciones de una playlist o disco de YouTube (completa, siguiendo todas las páginas). */
    /** Las canciones de un disco, venga con su nombre en YouTube Music o con el de su lista en YouTube. */
    suspend fun discSongs(id: String): List<Song> = if (id.startsWith("MPRE")) com.example.mussicbrave.recommend.YouTubeMusic.albumTracks(id).map { it.song } else playlistSongs(id)

    suspend fun playlistSongs(playlistId: String): List<Song> {
        playlistCache[playlistId]?.let { return it }
        val result = importPlaylist("https://www.youtube.com/playlist?list=$playlistId") as? PlaylistImportResult.Success ?: return emptyList()
        playlistCache[playlistId] = result.songs
        return result.songs
    }

    /**
     * Canciones a partir de sus IDs (para abrir playlists compartidas). YouTube convierte
     * "watch_videos?video_ids=a,b,c" en una playlist temporal con sus títulos (de 25 en 25; con
     * tandas grandes YouTube a veces devuelve solo una parte). Las que falten se piden una a una
     * a oEmbed (respuesta mínima, ~1 KB), así salen siempre todas.
     */
    suspend fun songsForIds(ids: List<String>): List<Song> = withContext(Dispatchers.IO) {
        val found = java.util.concurrent.ConcurrentHashMap<String, Song>()
        coroutineScope {
            ids.distinct().chunked(25).map { chunk ->
                async {
                    val data = fetchInitialData("https://www.youtube.com/watch_videos?video_ids=${chunk.joinToString(",")}")
                        ?: return@async emptyList<Song>()
                    findAll(data, "playlistPanelVideoRenderer").mapNotNull { v ->
                        val id = v.optString("videoId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        cleanSong(
                            id,
                            v.optJSONObject("title")?.let(::text).orEmpty(),
                            (v.optJSONObject("longBylineText") ?: v.optJSONObject("shortBylineText"))?.let(::text).orEmpty()
                        )
                    }
                }
            }.awaitAll().flatten().forEach { found.putIfAbsent(it.id, it) }
        }
        // Las que no vinieron: una a una, como mucho 8 a la vez
        val missing = ids.distinct().filter { !found.containsKey(it) }
        if (missing.isNotEmpty()) {
            val limiter = kotlinx.coroutines.sync.Semaphore(8)
            coroutineScope {
                missing.map { id ->
                    async { limiter.withPermit { oembedSong(id)?.let { found.putIfAbsent(id, it) } } }
                }.awaitAll()
            }
        }
        ids.mapNotNull { found[it] } // en el orden original de la playlist
    }

    /** Título y canal de un vídeo con la API pública oEmbed de YouTube (muy ligera). */
    private fun oembedSong(id: String): Song? = try {
        val connection = URL("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$id&format=json")
            .openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        if (connection.responseCode != 200) null else {
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            cleanSong(id, json.optString("title"), json.optString("author_name"))
        }
    } catch (e: Exception) {
        null
    }

    /** "Radio" de una canción: el Mix automático de YouTube con canciones parecidas. */
    suspend fun radio(videoId: String): List<Song> = withContext(Dispatchers.IO) {
        radioCache[videoId]?.let { return@withContext it }
        val data = fetchInitialData("https://www.youtube.com/watch?v=${encode(videoId)}&list=RD${encode(videoId)}")
            ?: return@withContext emptyList()
        findAll(data, "playlistPanelVideoRenderer").mapNotNull { v ->
            val id = v.optString("videoId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            cleanSong(
                id,
                v.optJSONObject("title")?.let(::text).orEmpty(),
                (v.optJSONObject("longBylineText") ?: v.optJSONObject("shortBylineText"))?.let(::text).orEmpty()
            )
        }.filter { it.id != videoId }.distinctBy { it.id }
            .also { if (it.isNotEmpty()) radioCache[videoId] = it }
    }

    // ------------------------------------------------------------------ Importar playlists

    /**
     * Saca el ID de playlist de un enlace público de YouTube o YouTube Music, por ejemplo:
     * youtube.com/playlist?list=PL…, youtube.com/watch?v=…&list=PL…, music.youtube.com/playlist?list=OLAK…,
     * youtu.be/…?list=PL…  También acepta el ID pegado directamente.
     */
    fun extractPlaylistId(link: String): String? {
        val text = link.trim()
        Regex("[?&]list=([A-Za-z0-9_-]+)").find(text)?.let { return it.groupValues[1].removePrefix("VL") }
        // ID pegado tal cual (PL…, OLAK5uy_…, UU…, FL…)
        if (Regex("^(PL|OLAK5uy_|UU|FL|LL|RD)[A-Za-z0-9_-]{8,}$").matches(text)) return text
        return null
    }

    private fun extractVideoId(link: String): String? =
        Regex("(?:[?&]v=|youtu\\.be/|/shorts/)([A-Za-z0-9_-]{11})").find(link)?.groupValues?.get(1)

    /** Descarga una playlist pública completa (siguiendo las páginas) para guardarla en la biblioteca. */
    suspend fun importPlaylist(
        link: String,
        onProgress: (Int) -> Unit = {}
    ): PlaylistImportResult = withContext(Dispatchers.IO) {
        val playlistId = extractPlaylistId(link)
            ?: return@withContext PlaylistImportResult.Failure(tr("Ese enlace no parece de una playlist de YouTube"))

        // Los "Mix" automáticos (RD…) no tienen página de playlist: se leen desde la página del vídeo
        if (playlistId.startsWith("RD")) {
            val videoId = extractVideoId(link) ?: playlistId.removePrefix("RDMM").removePrefix("RD").takeIf { it.length == 11 }
                ?: return@withContext PlaylistImportResult.Failure(tr("No se pueden importar los Mix de YouTube sin la canción de origen"))
            val data = fetchInitialData("https://www.youtube.com/watch?v=${encode(videoId)}&list=${encode(playlistId)}")
                ?: return@withContext PlaylistImportResult.Failure(tr("No se ha podido conectar con YouTube"))
            val songs = findAll(data, "playlistPanelVideoRenderer").mapNotNull { v ->
                val id = v.optString("videoId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                cleanSong(
                    id,
                    v.optJSONObject("title")?.let(::text).orEmpty(),
                    (v.optJSONObject("longBylineText") ?: v.optJSONObject("shortBylineText"))?.let(::text).orEmpty()
                )
            }.distinctBy { it.id }
            val title = findAll(data, "playlist").firstNotNullOfOrNull { it.optString("title").takeIf { t -> t.isNotBlank() } } ?: tr("Mix de YouTube")
            return@withContext if (songs.isEmpty()) PlaylistImportResult.Failure(tr("Ese Mix está vacío o no está disponible"))
            else PlaylistImportResult.Success(title, songs)
        }

        val html = fetchHtml("https://www.youtube.com/playlist?list=${encode(playlistId)}")
            ?: return@withContext PlaylistImportResult.Failure(
                tr("No se ha podido abrir la playlist. Comprueba el enlace, que sea pública y que tengas conexión.")
            )
        val data = parseInitialData(html)
            ?: return@withContext PlaylistImportResult.Failure(tr("No se ha podido leer la playlist"))

        val title = findAll(data, "playlistMetadataRenderer").firstOrNull()?.optString("title")?.takeIf { it.isNotBlank() }
            ?: findAll(data, "pageHeaderViewModel").firstOrNull()?.optJSONObject("title")
                ?.optJSONObject("dynamicTextViewModel")?.optJSONObject("text")?.optString("content")?.takeIf { it.isNotBlank() }
            ?: tr("Playlist de YouTube")

        val songs = LinkedHashMap<String, Song>()
        fun collect(node: JSONObject) {
            findAll(node, "lockupViewModel").mapNotNull { parseLockupVideo(it, "") }.forEach { songs.putIfAbsent(it.id, it) }
            findAll(node, "playlistVideoRenderer").forEach { v ->
                val id = v.optString("videoId").takeIf { it.isNotBlank() } ?: return@forEach
                songs.putIfAbsent(
                    id,
                    cleanSong(id, v.optJSONObject("title")?.let(::text).orEmpty(), v.optJSONObject("shortBylineText")?.let(::text).orEmpty())
                )
            }
        }
        fun nextToken(node: JSONObject) = findAll(node, "continuationCommand")
            .firstNotNullOfOrNull { it.optString("token").takeIf { t -> t.isNotBlank() } }

        collect(data)
        onProgress(songs.size)
        val clientVersion = Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)
            ?: "2.20250101.00.00"
        var token = nextToken(data)
        var pages = 0
        // Límite de seguridad: ~2000 canciones
        while (token != null && pages < 20) {
            val page = fetchContinuation(token, clientVersion) ?: break
            val before = songs.size
            collect(page)
            onProgress(songs.size)
            if (songs.size == before) break
            token = nextToken(page)
            pages++
        }

        if (songs.isEmpty()) {
            PlaylistImportResult.Failure(tr("La playlist está vacía, es privada o no existe"))
        } else {
            PlaylistImportResult.Success(title, songs.values.toList())
        }
    }

    // ------------------------------------------------------------------ Red

    private fun fetchInitialData(url: String): JSONObject? = fetchHtml(url)?.let(::parseInitialData)

    private fun parseInitialData(html: String): JSONObject? = try {
        dataRegex.find(html)?.groupValues?.get(1)?.let { JSONObject(it) }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    private fun fetchHtml(url: String): String? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept-Language", "es-ES,es;q=0.9")
        connection.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        connection.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    /** Petición a la API interna de YouTube para pedir la siguiente página de una lista. */
    private fun fetchContinuation(token: String, clientVersion: String): JSONObject? = try {
        val connection = URL("https://www.youtube.com/youtubei/v1/browse?prettyPrint=false").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Content-Type", "application/json")
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "WEB")
                .put("clientVersion", clientVersion)
                .put("hl", "es")
                .put("gl", "ES")))
            .put("continuation", token)
        connection.outputStream.use { it.write(body.toString().toByteArray()) }
        JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    // ------------------------------------------------------------------ Parsers

    private fun parseVideoRenderer(video: JSONObject): Song? {
        val id = video.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = video.optJSONObject("title")?.let(::text) ?: return null
        val artist = (video.optJSONObject("ownerText") ?: video.optJSONObject("longBylineText"))?.let(::text).orEmpty()
        return cleanSong(id, title, artist)
    }

    private fun parseLockupVideo(lockup: JSONObject, defaultArtist: String): Song? {
        if (lockup.optString("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = lockup.optString("contentId").takeIf { it.isNotBlank() } ?: return null
        val title = lockupTitle(lockup).takeIf { it.isNotBlank() } ?: return null
        val firstPart = lockup.optJSONObject("metadata")
            ?.optJSONObject("lockupMetadataViewModel")
            ?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")?.optJSONObject(0)
            ?.optJSONArray("metadataParts")?.optJSONObject(0)
        val partText = firstPart?.optJSONObject("text")?.optString("content").orEmpty()
        // En la pestaña de vídeos del canal la primera parte son las visualizaciones, no el artista
        val looksLikeViews = firstPart?.has("leadingIcon") == true || Regex("^[\\d.,]+\\s*\\S{0,4}$").matches(partText.trim())
        val artist = if (partText.isBlank() || looksLikeViews) defaultArtist else partText
        return cleanSong(id, title, artist, artistHint = defaultArtist)
    }

    private fun lockupTitle(lockup: JSONObject) = lockup.optJSONObject("metadata")
        ?.optJSONObject("lockupMetadataViewModel")
        ?.optJSONObject("title")
        ?.optString("content").orEmpty()

    private fun parseOfficialCard(card: JSONObject): ArtistSummary? {
        val header = card.optJSONObject("header")?.optJSONObject("pageHeaderViewModel") ?: return null
        val name = header.optJSONObject("title")?.optJSONObject("dynamicTextViewModel")
            ?.optJSONObject("text")?.optString("content")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val channelId = findAll(header, "browseEndpoint").map { it.optString("browseId") }
            .firstOrNull { it.startsWith("UC") } ?: return null
        val avatar = findAll(header, "contentPreviewImageViewModel").firstOrNull()
            ?.optJSONObject("image")?.let(::lastImageSource)
        val texts = metadataTexts(header)
        val subtitle = texts.firstOrNull { it.contains("suscript", true) || it.contains("subscri", true) } ?: texts.lastOrNull().orEmpty()
        val topSongs = findAll(card.opt("contents"), "lockupViewModel")
            .mapNotNull { parseLockupVideo(it, name) }
            .distinctBy { it.id }
        return ArtistSummary(channelId, name, avatar?.let(::upscaleAvatar), subtitle, topSongs)
    }

    private fun parseChannelRenderer(channel: JSONObject): ArtistSummary? {
        val channelId = channel.optString("channelId").takeIf { it.isNotBlank() } ?: return null
        val name = channel.optJSONObject("title")?.let(::text) ?: return null
        val avatar = channel.optJSONObject("thumbnail")?.let(::lastThumbnail)
        val subtitle = (channel.optJSONObject("subscriberCountText") ?: channel.optJSONObject("videoCountText"))
            ?.let(::text).orEmpty()
        return ArtistSummary(channelId, name, avatar?.let(::upscaleAvatar), subtitle, emptyList())
    }

    // ------------------------------------------------------------------ Utilidades JSON

    private fun findAll(node: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): MutableList<JSONObject> {
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val value = node.opt(k)
                    if (k == key && value is JSONObject) out.add(value)
                    findAll(value, key, out)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) findAll(node.opt(i), key, out)
        }
        return out
    }

    private fun text(obj: JSONObject): String? {
        obj.optString("simpleText").takeIf { it.isNotBlank() }?.let { return it }
        obj.optString("content").takeIf { it.isNotBlank() }?.let { return it }
        val runs = obj.optJSONArray("runs") ?: return null
        return buildString {
            for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }.takeIf { it.isNotBlank() }
    }

    private fun metadataTexts(node: JSONObject): List<String> =
        findAll(node, "contentMetadataViewModel").flatMap { meta ->
            val rows = meta.optJSONArray("metadataRows") ?: return@flatMap emptyList()
            (0 until rows.length()).flatMap { r ->
                val parts = rows.optJSONObject(r)?.optJSONArray("metadataParts") ?: return@flatMap emptyList()
                (0 until parts.length()).mapNotNull { p ->
                    parts.optJSONObject(p)?.optJSONObject("text")?.optString("content")?.takeIf { it.isNotBlank() }
                }
            }
        }

    private fun lastImageSource(image: JSONObject): String? {
        val sources = (image.optJSONObject("image") ?: image).optJSONArray("sources") ?: return null
        return sources.optJSONObject(sources.length() - 1)?.optString("url")?.let(::absoluteUrl)
    }

    private fun firstImageSource(image: JSONObject): String? =
        image.optJSONArray("sources")?.optJSONObject(0)?.optString("url")?.let(::absoluteUrl)

    private fun lastThumbnail(obj: JSONObject): String? {
        val thumbs = obj.optJSONArray("thumbnails") ?: return null
        return thumbs.optJSONObject(thumbs.length() - 1)?.optString("url")?.let(::absoluteUrl)
    }

    private fun absoluteUrl(url: String) = if (url.startsWith("//")) "https:$url" else url

    /** Avatares de canal en mayor resolución. */
    private fun upscaleAvatar(url: String) = url.replace(Regex("=s\\d+"), "=s600")

    /** Las miniaturas de YouTube con parámetros (16:9) se cambian por la versión estándar. */
    private fun normalizeThumbnail(url: String): String {
        val id = Regex("/vi/([^/]+)/").find(url)?.groupValues?.get(1) ?: return url
        return "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    }

    // ------------------------------------------------------------------ Limpieza de títulos

    private val noiseRegex = Regex(
        "\\s*[(\\[][^)\\]]*(official|oficial|video|vídeo|lyric|letra|audio|visuali[sz]er|4k|hd|hq|remaster)[^)\\]]*[)\\]]",
        RegexOption.IGNORE_CASE
    )

    private fun normalize(value: String) = value.lowercase().filter { it.isLetterOrDigit() }

    private fun channelCore(n: String): String {
        val suffixes = listOf("vevo", "tv", "music", "musica", "oficial", "official", "records", "topic")
        var core = n
        suffixes.forEach { if (core.length > it.length + 2 && core.endsWith(it)) core = core.removeSuffix(it) }
        return core
    }

    /**
     * En la página de un artista, quita su nombre del título cuando viene como "Artista - Tema"
     * (o "Tema - Artista") y lo pasa al campo de artista.
     */
    fun fixForArtist(songs: List<Song>, artistName: String): List<Song> {
        val nName = channelCore(normalize(artistName))
        if (nName.length < 2) return songs
        return songs.map { s ->
            val dash = s.title.indexOf(" - ")
            if (dash <= 0) return@map s
            val left = s.title.substring(0, dash).trim()
            val right = s.title.substring(dash + 3).trim()
            val nLeft = normalize(left)
            val nRight = normalize(right.substringBefore(" ft").substringBefore(" feat").substringBefore(" ("))
            when {
                right.isNotEmpty() && nLeft.contains(nName) ->
                    s.copy(title = right, artist = if (normalize(s.artist) == nLeft) s.artist else left.replace(Regex("""\s+(x|X|&)\s+"""), ", "))
                left.isNotEmpty() && nRight.isNotBlank() && (nRight == nName || nRight.startsWith(nName)) ->
                    s.copy(title = left, artist = if (normalize(s.artist).contains(nName)) s.artist else right)
                else -> s
            }
        }
    }

    /** Convierte "ARTISTA - Canción (Video Oficial) | Álbum" en título y artista limpios, como en Spotify. */
    fun cleanSong(id: String, rawTitle: String, rawArtist: String, artistHint: String = ""): Song {
        var title = rawTitle.substringBefore(" | ").replace(noiseRegex, "").trim()
        var artist = rawArtist.removeSuffix(" - Topic").removeSuffix("VEVO").removeSuffix("Vevo").trim()

        val dash = title.indexOf(" - ")
        if (dash > 0) {
            val left = title.substring(0, dash).trim()
            val right = title.substring(dash + 3).trim()
            val nLeft = normalize(left)
            // Canales tipo "NickyJamTV", "Bad Bunny Music" u "Ozuna Oficial": comparamos con el nombre sin esa coletilla
            val nArtist = channelCore(normalize(artist))
            val nHint = normalize(artistHint)
            val sameArtist = nArtist.isBlank() || (nLeft.isNotBlank() &&
                (nLeft.contains(nArtist) || nArtist.contains(nLeft.take(6)) || (nHint.isNotBlank() && nLeft.contains(nHint))))
            val nRight = normalize(right.substringBefore(" ft").substringBefore(" feat"))
            // Formato inverso "Canción - Artista" (p. ej. "ESTÁ EN CASA - Quevedo")
            val artistOnRight = !sameArtist && nRight.isNotBlank() &&
                ((nArtist.isNotBlank() && (nRight == nArtist || nRight.startsWith(nArtist))) ||
                    (nHint.isNotBlank() && (nRight == nHint || nRight.startsWith(nHint))))
            // El nombre del título ("Nicky Jam") es mejor que el del canal ("NickyJamTV")
            if (right.isNotEmpty() && sameArtist && !artistOnRight) {
                if (nLeft != normalize(artist)) artist = left
                title = right
            } else if (left.isNotEmpty() && artistOnRight) {
                if (normalize(right) != normalize(artist)) artist = right
                title = left
            }
        }
        // Número de pista delante ("22. Hasta el Amanecer")
        title = title.replace(Regex("""^\d{1,2}\.\s+"""), "")
        // Canal sin espacios ("NickyJamTV", "OzunaVEVO") → "Nicky Jam", "Ozuna"
        if (!artist.contains(' ') && Regex("""^[A-Za-zÀ-ÿ]+(TV|Vevo|VEVO)$""").matches(artist)) {
            artist = artist.replace(Regex("""(TV|Vevo|VEVO)$"""), "").replace(Regex("""(?<=[a-zà-ÿ])(?=[A-ZÀ-Þ])"""), " ")
        }
        // "Nicky Jam x Beéle" → "Nicky Jam, Beéle" (como lo escribe Spotify)
        artist = artist.replace(Regex("""\s+(x|X|&)\s+"""), ", ")
        if (title.isBlank()) title = rawTitle
        if (artist.isBlank()) artist = "Desconocido"
        return Song(id = id, title = title, artist = artist, thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }
}
