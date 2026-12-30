package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Canción de YouTube Music con los IDs de sus artistas (para agrupar por artista sin depender del nombre). */
data class MusicTrack(val song: Song, val artistIds: List<String>, val durationSec: Int = 0) {
    init { YouTubeMusic.learnArtists(song.artist, artistIds) }
}

data class RelatedArtist(val channelId: String, val name: String, val thumbnailUrl: String?, val subtitle: String)

/** Disco o sencillo de un artista. [year] = null si no se conoce. */
data class Release(val browseId: String, val title: String, val year: Int?, val isSingle: Boolean, val thumbnailUrl: String?)

data class ArtistReleases(
    val channelId: String,
    val name: String,
    val singles: List<Release>,
    val albums: List<Release>,
    val similar: List<RelatedArtist>
)

/**
 * Cliente de la API interna de YouTube Music (la misma que usa music.youtube.com).
 * A diferencia de YouTube normal, solo devuelve música: canciones con su artista real,
 * radios automáticas, artistas parecidos y discografías.
 *
 * Optimización: cada respuesta ya procesada se guarda en memoria y en disco con caducidad,
 * y nunca hay más de [MAX_PARALLEL] peticiones a la vez.
 */
object YouTubeMusic {

    private const val MAX_PARALLEL = 6
    private const val HOUR = 60 * 60 * 1000L

    private val limiter = Semaphore(MAX_PARALLEL)
    private val memory = ConcurrentHashMap<String, Pair<Long, String>>()
    @Volatile private var cacheDir: File? = null
    /** Artistas que ya han salido en alguna canción: su nombre → su página, sin tener que buscarlos. */
    private val knownArtists = ConcurrentHashMap<String, String>()
    /** YouTube Music ha dicho que le pedimos demasiado: hasta entonces no se le pide nada. */
    val resting get() = YtRest.resting()

    internal fun learnArtists(names: String, ids: List<String>) {
        if (ids.isEmpty()) return
        val split = names.split(", ")
        if (split.size == ids.size) split.forEachIndexed { i, n -> if (ids[i].startsWith("UC")) knownArtists[n.trim().lowercase()] = ids[i] }
    }

    /** La página del artista que se llama así, o null si no se encuentra. */
    suspend fun artistNamed(name: String): Pair<String, String>? {
        knownArtists[name.trim().lowercase()]?.let { return it to name }
        val found = searchArtists(name)
        found.firstOrNull { it.name.equals(name.trim(), true) }?.let { return it.channelId to it.name }
        Podcasts.creators(name).firstOrNull { SongList.plain(it.name) == SongList.plain(name.trim()) }?.let { return it.id to it.name }
        return found.firstOrNull()?.let { it.channelId to it.name }
    }

    fun init(base: File) {
        if (cacheDir != null) return
        val dir = File(base, "ytmusic").apply { mkdirs() }
        cacheDir = dir
        // Que la caché no crezca sin fin: fuera lo de hace más de una semana
        Thread {
            val cutoff = System.currentTimeMillis() - 7 * 24 * HOUR
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        }.start()
    }

    // ------------------------------------------------------------------ API pública

    /** Radio automática de una canción: ~50 canciones parecidas (la primera es la propia semilla). */
    suspend fun radio(videoId: String): List<MusicTrack> = if (SoundCloud.isOne(videoId)) twin(videoId)?.let { radio(it) }.orEmpty() else
        cached("radio_$videoId", 3 * 24 * HOUR, ::encodeTracks, ::decodeTracks) {
            val data = post("next", JSONObject()
                .put("videoId", videoId)
                .put("playlistId", "RDAMVM$videoId")
                .put("isAudioOnly", true)) ?: return@cached null
            findAll(data, "playlistPanelVideoRenderer").mapNotNull(::parsePanelVideo).distinctBy { it.song.id }
                .takeIf { it.isNotEmpty() }
        }.orEmpty()

    /** El disco de una canción y su año. */
    class About(val album: String, val albumId: String, val year: Int?)

    suspend fun about(s: Song): About? = cached("about_${s.id}", 30 * 24 * HOUR, { a: About -> JSONObject().put("n", a.album).put("id", a.albumId).put("y", a.year).toString() },
        { raw -> runCatching { JSONObject(raw).let { About(it.getString("n"), it.getString("id"), it.optInt("y").takeIf { y -> y > 0 }) } }.getOrNull() }) {
        // Los videoclips no dicen de qué disco son: el de la misma canción sin vídeo
        (if (SoundCloud.isOne(s.id) || LocalMusic.isOne(s.id)) null else aboutId(s.id)) ?: searchSongs("${s.title} ${s.artist}").firstOrNull()?.let { aboutId(it.song.id) }
    }

    private suspend fun aboutId(id: String): About? {
        val data = post("next", JSONObject().put("videoId", id).put("playlistId", "RDAMVM$id").put("isAudioOnly", true)) ?: return null
        val runs = findAll(data, "playlistPanelVideoRenderer").firstOrNull { it.optString("videoId") == id }?.optJSONObject("longBylineText")?.optJSONArray("runs").objects()
        val album = runs.firstOrNull { it.browseIdOrNull()?.startsWith("MPRE") == true } ?: return null
        return About(album.optString("text"), album.browseIdOrNull()!!, runs.lastOrNull()?.optString("text")?.trim()?.toIntOrNull()?.takeIf { it in 1900..2100 })
    }

