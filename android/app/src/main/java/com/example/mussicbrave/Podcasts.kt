package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** [channel]: el canal que lo publica, si se sabe. Un canal entero, con los episodios de todos sus pódcasts, es también un [Podcast]: su [id] es el del canal. */
data class Podcast(val id: String, val name: String, val author: String, val cover: String, val channel: String = "") {
    val isChannel: Boolean get() = id.startsWith("UC")
}
/** [seconds]: lo que dura (0 si no se sabe). [date]: cuándo salió, como lo escribe YouTube Music. La portada de [song] es la del pódcast. */
data class Episode(val song: Song, val seconds: Int, val date: String) {
    /** La imagen del episodio, apaisada. */
    val still: String get() = "https://i.ytimg.com/vi/${song.id}/hq720.jpg"
    val smallStill: String get() = "https://i.ytimg.com/vi/${song.id}/mqdefault.jpg"
}

/**
 * Pódcasts: los de YouTube Music. Un episodio suena como una canción más, pero no cuenta para tus gustos ni para tu
 * resumen, y se queda guardado por dónde ibas. Los que sigues y por dónde vas van con la cuenta ([Extras]).
 */
object Podcasts {
    /** Un episodio que se ha puesto: por dónde va ([at], en ms) y cuánto dura. [on]: cuándo fue. */
    data class Heard(val song: Song, val show: Podcast?, val at: Long, val length: Long, val done: Boolean, val on: Long) {
        val part: Float get() = if (done) 1f else if (length <= 0) 0f else (at.toFloat() / length).coerceIn(0f, 1f)
    }

    /** Los que sigues, el último primero. */
    var followed by mutableStateOf<List<Podcast>>(emptyList())
        private set
    var heard by mutableStateOf<Map<String, Heard>>(emptyMap())
        private set
    /** Los que has descargado en este aparato. Van aparte: siguen siendo episodios aunque se borre lo demás. */
    var kept by mutableStateOf<Map<String, Heard>>(emptyMap())
        private set
    /** Un episodio que ha salido desde la última vez que se miró. [on]: cuándo se vio. */
    data class Fresh(val episode: Episode, val show: Podcast, val on: Long)
    private var fresh by mutableStateOf<List<Fresh>>(emptyList())
    /** Los nuevos de los que sigues que aún no has oído. */
    val news: List<Fresh> get() = System.currentTimeMillis().let { now -> fresh.filter { f -> now - f.on < 14 * DAY && isFollowed(f.show.id) && heard[f.episode.song.id]?.let { it.done || it.at >= MIN } != true } }
    /** Lo que ya tenía cada uno la última vez que se miró. */
    private var seen: Map<String, List<String>> = emptyMap()
    /** Cada pódcast (por su nombre), a la velocidad que se le ha puesto; los demás, a [base]. */
    private var rates: Map<String, Float> = emptyMap()
    private var base = 1f
    private var tuned: String? = null
    /** A qué velocidad va el que suena. */
    var speed by mutableFloatStateOf(1f)
        private set
    val speeds = listOf(1f, 1.2f, 1.5f, 1.8f, 2f, 0.8f)

    /** A medias, el último que se ha oído primero. */
    val started: List<Heard> get() = heard.values.filter { !it.done && it.at >= MIN }.sortedByDescending { it.on }

