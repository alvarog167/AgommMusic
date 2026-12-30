package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Lista calculada para ti (mix, descubrimiento…). */
data class Curated(
    val key: String,
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val label: String,
    val color: Long,
    val cover: String?
)

/**
 * Recomendaciones en el PC: [Taste] decide con lo que escuchas (aquí y en el móvil) y YouTube Music
 * pone las parecidas (radios y "también te puede gustar"):
 *  - Para esta mañana / tarde / noche: lo que sueles poner a esa hora y otras del estilo.
 *  - Tus mixes: artistas que oyes juntos, con tus canciones y otras parecidas; cambian cada día.
 *  - Descubrimiento semanal: canciones nuevas para ti; cambia cada lunes.
 *  - En repetición y Cápsula del tiempo: lo que más pones y lo que ponías mucho.
 *  - Porque escuchaste…: parecidas a lo último que sonó.
 *  - Artistas que te pueden gustar.
 */
object Recommender {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var moment by mutableStateOf<Curated?>(null)
        private set
    var mixes by mutableStateOf<List<Curated>>(emptyList())
        private set
    var discovery by mutableStateOf<Curated?>(null)
        private set
    var onRepeat by mutableStateOf<Curated?>(null)
        private set
    var forgotten by mutableStateOf<Curated?>(null)
        private set
    /** «Hace un año»: lo que más sonaba por estas fechas. */
    var memory by mutableStateOf<Curated?>(null)
        private set
    var because by mutableStateOf<List<Pair<Song, List<Song>>>>(emptyList())
        private set
    var artists by mutableStateOf<List<RelatedArtist>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    /** Lo último de los artistas que sigues: (disco, artista). */
    var newReleases by mutableStateOf<List<Pair<Release, String>>>(emptyList())
        private set
    private var releasesFor = ""

    /** Todo lo de "Hecho para ti", en orden. */
    val all: List<Curated> get() = listOfNotNull(moment) + mixes + listOfNotNull(discovery, onRepeat, forgotten, memory)

    /** Sencillos y discos recientes de los artistas que sigues (los más nuevos primero). */
    private suspend fun refreshReleases() {
        val followed = Followed.artists.take(10)
        val key = followed.joinToString { it.channelId }
        if (key == releasesFor || followed.isEmpty()) return
        releasesFor = key
        val all = coroutineScope {
            followed.map { a -> async { YouTubeMusic.artistReleases(a.channelId)?.let { r -> (r.singles + r.albums).map { it to a.name } }.orEmpty() } }.awaitAll()
        }.flatten()
        // Los más nuevos primero, alternando artistas (que no salgan todos del mismo seguidos)
        val recent = all.filter { (it.first.year ?: 0) >= LocalDate.now().year - 1 }.distinctBy { it.first.browseId }
        val byArtist = recent.groupBy { it.second }.mapValues { e -> e.value.sortedByDescending { it.first.year ?: 0 }.toMutableList() }
        val mixed = ArrayList<Pair<Release, String>>()
        while (byArtist.values.any { it.isNotEmpty() } && mixed.size < 16) {
            byArtist.values.sortedByDescending { it.firstOrNull()?.first?.year ?: 0 }.forEach { l -> if (l.isNotEmpty()) mixed += l.removeAt(0) }
        }
        newReleases = mixed.take(16)
    }

    private val colors = listOf(0xFFE8115BL, 0xFF1E3264L, 0xFF148A08L, 0xFFBA5D07L, 0xFF7358FFL, 0xFF477D95L, 0xFFB02897L, 0xFF0D73ECL, 0xFFE1118CL, 0xFF537AA1L)

    fun get(key: String): Curated? = all.firstOrNull { it.key == key }

    // ------------------------------------------------------------------ Tus gustos

    private val shown by lazy { ShownMemory(java.io.File(AppDirs.data, "shown.tsv")) }
    @Volatile private var taste: Taste? = null
    private var tasteFor = ""

