package com.example.mussicbrave.recommend

import com.example.mussicbrave.ui.heard
import com.example.mussicbrave.tr
import android.content.Context
import com.example.mussicbrave.Categories
import com.example.mussicbrave.Hidden
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.primaryArtist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import kotlin.random.Random
import kotlin.math.pow

/** Un "Daily Mix": tus canciones de un grupo de artistas parecidos + recomendaciones de ese estilo. */
data class DailyMix(val number: Int, val artists: List<String>, val coverUrl: String, val songs: List<Song>) {
    val title get() = "Daily Mix $number"
    val subtitle get() = when (artists.size) {
        0 -> tr("Tu mezcla diaria")
        1 -> tr("{0} y más", artists[0])
        else -> artists.take(3).joinToString(", ") + tr(" y más")
    }
}

/** Lo que apetece a esta hora («Para esta tarde»…). Solo vale para el día y la parte del día de [key]. */
data class NowMix(val key: String, val title: String, val subtitle: String, val coverUrl: String, val songs: List<Song>)

data class TopArtist(val name: String, val channelId: String?, val song: Song, val score: Double)

/** Fila "Porque escuchaste…" o "Fans de… también escuchan". */
data class SeededSongs(val seed: Song, val songs: List<Song>)
data class SimilarArtists(val artist: String, val artists: List<RelatedArtist>)

/** Todo lo que pinta la pantalla de inicio. Se guarda en disco para que aparezca al instante al abrir la app. */
data class HomeRecs(
    val dayKey: Int = -1,
    val weekKey: Int = -1,
    val radarKey: Int = -1,
    val computedAt: Long = 0L,
    val dailyMixes: List<DailyMix> = emptyList(),
    val discoverWeekly: List<Song> = emptyList(),
    val releaseRadar: List<Song> = emptyList(),
    val onRepeat: List<Song> = emptyList(),
    val repeatRewind: List<Song> = emptyList(),
    /** «Hace un año»: cambia cada día, así que va con su título. */
    val memory: NowMix? = null,
    val becauseYouListened: List<SeededSongs> = emptyList(),
    val forYou: List<Song> = emptyList(),
    val topArtists: List<TopArtist> = emptyList(),
    val similarArtists: List<SimilarArtists> = emptyList(),
    val now: NowMix? = null
) {
    /** La lista de esta hora, si es de ahora (lo de la mañana no se enseña por la noche). */
    val nowMix get() = now?.takeIf { it.key == TasteEngine.nowKey() }
    val isEmpty get() = forYou.isEmpty() && dailyMixes.isEmpty() && discoverWeekly.isEmpty()

    /** Sin lo que se ha marcado como «No me interesa» después de hacerlo (los mixes duran todo el día). */
    fun withoutHidden(): HomeRecs {
        fun List<Song>.clean() = Hidden.filter(this)
        return copy(
            dailyMixes = dailyMixes.map { m -> m.copy(artists = m.artists.filter { !Hidden.isHidden(it) }, songs = m.songs.clean()) }.filter { it.songs.size >= 5 && it.artists.isNotEmpty() },
            discoverWeekly = discoverWeekly.clean(), releaseRadar = releaseRadar.clean(), onRepeat = onRepeat.clean(), repeatRewind = repeatRewind.clean(), memory = memory?.copy(songs = memory.songs.clean())?.takeIf { it.songs.size >= 5 }, forYou = forYou.clean(),
            becauseYouListened = becauseYouListened.filter { listOf(it.seed).clean().isNotEmpty() }.map { it.copy(songs = it.songs.clean()) }.filter { it.songs.size >= 5 },
            topArtists = topArtists.filter { !Hidden.isHidden(it.name) },
            similarArtists = similarArtists.filter { !Hidden.isHidden(it.artist) }.map { s -> s.copy(artists = s.artists.filter { !Hidden.isHidden(it.name) }) }.filter { it.artists.isNotEmpty() },
            now = now?.copy(songs = now.songs.clean())?.takeIf { it.songs.size >= 5 }
        )
    }
}