    /** "También te puede interesar" y "Artistas similares" de una canción. */
    suspend fun related(videoId: String): Pair<List<MusicTrack>, List<RelatedArtist>> {
        if (SoundCloud.isOne(videoId)) return twin(videoId)?.let { related(it) } ?: (emptyList<MusicTrack>() to emptyList())
        val tracks = cached("alsolike_$videoId", 3 * 24 * HOUR, ::encodeTracks, ::decodeTracks) { loadRelated(videoId)?.first }
        val artists = cached("simartists_$videoId", 7 * 24 * HOUR, ::encodeArtists, ::decodeArtists) { loadRelated(videoId)?.second }
        return tracks.orEmpty() to artists.orEmpty()
    }

    /** Sencillos y discos de un artista (los más nuevos primero) y artistas parecidos. */
    suspend fun artistReleases(channelId: String, maxAgeMs: Long = 2 * 24 * HOUR): ArtistReleases? =
        cached("artist_$channelId", maxAgeMs, ::encodeArtist, ::decodeArtist) {
            val data = post("browse", JSONObject().put("browseId", channelId)) ?: return@cached null
            keepBio(channelId, data)
            val name = (findAll(data, "musicImmersiveHeaderRenderer").firstOrNull()
                ?: findAll(data, "musicVisualHeaderRenderer").firstOrNull())
                ?.optJSONObject("title")?.let(::text).orEmpty()
            var singles = emptyList<Release>()
            var albums = emptyList<Release>()
            var similar = emptyList<RelatedArtist>()
            findAll(data, "musicCarouselShelfRenderer").forEach { shelf ->
                val title = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?.optJSONObject("title")?.let(::text).orEmpty().lowercase()
                val items = shelf.optJSONArray("contents").objects().mapNotNull { it.optJSONObject("musicTwoRowItemRenderer") }
                when {
                    title.startsWith("singles") || title.startsWith("sencillos") ->
                        singles = items.mapNotNull { parseRelease(it, isSingle = true) }
                    title.startsWith("álbumes") || title.startsWith("albums") ->
                        albums = items.mapNotNull { parseRelease(it, isSingle = false) }
                    title.contains("también te guste") || title.contains("fans") ->
                        similar = items.mapNotNull(::parseArtistItem)
                }
            }
            ArtistReleases(channelId, name, singles, albums, similar)
        }

    /** Artistas que coinciden con la búsqueda (filtro "Artistas" de YouTube Music). */
    suspend fun searchArtists(query: String): List<RelatedArtist> =
        cached("sartists_" + query.lowercase().hashCode(), 7 * 24 * HOUR, ::encodeArtists, ::decodeArtists) {
            val data = post("search", JSONObject()
                .put("query", query)
                .put("params", "EgWKAQIgAWoMEA4QChADEAQQCRAF")) ?: return@cached null
            findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
                val id = row.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                    ?.takeIf { it.startsWith("UC") } ?: return@mapNotNull null
                val columns = row.optJSONArray("flexColumns").objects()
                    .mapNotNull { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") }
                RelatedArtist(
                    channelId = id,
                    name = columns.getOrNull(0)?.let(::text).orEmpty().ifBlank { return@mapNotNull null },
                    thumbnailUrl = lastThumbnail(row),
                    subtitle = columns.getOrNull(1)?.let(::text).orEmpty()
                )
            }.distinctBy { it.channelId }.take(10).takeIf { it.isNotEmpty() }
        }.orEmpty()

    /** Discos y sencillos que coinciden con la búsqueda (filtro "Álbumes" de YouTube Music). */
    suspend fun searchAlbums(query: String): List<Release> = withContext(Dispatchers.IO) {
        runCatching {
            val data = post("search", JSONObject().put("query", query).put("params", "EgWKAQIYAWoMEA4QChADEAQQCRAF")) ?: return@runCatching emptyList()
            findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
                val id = row.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                    ?.takeIf { it.startsWith("MPRE") } ?: return@mapNotNull null
                val columns = row.optJSONArray("flexColumns").objects()
                    .mapNotNull { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") }
                val sub = columns.getOrNull(1)?.let(::text).orEmpty()
                Release(id, columns.getOrNull(0)?.let(::text).orEmpty(), Regex("""\b(19|20)\d{2}\b""").find(sub)?.value?.toIntOrNull(),
                    sub.contains("Single", true) || sub.contains("Sencillo", true), lastThumbnail(row))
                    .also { albumArtists[id] = sub.split("•").map { p -> p.trim() }.getOrNull(1).orEmpty() }
            }.distinctBy { it.browseId }.take(12)
        }.getOrDefault(emptyList())
    }

    /** Artista de cada disco de la búsqueda (para el subtítulo). */
    val albumArtists = ConcurrentHashMap<String, String>()

    /** Página de artista: nombre, foto grande y sus canciones más escuchadas. */
    data class ArtistPage(val name: String, val image: String?, val topSongs: List<Song>)

    private val artistPages = ConcurrentHashMap<String, ArtistPage>()

