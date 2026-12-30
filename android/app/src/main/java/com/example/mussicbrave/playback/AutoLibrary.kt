package com.example.mussicbrave.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.example.mussicbrave.ArtistSummary
import com.example.mussicbrave.Ask
import com.example.mussicbrave.Categories
import com.example.mussicbrave.Episode
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Faces
import com.example.mussicbrave.Folders
import com.example.mussicbrave.Pins
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Podcast
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Smart
import com.example.mussicbrave.Station
import com.example.mussicbrave.Stations
import com.example.mussicbrave.radioTopics
import com.example.mussicbrave.R
import com.example.mussicbrave.Song
import com.example.mussicbrave.Voice
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.episodeLabel
import com.example.mussicbrave.episodesFrom
import com.example.mussicbrave.listsLabel
import com.example.mussicbrave.recommend.HomeRecs
import com.example.mussicbrave.recommend.Release
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.theme.Accent
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lo que se ve en Android Auto:
 *
 *   Raíz (pestañas en el coche)
 *    ├─ Inicio          → lo de siempre a un toque, episodios a medias, tus mixes, lo nuevo, tus artistas y géneros
 *    ├─ Recientes       → canciones
 *    ├─ Me gusta        → canciones
 *    └─ Biblioteca      → descargas, carpetas, playlists, artistas y pódcasts
 *
 * Las canciones se identifican como "<carpeta>|<idDeVídeo>", así al tocar una sabemos de qué
 * lista viene y podemos reproducir la lista entera empezando por esa canción.
 */
@OptIn(UnstableApi::class)
class AutoLibrary(private val context: Context, private val db: PlaylistDatabaseHelper) {

    /** Lo que se ha encontrado al buscar: lo tuyo que se llama así, el artista y las canciones. */
    private class Results(val own: List<Playlist>, val shows: List<Podcast>, val style: Pair<String, List<Song>>?, val artist: ArtistSummary?, val albums: List<Pair<Release, String>>, val songs: List<Song>)
    private val searchResults = ConcurrentHashMap<String, Results>()
    /** Los episodios de los pódcasts que se han abierto. */
    private val pages = ConcurrentHashMap<String, Pair<Podcast, List<Episode>>>()

    // ------------------------------------------------------------------ Carpetas

    fun root(): MediaItem = folder(ROOT, "AgommMusic", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, gridChildren = false)

    /** Lo que se ofrece en la tarjeta pequeña del coche: recomendaciones y lo último que sonaba. */
    fun suggestions(): MediaItem = folder(SUGGESTED, tr("Para ti"), null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, playableGrid = true)
    fun last(): MediaItem = folder(LAST, tr("Recientes"), null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, playableGrid = true)

