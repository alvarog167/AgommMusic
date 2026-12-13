package com.example.mussicbrave.recommend

import android.content.Context
import com.example.mussicbrave.Categories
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
import java.util.Random
import kotlin.math.pow

/** Un "Daily Mix": tus canciones de un grupo de artistas parecidos + recomendaciones de ese estilo. */
data class DailyMix(val number: Int, val artists: List<String>, val coverUrl: String, val songs: List<Song>) {
    val title get() = "Daily Mix $number"
    val subtitle get() = when (artists.size) {
        0 -> "Tu mezcla diaria"
        1 -> "${artists[0]} y más"
        else -> artists.take(3).joinToString(", ") + " y más"
    }
}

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
    val becauseYouListened: List<SeededSongs> = emptyList(),
    val forYou: List<Song> = emptyList(),
    val topArtists: List<TopArtist> = emptyList(),
    val similarArtists: List<SimilarArtists> = emptyList()
) {
    val isEmpty get() = forYou.isEmpty() && dailyMixes.isEmpty() && discoverWeekly.isEmpty()
}

/**
 * Motor de recomendaciones al estilo Spotify.
 *
 * 1. Perfil de gustos: cada escucha suma (más si la oyes entera) o resta (si la saltas pronto),
 *    pesando más lo reciente. Los me gusta y las canciones de tus playlists también suman.
 * 2. Candidatas: radios de YouTube Music de tus canciones más representativas. Una canción que
 *    aparece en varias radios a la vez encaja mejor contigo.
 * 3. Cada sección filtra y ordena esas candidatas con su propio criterio (novedad, artista, etc.),
 *    evitando lo que marcaste como "No me interesa" y lo que sueles saltar.
 */
object TasteEngine {

    private const val DAY = 24 * 60 * 60 * 1000L
    private const val HALF_LIFE_DAYS = 21.0
    private const val FORMAT_VERSION = 3

    data class Profile(
        val songs: Map<String, Song>,
        val songScore: Map<String, Double>,
        val artistScore: Map<String, Double>,
        val artistDisplay: Map<String, String>,
        val playCounts30: Map<String, Int>,
        val totalPlays: Map<String, Int>,
        val lastPlayed: Map<String, Long>,
        val skipCount: Map<String, Int>,
        val known: Set<String>,
        val liked: Set<String>,
        val hiddenSongs: Set<String>,
        val hiddenArtists: Set<String>,
        val recentPlays: List<Song>
    ) {
        val isEmpty get() = songScore.isEmpty()

        fun allowed(song: Song): Boolean =
            song.id !in hiddenSongs && artistKey(song.artist) !in hiddenArtists && (skipCount[song.id] ?: 0) < 2

        fun playedWithin(id: String, ms: Long) = (lastPlayed[id] ?: 0L) > System.currentTimeMillis() - ms
    }

    /** Clave para identificar a un artista: "Bad Bunny ft. X", "BAD BUNNY" y "Bad Bunny, Y" → "badbunny". */
    fun artistKey(artist: String): String {
        val key = primaryArtist(artist).split(" y ", " & ").first().lowercase().filter { it.isLetterOrDigit() }
        // Canales de YouTube: "NickyJamTV", "ShakiraVEVO", "Extremoduro Oficial" → el artista
        val suffix = channelSuffixes.firstOrNull { key.endsWith(it) && key.length - it.length >= 3 } ?: return key
        return key.removeSuffix(suffix)
    }

    private val channelSuffixes = listOf("vevo", "oficial", "official", "tv", "music", "musica")

    // ------------------------------------------------------------------ Perfil

    @Volatile private var cachedProfile: Pair<Long, Profile>? = null

    /** El perfil se cachea 2 minutos: el autoplay lo pide a menudo y leer la base de datos tiene su coste. */
    fun profile(db: PlaylistDatabaseHelper, force: Boolean = false): Profile {
        val now = System.currentTimeMillis()
        cachedProfile?.let { (time, p) -> if (!force && now - time < 2 * 60 * 1000L) return p }
        return buildProfile(db).also { cachedProfile = now to it }
    }

    fun invalidateProfile() {
        cachedProfile = null
    }