    suspend fun artistPage(channelId: String): ArtistPage? {
        artistPages[channelId]?.let { return it }
        val data = post("browse", JSONObject().put("browseId", channelId)) ?: return null
        val header = findAll(data, "musicImmersiveHeaderRenderer").firstOrNull()
            ?: findAll(data, "musicVisualHeaderRenderer").firstOrNull()
        val name = header?.optJSONObject("title")?.let(::text).orEmpty()
        val image = header?.let { h -> findArrays(h, "thumbnails").firstOrNull()?.let { a ->
            a.optJSONObject(a.length() - 1)?.optString("url") } }
        val top = findAll(data, "musicShelfRenderer").firstOrNull()?.let { shelf ->
            shelf.optJSONArray("contents").objects().mapNotNull { it.optJSONObject("musicResponsiveListItemRenderer") }
                .mapNotNull { row -> parseListTrack(row)?.let { t -> t.song.copy(thumbnailUrl = lastThumbnail(row) ?: t.song.thumbnailUrl) } }
        }.orEmpty()
        return ArtistPage(name, image, top).also { artistPages[channelId] = it }
    }

    /**
     * Discografía completa de un artista (lo de «Ver todo» en YouTube Music: hasta 100 álbumes y 100
     * sencillos/EP) y la lista de YouTube Music con todas sus canciones ([songsPlaylist], "VL…").
     */
    data class Discography(val albums: List<Release>, val singles: List<Release>, val songsPlaylist: String?)