/**
 * Las recomendaciones del móvil: [Taste] decide con lo que escuchas, tus me gusta y tus playlists, y
 * YouTube Music pone las parecidas (radios y "también te puede gustar"). De ahí sale cada sección,
 * siempre sin lo que marcaste como "No me interesa" ni lo que sueles saltar.
 */
object TasteEngine {

    private const val DAY = 24 * 60 * 60 * 1000L
    private const val FORMAT_VERSION = 5

    /** Clave para identificar a un artista: "Bad Bunny ft. X", "BAD BUNNY" y "BadBunnyVEVO" son el mismo. */
    fun artistKey(artist: String): String = Taste.artistKey(artist)

    // ------------------------------------------------------------------ Tus gustos

    @Volatile private var cached: Taste? = null
    @Volatile private var cachedFor = -1L
    @Volatile private var shownMemory: ShownMemory? = null

    private fun shown(context: Context) = shownMemory ?: ShownMemory(File(context.filesDir, "shown.tsv")).also { shownMemory = it }

    /** Se guardan 2 minutos: el autoplay los pide a menudo y leer un año de escuchas tiene su coste. */
    fun taste(context: Context, db: PlaylistDatabaseHelper, force: Boolean = false): Taste {
        val now = System.currentTimeMillis()
        val version = com.example.mussicbrave.Extras.version
        cached?.let { if (!force && cachedFor == version && now - it.now < 2 * 60 * 1000L) return it }
        return Taste(
            listens = db.getPlayEvents(now - 365 * DAY, limit = 20_000).map { Listen(it.song, it.timestamp, it.listenedMs, it.durationMs, it.skipped) },
            liked = db.getLikedSongs(),
            playlists = db.getAllPlaylistSongs(),
            hiddenSongs = Hidden.also { it.tidy() }.songs,
            hiddenArtists = Hidden.artists,
            shown = shown(context).counts(),
            now = now
        ).also { cached = it; cachedFor = version }
    }

    fun invalidateProfile() {
        cached = null
    }

    private suspend fun radios(seeds: List<Song>): List<Pair<Song, List<MusicTrack>>> = coroutineScope {
        // De seis en seis: pedirlas todas a la vez es la forma de que YouTube nos frene
        seeds.distinctBy { it.id }.chunked(6).flatMap { l -> l.map { s -> async { s to runCatching { YouTubeMusic.radio(s.id) }.getOrDefault(emptyList()) } }.awaitAll() }
    }.filter { it.second.isNotEmpty() }

    /** Día y parte del día de ahora: al cambiar, toca otra lista de "Para esta tarde/noche…". */
    fun nowKey(now: Long = System.currentTimeMillis()): String = "${epochDay(now)}/${Moment.at(Taste.hourOf(now))}"
    private fun epochDay(now: Long) = (now + java.util.TimeZone.getDefault().getOffset(now)) / DAY

    // ------------------------------------------------------------------ "Tu resumen" (estilo Wrapped)

    data class ArtistStat(val name: String, val minutes: Int, val plays: Int, val song: Song)
    data class SongStat(val song: Song, val plays: Int)
    data class Stats(
        val minutes: Int,
        val plays: Int,
        val distinctSongs: Int,
        val distinctArtists: Int,
        val topArtists: List<ArtistStat>,
        val topSongs: List<SongStat>
    )