    /** Hijos de una carpeta: más carpetas o canciones. Puede tardar (perfil de artista), llamar fuera del hilo principal. */
    suspend fun children(parentId: String): List<MediaItem> = when {
        // Como mucho 4 pestañas (límite de Android Auto). El tipo tiene que ser «de todo»: si dice «playlists», el coche esconde lo que se puede tocar
        parentId == ROOT -> listOf(
            folder(FOR_YOU, tr("Inicio"), icon(R.drawable.ic_car_home), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, gridChildren = true, playableGrid = true),
            folder(RECENT, tr("Recientes"), icon(R.drawable.ic_car_recent), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, playableGrid = true),
            folder(LIKED, tr("Me gusta"), icon(R.drawable.ic_car_heart), MediaMetadata.MEDIA_TYPE_PLAYLIST),
            folder(PLAYLISTS, tr("Biblioteca"), icon(R.drawable.ic_car_library), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, gridChildren = true)
        )
        parentId == FOR_YOU -> home()
        parentId == SUGGESTED -> suggested()
        parentId == LAST -> saved()?.let { listOf(songItem(LAST, it.queue[it.index])) }.orEmpty()
        // La que suena y las que vienen, en el orden en que van a sonar; tocar una enseña qué hacer con ella
        parentId == QUEUE -> withContext(Dispatchers.Main) { CarQueue.current() to CarQueue.upcoming() }.let { (now, next) ->
            listOfNotNull(now?.let { songItem(QUEUE, it, tr("Sonando")) }) +
                next.filter { it.id != now?.id }.distinctBy { it.id }.take(100)
                    .map { folder("$QUEUE_SONG${it.id}", it.title, ArtworkProvider.uriFor(it.thumbnailUrl), MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle = it.artist, group = tr("A continuación")) }
        }
        // Android Auto no enseña botones junto a las canciones: lo que se puede hacer con una va en su propia lista
        parentId.startsWith(QUEUE_SONG) -> parentId.removePrefix(QUEUE_SONG).let { id ->
            listOf(
                action(DO_NOW, id, tr("Poner ahora"), R.drawable.ic_car_play),
                action(DO_NEXT, id, tr("Poner la siguiente"), R.drawable.ic_car_next),
                action(DO_LAST, id, tr("Dejar para el final"), R.drawable.ic_car_last),
                action(DO_REMOVE, id, tr("Quitar de la cola"), R.drawable.ic_car_remove)
            )
        }
        parentId == PLAYLISTS -> library()
        parentId.startsWith(FOLDER_PREFIX) -> lists().filter { it.second == parentId.removePrefix(FOLDER_PREFIX) }.map { it.first }
        parentId == ARTISTS -> artists().map { artistItem(it) }
        parentId == RADIO -> {
            val all = stations(); val top = tr("Las más oídas")
            // Lo tuyo, los temas (en carpetas) y, al final, las más oídas de aquí
            all.filter { it.second != top }.map { (s, group) -> stationItem(s, group) } +
                listOfNotNull(Stations.aired.takeIf { it.isNotEmpty() }?.let { folder(AIRED, tr("Lo que ha sonado"), CarArt.queue(null), MediaMetadata.MEDIA_TYPE_PLAYLIST, songsLabel(it.size), group = tr("Por temas")) }) +
                radioTopics().map { (name, tag) -> folder("$TOPIC_PREFIX$tag", name, CarArt.station(name), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS, group = tr("Por temas"), playableGrid = true) } +
                all.filter { it.second == top }.map { (s, group) -> stationItem(s, group) }
        }
        parentId.startsWith(TOPIC_PREFIX) -> topic(parentId).map { stationItem(it, null, parentId) }
        parentId == AIRED -> Stations.aired.map { a -> songItem(AIRED, Song(airedId(a), a.title, a.artist, "")) }
        parentId.startsWith(PODCAST_PREFIX) -> episodes(parentId)?.let { (show, list) -> list.take(60).map { episodeItem(parentId, it, Podcasts.heard[it.song.id], show) } }.orEmpty()
        else -> songsOf(parentId).let { songs ->
            // Barajar la lista, lo primero, como el botón de la app
            listOfNotNull(songs.takeIf { it.size > 3 && parentId != RECENT }?.let { mixed(parentId, it.size) }) + songs.map { songItem(parentId, it) }
        }
    }