    suspend fun discography(channelId: String): Discography? =
        cached("disco_$channelId", 2 * 24 * HOUR, ::encodeDisco, ::decodeDisco) {
            val data = post("browse", JSONObject().put("browseId", channelId)) ?: return@cached null
            var albums = emptyList<Release>()
            var singles = emptyList<Release>()
            var albumsMore: JSONObject? = null
            var singlesMore: JSONObject? = null
            findAll(data, "musicCarouselShelfRenderer").forEach { shelf ->
                val header = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                val title = header?.optJSONObject("title")?.let(::text).orEmpty().lowercase()
                val more = header?.optJSONObject("moreContentButton")?.optJSONObject("buttonRenderer")
                    ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                val items = shelf.optJSONArray("contents").objects().mapNotNull { it.optJSONObject("musicTwoRowItemRenderer") }
                when {
                    title.startsWith("singles") || title.startsWith("sencillos") -> {
                        singles = items.mapNotNull { parseRelease(it, isSingle = true) }; singlesMore = more
                    }
                    title.startsWith("álbumes") || title.startsWith("albums") -> {
                        albums = items.mapNotNull { parseRelease(it, isSingle = false) }; albumsMore = more
                    }
                }
            }
            // «Canciones más escuchadas» lleva a la lista con todas las canciones del artista
            val songsPlaylist = findAll(data, "musicShelfRenderer").firstNotNullOfOrNull { shelf ->
                (shelf.optJSONObject("bottomEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                    ?: shelf.optJSONObject("title")?.optJSONArray("runs").objects().firstOrNull()?.browseIdOrNull())
                    ?.takeIf { it.startsWith("VL") }
            }
            suspend fun full(more: JSONObject?, isSingle: Boolean, shown: List<Release>): List<Release> {
                val id = more?.optString("browseId")?.takeIf { it.startsWith("MPAD") } ?: return shown
                val params = java.net.URLDecoder.decode(more.optString("params"), "UTF-8")
                val page = post("browse", JSONObject().put("browseId", id).put("params", params)) ?: return shown
                return findAll(page, "musicTwoRowItemRenderer").mapNotNull { parseRelease(it, isSingle) }
                    .distinctBy { it.browseId }.ifEmpty { shown }
            }
            Discography(full(albumsMore, false, albums), full(singlesMore, true, singles), songsPlaylist)
        }

    /** Todas las canciones de una lista de YouTube Music ("VL…"), siguiendo sus páginas. */
    suspend fun playlistTracks(browseId: String, max: Int = 1500): List<MusicTrack> =
        cached("plist_$browseId", 24 * HOUR, ::encodeTracks, ::decodeTracks) {
            var data = post("browse", JSONObject().put("browseId", browseId)) ?: return@cached null
            val out = LinkedHashMap<String, MusicTrack>()
            var pages = 0
            while (true) {
                findAll(data, "musicResponsiveListItemRenderer").forEach { row ->
                    parseListTrack(row)?.let { t -> out.putIfAbsent(t.song.id, t.copy(song = t.song.copy(thumbnailUrl = lastThumbnail(row) ?: t.song.thumbnailUrl))) }
                }
                val token = findAll(data, "continuationCommand").firstNotNullOfOrNull { it.optString("token").takeIf { s -> s.isNotBlank() } } ?: break
                if (out.size >= max || ++pages > 15) break
                data = post("browse", JSONObject().put("continuation", token)) ?: break
            }
            out.values.toList().takeIf { it.isNotEmpty() }
        }.orEmpty()

    /**
     * Toda la música de un artista: la lista de YouTube Music (que se corta en 150) más las canciones
     * de todos sus álbumes y sencillos, sin repetir (misma canción en disco y en sencillo = una).
     * [onProgress] recibe la lista según va creciendo.
     */
    suspend fun artistAllSongs(channelId: String, onProgress: (List<Song>) -> Unit = {}): List<Song> {
        val d = discography(channelId)
        val out = LinkedHashMap<String, Song>()
        // Solo se junta la misma canción con distinto "feat."; los remix y versiones se quedan
        fun key(s: Song) = s.title.lowercase().replace(Regex("""\s*[(\[](feat|ft|con|with)\b.*?[)\]]"""), "").trim()
        fun add(songs: List<Song>) { songs.forEach { s -> out.putIfAbsent(key(s), s) } }
        d?.songsPlaylist?.let { add(playlistTracks(it).map { t -> t.song }) }
        onProgress(out.values.toList())
        val releases = d?.let { it.albums + it.singles }.orEmpty().distinctBy { it.browseId }
        kotlinx.coroutines.coroutineScope { val scope = this
            releases.chunked(MAX_PARALLEL).forEach { group ->
                group.map { r -> scope.async { albumTracks(r.browseId).map { it.song } } }
                    .forEach { add(it.await()) }
                onProgress(out.values.toList())
            }
        }
        return out.values.toList()
    }

    /** Canciones de un disco o sencillo, con su portada cuadrada. */
    suspend fun albumTracks(browseId: String): List<MusicTrack> =
        cached("album_$browseId", 7 * 24 * HOUR, ::encodeTracks, ::decodeTracks) {
            val data = post("browse", JSONObject().put("browseId", browseId)) ?: return@cached null
            val header = findAll(data, "musicResponsiveHeaderRenderer").firstOrNull()
            val cover = header?.let { lastThumbnail(it) }
            val albumArtist = header?.optJSONObject("straplineTextOne")?.let(::text).orEmpty()
            findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
                val videoId = row.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val columns = row.optJSONArray("flexColumns").objects()
                    .mapNotNull { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") }
                val title = columns.getOrNull(0)?.let(::text).orEmpty()
                val artistRuns = columns.getOrNull(1)?.optJSONArray("runs").objects()
                val artists = artistRuns.filter { it.browseIdOrNull()?.startsWith("UC") == true }
                val artistName = artists.joinToString(", ") { it.optString("text") }.ifBlank { albumArtist }
                MusicTrack(
                    song = Song(videoId, title, artistName.ifBlank { "Desconocido" }, cover ?: thumbFor(videoId)),
                    artistIds = artists.mapNotNull { it.browseIdOrNull() }
                )
            }.takeIf { it.isNotEmpty() }
        }.orEmpty()

    /**
     * Búsqueda solo de canciones (filtro "Canciones" de YouTube Music): respuestas pequeñas y con
     * el audio oficial, artista real, duración y portada cuadrada. Mucho más rápida que buscar en YouTube.
     */
    private val hl get() = if (Lang.en) "en" else "es"
    private const val MONTH = 30 * 24 * HOUR

    /** Quién hizo [s]. Los videoclips no lo dicen: se mira en la misma canción sin vídeo. null: ahora no se puede saber. */
    suspend fun credits(s: Song): Credits.Sheet? = cached("cred_${hl}_${s.id}", MONTH, Credits::text, Credits::read) {
        val own = creditsOf(s.id) ?: return@cached null
        if (own.rows.isNotEmpty()) return@cached own
        val key = Taste.trackKey(s)
        searchSongs("${s.title} ${s.artist}").firstOrNull { it.song.id != s.id && Taste.trackKey(it.song) == key }?.let { creditsOf(it.song.id) ?: return@cached null } ?: own
    }

    private suspend fun creditsOf(id: String): Credits.Sheet? {
        val data = post("browse", JSONObject().put("browseId", "MPTC$id"), hl) ?: return null
        return Credits.of(findAll(data, "dismissableDialogContentSectionRenderer").map { x -> x.optJSONObject("title")?.let(::text).orEmpty() to x.optJSONObject("subtitle")?.let(::text).orEmpty() })
    }

    /** «Sobre el artista». Vacía si no tiene. */
    suspend fun bio(channelId: String): Bio? = cached("bio_${hl}_$channelId", MONTH, Bio::text, Bio::read) { post("browse", JSONObject().put("browseId", channelId), hl)?.let(::bioIn) }
    private fun bioIn(data: JSONObject): Bio {
        val d = findAll(data, "musicDescriptionShelfRenderer").firstOrNull()?.optJSONObject("description") ?: return Bio("", "")
        return Bio.of(text(d), findAll(d, "urlEndpoint").map { it.optString("url") }.firstOrNull { "wikipedia.org" in it }.orEmpty())
    }
    /** La página del artista ya la trae, en español: así no hay que pedirla otra vez. */
    private fun keepBio(channelId: String, data: JSONObject) {
        val raw = Bio.text(bioIn(data)); val key = "bio_es_$channelId"
        memory[key] = System.currentTimeMillis() to raw; cacheDir?.let { runCatching { File(it, "$key.json").writeText(raw) } }
    }

    /** «Otras versiones» de [s]: varias búsquedas a la vez. */
    suspend fun versions(s: Song): Versions.Found = kotlinx.coroutines.coroutineScope {
        val V = Versions
        val all = V.queries(s).map { q -> async { runCatching { searchSongs(q, 20) }.getOrDefault(emptyList()) } }.flatMap { it.await() }
        V.of(s, all.map { it.song })
    }

    suspend fun searchSongs(query: String, limit: Int = 30): List<MusicTrack> =
        cached("search_" + limit + "_" + query.lowercase().hashCode(), 7 * 24 * HOUR, ::encodeTracks, ::decodeTracks) {
            val data = post("search", JSONObject()
                .put("query", query)
                .put("params", "EgWKAQIIAWoMEA4QChADEAQQCRAF")) ?: return@cached null
            findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
                val track = parseListTrack(row) ?: return@mapNotNull null
                val runs = row.optJSONArray("flexColumns").objects()
                    .mapNotNull { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") }
                    .getOrNull(1)?.optJSONArray("runs").objects()
                val duration = runs.map { it.optString("text").trim() }.lastOrNull { it.matches(Regex("""\d+:\d{2}(:\d{2})?""")) }
                track.copy(
                    song = track.song.copy(thumbnailUrl = lastThumbnail(row) ?: track.song.thumbnailUrl),
                    durationSec = duration?.let(::parseDuration) ?: 0
                )
            }.distinctBy { it.song.id }.take(limit).takeIf { it.isNotEmpty() }
        }.orEmpty()

    /** Las listas que hay para [query]: las de los editores de YouTube Music o las que comparte la gente. */
    private suspend fun offers(query: String, editors: Boolean, hl: String): List<MixPicker.Offer>? {
        val data = post("search", JSONObject().put("query", query).put("params", if (editors) "EgeKAQQoADgBagwQDhAKEAMQBBAJEAU=" else "EgeKAQQoAEABagwQDhAKEAMQBBAJEAU="), hl) ?: return null
        return findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
            val id = row.browseIdOrNull()?.takeIf { it.startsWith("VL") } ?: return@mapNotNull null
            MixPicker.Offer(id, row.optJSONArray("flexColumns").objects().firstOrNull()?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.let(::text).orEmpty().trim(), editors)
        }
    }

    /** Las canciones de una lista, sin las que duran más de un cuarto de hora: son recopilatorios en un solo vídeo. */
    private suspend fun listSongs(id: String, hl: String): List<Song> = cached("mixlist2_$id", 3 * 24 * HOUR, ::encodeTracks, ::decodeTracks) {
        val data = post("browse", JSONObject().put("browseId", id), hl) ?: return@cached null
        findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
            val seconds = findAll(row.optJSONArray("fixedColumns") ?: JSONArray(), "text").firstNotNullOfOrNull { text(it).trim().takeIf { d -> d.matches(Regex("""\d+:\d{2}(:\d{2})?""")) } }?.let(::parseDuration) ?: 0
            parseListTrack(row)?.takeIf { seconds < 15 * 60 }?.let { t -> t.copy(song = t.song.copy(thumbnailUrl = lastThumbnail(row) ?: t.song.thumbnailUrl)) }
        }.distinctBy { it.song.id }.takeIf { it.size > 5 }
    }.orEmpty().map { it.song }

