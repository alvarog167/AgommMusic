package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.recommend.HomeRecs
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.ui.FollowedArtists
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Árbol de navegación para Android Auto:
 *
 *   Raíz (pestañas en el coche)
 *    ├─ Para ti         → Cola, Recomendado, Daily Mix, Descubrimiento semanal, Radar… → canciones
 *    ├─ Recientes       → canciones
 *    ├─ Me gusta        → canciones
 *    └─ Biblioteca      → Descargas + tus playlists + Artistas → canciones
 *
 * Las canciones se identifican como "<carpeta>|<idDeVídeo>", así al tocar una sabemos de qué
 * lista viene y podemos reproducir la lista entera empezando por esa canción.
 */
@OptIn(UnstableApi::class)
class AutoLibrary(private val context: Context, private val db: PlaylistDatabaseHelper) {

    private val searchResults = ConcurrentHashMap<String, List<Song>>()

    // ------------------------------------------------------------------ Carpetas

    fun root(): MediaItem = folder(ROOT, "AgommMusic", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, gridChildren = false)

    /** Hijos de una carpeta: más carpetas o canciones. Puede tardar (perfil de artista), llamar fuera del hilo principal. */
    suspend fun children(parentId: String): List<MediaItem> = when {
        // Como mucho 4 pestañas (límite de Android Auto)
        parentId == ROOT -> listOf(
            folder(FOR_YOU, tr("Para ti"), null, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, gridChildren = true),
            folder(RECENT, tr("Recientes"), null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, playableGrid = true),
            folder(LIKED, tr("Me gusta"), null, MediaMetadata.MEDIA_TYPE_PLAYLIST),
            folder(PLAYLISTS, tr("Biblioteca"), null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, gridChildren = true)
        )
        // Lo mismo que "Hecho para ti" en el móvil: Daily Mix, Descubrimiento semanal, Radar…
        parentId == FOR_YOU -> buildList {
            val home = homeRecs()
            // La cola, lo primero: a un toque
            withContext(Dispatchers.Main) { CarQueue.current() }?.let {
                add(folder(QUEUE, tr("Cola"), it.thumbnailUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = tr("Mira y ordena lo que viene"), group = tr("Sonando")))
            }
            // Agrupado en secciones con título, como la portada de Spotify en el coche
            home.nowMix?.let { add(folder(NOW, it.title, it.coverUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = it.subtitle, group = tr("Tus mixes"))) }
            home.dailyMixes.forEach { m ->
                add(folder("$MIX_PREFIX${m.number}", m.title, m.coverUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = m.subtitle, group = tr("Tus mixes")))
            }
            if (home.discoverWeekly.isNotEmpty()) add(folder(DISCOVER, tr("Descubrimiento semanal"), home.discoverWeekly.first().thumbnailUrl,
                MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = tr("Música nueva para ti"), group = tr("Descubre")))
            if (home.releaseRadar.isNotEmpty()) add(folder(RADAR, tr("Radar de novedades"), home.releaseRadar.first().thumbnailUrl,
                MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = tr("Lo último de tus artistas"), group = tr("Descubre")))
            if (home.forYou.isNotEmpty()) add(folder(FOR_YOU_SONGS, tr("Recomendado para ti"), home.forYou.first().thumbnailUrl,
                MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = tr("Elegido según tus gustos"), group = tr("Descubre")))
            if (home.onRepeat.isNotEmpty()) add(folder(ON_REPEAT, tr("En repetición"), home.onRepeat.first().thumbnailUrl,
                MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = tr("Lo que más escuchas"), group = tr("Tus favoritas")))
            if (home.repeatRewind.isNotEmpty()) add(folder(REWIND, tr("Cápsula del tiempo"), home.repeatRewind.first().thumbnailUrl,
                MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = tr("Lo que escuchabas antes"), group = tr("Tus favoritas")))
            // Sin recomendaciones todavía: al menos tus favoritas para que la pestaña no salga vacía
            if (none { it.mediaId != QUEUE }) add(folder(LIKED, tr("Tus me gusta"), db.getLikedSongs().firstOrNull()?.thumbnailUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST))
        }
        // La que suena y las que vienen, en el orden en que van a sonar; tocar una enseña qué hacer con ella
        parentId == QUEUE -> withContext(Dispatchers.Main) { CarQueue.current() to CarQueue.upcoming() }.let { (now, next) ->
            listOfNotNull(now?.let { songItem(QUEUE, it) }) +
                next.filter { it.id != now?.id }.distinctBy { it.id }.take(100)
                    .map { folder("$QUEUE_SONG${it.id}", it.title, it.thumbnailUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = it.artist) }
        }
        // Android Auto no enseña botones junto a las canciones: lo que se puede hacer con una va en su propia lista
        parentId.startsWith(QUEUE_SONG) -> parentId.removePrefix(QUEUE_SONG).let { id ->
            listOf(
                action(DO_NOW, id, tr("Poner ahora"), com.example.mussicbrave.R.drawable.ic_widget_play),
                action(DO_NEXT, id, tr("Poner la siguiente"), com.example.mussicbrave.R.drawable.ic_car_next),
                action(DO_LAST, id, tr("Dejar para el final"), com.example.mussicbrave.R.drawable.ic_car_last),
                action(DO_REMOVE, id, tr("Quitar de la cola"), com.example.mussicbrave.R.drawable.ic_car_remove)
            )
        }
        parentId == PLAYLISTS -> buildList {
            val downloads = OfflineDownloads.downloaded.value.values.filter { it.id !in OfflineDownloads.auto.value }
            if (downloads.isNotEmpty()) {
                add(folder(DOWNLOADS, tr("Descargas"), downloads.firstOrNull()?.thumbnailUrl, MediaMetadata.MEDIA_TYPE_PLAYLIST,
                    subtitle = songsLabel(downloads.size), group = tr("Sin conexión")))
            }
            val covers = db.getPlaylistCovers(1)
            db.getAllPlaylists().forEach { p ->
                val cover = covers[p.id]?.firstOrNull()
                add(folder("$PLAYLIST_PREFIX${p.id}", p.name, cover, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = songsLabel(p.songsCount), group = tr("Tus playlists")))
            }
            if (artistFolders().isNotEmpty()) {
                add(folder(ARTISTS, tr("Artistas"), artistFolders().first().mediaMetadata.artworkUri?.getQueryParameter("u"),
                    MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, subtitle = tr("Los que sigues y los que más escuchas"), gridChildren = true, group = tr("Artistas")))
            }
        }
        parentId == ARTISTS -> artistFolders()
        else -> songsOf(parentId).map { songItem(parentId, it) }
    }