    private fun buildProfile(db: PlaylistDatabaseHelper): Profile {
        val now = System.currentTimeMillis()
        val events = db.getPlayEvents(now - 365 * DAY)
        val liked = db.getLikedSongs()
        val playlistSongs = db.getAllPlaylistSongs()
        val hidden = db.getHidden()

        val songs = HashMap<String, Song>()
        val score = HashMap<String, Double>()
        val counts30 = HashMap<String, Int>()
        val totals = HashMap<String, Int>()
        val last = HashMap<String, Long>()
        val skips = HashMap<String, Int>()

        events.forEach { e ->
            val id = e.song.id
            songs.putIfAbsent(id, e.song)
            val ageDays = (now - e.timestamp) / DAY.toDouble()
            val decay = 0.5.pow(ageDays / HALF_LIFE_DAYS)
            val ratio = if (e.durationMs > 0) (e.listenedMs.toDouble() / e.durationMs).coerceIn(0.0, 1.0) else 1.0
            val delta = if (e.skipped) {
                skips[id] = (skips[id] ?: 0) + 1
                -0.7 * decay
            } else {
                totals[id] = (totals[id] ?: 0) + 1
                if (now - e.timestamp < 30 * DAY) counts30[id] = (counts30[id] ?: 0) + 1
                (0.4 + 0.6 * ratio) * decay
            }
            score[id] = (score[id] ?: 0.0) + delta
            last[id] = maxOf(last[id] ?: 0L, e.timestamp)
        }
        // Si la acabaste escuchando muchas veces, una vez que la saltaras no la condena
        skips.keys.toList().forEach { id -> if ((totals[id] ?: 0) >= 3 * (skips[id] ?: 0)) skips.remove(id) }

        liked.forEach { s ->
            songs.putIfAbsent(s.id, s)
            score[s.id] = (score[s.id] ?: 0.0) + 3.0
        }
        playlistSongs.distinctBy { it.id }.forEach { s ->
            songs.putIfAbsent(s.id, s)
            score[s.id] = (score[s.id] ?: 0.0) + 1.0
        }

        val artistScore = HashMap<String, Double>()
        val artistDisplay = HashMap<String, String>()
        score.forEach { (id, value) ->
            val song = songs[id] ?: return@forEach
            if (song.artist.isBlank() || song.artist == "Desconocido") return@forEach
            val key = artistKey(song.artist)
            if (key.isBlank()) return@forEach
            artistScore[key] = (artistScore[key] ?: 0.0) + value
            val name = primaryArtist(song.artist).split(" y ", " & ").first().trim()
            // Preferimos "Bad Bunny" a "BAD BUNNY"
            val current = artistDisplay[key]
            if (current == null || (current == current.uppercase() && name != name.uppercase())) artistDisplay[key] = name
        }

        val hiddenSongs = hidden.filter { it.type == PlaylistDatabaseHelper.HIDDEN_SONG }.map { it.key }.toSet()
        val hiddenArtists = hidden.filter { it.type == PlaylistDatabaseHelper.HIDDEN_ARTIST }.map { it.key }.toSet()

        return Profile(
            songs = songs,
            songScore = score,
            artistScore = artistScore,
            artistDisplay = artistDisplay,
            playCounts30 = counts30,
            totalPlays = totals,
            lastPlayed = last,
            skipCount = skips,
            known = songs.keys,
            liked = liked.map { it.id }.toSet(),
            hiddenSongs = hiddenSongs,
            hiddenArtists = hiddenArtists,
            recentPlays = events.filter { !it.skipped }.map { it.song }
        )
    }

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