    /**
     * La lista de YouTube Music que mejor va con un género o un momento ([query]): su nombre y sus canciones. Primero las de sus
     * editores y, si ninguna es de eso, las de la gente. Buscando canciones salen las que se llaman así, no las que son de eso.
     */
    suspend fun mix(query: String, style: Boolean = false): Pair<String, List<Song>>? {
        val hl = if (Lang.en) "en" else "es"
        var found: Pair<String, List<Song>>? = null
        val saved = cached("mix4_${hl}_" + query.lowercase().hashCode(), 3 * 24 * HOUR, { (a, b): Pair<String, String> -> "$a\n$b" }, { it.substringBefore('\n') to it.substringAfter('\n') }) {
            suspend fun open(o: MixPicker.Offer, least: Int) = listSongs(o.id, hl).takeIf { it.size >= least }?.let { s -> val name = if (o.mine) o.title else MixPicker.tidy(o.title, query); found = name to s; o.id to name }
            val editors = offers(query, true, hl) ?: return@cached null
            val mine = MixPicker.pick(query, editors)
            if (mine != null && MixPicker.sure(query, mine, style)) open(mine, 6)?.let { return@cached it }
            val people = offers(query, false, hl).orEmpty(); val one = MixPicker.pick(query, people); val two = MixPicker.pick(query, people.filter { it !== one })
            val all = listOfNotNull(mine?.let { it to MixPicker.score(query, it, editors.indexOf(it)) }, one?.let { it to MixPicker.score(query, it, people.indexOf(it)) }).sortedByDescending { it.second }.map { it.first }
                .plus(listOfNotNull(two, MixPicker.pick(query, editors, whole = false), people.firstOrNull { MixPicker.hits(query, it.title) > 0 })).distinct().take(4)
            // Las cortas, solo si no hay otra
            all.firstNotNullOfOrNull { open(it, 15) } ?: all.firstNotNullOfOrNull { open(it, 6) }
        } ?: return null
        val (name, songs) = found ?: (saved.second to listSongs(saved.first, hl))
        return (name to Hidden.filter(songs)).takeIf { it.second.isNotEmpty() }
    }