    private fun statsOf(events: List<com.example.mussicbrave.PlayEvent>): Stats {
        val minutes = (events.sumOf { it.listenedMs } / 60_000L).toInt()
        val byArtist = events.filter { it.song.artist.isNotBlank() && it.song.artist != "Desconocido" }
            .groupBy { artistKey(it.song.artist) }
            .map { (key, list) ->
                val names = list.map { primaryArtist(it.song.artist).split(" y ", " & ").first().trim() }
                // Mejor "Nicky Jam" que "NickyJamTV" (canal) o "NICKY JAM"
                val clean = names.filter { n -> n.lowercase().filter { c -> c.isLetterOrDigit() } == key }
                ArtistStat(
                    name = clean.firstOrNull { it != it.uppercase() } ?: clean.firstOrNull()
                        ?: names.firstOrNull { it != it.uppercase() } ?: names.first(),
                    minutes = (list.sumOf { it.listenedMs } / 60_000L).toInt(),
                    plays = list.size,
                    song = list.groupBy { it.song.id }.maxBy { it.value.size }.value.first().song
                )
            }
            .sortedByDescending { it.minutes }
        val bySong = events.groupBy { it.song.id }
            .map { (_, list) -> SongStat(list.first().song, list.size) }
            .sortedByDescending { it.plays }
        return Stats(
            minutes = minutes,
            plays = events.size,
            distinctSongs = bySong.size,
            distinctArtists = byArtist.size,
            topArtists = byArtist.take(5),
            topSongs = bySong.take(10)
        )
    }


    /** "Tu año" (como el Wrapped): todo [year] mes a mes y hora a hora. */
    data class YearRecap(
        val year: Int,
        val stats: Stats,
        /** Minutos por mes (12) y por hora del día (24). */
        val months: List<Int>,
        val hours: List<Int>,
        val bestDay: java.time.LocalDate?,
        val bestDayMinutes: Int,
        /** Las 50 más escuchadas, para "Tus canciones de <año>". */
        val playlist: List<Song>,
        /** Minutos de cada día en el que sonó algo. */
        val days: Map<java.time.LocalDate, Long>
    ) {
        val isEmpty get() = stats.plays == 0
        /** Portadas distintas de lo más escuchado, para pintar el número del año. */
        val covers: List<String> get() = playlist.map { it.thumbnailUrl }.distinct().take(20)
        /** 0 mañanas, 1 tardes, 2 noches, 3 madrugada. */
        val moment: Int get() {
            val part = dayParts.map { r -> r.sumOf { hours[it] } }
            return part.indices.maxBy { part[it] }
        }
    }

    val dayParts = listOf(6..11, 12..17, 18..23, 0..5)

    /** El año que se enseña solo: en enero, aún el anterior. Va por la fecha: no hay que tocar nada cada año. */
    fun currentYear(d: java.time.LocalDate = java.time.LocalDate.now()) = if (d.monthValue == 1) d.year - 1 else d.year

    private fun day(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())

    /** Los años que se pueden ver: el que toca y los anteriores con música de verdad (al menos una hora). */
    fun years(all: List<com.example.mussicbrave.PlayEvent>, d: java.time.LocalDate = java.time.LocalDate.now()): List<Int> {
        val ms = HashMap<Int, Long>()
        all.forEach { ms.merge(day(it.timestamp).year, it.listenedMs, Long::plus) }
        return (ms.filter { it.key < currentYear(d) && it.value >= 3_600_000 }.keys + currentYear(d)).sortedDescending()
    }

    /** «Tu <año>». */
    fun yearRecap(year: Int, all: List<com.example.mussicbrave.PlayEvent>) = recapOf(year, all.filter { day(it.timestamp).year == year })

    /** Las cuentas de unas escuchas cualquiera («Tu resumen» usa también esto). */
    fun recapOf(year: Int, events: List<com.example.mussicbrave.PlayEvent>): YearRecap {
        val hours = LongArray(24)
        val monthMs = LongArray(12)
        val days = HashMap<java.time.LocalDate, Long>()
        events.forEach { e ->
            val t = day(e.timestamp)
            monthMs[t.monthValue - 1] += e.listenedMs
            hours[t.hour] += e.listenedMs
            days.merge(t.toLocalDate(), e.listenedMs, Long::plus)
        }
        val best = days.maxByOrNull { it.value }
        val playlist = events.groupBy { it.song.id }.map { (_, l) -> l.first().song to l.size }
            .sortedByDescending { it.second }.map { it.first }
            .distinctBy { it.title.lowercase().trim() to artistKey(it.artist) }.take(50) // la misma canción subida dos veces, una sola
        return YearRecap(year, statsOf(events), monthMs.map { (it / 60_000L).toInt() }, hours.map { (it / 60_000L).toInt() }, best?.key,
            ((best?.value ?: 0L) / 60_000L).toInt(), playlist, days.mapValues { it.value / 60_000L })
    }