    /** Lo que has escuchado desde [sinceMs]: minutos, artistas y canciones top. */
    suspend fun stats(db: PlaylistDatabaseHelper, sinceMs: Long): Stats = withContext(Dispatchers.IO) {
        statsOf(db.getPlayEvents(sinceMs, limit = 50_000).filter { !it.skipped })
    }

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
        val playlist: List<Song>
    ) {
        val isEmpty get() = stats.plays == 0
        /** 0 mañanas, 1 tardes, 2 noches, 3 madrugada. */
        val moment: Int get() {
            val part = listOf(6..11, 12..17, 18..23, 0..5).map { r -> r.sumOf { hours[it] } }
            return part.indices.maxBy { part[it] }
        }
    }

    suspend fun yearRecap(db: PlaylistDatabaseHelper, year: Int): YearRecap = withContext(Dispatchers.IO) {
        val zone = java.time.ZoneId.systemDefault()
        val from = java.time.LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = java.time.LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = db.getPlayEvents(from, limit = 100_000).filter { !it.skipped && it.timestamp < to }
        val months = IntArray(12)
        val hours = LongArray(24)
        val monthMs = LongArray(12)
        val days = HashMap<java.time.LocalDate, Long>()
        events.forEach { e ->
            val t = java.time.Instant.ofEpochMilli(e.timestamp).atZone(zone)
            monthMs[t.monthValue - 1] += e.listenedMs
            hours[t.hour] += e.listenedMs
            days.merge(t.toLocalDate(), e.listenedMs, Long::plus)
        }
        for (i in 0 until 12) months[i] = (monthMs[i] / 60_000L).toInt()
        val best = days.maxByOrNull { it.value }
        val all = statsOf(events)
        val playlist = events.groupBy { it.song.id }.map { (_, l) -> l.first().song to l.size }
            .sortedByDescending { it.second }.take(50).map { it.first }
        YearRecap(year, all, months.toList(), hours.map { (it / 60_000L).toInt() }, best?.key,
            ((best?.value ?: 0L) / 60_000L).toInt(), playlist)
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
        previous: HomeRecs?,
        onProgress: suspend (HomeRecs) -> Unit = {}
    ): HomeRecs = withContext(Dispatchers.IO) {
        YouTubeMusic.init(context)
        val profile = profile(db, force = true)
        val now = System.currentTimeMillis()
        val epochDay = (now + java.util.TimeZone.getDefault().getOffset(now)) / DAY
        val dayKey = epochDay.toInt()
        val weekKey = Math.floorDiv(epochDay - 4, 7L).toInt()   // semanas que empiezan en lunes
        val radarKey = Math.floorDiv(epochDay - 1, 7L).toInt()  // semanas que empiezan en viernes

        val topSeeds = topSeeds(profile, 8, dayKey)
        val recentSeeds = profile.recentPlays.distinctBy { artistKey(it.artist) }.take(2)
        // Primero las radios de lo que escuchas ahora: son las que piden las primeras secciones
        val seeds = (recentSeeds + topSeeds).distinctBy { it.id }
            .ifEmpty { fallbackSeeds() }

        val radios: Map<String, List<MusicTrack>> = coroutineScope {
            seeds.map { s -> async { s.id to YouTubeMusic.radio(s.id) } }.awaitAll()
        }.filter { it.second.isNotEmpty() }.toMap()

        val artistIds = HashMap<String, String>()
        radios.values.flatten().forEach { t -> registerArtistIds(t, artistIds) }
        val ytmNames = HashMap<String, String>()
        radios.values.flatten().forEach { t ->
            if (t.artistIds.isNotEmpty()) t.song.artist.split(", ").forEach { n -> ytmNames.putIfAbsent(artistKey(n), n.trim()) }
        }

        val pool = buildPool(radios, seeds, profile)
        val forYou = rankForYou(pool, profile)
        val because = recentSeeds.mapNotNull { seed ->
            val songs = radios[seed.id].orEmpty().drop(1).map { it.song }
                .filter { profile.allowed(it) && !profile.playedWithin(it.id, 2 * DAY) }
                .diversify(maxPerArtist = 2).take(15)
            if (songs.size >= 5) SeededSongs(seed, songs) else null
        }
        val dailyMixes = if (previous != null && previous.dayKey == dayKey && previous.dailyMixes.isNotEmpty()) previous.dailyMixes
        else buildDailyMixes(profile, topSeeds, radios, dayKey,
            yesterday = previous?.dailyMixes.orEmpty().flatMap { m -> m.songs.map { it.id } }.toSet())
        val topArtists = topArtists(profile, artistIds, ytmNames)

        // Fase 1 (pocos segundos): ya se puede pintar casi todo; Descubrimiento y Radar siguen con lo anterior
        var result = HomeRecs(
            dayKey = dayKey,
            weekKey = previous?.weekKey ?: -1,
            radarKey = previous?.radarKey ?: -1,
            computedAt = now,
            dailyMixes = dailyMixes,
            discoverWeekly = previous?.discoverWeekly.orEmpty(),
            releaseRadar = previous?.releaseRadar.orEmpty(),
            onRepeat = onRepeat(profile),
            repeatRewind = repeatRewind(profile),
            becauseYouListened = because,
            forYou = forYou,
            topArtists = topArtists,
            similarArtists = previous?.similarArtists.orEmpty()
        )
        onProgress(result)

        // Fase 2: Descubrimiento semanal (cambia los lunes)
        if (previous == null || previous.weekKey != weekKey || previous.discoverWeekly.isEmpty()) {
            result = result.copy(weekKey = weekKey, discoverWeekly = buildDiscoverWeekly(profile, topSeeds, radios, pool, weekKey))
            onProgress(result)
        } else {
            result = result.copy(weekKey = weekKey)
        }

        // Fase 3: Radar de novedades y artistas parecidos (cambian los viernes; es lo que más peticiones necesita)
        if (previous == null || previous.radarKey != radarKey ||
            (previous.releaseRadar.isEmpty() && previous.similarArtists.isEmpty())
        ) {
            val (radar, similar) = buildReleaseRadar(profile, topArtists)
            result = result.copy(radarKey = radarKey, releaseRadar = radar, similarArtists = similar)
        } else {
            result = result.copy(radarKey = radarKey)
        }
        runCatching { file(context).writeText(encode(result).toString()) }
        result
    }

    /**
     * Las canciones de las que salen las recomendaciones, una por artista. Para que no sea todo igual
     * cada día: la mitad son siempre tus artistas más escuchados y el resto se van turnando entre los
     * siguientes; y de cada artista se coge cada día otra de sus canciones favoritas (otra radio, otras
     * recomendaciones). Con [day] fijo sale siempre lo mismo ese día.
     */
    private fun topSeeds(profile: Profile, count: Int, day: Int): List<Song> {
        val byArtist = profile.songScore.entries.asSequence()
            .filter { it.value > 0.3 }
            .sortedByDescending { it.value }
            .mapNotNull { e -> profile.songs[e.key]?.let { it to e.value } }
            .filter { profile.allowed(it.first) }
            .groupBy { artistKey(it.first.artist) }
        val random = Random(day * 7919L + 17)
        val artists = byArtist.keys.toList()
        val fixed = artists.take(count / 2)
        val rotating = artists.drop(fixed.size).take(count * 2).shuffled(random).take(count - fixed.size)
        return (fixed + rotating).map { key ->
            byArtist.getValue(key).take(5).maxBy { (_, v) -> v * (0.4 + random.nextDouble()) }.first
        }
    }

    /** Para quien aún no ha escuchado nada: éxitos variados como punto de partida. */
    private fun fallbackSeeds(): List<Song> = Categories.mapNotNull { c ->
        c.coverVideoId?.let { Song(it, c.title, c.title, "https://i.ytimg.com/vi/$it/hqdefault.jpg") }
    }.take(5)

    private class Candidate(val track: MusicTrack) {
        var score = 0.0
        var hits = 0
    }

    /** Une las radios: cuanto más arriba y en más radios aparece una canción, más puntos. */
    private fun buildPool(radios: Map<String, List<MusicTrack>>, seeds: List<Song>, profile: Profile): Map<String, Candidate> {
        val maxSeed = seeds.maxOfOrNull { profile.songScore[it.id] ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
        val pool = HashMap<String, Candidate>()
        seeds.forEach { seed ->
            val weight = 0.5 + 0.5 * ((profile.songScore[seed.id] ?: 0.0) / maxSeed).coerceIn(0.0, 1.0)
            radios[seed.id].orEmpty().drop(1).forEachIndexed { rank, track ->
                if (!profile.allowed(track.song) || !reasonableLength(track)) return@forEachIndexed
                val c = pool.getOrPut(track.song.id) { Candidate(track) }
                c.score += weight * (1.0 - rank / 60.0).coerceAtLeast(0.1)
                c.hits++
            }
        }
        return pool
    }

    private fun reasonableLength(t: MusicTrack) = t.durationSec == 0 || t.durationSec in 60..900

    private fun affinity(profile: Profile, song: Song): Double {
        val max = profile.artistScore.values.maxOrNull()?.takeIf { it > 0 } ?: return 0.0
        return ((profile.artistScore[artistKey(song.artist)] ?: 0.0) / max).coerceIn(-1.0, 1.0)
    }

    private fun rankForYou(pool: Map<String, Candidate>, profile: Profile): List<Song> =
        pool.values
            .filter { it.track.song.id !in profile.liked && !profile.playedWithin(it.track.song.id, 7 * DAY) }
            .sortedByDescending { it.score * (1 + 0.25 * (it.hits - 1)) + 0.4 * affinity(profile, it.track.song) }
            .map { it.track.song }
            .diversify(maxPerArtist = 2)
            .take(30)

    private fun buildDailyMixes(
        profile: Profile,
        topSeeds: List<Song>,
        radios: Map<String, List<MusicTrack>>,
        dayKey: Int,
        yesterday: Set<String> = emptySet()
    ): List<DailyMix> {
        if (topSeeds.isEmpty()) return emptyList()
        val random = Random(dayKey.toLong())
        // Artistas que salen en la radio de cada uno de tus artistas favoritos
        val radioArtists = topSeeds.associate { seed ->
            artistKey(seed.artist) to radios[seed.id].orEmpty().map { artistKey(it.song.artist) }.toSet()
        }
        val ranked = profile.artistScore.entries.filter { it.value > 0.5 }.sortedByDescending { it.value }.map { it.key }.take(16)
        val assigned = HashSet<String>()
        val mixes = mutableListOf<DailyMix>()
        val ytmNames = HashMap<String, String>()
        radios.values.flatten().forEach { t ->
            if (t.artistIds.isNotEmpty()) t.song.artist.split(", ").forEach { n -> ytmNames.putIfAbsent(artistKey(n), n.trim()) }
        }

        for (seed in topSeeds) {
            if (mixes.size >= 6) break
            val anchor = artistKey(seed.artist)
            if (anchor in assigned || radios[seed.id].isNullOrEmpty()) continue
            val members = listOf(anchor) + ranked.filter { other ->
                other != anchor && other !in assigned &&
                    (other in radioArtists[anchor].orEmpty() || anchor in radioArtists[other].orEmpty())
            }.take(3)
            assigned += members

            // Tus canciones de esos artistas: cada día otra selección entre las que te gustan, y lo que
            // ya salió ayer tiene menos papeletas
            val own = profile.songScore.entries
                .filter { it.value > 0 }
                .mapNotNull { e -> profile.songs[e.key]?.let { it to e.value } }
                .filter { (s, _) -> artistKey(s.artist) in members && profile.allowed(s) }
                .sortedByDescending { (_, v) -> v }
                .take(60)
                .sortedByDescending { (s, v) -> v.coerceAtMost(8.0) * (0.35 + random.nextDouble()) * (if (s.id in yesterday) 0.4 else 1.0) }
                .map { it.first }
                .take(22)
            // Recomendaciones del mismo estilo
            val memberSeeds = topSeeds.filter { artistKey(it.artist) in members }
            val ownIds = own.map { it.id }.toSet()
            val freshAll = memberSeeds.flatMap { radios[it.id].orEmpty().drop(1) }
                .filter { reasonableLength(it) && profile.allowed(it.song) && it.song.id !in ownIds }
                .map { it.song }
                .distinctBy { it.id }
                .shuffled(random)
            // Recomendaciones que no salieran ayer primero
            val fresh = (freshAll.filter { it.id !in yesterday } + freshAll.filter { it.id in yesterday }).take(28)
            val songs = interleave(own, fresh).distinctBy { it.id }.diversify(maxPerArtist = 6, consecutive = true).take(50)
            if (songs.size < 8) continue
            // Nombres como los escribe YouTube Music ("Nicky Jam", no "NickyJamTV"); sin canales que no sean artistas
            val names = members.mapNotNull { key -> ytmNames[key] ?: profile.artistDisplay[key]?.takeIf { ytmNames.isEmpty() } }
                .ifEmpty { members.mapNotNull { profile.artistDisplay[it] } }
            mixes += DailyMix(mixes.size + 1, names, hiResCover(seed.thumbnailUrl), songs)
        }
        return mixes
    }

    private suspend fun buildDiscoverWeekly(
        profile: Profile,
        topSeeds: List<Song>,
        radios: Map<String, List<MusicTrack>>,
        pool: Map<String, Candidate>,
        weekKey: Int
    ): List<Song> {
        // Además de las radios, "También te puede interesar" de tus 3 canciones top: más variedad
        val extra = coroutineScope {
            topSeeds.take(3).map { s -> async { YouTubeMusic.related(s.id).first } }.awaitAll().flatten()
        }
        val random = Random(weekKey.toLong())
        val scores = HashMap<String, Pair<Song, Double>>()
        pool.values.forEach { c -> scores[c.track.song.id] = c.track.song to c.score * (1 + 0.3 * (c.hits - 1)) }
        extra.forEachIndexed { i, t ->
            val prev = scores[t.song.id]?.second ?: 0.0
            scores[t.song.id] = t.song to prev + 0.6 * (1.0 - i / 40.0).coerceAtLeast(0.1)
        }
        val discover = scores.values
            .filter { (s, _) -> s.id !in profile.known && profile.allowed(s) }
            .map { (s, v) ->
                // Descubrir = sobre todo artistas que aún no escuchas
                val novelty = if ((profile.artistScore[artistKey(s.artist)] ?: 0.0) > 1.0) 0.45 else 1.0
                s to v * novelty * (0.85 + random.nextDouble() * 0.3)
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .diversify(maxPerArtist = 1)
            .take(30)
        return discover.ifEmpty { radios.values.flatten().map { it.song }.filter { it.id !in profile.known }.distinctBy { it.id }.take(30) }
    }

    private fun topArtists(profile: Profile, artistIds: Map<String, String>, ytmNames: Map<String, String>): List<TopArtist> =
        profile.artistScore.entries.filter { it.value > 0.3 }.sortedByDescending { it.value }.take(12).mapNotNull { (key, value) ->
            val song = profile.songScore.entries
                .mapNotNull { e -> profile.songs[e.key]?.takeIf { artistKey(it.artist) == key }?.let { it to e.value } }
                .maxByOrNull { it.second }?.first ?: return@mapNotNull null
            TopArtist(ytmNames[key] ?: profile.artistDisplay[key] ?: primaryArtist(song.artist), artistIds[key], song, value)
        }

    /** Novedades de tus artistas (de este año) y "Fans de… también escuchan". */
    private suspend fun buildReleaseRadar(profile: Profile, top: List<TopArtist>): Pair<List<Song>, List<SimilarArtists>> {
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
        }.flatten().map { it.song }.filter { profile.allowed(it) }.distinctBy { it.id }.take(30)

        val topKeys = top.map { artistKey(it.name) }.toSet()
        val similar = pages.take(3).mapNotNull { (artist, page) ->
            val list = page.similar.filter { artistKey(it.name) !in profile.hiddenArtists }
            if (list.size >= 3) SimilarArtists(artist.name, list.sortedBy { artistKey(it.name) in topKeys }.take(10)) else null
        }.take(2)
        return songs to similar
    }

    private fun onRepeat(profile: Profile): List<Song> =
        profile.playCounts30.entries.filter { it.value >= 2 }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { profile.songScore[it.key] ?: 0.0 })
            .mapNotNull { profile.songs[it.key] }
            .filter { profile.allowed(it) }
            .take(30)
            .takeIf { it.size >= 5 }.orEmpty()

    private fun repeatRewind(profile: Profile): List<Song> {
        val cutoff = System.currentTimeMillis() - 30 * DAY
        return profile.totalPlays.entries
            .filter { it.value >= 3 && (profile.lastPlayed[it.key] ?: 0L) < cutoff }
            .sortedByDescending { it.value }
            .mapNotNull { profile.songs[it.key] }
            .filter { profile.allowed(it) }
            .take(30)
            .takeIf { it.size >= 5 }.orEmpty()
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
        exclude: Set<String> = emptySet()
    ): List<Song> = withContext(Dispatchers.IO) {
        if (playlist.isEmpty()) return@withContext emptyList()
        YouTubeMusic.init(context)
        val profile = profile(db)
        val inPlaylist = playlist.map { it.id }.toSet()
        val seeds = playlist.distinctBy { artistKey(it.artist) }.shuffled(Random(page * 31L + playlist.size)).take(4)
        val radios = coroutineScope { seeds.map { s -> async { YouTubeMusic.radio(s.id).drop(1) } }.awaitAll() }
        val scores = HashMap<String, Pair<Song, Double>>()
        radios.forEach { radio ->
            radio.forEachIndexed { rank, t ->
                if (!reasonableLength(t) || !profile.allowed(t.song) || t.song.id in inPlaylist || t.song.id in exclude) return@forEachIndexed
                val prev = scores[t.song.id]?.second ?: 0.0
                scores[t.song.id] = t.song to prev + (1.0 - rank / 50.0).coerceAtLeast(0.1)
            }
        }
        scores.values.sortedByDescending { it.second }.map { it.first }.diversify(maxPerArtist = 2).take(10)
    }

    // ------------------------------------------------------------------ Autoplay y radios

    /**
     * Canciones para seguir sonando cuando se acaba la cola (como el autoplay de Spotify):
     * la radio de la canción, sin lo que no te interesa, lo que sueles saltar ni lo que acaba de sonar,
     * dando algo de prioridad a tus artistas.
     */
    suspend fun autoplay(context: Context, db: PlaylistDatabaseHelper, seed: Song, exclude: Set<String>): List<Song> =
        withContext(Dispatchers.IO) {
            YouTubeMusic.init(context)
            val profile = profile(db)
            val radio = YouTubeMusic.radio(seed.id).drop(1)
            // Mismo artista que la canción que sonaba: suben en la lista (la radio ya es del mismo estilo)
            val seedArtists = seed.artist.split(", ", " & ", " feat. ", " ft. ", " x ").map { artistKey(it) }.filter { it.isNotBlank() }.toSet()
            fun sameArtist(s: Song) = s.artist.split(", ", " & ", " feat. ", " ft. ", " x ").any { artistKey(it) in seedArtists }
            radio.filter { reasonableLength(it) && it.song.id !in exclude && profile.allowed(it.song) && !profile.playedWithin(it.song.id, 3 * 60 * 60 * 1000L) }
                .mapIndexed { i, t -> t.song to (1.0 - i / 60.0) + 0.25 * affinity(profile, t.song) + (if (sameArtist(t.song)) 0.35 else 0.0) }
                .sortedByDescending { it.second }
                .map { it.first }
                .diversify(maxPerArtist = 5, consecutive = true)
                .take(25)
        }

    /** Radio de una canción ya filtrada con tus gustos (pantalla "Radio de…"). */
    suspend fun radioFor(context: Context, db: PlaylistDatabaseHelper, seed: Song): List<Song> = withContext(Dispatchers.IO) {
        YouTubeMusic.init(context)
        val profile = profile(db)
        val tracks = YouTubeMusic.radio(seed.id)
        if (tracks.isEmpty()) return@withContext emptyList()
        val rest = tracks.drop(1).filter { reasonableLength(it) && profile.allowed(it.song) }.map { it.song }
        (listOf(tracks.first().song.copy(thumbnailUrl = seed.thumbnailUrl)) + rest).diversify(maxPerArtist = 4, consecutive = true)
    }

    // ------------------------------------------------------------------ Utilidades

    private fun registerArtistIds(track: MusicTrack, out: MutableMap<String, String>) {
        val names = track.song.artist.split(", ")
        names.zip(track.artistIds).forEach { (name, id) -> out.putIfAbsent(artistKey(name), id) }
    }

    private fun interleave(a: List<Song>, b: List<Song>): List<Song> {
        val out = ArrayList<Song>(a.size + b.size)
        val max = maxOf(a.size, b.size)
        for (i in 0 until max) {
            a.getOrNull(i)?.let(out::add)
            b.getOrNull(i)?.let(out::add)
        }
        return out
    }

    /**
     * Reparte los artistas: como mucho [maxPerArtist] canciones de cada uno y, si [consecutive],
     * evita que suenen dos seguidas del mismo (lo pospone un poco en vez de quitarlo).
     */
    private fun List<Song>.diversify(maxPerArtist: Int, consecutive: Boolean = false): List<Song> {
        val counts = HashMap<String, Int>()
        val limited = filter { s ->
            val key = artistKey(s.artist)
            val n = counts[key] ?: 0
            if (n >= maxPerArtist) false else { counts[key] = n + 1; true }
        }
        if (!consecutive) return limited
        val pending = ArrayDeque(limited)
        val out = ArrayList<Song>(limited.size)
        while (pending.isNotEmpty()) {
            val lastKey = out.lastOrNull()?.let { artistKey(it.artist) }
            val index = pending.indexOfFirst { artistKey(it.artist) != lastKey }.takeIf { it >= 0 } ?: 0
            out += pending.removeAt(index)
        }
        return out
    }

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
        .put("because", JSONArray().apply { r.becauseYouListened.forEach { put(JSONObject().put("seed", songJson(it.seed)).put("songs", songsJson(it.songs))) } })
        .put("forYou", songsJson(r.forYou))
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
        becauseYouListened = o.optJSONArray("because").objs().map { SeededSongs(songOf(it.getJSONObject("seed")), songsOf(it.getJSONArray("songs"))) },
        forYou = songsOf(o.optJSONArray("forYou")),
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