    /** Artistas que sigues + los que más escuchas (si sabemos su canal). */
    private fun artistFolders(): List<MediaItem> {
        val followed = FollowedArtists(context).artists
        val names = followed.map { it.name.lowercase() }.toSet()
        val top = homeRecs().topArtists.filter { it.channelId != null && it.name.lowercase() !in names }
        return followed.map { a ->
            folder("$ARTIST_PREFIX${a.channelId}", a.name, a.avatarUrl, MediaMetadata.MEDIA_TYPE_ARTIST, subtitle = tr("Artista"))
        } + top.map { a ->
            folder("$ARTIST_PREFIX${a.channelId}", a.name, a.song.thumbnailUrl, MediaMetadata.MEDIA_TYPE_ARTIST, subtitle = tr("Artista"))
        }
    }

    /** Recomendaciones ya calculadas por la app (se leen del disco: no gastan datos en el coche). */
    @Volatile private var cachedRecs: Pair<Long, HomeRecs>? = null

    private fun homeRecs(): HomeRecs {
        val now = System.currentTimeMillis()
        cachedRecs?.let { (time, recs) -> if (now - time < 60_000) return recs }
        return (TasteEngine.loadCached(context) ?: HomeRecs()).also { cachedRecs = now to it }
    }

    /** Llamar cuando la app recalcula las recomendaciones. */
    fun invalidateRecs() {
        cachedRecs = null
    }