    // ------------------------------------------------------------------ Pantalla de inicio

    private fun file(context: Context) = File(context.filesDir, "home_recs.json")

    /** Lo último calculado (instantáneo, sin red). */
    fun loadCached(context: Context): HomeRecs? = runCatching {
        decode(JSONObject(file(context).readText()))
    }.getOrNull()

    /** Recalcula todo. Las secciones "estables" (Daily Mix, Descubrimiento, Radar) solo cambian en su día. */
    suspend fun compute(
        context: Context,
        db: PlaylistDatabaseHelper,
        before: HomeRecs?,
        onProgress: suspend (HomeRecs) -> Unit = {}
    ): HomeRecs = withContext(Dispatchers.IO) {
        val previous = before?.withoutHidden()
        YouTubeMusic.init(context)
        val taste = taste(context, db, force = true)
        val now = System.currentTimeMillis()
        val epochDay = epochDay(now)
        val dayKey = epochDay.toInt()
        val weekKey = Math.floorDiv(epochDay - 4, 7L).toInt()   // semanas que empiezan en lunes
        val radarKey = Math.floorDiv(epochDay - 1, 7L).toInt()  // semanas que empiezan en viernes
        val hour = Taste.hourOf(now); val weekend = Taste.weekendAt(now); val nowKey = nowKey(now)

        val topSeeds = taste.seeds(Taste.MIX_SEEDS, epochDay)
        val recentSeeds = db.getRecentHistory(30).filter { taste.allowed(it) }.distinctBy { artistKey(it.artist) }.take(2)
        val hourSeeds = if (previous?.now?.key == nowKey) emptyList() else taste.seeds(5, epochDay, hour, weekend)
        // Primero las radios de lo que escuchas ahora: son las que piden las primeras secciones
        val radios = radios((recentSeeds + topSeeds + hourSeeds).ifEmpty { fallbackSeeds() })
        val byId = radios.associate { it.first.id to it }
        fun of(seeds: List<Song>) = seeds.mapNotNull { byId[it.id] }
        val general = of(recentSeeds + topSeeds.take(8)).distinctBy { it.first.id }.ifEmpty { radios }

        // Los canales y los nombres como los escribe YouTube Music ("Nicky Jam", no "NickyJamTV")
        // Hay artistas distintos con el mismo nombre: vale el que más sale en tus radios
        val votes = HashMap<String, HashMap<String, Int>>()
        val ytmNames = HashMap<String, String>()
        radios.forEach { (_, l) -> l.forEach { t ->
            t.song.artist.split(", ").zip(t.artistIds).forEach { (n, id) -> votes.getOrPut(artistKey(n)) { HashMap() }.merge(id, 1, Int::plus) }
            if (t.artistIds.isNotEmpty()) t.song.artist.split(", ").forEach { n -> ytmNames.putIfAbsent(artistKey(n), n.trim()) }
        } }
        val artistIds = votes.mapValues { (_, v) -> v.maxBy { it.value }.key }
        fun name(n: String) = ytmNames[artistKey(n)] ?: n

        val sameDay = previous != null && previous.dayKey == dayKey && previous.dailyMixes.isNotEmpty()
        val dailyMixes = if (sameDay) previous!!.dailyMixes
        else taste.mixes(of(topSeeds), epochDay, previous?.dailyMixes.orEmpty().flatMap { m -> m.songs.map { it.id } }.toSet())
            .mapIndexed { i, m -> DailyMix(i + 1, m.artists.map(::name), hiResCover(m.cover.thumbnailUrl), m.songs) }
        val nowMix = previous?.now?.takeIf { it.key == nowKey } ?: taste.forNow(of(hourSeeds), hour, weekend, epochDay)?.let { m ->
            val part = Moment.at(hour)
            NowMix(nowKey, part.title, if (m.artists.isEmpty()) part.text else m.artists.joinToString(", ", transform = ::name) + tr(" y más"), hiResCover(m.cover.thumbnailUrl), m.songs)
        }
        val topArtists = taste.ranked.take(12).mapNotNull { (key, name) ->
            taste.best(key)?.let { TopArtist(ytmNames[key] ?: name, artistIds[key], it, taste.scoreOf(key)) }
        }

        // Fase 1 (pocos segundos): ya se puede pintar casi todo; Descubrimiento y Radar siguen con lo anterior
        var result = HomeRecs(
            dayKey = dayKey,
            weekKey = previous?.weekKey ?: -1,
            radarKey = previous?.radarKey ?: -1,
            computedAt = now,
            dailyMixes = dailyMixes,
            discoverWeekly = previous?.discoverWeekly.orEmpty(),
            releaseRadar = previous?.releaseRadar.orEmpty(),
            onRepeat = taste.onRepeat().takeIf { it.size >= 5 }.orEmpty(),
            repeatRewind = taste.forgotten().takeIf { it.size >= 5 }.orEmpty(),
            memory = com.example.mussicbrave.Memories.of(db.heard(), Taste::trackKey, taste::allowed)?.let { NowMix("$dayKey", it.title, it.text, hiResCover(it.songs.first().thumbnailUrl), it.songs) },
            becauseYouListened = of(recentSeeds).map { (s, l) -> SeededSongs(s, taste.because(s, l, 15)) }.filter { it.songs.size >= 5 },
            forYou = with(Taste) { taste.rank(general, random = Random(epochDay)).spread(2).take(30) },
            topArtists = topArtists,
            similarArtists = previous?.similarArtists.orEmpty(),
            now = nowMix
        )
        onProgress(result)

        // Fase 2: Descubrimiento semanal (cambia los lunes)
        if (previous == null || previous.weekKey != weekKey || previous.discoverWeekly.isEmpty()) {
            // Además de las radios, "También te puede interesar": más variedad
            val related = coroutineScope {
                topSeeds.take(5).map { s -> async { s to runCatching { YouTubeMusic.related(s.id).first }.getOrDefault(emptyList()) } }.awaitAll()
            }.filter { it.second.isNotEmpty() }
            val discover = taste.discover(general + related, weekKey.toLong())
            result = result.copy(weekKey = weekKey, discoverWeekly = discover)
            shown(context).add(discover, epochDay)
            onProgress(result)
        } else {
            result = result.copy(weekKey = weekKey)
        }

        // Fase 3: Radar de novedades y artistas parecidos (cambian los viernes; es lo que más peticiones necesita)
        if (previous == null || previous.radarKey != radarKey ||
            (previous.releaseRadar.isEmpty() && previous.similarArtists.isEmpty())
        ) {
            val (radar, similar) = buildReleaseRadar(taste, topArtists)
            result = result.copy(radarKey = radarKey, releaseRadar = radar, similarArtists = similar)
        } else {
            result = result.copy(radarKey = radarKey)
        }
        // Lo que se te enseña hoy y no pongas irá perdiendo sitio
        val offered = (if (sameDay) emptyList() else dailyMixes.flatMap { it.songs }) + result.forYou.take(12) + (nowMix?.songs.orEmpty())
        shown(context).add(offered.filter { !taste.known(it) }, epochDay)
        runCatching { file(context).writeText(encode(result).toString()) }
        com.example.mussicbrave.playback.OfflineMixes.refresh(context, result)
        result
    }