    private const val MIN = 10_000L
    private const val KEEP = 400
    private const val DAY = 24 * 60 * 60 * 1000L
    private var file: File? = null
    private val disk = Executors.newSingleThreadExecutor { r -> Thread(r, "podcasts").apply { isDaemon = true } }

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
        followed = o.optJSONArray("shows").objects().map(::show)
        heard = o.optJSONArray("heard").objects().associate { h -> h.getString("id") to heard(h) }
        base = o.optDouble("speed", 1.0).toFloat(); speed = base
        rates = o.optJSONObject("rates")?.let { r -> r.keys().asSequence().associateWith { k -> r.optDouble(k, 1.0).toFloat().coerceIn(0.5f, 3f) } }.orEmpty()
        intros = o.optJSONObject("intros")?.let { r -> r.keys().asSequence().associateWith { k -> r.optInt(k).coerceIn(0, 600) } }.orEmpty()
        dropSince = o.optLong("drop")
        kept = o.optJSONArray("kept").objects().associate { h -> h.getString("id") to heard(h) }
        fresh = o.optJSONArray("fresh").objects().mapNotNull { x -> runCatching { heard(x).let { h -> Fresh(Episode(h.song, (h.length / 1000).toInt(), x.optString("date")), h.show!!, h.on) } }.getOrNull() }
        seen = o.optJSONObject("seen")?.let { s -> s.keys().asSequence().associateWith { k -> s.optJSONArray(k)?.let { a -> (0 until a.length()).map(a::optString) }.orEmpty() } }.orEmpty()
        looked = o.optLong("looked")
    }

    /** Lo que comparte con tus otros aparatos. */
    fun share() {
        Extras.side(Extras.SHOW, Extras.Side(
            { followed.map { Extras.Item(Extras.SHOW, it.id, 0, json(it)) } },
            { x -> synchronized(this) {
                followed = when {
                    x.id == "*" -> emptyList()
                    x.v == null -> followed.filter { it.id != x.id }
                    else -> listOf(show(x.v)) + followed.filter { it.id != x.id }
                }
                save()
            } }
        ))
        Extras.side(Extras.EPISODE, Extras.Side(
            { heard.values.filter { it.at >= MIN || it.done || Extras.get(Extras.EPISODE, it.song.id) != null }.map { Extras.Item(Extras.EPISODE, it.song.id, it.on, json(it)) } },
            { x -> synchronized(this) {
                if (x.id == "*") heard = heard.filterValues { it.on > x.at }
                else x.v?.let { v -> if ((heard[x.id]?.on ?: 0) < x.at) heard = heard + (x.id to heard(v.put("id", x.id)).copy(on = x.at)) }
                save()
            } }
        ))
    }

    /** Lo que suena pero no es música tuya: un episodio o una emisora de radio ([Stations]). */
    fun isEpisode(id: String?) = id != null && (Stations.isOne(id) || id in heard || id in kept)
    /** El pódcast (o el canal) desde el que se puso un episodio. */
    fun showOf(id: String?): Podcast? = id?.let { (heard[it] ?: kept[it])?.show }
    fun isFollowed(id: String) = followed.any { it.id == id }

    @Synchronized
    fun toggle(p: Podcast): Boolean {
        val on = !isFollowed(p.id)
        followed = if (on) listOf(p) + followed else followed.filter { it.id != p.id }
        seen = pages[p.id].takeIf { on }?.let { seen + (p.id to it) } ?: (seen - p.id)
        if (on) Extras.put(Extras.SHOW, p.id, json(p)) else Extras.remove(Extras.SHOW, p.id)
        save()
        return on
    }

    /** Va a sonar [episode]: a la velocidad de su pódcast. */
    fun tune(episode: Song): Float { tuned = episode.artist.trim().ifEmpty { null }; speed = tuned?.let { rates[it] } ?: base; return speed }

    /** La del que suena, que la recuerda para sus demás episodios. */
    fun changeSpeed(v: Float) { speed = v; tuned?.let { rates = rates + (it to v) } ?: run { base = v }; save() }

    /** Antes de poner un episodio: así el reproductor sabe que no es una canción. */
    @Synchronized
    fun know(episodes: List<Episode>, show: Podcast?) {
        val now = System.currentTimeMillis()
        val new = episodes.filter { it.song.id !in heard }.associate { it.song.id to Heard(it.song, show, 0, it.seconds * 1000L, false, now) }
        if (new.isEmpty()) return
        val all = heard + new
        // Primero sobran los que no se han llegado a oír
        heard = if (all.size <= KEEP) all else all.values.sortedWith(compareByDescending<Heard> { it.at > 0 || it.done }.thenByDescending { it.on }).take(KEEP).associateBy { it.song.id }
        save()
    }

    /** Antes de descargar uno, y al quitar su descarga. */
    @Synchronized
    fun keep(e: Episode, show: Podcast?) { know(listOf(e), show); kept = kept + (e.song.id to Heard(e.song, show ?: showOf(e.song.id), 0, e.seconds * 1000L, false, System.currentTimeMillis())); save() }
    /** Lo mismo con uno que ya se conoce. */
    fun keep(song: Song) { if (song.id !in kept) heard[song.id]?.let { keep(Episode(it.song, (it.length / 1000).toInt(), ""), it.show) } }
    @Synchronized
    fun drop(ids: Collection<String>) { if (ids.any { it in kept }) { kept = kept - ids.toSet(); save() } }

    /** Desde cuándo se borran solos los descargados al acabarlos; 0: no se borran. */
    private var dropSince by mutableStateOf(0L)
    val dropsHeard get() = dropSince > 0
    @Synchronized
    fun dropHeard(on: Boolean) { dropSince = if (on) System.currentTimeMillis() else 0; save() }

    /** Los descargados que se han acabado de oír desde que se pidió, y que no son [playing]. Si se descarga uno ya oído, se queda hasta que se oiga otra vez. */
    fun over(playing: String?): List<Song> = if (dropSince == 0L) emptyList() else
        kept.values.filter { k -> k.song.id != playing && heard[k.song.id]?.let { it.done && it.on > dropSince && it.on > k.on } == true }.map { it.song }

    /** Por dónde va. Los últimos 30 s (o el final) lo dan por oído. */
    @Synchronized
    fun tell(id: String, at: Long, length: Long, ended: Boolean = false) {
        val h = heard[id] ?: return
        val long = if (length > 0) length else h.length
        if (!ended && at < 1000 && h.at >= MIN) return // acaba de cargar: aún no ha saltado a su sitio
        val done = ended || long > 60_000 && at > long - 30_000
        heard = heard + (id to h.copy(at = if (done) 0 else at, length = long, done = done || h.done && at < MIN, on = System.currentTimeMillis()))
        save()
        // Al acabarlo, enseguida; mientras suena, cada cinco minutos (y al pausar: lo pide el reproductor)
        if (done && !h.done) Extras.soon() else Extras.refresh(5 * 60_000)
    }

    @Synchronized
    fun mark(id: String, done: Boolean) {
        val h = heard[id] ?: return
        heard = heard + (id to h.copy(at = 0, done = done, on = System.currentTimeMillis()))
        save(); Extras.soon()
    }

    /** Los segundos del principio que se saltan en cada pódcast (por su nombre): la sintonía y los anuncios de siempre. */
    private var intros by mutableStateOf<Map<String, Int>>(emptyMap())
    val introChoices = listOf(0, 15, 30, 45, 60, 90, 120, 180)
    fun intro(show: String): Int = intros[show.trim()] ?: 0
    @Synchronized
    fun skipIntro(show: String, seconds: Int) { intros = if (seconds > 0) intros + (show.trim() to seconds) else intros - show.trim(); save() }

    /** Desde dónde seguir (unos segundos antes, para coger el hilo); si no se ha empezado, detrás de la intro que se salte. 0 = desde el principio. */
    fun resumeAt(id: String): Long {
        val h = heard[id] ?: return 0
        if (!h.done && h.at >= MIN) return (h.at - 3000).coerceAtLeast(0)
        return (intro(h.song.artist) * 1000L).takeIf { h.length <= 0 || h.length > it * 3 } ?: 0
    }

    @Synchronized
    fun clear() { followed = emptyList(); heard = emptyMap(); fresh = emptyList(); seen = emptyMap(); rates = emptyMap(); intros = emptyMap(); base = 1f; speed = 1f; tuned = null; save() }

    // ------------------------------------------------------------------ Episodios nuevos

    private var looked = 0L
    private val looking = java.util.concurrent.atomic.AtomicBoolean()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Los episodios que se han visto en la página de cada uno: al seguirlo, esos ya no son nuevos. */
    private val pages = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /**
     * Mira si ha salido algo en los que sigues y lo apunta en [news]; devuelve solo lo de esta vez. De uno que se mira
     * por primera vez se apunta lo que hay y ya. [every]: si se ha mirado hace menos, no se vuelve a preguntar.
     */
    suspend fun look(every: Long = 0): List<Fresh> {
        if (followed.isEmpty() || System.currentTimeMillis() - looked < every || !looking.compareAndSet(false, true)) return emptyList()
        try {
            val found = ArrayList<Fresh>(); var asked = false
            for ((i, p) in followed.take(40).withIndex()) {
                if (i > 0) kotlinx.coroutines.delay(900) // poco a poco: no es urgente
                val page = load(p) ?: continue
                asked = true
                found += arrived(p, page.episodes)
            }
            if (asked) synchronized(this) { looked = System.currentTimeMillis(); save() } // sin conexión no cuenta
            return found
        } finally { looking.set(false) }
    }

    /** Lo mismo, sin esperar a que acabe (al abrir la pestaña). */
    fun lookSoon(every: Long) { scope.launch { runCatching { look(every) } } }

    /** Vienen con el último primero: los nuevos son los que hay antes del primero conocido (si se borra uno, asoma por abajo otro más viejo). */
    @Synchronized
    internal fun arrived(p: Podcast, episodes: List<Episode>): List<Fresh> {
        val ids = episodes.map { it.song.id }.ifEmpty { return emptyList() }
        val before = seen[p.id]
        seen = seen + (p.id to (ids + before.orEmpty()).distinct().take(200))
        if (before == null || !isFollowed(p.id)) return emptyList()
        val now = System.currentTimeMillis()
        val new = episodes.takeWhile { it.song.id !in before }.take(3).filter { e -> heard[e.song.id]?.let { it.done || it.at >= MIN } != true && fresh.none { it.episode.song.id == e.song.id } }.map { Fresh(it, p, now) }
        fresh = (new + fresh).take(60)
        save()
        return new
    }

    private fun save() {
        val f = file ?: return
        val shows = followed; val all = heard; val v = base; val each = rates; val skips = intros; val drop = dropSince; val mine = kept; val new = fresh; val old = seen; val last = looked
        disk.execute {
            val o = JSONObject().put("shows", JSONArray(shows.map(::json))).put("speed", v.toDouble()).put("rates", JSONObject().apply { each.forEach { (k, r) -> put(k, r.toDouble()) } })
                .put("drop", drop).put("intros", JSONObject().apply { skips.forEach { (k, n) -> put(k, n) } })
                .put("heard", JSONArray(all.values.map(::json))).put("kept", JSONArray(mine.values.map(::json)))
                .put("fresh", JSONArray(new.map { f -> json(Heard(f.episode.song, f.show, 0, f.episode.seconds * 1000L, false, f.on)).put("date", f.episode.date) }))
                .put("seen", JSONObject().apply { old.forEach { (k, l) -> put(k, JSONArray(l)) } }).put("looked", last)
            runCatching {
                val tmp = File(f.path + ".tmp"); tmp.writeText(o.toString())
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            }
        }
    }

    private fun json(h: Heard) = JSONObject().put("id", h.song.id).put("title", h.song.title).put("artist", h.song.artist).put("cover", h.song.thumbnailUrl)
        .put("at", h.at).put("length", h.length).put("done", h.done).put("on", h.on).apply { h.show?.let { put("show", json(it)) } }
    private fun heard(h: JSONObject) = Heard(Song(h.getString("id"), h.optString("title"), h.optString("artist"), h.optString("cover")), h.optJSONObject("show")?.let(::show), h.optLong("at"), h.optLong("length"), h.optBoolean("done"), h.optLong("on"))
    private fun json(p: Podcast) = JSONObject().put("id", p.id).put("name", p.name).put("author", p.author).put("cover", p.cover).put("channel", p.channel)
    private fun show(o: JSONObject) = Podcast(o.getString("id"), o.optString("name"), o.optString("author"), o.optString("cover"), o.optString("channel"))

    // ------------------------------------------------------------------ YouTube Music

    /** Lo que trae la página de un pódcast. [next]: para pedir los episodios que faltan, o null. */
    class Page(val show: Podcast, val about: String, val episodes: List<Episode>, val next: String?, val shows: List<Podcast> = emptyList(), val only: Boolean = true)

    /**
     * Los pódcasts de un canal. [only]: solo hace pódcasts (o casi); si no, también tiene música y esto es un apartado
     * más de su perfil. [latest]: sus últimos episodios.
     */
    class Channel(val self: Podcast, val shows: List<Podcast>, val latest: List<Episode>, val only: Boolean, internal val more: JSONObject?, internal val visitor: String?)

    private val channels = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Channel>>()

    /** Lo que publica el canal [id] como pódcast. null: no se ha podido mirar; sin [Channel.shows] ni [Channel.latest], no publica ninguno. */
    suspend fun channel(id: String): Channel? {
        channels[id]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return it.second }
        val data = YouTubeMusic.post("browse", JSONObject().put("browseId", id), lang) ?: return null
        val visitor = data.optJSONObject("responseContext")?.optString("visitorData")?.ifBlank { null }
        val head = all(data, "musicVisualHeaderRenderer").firstOrNull() ?: all(data, "musicImmersiveHeaderRenderer").firstOrNull()
        val name = text(head?.optJSONObject("title")).trim()
        val shelves = all(data, "musicCarouselShelfRenderer")
        val shelf = shelves.firstOrNull { s -> all(s, "musicTwoRowItemRenderer").let { rows -> rows.isNotEmpty() && rows.all { card(it) != null } } }
        var shows = shelf?.let(::cards).orEmpty()
        shelf?.let(::button)?.let { b -> YouTubeMusic.post("browse", b, lang, visitor)?.let(::cards)?.takeIf { it.size > shows.size }?.let { shows = it } }
        val image = head?.let { h -> h.optJSONObject("foregroundThumbnail")?.let(::image)?.ifBlank { null } ?: image(h) }.orEmpty().ifEmpty { shows.firstOrNull()?.cover.orEmpty() }
        val self = Podcast(id, name, "", image, id)
        return Channel(self, shows, episodes(data, self).distinctBy { it.song.id }, onlyPodcasts(data), shelves.firstOrNull { all(it, "musicMultiRowListItemRenderer").isNotEmpty() }?.let(::button), visitor)
            .also { channels[id] = System.currentTimeMillis() to it }
    }

    /**
     * ¿Ese canal solo hace pódcasts? Tiene episodios y nada que huela a música: ni página de artista, ni canciones, ni
     * discos, ni videoclips; como mucho, algún vídeo suelto. Ante la duda, no.
     */
    internal fun onlyPodcasts(data: JSONObject): Boolean {
        val episodes = all(data, "musicMultiRowListItemRenderer").size
        if (episodes == 0 || all(data, "musicVisualHeaderRenderer").isEmpty() || all(data, "musicShelfRenderer").isNotEmpty()) return false
        val cards = all(data, "musicTwoRowItemRenderer")
        if (cards.any { c -> all(c, "browseEndpoint").any { it.optString("browseId").startsWith("MPRE") } }) return false
        val videos = cards.mapNotNull { it.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint") }
        val clips = videos.any { v -> all(v, "watchEndpointMusicConfig").any { it.optString("musicVideoType") in setOf("MUSIC_VIDEO_TYPE_OMV", "MUSIC_VIDEO_TYPE_ATV", "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC") } }
        return !clips && videos.size < 10 && videos.size <= episodes
    }

    private val named = java.util.concurrent.ConcurrentHashMap<String, List<Podcast>>()

    /** Los canales con pódcasts que se llaman como [query]: YouTube Music no los da al buscar artistas. */
    suspend fun creators(query: String): List<Podcast> {
        val q = SongList.plain(query.trim())
        if (q.isEmpty()) return emptyList()
        named[q]?.let { return it }
        return (search(query) ?: return emptyList()).filter { it.channel.isNotEmpty() }.distinctBy { it.channel }
            .filter { SongList.plain(it.author).let { a -> a == q || q.length >= 4 && a.startsWith(q) } }.take(3)
            .map { Podcast(it.channel, it.author, "", it.cover, it.channel) }.also { named[q] = it }
    }

    private fun card(o: JSONObject): Podcast? {
        val id = o.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("MPSP") } ?: return null
        return Podcast(id, text(o.optJSONObject("title")).trim(), text(o.optJSONObject("subtitle")).trim(), image(o), author(o.optJSONObject("subtitle")))
    }
    private fun cards(o: JSONObject) = all(o, "musicTwoRowItemRenderer").mapNotNull(::card).distinctBy { it.id }
    /** El canal al que lleva un texto. */
    private fun author(o: JSONObject?) = all(o, "browseEndpoint").firstNotNullOfOrNull { b -> b.optString("browseId").takeIf { it.startsWith("UC") } }.orEmpty()
    /** Lo que hay que pedir para el «Ver todo» de un apartado. */
    private fun button(shelf: JSONObject): JSONObject? = all(shelf, "moreContentButton").firstOrNull()?.let { all(it, "browseEndpoint").firstOrNull() }
        ?.let { JSONObject().put("browseId", it.optString("browseId")).put("params", java.net.URLDecoder.decode(it.optString("params"), "UTF-8")) }

    /** null: no se ha podido buscar. */
    suspend fun search(query: String): List<Podcast>? {
        val data = YouTubeMusic.post("search", JSONObject().put("query", query).put("params", "EgWKAQJQAWoQEBAQCRAEEAMQBRAKEBUQEQ=="), lang) ?: return null
        return all(data, "musicResponsiveListItemRenderer").mapNotNull { row ->
            val id = row.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("MPSP") } ?: return@mapNotNull null
            val columns = row.optJSONArray("flexColumns").objects().map { text(it.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")) }
            Podcast(id, columns.getOrNull(0)?.trim().orEmpty().ifEmpty { return@mapNotNull null }, columns.getOrNull(1).orEmpty().trim(), image(row), author(row.optJSONArray("flexColumns")?.optJSONObject(1)))
        }.distinctBy { it.id }
    }

    suspend fun page(p: Podcast): Page? = load(p)?.also { page ->
        pages[p.id] = page.episodes.map { it.song.id }
        if (isFollowed(p.id)) arrived(p, page.episodes)
    }

    private suspend fun load(p: Podcast): Page? {
        if (p.isChannel) return channel(p.id)?.let { c -> Page(c.self.copy(name = c.self.name.ifEmpty { p.name }), "", c.latest, if (c.more != null) ALL else rest(c.shows.map { it.id }), c.shows, c.only) }
        val data = YouTubeMusic.post("browse", JSONObject().put("browseId", p.id), lang) ?: return null
        val head = all(data, "musicResponsiveHeaderRenderer").firstOrNull()
        val show = Podcast(p.id, text(head?.optJSONObject("title")).ifBlank { p.name }, text(head?.optJSONObject("straplineTextOne")).ifBlank { p.author }, head?.let(::image)?.ifBlank { null } ?: p.cover, author(head?.optJSONObject("straplineTextOne")).ifEmpty { p.channel })
        val about = head?.let { h -> all(h, "musicDescriptionShelfRenderer").firstOrNull()?.optJSONObject("description")?.let(::text) }.orEmpty().trim()
        return Page(show, about, episodes(data, show), next(data))
    }

    /** Más episodios, a partir de [token]. */
    suspend fun more(show: Podcast, token: String): Pair<List<Episode>, String?>? {
        if (!show.isChannel) return YouTubeMusic.post("browse", JSONObject().put("continuation", token), lang)?.let { episodes(it, show) to next(it) }
        // De un canal, primero los últimos de todos sus pódcasts juntos (YouTube Music da unos 180) y luego, pódcast a pódcast, los más antiguos
        if (token == ALL) {
            suspend fun ask(c: Channel) = YouTubeMusic.post("browse", JSONObject((c.more ?: JSONObject()).toString()), lang, c.visitor)?.let { episodes(it, show) }
            val c = channel(show.id) ?: return null
            var found = ask(c) ?: return null
            if (found.isEmpty()) { channels.remove(show.id); found = channel(show.id)?.let { ask(it) }.orEmpty() } // el «visitante» había caducado
            return found to rest(c.shows.map { it.id })
        }
        val (at, left) = token.split(' ').let { it[0] to it.drop(1) }
        val data = YouTubeMusic.post("browse", JSONObject().apply { if (at.startsWith("MPSP")) put("browseId", at) else put("continuation", at) }, lang) ?: return null
        return episodes(data, show) to rest(listOfNotNull(next(data)) + left)
    }

    private const val ALL = "todos"
    private fun rest(ids: List<String>) = ids.joinToString(" ").ifEmpty { null }

    private val lang get() = if (Lang.en) "en" else "es"
    private fun next(data: JSONObject) = all(data, "nextContinuationData").firstOrNull()?.optString("continuation")?.ifBlank { null }

    private fun episodes(data: JSONObject, show: Podcast) = all(data, "musicMultiRowListItemRenderer").mapNotNull { row ->
        val id = row.optJSONObject("onTap")?.optJSONObject("watchEndpoint")?.optString("videoId")?.ifBlank { null } ?: return@mapNotNull null
        val title = text(row.optJSONObject("title")).trim().ifEmpty { return@mapNotNull null }
        val length = row.optJSONObject("playbackProgress")?.optJSONObject("musicPlaybackProgressRenderer")?.optJSONObject("durationText")
        Episode(Song(id, title, show.name, show.cover), seconds(text(length)), text(row.optJSONObject("subtitle")).substringAfterLast("•").trim())
    }

    /** «• 2 h 50 min», «1 hr 5 min», «45 min», «50 s» → segundos. */
    internal fun seconds(t: String): Int = Regex("""(\d+)\s*([hms])""").findAll(t.lowercase()).sumOf {
        it.groupValues[1].toInt() * when (it.groupValues[2]) { "h" -> 3600; "m" -> 60; else -> 1 }
    }

    private fun text(o: JSONObject?): String = o?.optJSONArray("runs").objects().joinToString("") { it.optString("text") }
    private fun image(o: JSONObject): String = all(o, "musicThumbnailRenderer").firstOrNull()?.optJSONObject("thumbnail")?.optJSONArray("thumbnails").objects().lastOrNull()?.optString("url").orEmpty()
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun all(node: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): List<JSONObject> {
        when (node) {
            is JSONObject -> for (k in node.keys()) { val v = node.opt(k); if (k == key && v is JSONObject) out += v; all(v, key, out) }
            is JSONArray -> for (i in 0 until node.length()) all(node.opt(i), key, out)
        }
        return out
    }
}