    /** Tus gustos ahora mismo. Se guardan un par de minutos: leer un año de escuchas tiene su coste. */
    suspend fun taste(fresh: Boolean = false): Taste {
        val liked = LibraryStore.liked.toList(); val listed = LibraryStore.playlists.flatMap { it.songs }; val history = LibraryStore.history.toList()
        val key = "${PlayLog.version}/${liked.size}/${listed.size}/${history.firstOrNull()?.id}/${Extras.version}"
        taste?.let { if (!fresh && key == tasteFor && System.currentTimeMillis() - it.now < 120_000) return it }
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val log = PlayLog.entries(now - 365 * Taste.DAY)
            val listens = log.map { Listen(it.song, it.at, it.listenedMs, it.durationMs) } + PlayLog.skips(now - 365 * Taste.DAY).map { Listen(it.song, it.at, it.listenedMs, it.durationMs, skipped = true) }
            // Lo del historial de antes de que se apuntaran las escuchas también dice algo
            val ids = log.mapTo(HashSet()) { it.song.id }
            val old = history.drop(1).filter { it.id !in ids }.mapIndexed { i, s -> Listen(s, now - 20 * Taste.DAY - i * 300_000L, 120_000) }
            Taste(listens + old, liked, listed, Hidden.also { it.tidy() }.songs, Hidden.artists, shown.counts(), now)
        }.also { taste = it; tasteFor = key }
    }

    private suspend fun radios(seeds: List<Song>): List<Pair<Song, List<MusicTrack>>> = coroutineScope {
        // De seis en seis: pedirlas todas a la vez es la forma de que YouTube nos frene
        seeds.distinctBy { it.id }.chunked(6).flatMap { l -> l.map { s -> async(Dispatchers.IO) { s to runCatching { YouTubeMusic.radio(s.id) }.getOrDefault(emptyList()) } }.awaitAll() }
    }.filter { it.second.isNotEmpty() }

    /**
     * Lo que sigue al acabarse la cola. Si has puesto una canción o un artista, su radio; si era una playlist,
     * parecidas a lo último que ha sonado, a tu gusto. [chosen]: lo que elegiste tú, sin lo añadido solo.
     */
    suspend fun next(queue: List<Song>, index: Int, chosen: List<Song> = queue): List<Song> {
        val now = queue.getOrNull(index)
        if (now != null && taste().isOneThing(chosen)) {
            val anchor = chosen.last()
            val (radios, mine) = coroutineScope {
                val r = async { radios(listOf(anchor, now)) }
                val m = async(Dispatchers.IO) { runCatching { YouTubeMusic.searchSongs(anchor.artist.split(",", " & ").first().trim(), 30).map { it.song } }.getOrDefault(emptyList()) }
                r.await() to m.await()
            }
            val own = radios.firstOrNull { it.first.id == anchor.id } ?: (anchor to emptyList())
            return taste().follow(listOf(own) + radios.filter { it.first.id != anchor.id }, mine, queue)
        }
        val seeds = queue.take(index + 1).takeLast(3).reversed()
        val radios = radios(seeds)
        if (radios.isEmpty()) return emptyList()
        return taste().next(radios, queue)
    }

    /** Radio de [seed]: sus parecidas, sin lo que sueles saltar ni dos seguidas del mismo artista. */
    suspend fun radioOf(seed: Song): List<Song> {
        val t = taste(); val key = Taste.trackKey(seed)
        return with(Taste) { YouTubeMusic.radio(seed.id).map { it.song }.filter { t.allowed(it) && trackKey(it) != key && it.id != seed.id }.distinctBy { trackKey(it) }.spread(5).apart() }
    }

    /** «Canciones recomendadas» al final de una playlist: parecidas a las que ya tiene. Con cada [page], otras de sus canciones como semilla, y sin las ya enseñadas ([seen]) mientras queden. */
    suspend fun suggestions(list: List<Song>, page: Int, seen: Set<String> = emptySet()): List<Song> {
        val have = list.flatMapTo(HashSet()) { listOf(Taste.trackKey(it), it.id) }
        val radios = radios(list.distinctBy { Taste.artistKey(it.artist) }.shuffled(kotlin.random.Random(page * 31L + list.size)).take(4))
        val all = with(Taste) { taste().rank(radios, new = false).filter { trackKey(it) !in have && it.id !in have } }
        return with(Taste) { all.filter { it.id !in seen }.spread(2).ifEmpty { all.spread(2) }.take(10) }
    }

    /** «Descubre deslizando»: canciones que no conoces, tirando de lo que acaba de gustarte ([liked]) y, si no, de tus gustos. */
    suspend fun fresh(liked: List<Song>, turn: Int): List<Song> {
        val t = taste(); val day = System.currentTimeMillis() / 60_000 + turn
        val radios = radios(liked + t.seeds(if (liked.isEmpty()) 3 else 1, day))
        return with(Taste) { t.rank(radios, novelty = 0.6, random = kotlin.random.Random(day)).spread(1).take(15) }
    }

    /** Canciones nuevas que pegan con una lista (aleatorio inteligente). */
    suspend fun similarTo(list: List<Song>, count: Int): List<Song> {
        val radios = radios(list.distinctBy { Taste.artistKey(it.artist) }.shuffled().take(6))
        val have = list.flatMapTo(HashSet()) { listOf(Taste.trackKey(it), it.id) }
        return with(Taste) { taste().rank(radios, new = false, random = kotlin.random.Random).filter { trackKey(it) !in have && it.id !in have }.spread(2).take(count) }
    }

    /** Lo que se acaba de marcar como «No me interesa», fuera ya de lo que hay hecho (los mixes duran todo el día). */
    private fun dropHidden() {
        fun clean(c: Curated) = Hidden.filter(c.songs).let { l -> if (l.size == c.songs.size) c else c.copy(songs = l, cover = if (l.any { it.thumbnailUrl == c.cover }) c.cover else l.firstOrNull()?.thumbnailUrl) }.takeIf { it.songs.size >= 5 }
        moment = moment?.let(::clean); mixes = mixes.mapNotNull(::clean); discovery = discovery?.let(::clean)
        onRepeat = onRepeat?.let(::clean); forgotten = forgotten?.let(::clean); memory = memory?.let(::clean)
        because = because.map { it.first to Hidden.filter(it.second) }.filter { it.second.size >= 5 && Hidden.filter(listOf(it.first)).isNotEmpty() }
        artists = artists.filter { !Hidden.isHidden(it.name) }
        newReleases = newReleases.filter { !Hidden.isHidden(it.second) }
    }

    // ------------------------------------------------------------------ Cuándo se recalcula

    /** Al arrancar, cuando cambia la biblioteca, al cambiar de parte del día y cada pocas horas. */
    fun start() {
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { load() } }
            launch { androidx.compose.runtime.snapshotFlow { Hidden.all }.collect { l -> if (l.isNotEmpty()) dropHidden() } }
            while (true) {
                runCatching { refreshReleases() }
                refreshIfNeeded()
                delay(60_000)
            }
        }
    }

    private var lastSignature = ""
    private var lastRun = 0L
    private var lastFull = ""
    private var day = 0L       // día de los mixes
    private var week = 0L      // semana (lunes) del descubrimiento
    private var momentKey = "" // día y parte del día

    private suspend fun refreshIfNeeded() {
        val history = LibraryStore.history
        val sig = "${LibraryStore.liked.size}/${LibraryStore.playlists.sumOf { it.songs.size }}/" + history.take(3).joinToString { it.id }
        val now = System.currentTimeMillis()
        val full = "${LibraryStore.liked.size / 5}/${LibraryStore.playlists.size}/${LocalDate.now()}/${Moment.at(Taste.hourOf(now))}"
        if (sig == lastSignature && full == lastFull && now - lastRun < 3 * 60 * 60_000L) return
        val all = full != lastFull || now - lastRun >= 3 * 60 * 60_000L || mixes.isEmpty()
        lastSignature = sig; lastFull = full; lastRun = now
        refresh(all)
    }

    private suspend fun refresh(full: Boolean) {
        loading = true
        try {
            val t = taste(fresh = true)
            if (t.isEmpty) return
            // Porque escuchaste…: lo último, y lo último de otro artista
            val last = LibraryStore.history.toList().distinctBy { Taste.artistKey(it.artist) }.take(2)
            if (last.map { it.id } != because.map { it.first.id }) {
                because = radios(last).map { (s, r) -> s to t.because(s, r) }.filter { it.second.size >= 5 }
            }
            onRepeat = t.onRepeat().takeIf { it.size >= 5 }?.let { Curated("on-repeat", tr("En repetición"), tr("Las canciones que más has escuchado este mes."), it, tr("En repetición"), 0xFF0D73ECL, it.first().thumbnailUrl) }
            forgotten = t.forgotten().takeIf { it.size >= 5 }?.let { Curated("rewind", tr("Cápsula del tiempo"), tr("Canciones que escuchabas mucho y hace tiempo que no suenan."), it, tr("Cápsula"), 0xFF8C1932L, it.first().thumbnailUrl) }
            if (!full) return
            memory = withContext(Dispatchers.IO) { Memories.of(PlayLog.entries().map { SongStory.Play(it.song, it.at, it.listenedMs) }, Taste::trackKey, t::allowed) }?.let { Curated("memory", it.title, it.text, it.songs, it.title, 0xFF7A4FBFL, it.songs.first().thumbnailUrl) }

            val now = System.currentTimeMillis()
            val today = LocalDate.now().toEpochDay(); val hour = Taste.hourOf(now); val weekend = Taste.weekendAt(now); val part = Moment.at(hour)
            val seeds = t.seeds(Taste.MIX_SEEDS, today)

            // Lo de ahora, según la hora
            "$today/$part".takeIf { it != momentKey || moment == null }?.let { key ->
                val mix = withContext(Dispatchers.Default) { t.forNow(radios(t.seeds(5, today, hour, weekend)), hour, weekend, today) }
                if (mix != null) {
                    moment = Curated("now", part.title, text(mix.artists, part.text), mix.songs, part.title.substringAfter(tr("Para ")).replaceFirstChar { it.uppercase() }, 0xFF1DB954L, mix.cover.thumbnailUrl)
                    momentKey = key
                    remember(t, mix.songs, today)
                }
            }

            // Tus mixes: los de cada día
            if (day != today || mixes.isEmpty()) {
                val before = if (day == today) emptySet() else mixes.flatMapTo(HashSet()) { m -> m.songs.map { it.id } }
                val radios = radios(seeds)
                val new = withContext(Dispatchers.Default) { t.mixes(radios, today, before) }
                if (new.isNotEmpty()) {
                    mixes = new.mapIndexed { i, m -> Curated("mix-${i + 1}", tr("Mix de {0}", m.artists.firstOrNull() ?: "hoy"), text(m.artists, ""), m.songs, tr("Mix {0}", i + 1), colors[i % colors.size], m.cover.thumbnailUrl) }
                    day = today
                    remember(t, new.flatMap { it.songs }, today)
                }
            }

            // Descubrimiento semanal, y los artistas que proponen los tuyos
            val monday = LocalDate.now().let { it.minusDays((it.dayOfWeek.value - 1).toLong()) }.toEpochDay()
            if (week != monday || discovery == null || artists.isEmpty()) {
                val from = t.seeds(10, monday)
                val related = coroutineScope { from.map { s -> async(Dispatchers.IO) { s to runCatching { YouTubeMusic.related(s.id) }.getOrDefault(emptyList<MusicTrack>() to emptyList()) } }.awaitAll() }
                if (week != monday || discovery == null) {
                    val fresh = withContext(Dispatchers.Default) { t.discover(radios(from) + related.map { it.first to it.second.first }.filter { it.second.isNotEmpty() }, monday) }
                    if (fresh.size >= 8) {
                        discovery = Curated("discovery", tr("Descubrimiento semanal"), tr("Canciones nuevas para ti. Cambia cada lunes."), fresh, tr("Descubrimiento"), 0xFF5038A0L, fresh.first().thumbnailUrl)
                        week = monday
                        remember(t, fresh, today)
                    }
                }
                artists = t.newArtists(related.map { it.second.second }) { it.name }.filter { a -> !Followed.isFollowing(a.channelId) }.take(12)
            }
            withContext(Dispatchers.IO) { runCatching { save() } }
            OfflineMixes.refresh(mixes)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            loading = false
        }
    }

    private fun text(artists: List<String>, other: String) = if (artists.isEmpty()) other else artists.take(3).joinToString(", ") + tr(" y más")

    private suspend fun remember(t: Taste, songs: List<Song>, today: Long) = withContext(Dispatchers.IO) { shown.add(songs.filter { !t.known(it) }, today) }

    // ------------------------------------------------------------------ Guardado: Inicio sale al instante al abrir

    private val file = java.io.File(AppDirs.data, "recs.json")

    private fun json(c: Curated) = JSONObject().put("k", c.key).put("t", c.title).put("s", c.subtitle).put("l", c.label).put("c", c.color).put("i", c.cover ?: "").put("songs", c.songs.toJsonArray())
    private fun curated(o: JSONObject) = Curated(o.getString("k"), o.getString("t"), o.getString("s"), songs(o.getJSONArray("songs")), o.getString("l"), o.getLong("c"), o.getString("i").ifBlank { null })
    private fun songs(a: JSONArray) = (0 until a.length()).map { Song.fromJson(a.getJSONObject(it)) }

    private fun save() {
        file.writeText(JSONObject().put("v", 2).put("day", day).put("week", week).put("moment", momentKey)
            .put("mixes", JSONArray().apply { mixes.forEach { put(json(it)) } })
            .apply { moment?.let { put("now", json(it)) }; discovery?.let { put("discovery", json(it)) } }
            .put("artists", JSONArray().apply { artists.forEach { put(JSONObject().put("id", it.channelId).put("n", it.name).put("i", it.thumbnailUrl ?: "").put("s", it.subtitle)) } })
            .toString())
    }

    private fun load() {
        val o = JSONObject(file.takeIf { it.exists() }?.readText() ?: return)
        // v2: diez mixes al día en vez de seis: los de hoy se rehacen
        if (o.optInt("v") !in 1..2) return
        day = if (o.optInt("v") == 2) o.getLong("day") else 0L; week = o.getLong("week"); momentKey = o.getString("moment")
        mixes = o.getJSONArray("mixes").let { a -> (0 until a.length()).map { curated(a.getJSONObject(it)) } }
        // Lo de la mañana no se enseña por la noche
        val now = System.currentTimeMillis()
        moment = o.optJSONObject("now")?.takeIf { momentKey == "${LocalDate.now().toEpochDay()}/${Moment.at(Taste.hourOf(now))}" }?.let(::curated)
        discovery = o.optJSONObject("discovery")?.let(::curated)
        artists = o.getJSONArray("artists").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { RelatedArtist(it.getString("id"), it.getString("n"), it.getString("i").ifBlank { null }, it.getString("s")) } } }
    }
}