    /** Para quien aún no ha escuchado nada: éxitos variados como punto de partida. */
    private fun fallbackSeeds(): List<Song> = Categories.mapNotNull { c ->
        c.coverVideoId?.let { Song(it, c.title, c.title, "https://i.ytimg.com/vi/$it/hqdefault.jpg") }
    }.take(5)

    /** «Descubre deslizando»: canciones que no conoces, tirando de lo que acaba de gustarte ([liked]) y, si no, de tus gustos. */
    suspend fun fresh(context: Context, db: PlaylistDatabaseHelper, liked: List<Song>, turn: Int): List<Song> = withContext(Dispatchers.IO) {
        YouTubeMusic.init(context)
        val t = taste(context, db); val day = System.currentTimeMillis() / 60_000 + turn
        val seeds = (liked + t.seeds(if (liked.isEmpty()) 3 else 1, day)).ifEmpty { fallbackSeeds().shuffled().take(3) }
        with(Taste) { t.rank(radios(seeds), novelty = 0.6, random = Random(day)).spread(1).take(15) }
    }

    /** Novedades de tus artistas (de este año) y "Fans de… también escuchan". */
    private suspend fun buildReleaseRadar(taste: Taste, top: List<TopArtist>): Pair<List<Song>, List<SimilarArtists>> {
        val withIds = top.filter { it.channelId != null }.take(10)
        if (withIds.isEmpty()) return emptyList<Song>() to emptyList()
        val pages = coroutineScope {
            withIds.map { a -> async { a to YouTubeMusic.artistReleases(a.channelId!!) } }.awaitAll()
        }.mapNotNull { (a, page) -> page?.let { a to it } }

        val calendar = Calendar.getInstance()
        val year = calendar.get(Calendar.YEAR)
        val minYear = if (calendar.get(Calendar.MONTH) < Calendar.MARCH) year - 1 else year
        val releases = pages.flatMap { (artist, page) ->
            (page.singles.take(3) + page.albums.take(2))
                .filter { (it.year ?: 0) >= minYear }
                .map { artist to it }
        }.sortedWith(compareByDescending<Pair<TopArtist, Release>> { it.second.year ?: 0 }.thenByDescending { it.first.score })
            .distinctBy { it.second.browseId }
            .take(12)
        val songs = coroutineScope {
            releases.map { (_, r) -> async { YouTubeMusic.albumTracks(r.browseId).let { if (r.isSingle) it.take(3) else it.take(2) } } }
                .awaitAll()
        }.flatten().map { it.song }.filter { taste.allowed(it) }.distinctBy { it.id }.take(30)

        val topKeys = top.map { artistKey(it.name) }.toSet()
        val similar = pages.take(3).mapNotNull { (artist, page) ->
            val list = page.similar.filter { !taste.isHidden(it.name) }
            if (list.size >= 3) SimilarArtists(artist.name, list.sortedBy { artistKey(it.name) in topKeys }.take(10)) else null
        }.take(2)
        return songs to similar
    }