/** «1 pódcast», «4 pódcasts» */
fun showsLabel(n: Int): String = if (n == 1) tr("1 pódcast") else tr("{0} pódcasts", n)

fun episodesLabel(n: Int): String = if (n == 1) tr("1 episodio") else tr("{0} episodios", n)

/** Lo que se dice de los pódcasts en la biblioteca. */
fun podcastsLabel(): String {
    val new = Podcasts.news.size; val half = Podcasts.started.size
    return if (new == 1) tr("1 episodio nuevo") else if (new > 1) tr("{0} episodios nuevos", new) else if (half > 0) tr("{0} a medias", half)
    else if (Podcasts.followed.isNotEmpty()) tr("{0} seguidos", Podcasts.followed.size) else tr("Episodios de lo que te interesa")
}

/** El aviso de episodios nuevos: título y texto. */
fun newsLabel(l: List<Podcasts.Fresh>): Pair<String, String> =
    if (l.size == 1) tr("Nuevo episodio de {0}", l[0].show.name) to l[0].episode.song.title
    else tr("{0} episodios nuevos", l.size) to l.joinToString(" · ") { it.show.name + ": " + it.episode.song.title }

/** Para quien no sabe qué buscar. */
fun podcastTopics() = listOf(tr("Humor"), tr("Historia"), tr("Crímenes reales"), tr("Entrevistas"), tr("Fútbol"), tr("Misterio"), tr("Ciencia"), tr("Noticias"), tr("Psicología"), tr("Tecnología"))