    /** Canciones de una carpeta, en el orden en que deben sonar. */
    suspend fun songsOf(parentId: String): List<Song> = when {
        parentId == QUEUE -> withContext(Dispatchers.Main) { CarQueue.all() }
        parentId == RECENT -> db.getRecentHistory(50)
        parentId == LIKED -> db.getLikedSongs()
        parentId == DOWNLOADS -> OfflineDownloads.downloaded.value.values.filter { it.id !in OfflineDownloads.auto.value }.asReversed()
        parentId == NOW -> homeRecs().now?.songs.orEmpty()
        parentId == FOR_YOU_SONGS -> homeRecs().forYou
        parentId == DISCOVER -> homeRecs().discoverWeekly
        parentId == RADAR -> homeRecs().releaseRadar
        parentId == ON_REPEAT -> homeRecs().onRepeat
        parentId == REWIND -> homeRecs().repeatRewind
        parentId.startsWith(MIX_PREFIX) -> parentId.removePrefix(MIX_PREFIX).toIntOrNull()
            ?.let { n -> homeRecs().dailyMixes.firstOrNull { it.number == n }?.songs }.orEmpty()
        parentId.startsWith(PLAYLIST_PREFIX) -> parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
            ?.let { db.getSongsForPlaylist(it) }.orEmpty()
        parentId.startsWith(ARTIST_PREFIX) -> YouTubeRepository.artistAllSongs(parentId.removePrefix(ARTIST_PREFIX))
        parentId.startsWith(SEARCH_PREFIX) -> {
            val query = parentId.removePrefix(SEARCH_PREFIX)
            searchResults[query] ?: search(query)
        }
        else -> emptyList()
    }

    // ------------------------------------------------------------------ Voz: tu biblioteca por nombre

    /**
     * "Pon mi playlist Tecno Gym", "pon Me gusta", "pon Daily Mix 2", "pon mis descargas"…:
     * si lo pedido es algo de tu biblioteca, lo devolvemos en vez de buscarlo en YouTube.
     */
    suspend fun libraryMatch(query: String): List<Song>? {
        val stop = setOf("pon", "ponme", "reproduce", "escuchar", "escucha", "mi", "mis", "la", "el", "lo", "las", "los",
            tr("lista"), "playlist", "de", "en", "agommmusic", "agomm", "music", "por", "favor")
        val words = clean(query).split(" ").filter { it.isNotBlank() && it !in stop }
        if (words.isEmpty()) return null
        val q = words.joinToString(" ")
        return when {
            q in setOf("me gusta", "megusta", "favoritos", "favoritas", "canciones que me gustan", "tus me gusta", "likes") -> db.getLikedSongs()
            q.startsWith("descarga") || q == "sin conexion" -> songsOf(DOWNLOADS)
            q == "recientes" || q == "escuchado recientemente" -> songsOf(RECENT)
            q.contains("descubrimiento") -> songsOf(DISCOVER)
            q.contains("radar") || q == "novedades" -> songsOf(RADAR)
            q.contains("repeticion") -> songsOf(ON_REPEAT)
            else -> Regex("""(?:daily )?mix (\d+)""").find(q)?.let { m -> songsOf(MIX_PREFIX + m.groupValues[1]) }
                ?: db.getAllPlaylists().let { all ->
                    all.firstOrNull { clean(it.name) == q } ?: all.firstOrNull { q.length >= 3 && clean(it.name).contains(q) }
                }?.let { db.getSongsForPlaylist(it.id) }
        }?.takeIf { it.isNotEmpty() }
    }