    // ------------------------------------------------------------------ Playlists

    /**
     * "Canciones recomendadas" al final de una playlist (como en Spotify): parecidas a las que ya tiene.
     * Cada [page] (botón "Actualizar") usa otras canciones de la playlist como semilla, así salen otras.
     */
    suspend fun playlistSuggestions(
        context: Context,
        db: PlaylistDatabaseHelper,
        playlist: List<Song>,
        page: Int,
        exclude: Set<String> = emptySet(),
        repeat: Boolean = false
    ): List<Song> = withContext(Dispatchers.IO) {
        if (playlist.isEmpty()) return@withContext emptyList()
        YouTubeMusic.init(context)
        val have = playlist.flatMapTo(HashSet()) { listOf(Taste.trackKey(it), it.id) }
        val seeds = playlist.distinctBy { artistKey(it.artist) }.shuffled(Random(page * 31L + playlist.size)).take(4)
        with(Taste) {
            // Las ya enseñadas solo se repiten si no queda ninguna otra
            val all = taste(context, db).rank(radios(seeds), new = false).filter { trackKey(it) !in have && it.id !in have }
            all.filter { it.id !in exclude }.spread(2).ifEmpty { if (repeat) all.spread(2) else emptyList() }.take(10)
        }
    }

    // ------------------------------------------------------------------ Autoplay y radios