    /**
     * El videoclip oficial de una canción de solo audio (las que en YouTube son una portada fija), o
     * null si no hay uno seguro: mismo título, mismo artista y casi la misma duración, para que la
     * imagen cuadre con el audio que suena.
     */
    suspend fun officialVideo(title: String, artist: String, seconds: Int): OfficialVideo? {
        fun plain(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("""\s*[(\[][^)\]]*(official|oficial|video|audio|visuali[sz]er|remaster|feat|ft\.|with|con )[^)\]]*[)\]]"""), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val wanted = plain(title)
        if (wanted.isEmpty() || seconds <= 0) return null
        return cached("omv_" + (title + "|" + artist).lowercase().hashCode(), 7 * 24 * HOUR, ::encodeTracks, ::decodeTracks) {
            val data = post("search", JSONObject().put("query", "$artist $title").put("params", "EgWKAQIQAWoMEA4QChADEAQQCRAF")) ?: return@cached null
            // Solo vídeos oficiales (OMV): ni directos de aficionados ni vídeos con la letra
            findAll(data, "musicResponsiveListItemRenderer").take(8).filter { "MUSIC_VIDEO_TYPE_OMV" in it.toString() }.mapNotNull { row ->
                val track = parseListTrack(row) ?: return@mapNotNull null
                val line = row.optJSONArray("flexColumns").objects()
                    .mapNotNull { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") }
                    .getOrNull(1)?.let(::text).orEmpty()
                track.copy(durationSec = Regex("""\d+:\d{2}(:\d{2})?""").findAll(line).lastOrNull()?.value?.let(::parseDuration) ?: 0)
            }.takeIf { it.isNotEmpty() }
        }.orEmpty().filter { v ->
            val who = plain(v.song.artist); val a = plain(artist)
            val name = plain(v.song.title).removePrefix(a).trim()
            // Puede ser más largo (una introducción) o más corto (recortado), pero no cualquier cosa
            name == wanted && (a in who || who in a) && seconds + maxOf(30, v.durationSec / 5) >= v.durationSec && seconds <= v.durationSec * 2
        }.let { fit ->
            fun same(v: MusicTrack) = kotlin.math.abs(v.durationSec - seconds) <= 3
            (fit.firstOrNull(::same) ?: fit.firstOrNull())?.let { OfficialVideo(it.song.id, same(it)) }
        }
    }

    /** Los discos en los que sale una canción (el álbum y, si lo hay, el single), con el mismo título y artista. */
    suspend fun albumsOf(title: String, artist: String): List<String> {
        fun plain(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .replace(Regex("""\s*[(\[][^)\]]*(official|oficial|video|audio|visuali[sz]er|lyric|letra|feat|ft\.|with|con )[^)\]]*[)\]]"""), "").filter { it.isLetterOrDigit() }
        val who = plain(artist)
        val wanted = plain(title).let { t -> t.removePrefix(who).ifEmpty { t } }
        if (wanted.isEmpty() || who.isEmpty()) return emptyList()
        return cached("albums_" + (title + "|" + artist).lowercase().hashCode(), 7 * 24 * HOUR, { l: List<String> -> JSONArray(l).toString() },
            { raw -> runCatching { JSONArray(raw).let { a -> (0 until a.length()).map(a::getString) } }.getOrNull() }) {
            val data = post("search", JSONObject().put("query", "$artist $title").put("params", "EgWKAQIIAWoMEA4QChADEAQQCRAF")) ?: return@cached null
            findAll(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
                val track = parseListTrack(row) ?: return@mapNotNull null
                if (plain(track.song.title) != wanted || who !in plain(track.song.artist)) return@mapNotNull null
                row.optJSONArray("flexColumns").objects()
                    .flatMap { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs").objects() }
                    .firstOrNull { it.browseIdOrNull()?.startsWith("MPRE") == true }?.optString("text")
            }.distinct().take(3)
        }.orEmpty()
    }

    /** [sameLength]: dura lo mismo que la canción, así que la imagen cuadra con el audio de esta. */
    class OfficialVideo(val id: String, val sameLength: Boolean)

    // ------------------------------------------------------------------ Caché en memoria + disco

    private suspend fun <T> cached(
        key: String,
        maxAgeMs: Long,
        encode: (T) -> String,
        decode: (String) -> T?,
        load: suspend () -> T?
    ): T? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        memory[key]?.let { (time, raw) -> if (now - time < maxAgeMs) decode(raw)?.let { return@withContext it } }
        val file = cacheDir?.let { File(it, "$key.json") }
        if (file != null && file.exists() && now - file.lastModified() < maxAgeMs) {
            runCatching { file.readText() }.getOrNull()?.let { raw ->
                decode(raw)?.let {
                    memory[key] = file.lastModified() to raw
                    return@withContext it
                }
            }
        }
        val fresh = runCatching { load() }.getOrNull()
        if (fresh != null) {
            val raw = encode(fresh)
            memory[key] = now to raw
            file?.let { runCatching { it.writeText(raw) } }
            return@withContext fresh
        }
        // Sin conexión: mejor algo antiguo que nada
        file?.takeIf { it.exists() }?.let { runCatching { decode(it.readText()) }.getOrNull() }
    }

    private val relatedPages = ConcurrentHashMap<String, Pair<List<MusicTrack>, List<RelatedArtist>>>()

    private suspend fun loadRelated(videoId: String): Pair<List<MusicTrack>, List<RelatedArtist>>? {
        relatedPages[videoId]?.let { return it }
        val next = post("next", JSONObject().put("videoId", videoId).put("isAudioOnly", true)) ?: return null
        val browseId = findAll(next, "tabRenderer")
            .mapNotNull { it.optJSONObject("endpoint")?.optJSONObject("browseEndpoint")?.optString("browseId") }
            .firstOrNull { it.startsWith("MPTR") } ?: return null
        val data = post("browse", JSONObject().put("browseId", browseId)) ?: return null
        var tracks = emptyList<MusicTrack>()
        var artists = emptyList<RelatedArtist>()
        findAll(data, "musicCarouselShelfRenderer").forEach { shelf ->
            val title = shelf.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                ?.optJSONObject("title")?.let(::text).orEmpty().lowercase()
            val contents = shelf.optJSONArray("contents").objects()
            when {
                title.contains("interesar") || title.contains("might also like") ->
                    tracks = contents.mapNotNull { it.optJSONObject("musicResponsiveListItemRenderer")?.let(::parseListTrack) }
                title.contains("similares") || title.contains("similar") ->
                    artists = contents.mapNotNull { it.optJSONObject("musicTwoRowItemRenderer")?.let(::parseArtistItem) }
            }
        }
        return (tracks to artists).also { relatedPages[videoId] = it }
    }

    /**
     * La letra que muestra la propia YouTube Music (pestaña «Letra»), sin sincronizar.
     * Reserva para cuando LRCLIB no tiene la canción. null si no tiene.
     */
    /** Con la que se hace la radio de una de SoundCloud. */
    private suspend fun twin(id: String) = SoundCloud.twin(id) { q -> searchSongs(q).map { it.song } }

    suspend fun lyrics(videoId: String): String? {
        if (SoundCloud.isOne(videoId) || LocalMusic.isOne(videoId)) return null
        val next = post("next", JSONObject().put("videoId", videoId)) ?: return null
        val browseId = Regex(""""browseId":"(MPLY[^"]+)"""").find(next.toString())?.groupValues?.get(1) ?: return null
        val page = post("browse", JSONObject().put("browseId", browseId)) ?: return null
        val shelf = page.optJSONObject("contents")?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
            ?.optJSONObject(0)?.optJSONObject("musicDescriptionShelfRenderer") ?: return null
        val runs = shelf.optJSONObject("description")?.optJSONArray("runs") ?: return null
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
            .replace("\r\n", "\n").replace('\r', '\n').trim().ifBlank { null }
    }

    // ------------------------------------------------------------------ Red

    /** [visitor]: el que dio YouTube Music en una página, para pedirle lo que cuelga de ella. */
    internal suspend fun post(endpoint: String, body: JSONObject, hl: String = "es", visitor: String? = null): JSONObject? = limiter.withPermit {
        if (LocalMusic.isOne(body.optString("videoId"))) return null // un archivo tuyo: YouTube no sabe nada de él
        withContext(Dispatchers.IO) {
            if (resting) return@withContext null
            try {
                val connection = URL("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
                    .openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Origin", "https://music.youtube.com")
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                body.put("context", JSONObject().put("client", JSONObject()
                    .put("clientName", "WEB_REMIX")
                    .put("clientVersion", YtSetup.music)
                    .put("hl", hl)
                    .put("gl", "ES")
                    .put("visitorData", visitor)))
                if (visitor != null) connection.setRequestProperty("X-Goog-Visitor-Id", visitor)
                val started = System.currentTimeMillis()
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = connection.responseCode
                if (code !in 200..299) {
                    System.err.println("YTMusic $endpoint: HTTP $code")
                    YtSetup.broken()
                    if (code == 403 || code == 429) YtRest.refused()
                    return@withContext null
                }
                YtRest.fine()
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                val parsed = JSONObject(text)
                println("YTMusic " + "$endpoint ${text.length / 1024} KB en ${System.currentTimeMillis() - started} ms")
                parsed
            } catch (e: Exception) {
                System.err.println("YTMusic $endpoint: $e")
                null
            }
        }
    }

    // ------------------------------------------------------------------ Parsers

    private fun parsePanelVideo(v: JSONObject): MusicTrack? {
        val id = v.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = v.optJSONObject("title")?.let(::text).orEmpty()
        val runs = v.optJSONObject("longBylineText")?.optJSONArray("runs").objects()
        // El texto es "Artista y Artista • 9163 M de visualizaciones • …": nos quedamos con lo de antes del primer "•"
        val beforeDot = runs.takeWhile { !it.optString("text").contains("•") }
        val artists = beforeDot.filter { it.browseIdOrNull()?.startsWith("UC") == true }
        val name = if (artists.isNotEmpty()) artists.joinToString(", ") { it.optString("text") }
        else beforeDot.joinToString("") { it.optString("text") }.trim()
        return MusicTrack(
            song = Song(id, MixPicker.song(title, name).ifBlank { return null }, name.ifBlank { "Desconocido" }, thumbFor(id)),
            artistIds = artists.mapNotNull { it.browseIdOrNull() },
            durationSec = parseDuration(v.optJSONObject("lengthText")?.let(::text).orEmpty())
        )
    }

    private fun parseListTrack(row: JSONObject): MusicTrack? {
        val videoId = row.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() } ?: return null
        val columns = row.optJSONArray("flexColumns").objects()
            .mapNotNull { it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") }
        val title = columns.getOrNull(0)?.let(::text).orEmpty()
        val runs = columns.getOrNull(1)?.optJSONArray("runs").objects()
        val artists = runs.filter { it.browseIdOrNull()?.startsWith("UC") == true }
        val name = artists.joinToString(", ") { it.optString("text") }
            .ifBlank { runs.firstOrNull()?.optString("text").orEmpty() }
        return MusicTrack(
            Song(videoId, MixPicker.song(title, name).ifBlank { return null }, name.ifBlank { "Desconocido" }, thumbFor(videoId)),
            artists.mapNotNull { it.browseIdOrNull() }
        )
    }

    private fun parseRelease(item: JSONObject, isSingle: Boolean): Release? {
        val browseId = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
            ?.takeIf { it.startsWith("MPRE") } ?: return null
        val subtitle = item.optJSONObject("subtitle")?.let(::text).orEmpty()
        val year = Regex("""\b(19|20)\d{2}\b""").findAll(subtitle).lastOrNull()?.value?.toIntOrNull()
        return Release(
            browseId = browseId,
            title = item.optJSONObject("title")?.let(::text).orEmpty(),
            year = year,
            isSingle = isSingle || subtitle.contains("Single", ignoreCase = true) || subtitle.contains("EP"),
            thumbnailUrl = lastThumbnail(item)
        )
    }

    private fun parseArtistItem(item: JSONObject): RelatedArtist? {
        val id = item.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
            ?.takeIf { it.startsWith("UC") } ?: return null
        return RelatedArtist(
            channelId = id,
            name = item.optJSONObject("title")?.let(::text).orEmpty(),
            thumbnailUrl = lastThumbnail(item),
            subtitle = item.optJSONObject("subtitle")?.let(::text).orEmpty()
        )
    }

    private fun thumbFor(videoId: String) = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    private fun parseDuration(text: String): Int =
        text.split(":").mapNotNull { it.trim().toIntOrNull() }.fold(0) { acc, part -> acc * 60 + part }

    /** La miniatura más grande del primer bloque "thumbnails" que haya dentro del nodo. */
    private fun lastThumbnail(node: JSONObject): String? =
        findArrays(node, "thumbnails").firstOrNull()?.let { array ->
                (array.length() - 1 downTo 0).asSequence().mapNotNull { array.optJSONObject(it)?.optString("url") }
                    .firstOrNull { it.isNotBlank() }
            }?.let { if (it.startsWith("//")) "https:$it" else it }
            ?.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")

    private fun text(obj: JSONObject): String =
        obj.optString("simpleText").ifBlank { obj.optJSONArray("runs").objects().joinToString("") { it.optString("text") } }

    private fun JSONObject.browseIdOrNull(): String? =
        optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.isNotBlank() }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun findAll(node: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): MutableList<JSONObject> {
        when (node) {
            is JSONObject -> node.keys().forEach { k ->
                val value = node.opt(k)
                if (k == key && value is JSONObject) out += value
                findAll(value, key, out)
            }
            is JSONArray -> for (i in 0 until node.length()) findAll(node.opt(i), key, out)
        }
        return out
    }

    private fun findArrays(node: Any?, key: String, out: MutableList<JSONArray> = mutableListOf()): MutableList<JSONArray> {
        when (node) {
            is JSONObject -> node.keys().forEach { k ->
                val value = node.opt(k)
                if (k == key && value is JSONArray) out += value
                findArrays(value, key, out)
            }
            is JSONArray -> for (i in 0 until node.length()) findArrays(node.opt(i), key, out)
        }
        return out
    }

    // ------------------------------------------------------------------ Serialización para la caché

    private fun encodeTracks(tracks: List<MusicTrack>): String = JSONArray().apply {
        Lengths.keep(tracks.associate { it.song.id to it.durationSec })
        tracks.forEach { t ->
            put(JSONObject()
                .put("id", t.song.id).put("t", t.song.title).put("a", t.song.artist).put("th", t.song.thumbnailUrl)
                .put("ids", JSONArray(t.artistIds)).put("d", t.durationSec))
        }
    }.toString()

    private fun decodeTracks(raw: String): List<MusicTrack>? = runCatching {
        JSONArray(raw).objects().map { o ->
            MusicTrack(
                Song(o.getString("id"), o.getString("t"), o.getString("a"), o.getString("th")),
                o.optJSONArray("ids")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                o.optInt("d")
            )
        }
    }.getOrNull()

    private fun encodeArtists(artists: List<RelatedArtist>): String = JSONArray().apply {
        artists.forEach { put(JSONObject().put("id", it.channelId).put("n", it.name).put("th", it.thumbnailUrl ?: "").put("s", it.subtitle)) }
    }.toString()

    private fun decodeArtists(raw: String): List<RelatedArtist>? = runCatching {
        JSONArray(raw).objects().map { RelatedArtist(it.getString("id"), it.getString("n"), it.optString("th").ifBlank { null }, it.optString("s")) }
    }.getOrNull()

    private fun encodeRelease(r: Release) = JSONObject().put("id", r.browseId).put("t", r.title).put("y", r.year ?: 0)
        .put("s", r.isSingle).put("th", r.thumbnailUrl ?: "")

    private fun decodeRelease(o: JSONObject) = Release(
        o.getString("id"), o.getString("t"), o.optInt("y").takeIf { it > 0 }, o.optBoolean("s"), o.optString("th").ifBlank { null }
    )

    private fun encodeArtist(a: ArtistReleases): String = JSONObject()
        .put("id", a.channelId).put("n", a.name)
        .put("singles", JSONArray().apply { a.singles.forEach { put(encodeRelease(it)) } })
        .put("albums", JSONArray().apply { a.albums.forEach { put(encodeRelease(it)) } })
        .put("similar", JSONArray(encodeArtists(a.similar)))
        .toString()

    private fun encodeDisco(d: Discography): String = JSONObject()
        .put("a", JSONArray().apply { d.albums.forEach { put(encodeRelease(it)) } })
        .put("s", JSONArray().apply { d.singles.forEach { put(encodeRelease(it)) } })
        .put("pl", d.songsPlaylist ?: "")
        .toString()

    private fun decodeDisco(raw: String): Discography? = runCatching {
        val o = JSONObject(raw)
        Discography(o.optJSONArray("a").objects().map(::decodeRelease), o.optJSONArray("s").objects().map(::decodeRelease), o.optString("pl").ifBlank { null })
    }.getOrNull()

    private fun decodeArtist(raw: String): ArtistReleases? = runCatching {
        val o = JSONObject(raw)
        ArtistReleases(
            o.getString("id"), o.optString("n"),
            o.optJSONArray("singles").objects().map(::decodeRelease),
            o.optJSONArray("albums").objects().map(::decodeRelease),
            decodeArtists(o.optJSONArray("similar")?.toString() ?: "[]").orEmpty()
        )
    }.getOrNull()
}