    /** Como la portada de la app, por secciones. */
    private suspend fun home(): List<MediaItem> = buildList {
        val home = homeRecs()
        val hello = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 6..12 -> tr("Buenos días"); in 13..20 -> tr("Buenas tardes"); else -> tr("Buenas noches") }
        // La cola, lo primero: a un toque
        withContext(Dispatchers.Main) { CarQueue.current() }?.let {
            add(folder(QUEUE, tr("Cola"), CarArt.queue(it.thumbnailUrl), MediaMetadata.MEDIA_TYPE_PLAYLIST, tr("Mira y ordena lo que viene"), group = hello))
        }
        add(liked(hello))
        val downloads = OfflineDownloads.music
        if (downloads.isNotEmpty()) add(downloaded(downloads.size, hello))
        lists().take(if (size == 3) 3 else 4).forEach { (p, _) -> add(p.buildUpon().setMediaMetadata(p.mediaMetadata.buildUpon().setExtras(Bundle(p.mediaMetadata.extras).apply { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, hello) }).build()).build()) }

        Podcasts.started.take(4).forEach { h -> add(episodeItem(STARTED, Episode(h.song, (h.length / 1000).toInt(), ""), h, h.show, tr("Seguir escuchando"))) }

        // La radio: lo último y lo guardado, a un toque; dentro, las demás
        val fm = (Stations.recent.take(2) + Stations.mine).distinctBy { it.id }.take(3)
        val live = tr("Radio en directo"); fm.forEach { add(stationItem(it, live)) }
        add(radio(live, if (fm.isEmpty()) tr("Elige una emisora") else tr("Ver todas")))

        val mixes = tr("Tus mixes")
        home.nowMix?.let { add(list(NOW, it.title, it.subtitle, mixes, CarArt.mix(tr("Para"), it.title.substringAfter(tr("Para ")), it.coverUrl, Accent.current))) }
        home.dailyMixes.forEach { m -> add(list("$MIX_PREFIX${m.number}", m.title, m.subtitle, mixes, CarArt.mix(m.title, "", m.coverUrl, mixColor(m.number)))) }

        val new = tr("Descubre")
        val seen = (home.dailyMixes.map { it.coverUrl } + home.nowMix?.coverUrl).toMutableSet() // que no salga dos veces la misma foto
        fun one(id: String, songs: List<Song>, name: String, about: String, group: String, first: String, second: String, color: Long) {
            val cover = (songs.take(12).firstOrNull { it.thumbnailUrl !in seen } ?: songs.firstOrNull() ?: return).thumbnailUrl; seen += cover
            add(list(id, name, about, group, CarArt.mix(first, second, cover, Color(color))))
        }
        one(DISCOVER, home.discoverWeekly, tr("Descubrimiento semanal"), tr("Música nueva para ti"), new, tr("Descubrimiento"), tr("semanal"), 0xFF1A6B8A)
        one(RADAR, home.releaseRadar, tr("Radar de novedades"), tr("Lo último de tus artistas"), new, tr("Radar de"), tr("novedades"), 0xFF0D8C6E)
        one(FOR_YOU_SONGS, home.forYou, tr("Recomendado para ti"), tr("Elegido según tus gustos"), new, tr("Para"), tr("ti"), 0xFF5B3FD6)
        val best = tr("Tus favoritas")
        one(ON_REPEAT, home.onRepeat, tr("En repetición"), tr("Lo que más escuchas"), best, tr("En"), tr("repetición"), 0xFFD7265F)
        one(REWIND, home.repeatRewind, tr("Cápsula del tiempo"), tr("Lo que escuchabas antes"), best, tr("Cápsula"), tr("del tiempo"), 0xFFE0751A)
        home.memory?.let { add(list(MEMORY, it.title, it.subtitle, best, CarArt.mix(tr("Por estas fechas"), it.title.replaceFirstChar { c -> c.lowercase() }, it.coverUrl, Color(0xFF7A4FBF)))) }

        artists().take(6).forEach { add(artistItem(it, tr("Tus artistas"))) }
        Categories.forEachIndexed { i, g -> add(folder("$GENRE_PREFIX$i", g.title, CarArt.genre(i, g.title, g.color, g.coverUrl), MediaMetadata.MEDIA_TYPE_PLAYLIST, group = tr("Explora géneros"))) }
    }

    /** Lo de la portada que suena con solo tocarlo, sin entrar en ninguna lista: lo hecho para ti, delante. */
    private suspend fun suggested(): List<MediaItem> {
        val yours = setOf(tr("Seguir escuchando"), tr("Tus mixes"), tr("Descubre"), tr("Tus favoritas"))
        fun group(i: MediaItem) = i.mediaMetadata.extras?.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE).orEmpty()
        return home().filter { i -> i.mediaId != QUEUE && listOf(ARTIST_PREFIX, GENRE_PREFIX).none { i.mediaId.startsWith(it) } }.sortedBy { if (group(it) in yours) 0 else 1 }.map { i ->
            if (i.mediaMetadata.isPlayable == true) i
            else i.buildUpon().setMediaId("${i.mediaId}$SEP$MIXED").setMediaMetadata(i.mediaMetadata.buildUpon().setIsBrowsable(false).setIsPlayable(true).build()).build()
        }
    }

    /** Lo que sonaba la última vez. */
    private fun saved() = PlaybackStore(context).load()?.takeIf { it.index in it.queue.indices }

    private suspend fun library(): List<MediaItem> = buildList {
        val lists = lists(); val yours = tr("Tus playlists")
        val downloads = OfflineDownloads.music
        if (downloads.isNotEmpty()) add(downloaded(downloads.size, yours))
        files().let { if (it.isNotEmpty()) add(list(FILES, tr("Música de este móvil"), songsLabel(it.size), yours, CarArt.files())) }
        Folders.all.forEach { f ->
            val n = lists.count { it.second == f.id }
            if (n > 0) add(folder("$FOLDER_PREFIX${f.id}", f.name, CarArt.folder(), MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, listsLabel(n), gridChildren = true, group = yours))
        }
        lists.filter { it.second == null }.forEach { add(it.first) }
        Smart.all.forEach { add(list("$SMART_PREFIX${it.id}", it.name, tr("Playlist inteligente"), yours, CarArt.smart())) }
        com.example.mussicbrave.Discs.all.take(40).forEach { add(list("$ALBUM_PREFIX${it.src}", it.name, it.about, yours, ArtworkProvider.uriFor(it.cover, true))) }
        if (none { it.mediaId != DOWNLOADS && it.mediaId != FILES }) add(liked(yours)) // que no salga vacía
        val all = artists()
        // Con muchos, los primeros y una carpeta con todos
        all.take(if (all.size > 12) 8 else 12).forEach { add(artistItem(it, tr("Artistas"))) }
        if (all.size > 12) add(folder(ARTISTS, tr("Ver todos"), CarArt.mosaic(all.drop(8).mapNotNull { it.second }), MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, tr("Los que sigues y los que más escuchas"), gridChildren = true, group = tr("Artistas")))
        Podcasts.followed.forEach { p -> add(folder("$PODCAST_PREFIX${p.id}", p.name, CarArt.podcast(p.cover), MediaMetadata.MEDIA_TYPE_PODCAST, p.author, group = tr("Pódcasts"))) }
        add(radio(tr("Radio"), tr("Radio en directo")))
    }

    private fun radio(group: String, name: String) = folder(RADIO, name, CarArt.station(), MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS, group = group, playableGrid = true)

    /** Las emisoras, y en qué apartado va cada una: las tuyas, las últimas y las más oídas del país. */
    private suspend fun stations(): List<Pair<Station, String>> {
        val top = tr("Las más oídas"); val all = Stations.mine.map { it to tr("Tus emisoras") } + Stations.recent.map { it to tr("Escuchadas hace poco") } + Stations.top().orEmpty().take(30).map { it to top }
        return all.distinctBy { it.first.id }.also { l -> Stations.know(l.map { it.first }.reversed()) }
    }

    /** Las emisoras de un tema: noticias, deportes… */
    private suspend fun topic(id: String): List<Station> = Stations.topic(id.removePrefix(TOPIC_PREFIX)).orEmpty().take(40).also { Stations.know(it.reversed()) }
    private fun airedId(a: Stations.Aired) = "dicha" + a.text.hashCode()

    private fun stationItem(s: Station, group: String?, parent: String = RADIO): MediaItem = MediaItem.Builder().setMediaId("$parent$SEP${s.song.id}").setMediaMetadata(
        MediaMetadata.Builder().setTitle(s.name).setDisplayTitle(s.name).setArtist(s.place).setSubtitle(s.place).setArtworkUri(CarArt.station(s.name))
            .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .setExtras(Bundle().apply { group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) } }).build()
    ).build()

    private fun liked(group: String) = list(LIKED, tr("Tus me gusta"), songsLabel(db.getLikedSongs().size), group, CarArt.liked())
    private suspend fun files(): List<Song> = withContext(Dispatchers.IO) { com.example.mussicbrave.LocalMusic.load(context) }

    private fun downloaded(n: Int, group: String) = list(DOWNLOADS, tr("Descargas"), songsLabel(n), group, CarArt.downloads())

    /** Tus playlists, y en qué carpeta está cada una. */
    private fun lists(): List<Pair<MediaItem, String?>> {
        val all = db.getAllPlaylists(); val placed = Folders.placed(); val uids = db.uids(all.map { it.id })
        val covers = Faces.over(db.getPlaylistCovers(4), uids)
        return Pins.first(all) { uids[it.id] }.map { p -> list("$PLAYLIST_PREFIX${p.id}", p.name, songsLabel(p.songsCount), tr("Tus playlists"), CarArt.mosaic(covers[p.id].orEmpty())) to placed[uids[p.id]] }
    }

    /** Artistas que sigues + los que más escuchas (si sabemos su canal): canal, foto y nombre. */
    private fun artists(): List<Triple<String, String?, String>> {
        val followed = FollowedArtists(context).artists
        val names = followed.map { it.name.lowercase() }.toSet()
        return followed.map { Triple(it.channelId, it.avatarUrl, it.name) } +
            homeRecs().topArtists.filter { it.channelId != null && it.name.lowercase() !in names }.map { Triple(it.channelId!!, it.song.thumbnailUrl, it.name) }
    }

    private fun artistItem(a: Triple<String, String?, String>, group: String? = null) =
        folder("$ARTIST_PREFIX${a.first}", a.third, CarArt.round(a.second), MediaMetadata.MEDIA_TYPE_ARTIST, subtitle = tr("Artista"), group = group)

    private suspend fun episodes(id: String): Pair<Podcast, List<Episode>>? = pages[id] ?: run {
        val show = Podcasts.followed.firstOrNull { PODCAST_PREFIX + it.id == id } ?: return null
        Podcasts.page(show)?.episodes?.takeIf { it.isNotEmpty() }?.let { (show to it).also { p -> pages[id] = p } }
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
        pages.clear(); smart.clear()
    }

    /** Canciones de una carpeta, en el orden en que deben sonar. */
    suspend fun songsOf(parentId: String): List<Song> = when {
        parentId == QUEUE -> withContext(Dispatchers.Main) { CarQueue.all() }
        parentId == RADIO -> stations().map { it.first.song }
        parentId.startsWith(TOPIC_PREFIX) -> topic(parentId).map { it.song }
        parentId.startsWith(SMART_PREFIX) -> Smart.get(parentId.removePrefix(SMART_PREFIX))?.let { r -> smart.getOrPut(r) { com.example.mussicbrave.ui.smartSongs(r, db) } }.orEmpty()
        parentId == RECENT -> db.getRecentHistory(50)
        parentId == LIKED -> db.getLikedSongs()
        parentId == DOWNLOADS -> OfflineDownloads.music.asReversed()
        parentId == FILES -> files()
        parentId == STARTED -> Podcasts.started.map { it.song }
        parentId == NOW -> homeRecs().now?.songs.orEmpty()
        parentId == FOR_YOU_SONGS -> homeRecs().forYou
        parentId == DISCOVER -> homeRecs().discoverWeekly
        parentId == RADAR -> homeRecs().releaseRadar
        parentId == ON_REPEAT -> homeRecs().onRepeat
        parentId == REWIND -> homeRecs().repeatRewind
        parentId == MEMORY -> homeRecs().memory?.songs.orEmpty()
        parentId.startsWith(MIX_PREFIX) -> parentId.removePrefix(MIX_PREFIX).toIntOrNull()
            ?.let { n -> homeRecs().dailyMixes.firstOrNull { it.number == n }?.songs }.orEmpty()
        parentId.startsWith(PLAYLIST_PREFIX) -> parentId.removePrefix(PLAYLIST_PREFIX).toLongOrNull()
            ?.let { db.getSongsForPlaylist(it) }.orEmpty()
        // Las más escuchadas del artista; si no se pueden saber, todas
        parentId.startsWith(ARTIST_PREFIX) -> parentId.removePrefix(ARTIST_PREFIX).let { id ->
            YouTubeMusic.artistTop(id).map { it.song }.ifEmpty { YouTubeRepository.artistAllSongs(id) }
        }
        parentId.startsWith(GENRE_PREFIX) -> parentId.removePrefix(GENRE_PREFIX).toIntOrNull()?.let(Categories::getOrNull)
            ?.let { g -> genres[g.searchQuery] ?: YouTubeMusic.genre(g).also { if (it.isNotEmpty()) genres[g.searchQuery] = it } }.orEmpty()
        parentId.startsWith(PODCAST_PREFIX) -> episodes(parentId)?.second?.map { it.song }.orEmpty()
        parentId.startsWith(ALBUM_PREFIX) -> com.example.mussicbrave.YouTubeRepository.discSongs(parentId.removePrefix(ALBUM_PREFIX))
        parentId.startsWith(STYLE_PREFIX) -> YouTubeMusic.mood(parentId.removePrefix(STYLE_PREFIX))?.second.orEmpty()
        parentId.startsWith(SEARCH_PREFIX) -> parentId.removePrefix(SEARCH_PREFIX).let { (searchResults[it] ?: look(it))?.songs.orEmpty() }
        else -> emptyList()
    }

    /** Las playlists inteligentes que se han abierto: al tocar una canción, la lista tiene que seguir siendo la que se veía. */
    private val smart = ConcurrentHashMap<Smart.Rule, List<Song>>()

    /** Las canciones de cada género que se ha abierto: al tocar una, la lista tiene que ser la misma. */
    private val genres = ConcurrentHashMap<String, List<Song>>()

    // ------------------------------------------------------------------ Búsqueda

    suspend fun search(query: String): List<Song> = look(query)?.songs.orEmpty()

    /** Busca y devuelve cuántas cosas ha encontrado. */
    suspend fun searchAll(query: String): Int? = look(query)?.run { own.size + shows.size + albums.size + songs.size + listOfNotNull(style, artist).size }

    @Volatile private var typed = "" to 0L
    private var seeking: Pair<String, Deferred<Results>>? = null
    private val searches = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Mientras se escribe, el coche pide cada letra: solo se busca lo último, y una vez aunque lo pida dos. null: ya se está buscando otra cosa. */
    private suspend fun look(query: String): Results? {
        val now = SystemClock.elapsedRealtime(); val typing = typed.first != query && now - typed.second < 1500
        typed = query to now
        if (typing) delay(400)
        if (typed.first != query) return null
        searchResults[query]?.let { return it }
        val job = synchronized(searches) {
            seeking?.takeIf { it.first == query && it.second.isActive }?.second ?: searches.async { seek(query) }.also { seeking?.second?.cancel(); seeking = query to it }
        }
        // Se cancela si mientras tanto se busca otra cosa
        return try { job.await() } catch (e: CancellationException) { currentCoroutineContext().ensureActive(); null }
    }

    private suspend fun seek(query: String): Results {
        val said = Voice.plain(query)
        val own = if (said.length < 2) emptyList() else db.getAllPlaylists().filter { p -> Voice.plain(p.name).let { it.isNotEmpty() && (said in it || it in said) } }
        val shows = if (said.length < 3) emptyList() else Podcasts.followed.filter { said in Voice.plain(it.name) }.take(3)
        val ask = Voice.parse(query, Lang.en); val mood = ask.kind == Ask.Kind.MOOD
        var discs = emptyList<Pair<Release, String>>(); var style: Pair<String, List<Song>>? = null
        // Las canciones, de YouTube Music, que son las buenas y con portada; el artista, y si falla lo otro, de YouTube
        val (tracks, found) = coroutineScope {
            val music = async { runCatching { YouTubeMusic.searchSongs(query, 20).map { it.song } }.getOrDefault(emptyList()) }
            val web = if (mood) null else async { runCatching { YouTubeRepository.search(query) }.getOrNull() }
            // «Baladas», «música para dormir»: una lista de eso; si no, los discos que se llaman así o son de quien se busca
            if (mood) launch { style = withTimeoutOrNull(5000) { runCatching { YouTubeMusic.mood(ask.what) }.getOrNull() } }
            else launch { discs = runCatching { YouTubeMusic.searchAlbums(query).take(5) }.getOrDefault(emptyList()) }
            music.await() to web?.await()
        }
        val songs = tracks.ifEmpty { (if (mood) runCatching { YouTubeRepository.search(query) }.getOrNull() else found)?.songs.orEmpty() }.distinctBy { it.id }
            // Sin internet, al menos lo tuyo que se parece
            .ifEmpty { (OfflineDownloads.music + db.getLikedSongs()).distinctBy { it.id }.filter { s -> said in Voice.plain(s.title) || said in Voice.plain(s.artist) } }
        return Results(own.take(4), shows, style, found?.artist.takeIf { style == null }, discs, songs.take(30)).also { if (songs.isNotEmpty()) searchResults[query] = it }
    }

    suspend fun searchItems(query: String): List<MediaItem> = (searchResults[query] ?: look(query))?.let { r ->
        val covers = if (r.own.isEmpty()) emptyMap() else Faces.over(db.getPlaylistCovers(4), db.uids(r.own.map { it.id }))
        r.own.map { p -> list("$PLAYLIST_PREFIX${p.id}", p.name, songsLabel(p.songsCount), tr("Tus playlists"), CarArt.mosaic(covers[p.id].orEmpty())) } +
            r.shows.map { p -> folder("$PODCAST_PREFIX${p.id}", p.name, CarArt.podcast(p.cover), MediaMetadata.MEDIA_TYPE_PODCAST, p.author, group = tr("Pódcasts")) } +
            listOfNotNull(r.style?.let { (name, songs) -> list("$STYLE_PREFIX${Voice.parse(query, Lang.en).what}", name, songsLabel(songs.size), tr("Playlists"), CarArt.mosaic(songs.map { it.thumbnailUrl }.distinct().take(4))) }) +
            listOfNotNull(r.artist?.let { artistItem(Triple(it.channelId, it.avatarUrl, it.name), tr("Artistas")) }) +
            r.albums.map { (a, about) -> list("$ALBUM_PREFIX${a.browseId}", a.title, about, tr("Álbumes"), a.thumbnailUrl?.let { ArtworkProvider.uriFor(it, true) }) } +
            r.songs.map { songItem("$SEARCH_PREFIX$query", it, tr("Canciones")) }
    }.orEmpty()

    // ------------------------------------------------------------------ Elementos

    private fun icon(id: Int) = CarArt.icon(context, id)

    /** Una lista de canciones con su portada. */
    private fun list(id: String, title: String, subtitle: String?, group: String, art: Uri?) =
        folder(id, title, art, MediaMetadata.MEDIA_TYPE_PLAYLIST, subtitle, group = group)

    private fun folder(
        id: String,
        title: String,
        art: Uri?,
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
                    .setArtworkUri(art)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(type)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    /** «Aleatorio»: pone la lista entera barajada. */
    private fun mixed(parentId: String, n: Int): MediaItem = MediaItem.Builder().setMediaId("$parentId$SEP$MIXED").setMediaMetadata(
        MediaMetadata.Builder().setTitle(tr("Aleatorio")).setSubtitle(songsLabel(n)).setArtworkUri(CarArt.shuffle())
            .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()
    ).build()

    /** Un episodio, con lo que llevas oído. */
    private fun episodeItem(parentId: String, e: Episode, h: Podcasts.Heard?, show: Podcast?, group: String? = null): MediaItem = MediaItem.Builder().setMediaId("$parentId$SEP${e.song.id}").setMediaMetadata(
        // Con «displayTitle», el coche enseña el subtítulo en vez del nombre del pódcast
        MediaMetadata.Builder().setTitle(e.song.title).setDisplayTitle(e.song.title).setArtist(show?.name ?: e.song.artist)
            .setSubtitle(listOf(if (group != null) show?.name.orEmpty() else "", episodeLabel(e, h)).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { e.song.artist })
            .setArtworkUri(if (group != null) CarArt.podcast(e.song.thumbnailUrl) else ArtworkProvider.uriFor("https://i.ytimg.com/vi/${e.song.id}/hqdefault.jpg"))
            .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
            .setExtras(Bundle().apply {
                group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
                val part = h?.part ?: 0f
                putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, when { h?.done == true -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED; part > 0 -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED; else -> MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED })
                if (part > 0) putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, part.toDouble())
                if (OfflineDownloads.isDownloaded(e.song.id)) putLong(EXTRA_DOWNLOAD_STATUS, STATUS_DOWNLOADED)
            }).build()
    ).build()

    private fun action(what: String, songId: String, title: String, icon: Int): MediaItem = MediaItem.Builder()
        .setMediaId("$what$SEP$songId")
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(false).setIsPlayable(true)
                .setArtworkUri(icon(icon)).build()
        )
        .build()

    private fun songItem(parentId: String, song: Song, group: String? = null): MediaItem = MediaItem.Builder()
        .setMediaId("$parentId$SEP${song.id}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setSubtitle(song.artist)
                .setArtworkUri(ArtworkProvider.uriFor(song.thumbnailUrl, parentId == RECENT)) // las recientes van en grande
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply {
                    group?.let { putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, it) }
                    // Icono de "descargada" junto a las canciones que suenan sin conexión
                    if (OfflineDownloads.isDownloaded(song.id)) putLong(EXTRA_DOWNLOAD_STATUS, STATUS_DOWNLOADED)
                })
                .build()
        )
        .build()

    /** Lo que tiene que sonar: las canciones, por cuál empezar y por dónde ([at], en ms). [mixed]: barajadas. */
    class Picked(val songs: List<Song>, val index: Int, val at: Long = 0, val mixed: Boolean = false)

    /**
     * Convierte lo que pide el coche en la cola real. Si es una canción tocada en una carpeta, devuelve
     * toda la carpeta empezando por ella. Devuelve null si no es un elemento de Android Auto.
     */
    suspend fun resolveSelection(item: MediaItem): Picked? {
        val id = item.mediaId
        if (SEP !in id) return null
        val parentId = id.substringBeforeLast(SEP)
        val videoId = id.substringAfterLast(SEP)
        // De un pódcast suena ese episodio, por donde lo dejaste, y los que salieron después
        if (parentId == STARTED) Podcasts.started.firstOrNull { it.song.id == videoId }?.let { return Picked(listOf(it.song), 0, Podcasts.resumeAt(videoId)) }
        if (parentId.startsWith(PODCAST_PREFIX)) episodes(parentId)?.let { (show, list) ->
            val queue = episodesFrom(list, list.firstOrNull { it.song.id == videoId } ?: return@let)
            withContext(Dispatchers.Main) { Podcasts.know(queue, show) }
            return Picked(queue.map { it.song }, 0, Podcasts.resumeAt(videoId))
        }
        // En la portada solo se ven tres: esas suenan sin esperar a internet
        if (parentId == RADIO) Stations.known(videoId)?.let { s ->
            val yours = (Stations.mine + Stations.recent).distinctBy { it.id }
            val list = if (yours.any { it.id == s.id }) yours else stations().map { it.first }.ifEmpty { listOf(s) }
            return Picked(list.map { it.song }, list.indexOfFirst { it.id == s.id }.coerceAtLeast(0))
        }
        // «Radio en directo» de un toque: la última que oíste y, si no, la más oída; las emisoras no se barajan
        if (parentId == RADIO && videoId == MIXED) return songsOf(RADIO).takeIf { it.isNotEmpty() }?.let { l -> Picked(l, Stations.recent.firstOrNull()?.let { r -> l.indexOfFirst { it.id == r.song.id } }?.coerceAtLeast(0) ?: 0) }
        // Una canción que dijo la emisora: se busca ahora, y detrás siguen otras parecidas
        if (parentId == AIRED) return Stations.aired.firstOrNull { airedId(it) == videoId }?.let { Stations.track(it) }?.let { Picked(listOf(it), 0) }
        if (parentId == LAST) saved()?.let { return Picked(it.queue, it.index, it.positionMs) }
        val list = songsOf(parentId)
        if (videoId == MIXED) return if (list.isEmpty()) null else Picked(list, com.example.mussicbrave.Shuffle.start(list), mixed = true)
        val index = list.indexOfFirst { it.id == videoId }
        if (index >= 0) return Picked(list, index)
        // No está en la carpeta (cambió mientras tanto): reproducimos solo esa canción con sus datos
        return Picked(listOf(
            Song(
                id = videoId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            )
        ), 0)
    }

    /** Elemento suelto por ID (el coche lo pide a veces para mostrar detalles). */
    suspend fun item(mediaId: String): MediaItem? {
        if (mediaId == ROOT) return root()
        if (SEP in mediaId) {
            val parentId = mediaId.substringBeforeLast(SEP)
            val videoId = mediaId.substringAfterLast(SEP)
            if (parentId == RADIO || parentId.startsWith(TOPIC_PREFIX)) return Stations.known(videoId)?.let { stationItem(it, tr("Radio en directo"), parentId) }
            if (parentId == AIRED) return children(AIRED).firstOrNull { it.mediaId == mediaId }
            if (parentId == STARTED || parentId.startsWith(PODCAST_PREFIX) || videoId == MIXED) return children(if (parentId == STARTED) FOR_YOU else parentId).firstOrNull { it.mediaId == mediaId }
            return songsOf(parentId).firstOrNull { it.id == videoId }?.let { songItem(parentId, it) }
        }
        return listOf(ROOT, FOR_YOU, PLAYLISTS, ARTISTS).firstNotNullOfOrNull { p -> children(p).firstOrNull { it.mediaId == mediaId } }
            ?: lists().firstOrNull { it.first.mediaId == mediaId }?.first
    }

    companion object {
        const val ROOT = "root"
        private const val SUGGESTED = "suggested"
        private const val LAST = "last"
        const val RECENT = "recent"
        const val LIKED = "liked"
        const val PLAYLISTS = "playlists"
        const val DOWNLOADS = "downloads"
        const val FILES = "files"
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
        const val MEMORY = "memory"
        const val MIX_PREFIX = "mix:"
        const val PLAYLIST_PREFIX = "playlist:"
        const val ARTIST_PREFIX = "artist:"
        const val SEARCH_PREFIX = "search:"
        const val GENRE_PREFIX = "genre:"
        const val PODCAST_PREFIX = "podcast:"
        private const val SMART_PREFIX = "smart:"
        const val RADIO = "radio"
        const val TOPIC_PREFIX = "radio-topic:"
        /** Las canciones que han dicho las emisoras. */
        const val AIRED = "radio-aired"
        private const val ALBUM_PREFIX = "album:"
        private const val STYLE_PREFIX = "style:"
        const val FOLDER_PREFIX = "folder:"
        /** Los episodios que dejaste a medias. */
        const val STARTED = "started"
        /** En vez de una canción, la lista entera barajada. */
        const val MIXED = "~mixed"
        /** Los colores de los Daily Mix, los mismos que en la portada de la app. */
        private val MIX_COLORS = longArrayOf(0xFF1E3264, 0xFFE8115B, 0xFF148A08, 0xFFBA5D07, 0xFF8D67AB, 0xFF477D95, 0xFFB02897, 0xFF0D73EC, 0xFFE1118C, 0xFF537AA1)
        private fun mixColor(n: Int) = Color(MIX_COLORS[(n - 1).mod(MIX_COLORS.size)])
        const val SEP = "|"
        // Claves del sistema para marcar contenido descargado (MediaDescriptionCompat)
        private const val EXTRA_DOWNLOAD_STATUS = "android.media.extra.DOWNLOAD_STATUS"
        private const val STATUS_DOWNLOADED = 2L
    }
}