    /**
     * Canciones para seguir sonando cuando se acaba la [queue] (como el autoplay de Spotify). Si has puesto una
     * canción o un artista, su radio; si era una playlist, parecidas a lo último que ha sonado, a tu gusto.
     * [chosen]: lo que elegiste tú (la cola sin lo que se fue añadiendo solo).
     */
    suspend fun autoplay(context: Context, db: PlaylistDatabaseHelper, seed: Song, queue: List<Song>, chosen: List<Song> = queue): List<Song> =
        withContext(Dispatchers.IO) {
            YouTubeMusic.init(context)
            val taste = taste(context, db)
            if (taste.isOneThing(chosen)) {
                val anchor = chosen.last()
                val (radios, mine) = coroutineScope {
                    val r = async { radios(listOf(anchor, seed)) }
                    val m = async { runCatching { YouTubeMusic.searchSongs(anchor.artist.split(",", " & ").first().trim()).map { it.song } }.getOrDefault(emptyList()) }
                    r.await() to m.await()
                }
                val own = radios.firstOrNull { it.first.id == anchor.id } ?: (anchor to emptyList())
                return@withContext taste.follow(listOf(own) + radios.filter { it.first.id != anchor.id }, mine, queue + seed)
            }
            val ids = queue.mapTo(HashSet()) { it.id }
            val before = db.getRecentHistory(6).filter { it.id != seed.id && it.id in ids }.take(2)
            val radios = radios(listOf(seed) + before)
            if (radios.isEmpty()) emptyList() else taste.next(radios, queue + seed)
        }

    /** Radio de una canción ya filtrada con tus gustos (pantalla "Radio de…"). */
    suspend fun radioFor(context: Context, db: PlaylistDatabaseHelper, seed: Song): List<Song> = withContext(Dispatchers.IO) {
        YouTubeMusic.init(context)
        val taste = taste(context, db)
        val tracks = YouTubeMusic.radio(seed.id)
        if (tracks.isEmpty()) return@withContext emptyList()
        val first = tracks.first().song.copy(thumbnailUrl = seed.thumbnailUrl)
        with(Taste) {
            val rest = tracks.drop(1).map { it.song }.filter { taste.allowed(it) && trackKey(it) != trackKey(first) && it.id != seed.id }
            listOf(first) + rest.distinctBy { trackKey(it) }.spread(4).apart()
        }
    }

    // ------------------------------------------------------------------ Utilidades

    private fun hiResCover(url: String) = url.replace("hqdefault", "sddefault")

    // ------------------------------------------------------------------ JSON