/** «1,5×» */
/** «0,75×», «1,5×», «2×». */
fun speedLabel(v: Float): String = String.format(Lang.locale, "%.2f", v).trimEnd('0').trimEnd(',', '.') + "×"

/** «2 h 50 min», «45 min». */
fun spanLabel(seconds: Int): String = (seconds + 30).let { s -> if (s >= 3600) tr("{0} h {1} min", s / 3600, s % 3600 / 60) else tr("{0} min", (s / 60).coerceAtLeast(1)) }

/** Debajo del título: la fecha y lo que dura, o lo que queda. */
fun introLabel(seconds: Int): String = if (seconds < 60) tr("{0} segundos", seconds) else if (seconds == 60) tr("1 minuto") else if (seconds % 60 == 0) tr("{0} minutos", seconds / 60) else "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} min"

fun episodeLabel(e: Episode, h: Podcasts.Heard?): String {
    val long = h?.length?.takeIf { it > 0 }?.let { (it / 1000).toInt() } ?: e.seconds
    val time = when {
        h?.done == true -> tr("Escuchado")
        h != null && h.at >= 10_000 && long > 0 -> tr("Quedan {0}", spanLabel((long - h.at / 1000).toInt().coerceAtLeast(0)))
        long > 0 -> spanLabel(long)
        else -> ""
    }
    return listOf(e.date, time).filter { it.isNotBlank() }.joinToString(" · ")
}

/** Por dónde seguir con [show], aunque ese episodio sea tan antiguo que no salga en [list]; si no hay ninguno a medias, el último sin oír. */
fun Podcasts.pending(show: Podcast, list: List<Episode>): Episode? =
    started.firstNotNullOfOrNull { h -> list.firstOrNull { it.song.id == h.song.id } ?: Episode(h.song, (h.length / 1000).toInt(), "").takeIf { h.show?.id == show.id } }
        ?: list.firstOrNull { heard[it.song.id]?.done != true } ?: list.firstOrNull()

/** Los que suenan al poner [chosen]: él y los que salieron después, en orden (la lista viene con el último primero). */
fun episodesFrom(list: List<Episode>, chosen: Episode): List<Episode> = list.subList(0, list.indexOf(chosen) + 1).asReversed().take(30).ifEmpty { listOf(chosen) }