    private fun clean(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""[^a-z0-9 ]"""), " ")
            .replace(Regex("""\s+"""), " ").trim()

    // ------------------------------------------------------------------ Búsqueda

    suspend fun search(query: String): List<Song> {
        val songs = YouTubeRepository.searchSongs(query).take(30)
        searchResults[query] = songs
        return songs
    }

    fun searchItems(query: String): List<MediaItem> =
        searchResults[query].orEmpty().map { songItem("$SEARCH_PREFIX$query", it) }

    // ------------------------------------------------------------------ Elementos

    private fun folder(
        id: String,
        title: String,
        imageUrl: String?,
        type: Int,
        subtitle: String? = null,
        gridChildren: Boolean = false,
        group: String? = null,
        playableGrid: Boolean = false
    ): MediaItem {
        val extras = Bundle().apply {
            // Título de sección bajo el que el coche agrupa este elemento
            group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
            // Cómo pinta el coche el contenido de esta carpeta: cuadrícula para listas/artistas, lista para canciones
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                if (gridChildren) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                if (playableGrid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(ArtworkProvider.uriFor(imageUrl))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(type)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun action(what: String, songId: String, title: String, icon: Int): MediaItem = MediaItem.Builder()
        .setMediaId("$what$SEP$songId")
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(false).setIsPlayable(true)
                .setArtworkUri(android.net.Uri.parse("android.resource://${context.packageName}/$icon")).build()
        )
        .build()

    private fun songItem(parentId: String, song: Song): MediaItem = MediaItem.Builder()
        .setMediaId("$parentId$SEP${song.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setSubtitle(song.artist)
                .setArtworkUri(ArtworkProvider.uriFor(song.thumbnailUrl))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .apply {
                    // Icono de "descargada" junto a las canciones que suenan sin conexión
                    if (OfflineDownloads.isDownloaded(song.id)) {
                        setExtras(Bundle().apply { putLong(EXTRA_DOWNLOAD_STATUS, STATUS_DOWNLOADED) })
                    }
                }
                .build()
        )
        .build()

    /**
     * Convierte lo que pide el coche en la cola real. Si es una canción tocada en una carpeta, devuelve
     * toda la carpeta empezando por ella. Devuelve null si no es un elemento de Android Auto.
     */
    suspend fun resolveSelection(item: MediaItem): Pair<List<Song>, Int>? {
        val id = item.mediaId
        if (SEP !in id) return null
        val parentId = id.substringBeforeLast(SEP)
        val videoId = id.substringAfterLast(SEP)
        val list = songsOf(parentId)
        val index = list.indexOfFirst { it.id == videoId }
        if (index >= 0) return list to index
        // No está en la carpeta (cambió mientras tanto): reproducimos solo esa canción con sus datos
        return listOf(
            Song(
                id = videoId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            )
        ) to 0
    }

    /** Elemento suelto por ID (el coche lo pide a veces para mostrar detalles). */
    suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == ROOT) return root()
        if (SEP in mediaId) {
            val parentId = mediaId.substringBeforeLast(SEP)
            val videoId = mediaId.substringAfterLast(SEP)
            return songsOf(parentId).firstOrNull { it.id == videoId }?.let { songItem(parentId, it) }
        }
        return children(ROOT).firstOrNull { it.mediaId == mediaId }
            ?: children(FOR_YOU).firstOrNull { it.mediaId == mediaId }
            ?: children(PLAYLISTS).firstOrNull { it.mediaId == mediaId }
            ?: children(ARTISTS).firstOrNull { it.mediaId == mediaId }
    }

    companion object {
        const val ROOT = "root"
        const val RECENT = "recent"
        const val LIKED = "liked"
        const val PLAYLISTS = "playlists"
        const val DOWNLOADS = "downloads"
        const val QUEUE = "queue"
        // Una canción de la cola y lo que se puede hacer con ella
        const val QUEUE_SONG = "queue-song:"
        const val DO = "queue-do:"
        const val DO_NOW = "${DO}now"
        const val DO_NEXT = "${DO}next"
        const val DO_LAST = "${DO}last"
        const val DO_REMOVE = "${DO}remove"
        const val ARTISTS = "artists"
        const val FOR_YOU = "foryou"
        const val FOR_YOU_SONGS = "foryou-songs"
        const val NOW = "now-mix"
        const val DISCOVER = "discover"
        const val RADAR = "radar"
        const val ON_REPEAT = "onrepeat"
        const val REWIND = "rewind"
        const val MIX_PREFIX = "mix:"
        const val PLAYLIST_PREFIX = "playlist:"
        const val ARTIST_PREFIX = "artist:"
        const val SEARCH_PREFIX = "search:"
        const val SEP = "|"
        // Claves del sistema para marcar contenido descargado (MediaDescriptionCompat)
        private const val EXTRA_DOWNLOAD_STATUS = "android.media.extra.DOWNLOAD_STATUS"
        private const val STATUS_DOWNLOADED = 2L
    }
}