    private fun songJson(s: Song) = JSONObject().put("id", s.id).put("t", s.title).put("a", s.artist).put("th", s.thumbnailUrl)
    private fun songOf(o: JSONObject) = Song(o.getString("id"), o.getString("t"), o.getString("a"), o.getString("th"))
    private fun songsJson(list: List<Song>) = JSONArray().apply { list.forEach { put(songJson(it)) } }
    private fun songsOf(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { songOf(a.getJSONObject(it)) }
    private fun JSONArray?.objs() = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private fun encode(r: HomeRecs): JSONObject = JSONObject()
        .put("v", FORMAT_VERSION).put("day", r.dayKey).put("week", r.weekKey).put("radar", r.radarKey).put("at", r.computedAt)
        .put("mixes", JSONArray().apply {
            r.dailyMixes.forEach { m ->
                put(JSONObject().put("n", m.number).put("artists", JSONArray(m.artists)).put("cover", m.coverUrl).put("songs", songsJson(m.songs)))
            }
        })
        .put("discover", songsJson(r.discoverWeekly))
        .put("radarSongs", songsJson(r.releaseRadar))
        .put("onRepeat", songsJson(r.onRepeat))
        .put("rewind", songsJson(r.repeatRewind))
        .apply { r.memory?.let { put("memory", JSONObject().put("k", it.key).put("t", it.title).put("s", it.subtitle).put("cover", it.coverUrl).put("songs", songsJson(it.songs))) } }
        .put("because", JSONArray().apply { r.becauseYouListened.forEach { put(JSONObject().put("seed", songJson(it.seed)).put("songs", songsJson(it.songs))) } })
        .put("forYou", songsJson(r.forYou))
        .apply { r.now?.let { put("now", JSONObject().put("k", it.key).put("t", it.title).put("s", it.subtitle).put("cover", it.coverUrl).put("songs", songsJson(it.songs))) } }
        .put("topArtists", JSONArray().apply {
            r.topArtists.forEach { put(JSONObject().put("n", it.name).put("id", it.channelId ?: "").put("song", songJson(it.song)).put("s", it.score)) }
        })
        .put("similar", JSONArray().apply {
            r.similarArtists.forEach { s ->
                put(JSONObject().put("a", s.artist).put("list", JSONArray().apply {
                    s.artists.forEach { put(JSONObject().put("id", it.channelId).put("n", it.name).put("th", it.thumbnailUrl ?: "").put("s", it.subtitle)) }
                }))
            }
        })

    private fun decode(o: JSONObject) = HomeRecs(
        // Si cambia la forma de calcular, lo guardado se recalcula aunque sea del mismo día
        dayKey = if (o.optInt("v") == FORMAT_VERSION) o.optInt("day", -1) else -1,
        weekKey = if (o.optInt("v") == FORMAT_VERSION) o.optInt("week", -1) else -1,
        radarKey = if (o.optInt("v") == FORMAT_VERSION) o.optInt("radar", -1) else -1,
        computedAt = o.optLong("at"),
        dailyMixes = o.optJSONArray("mixes").objs().map { m ->
            DailyMix(m.getInt("n"), m.getJSONArray("artists").let { a -> (0 until a.length()).map { a.getString(it) } },
                m.getString("cover"), songsOf(m.getJSONArray("songs")))
        },
        discoverWeekly = songsOf(o.optJSONArray("discover")),
        releaseRadar = songsOf(o.optJSONArray("radarSongs")),
        onRepeat = songsOf(o.optJSONArray("onRepeat")),
        repeatRewind = songsOf(o.optJSONArray("rewind")),
        memory = o.optJSONObject("memory")?.let { NowMix(it.getString("k"), it.getString("t"), it.getString("s"), it.getString("cover"), songsOf(it.getJSONArray("songs"))) },
        becauseYouListened = o.optJSONArray("because").objs().map { SeededSongs(songOf(it.getJSONObject("seed")), songsOf(it.getJSONArray("songs"))) },
        forYou = songsOf(o.optJSONArray("forYou")),
        now = o.optJSONObject("now")?.let { NowMix(it.getString("k"), it.getString("t"), it.getString("s"), it.getString("cover"), songsOf(it.getJSONArray("songs"))) },
        topArtists = o.optJSONArray("topArtists").objs().map {
            TopArtist(it.getString("n"), it.optString("id").ifBlank { null }, songOf(it.getJSONObject("song")), it.optDouble("s"))
        },
        similarArtists = o.optJSONArray("similar").objs().map { s ->
            SimilarArtists(s.getString("a"), s.getJSONArray("list").objs().map {
                RelatedArtist(it.getString("id"), it.getString("n"), it.optString("th").ifBlank { null }, it.optString("s"))
            })
        }
    )
}
