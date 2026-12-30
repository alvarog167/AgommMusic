package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** Una emisora. [place]: de dónde es. [hls]: se emite a trozos (.m3u8) y no de un tirón. */
data class Station(val id: String, val name: String, val url: String, val icon: String, val place: String, val tags: String, val hls: Boolean) {
    /** Suena como una canción más: la cola son las emisoras de la lista. */
    val song: Song get() = Song(Stations.MARK + id, name, place.ifEmpty { tr("Radio en directo") }, icon)
}

/**
 * La radio de siempre, en directo. Las emisoras salen de Radio Browser, un directorio abierto. No es música tuya: ni
 * cuenta para tus gustos, ni se descarga, ni tiene letra ([Podcasts.isEpisode] las deja fuera de todo eso). Las que
 * guardas van con la cuenta ([Extras]). El mismo archivo en el PC y en el móvil.
 */
object Stations {
    const val MARK = "fm-"
    private const val KEEP = 150
    private const val AIRED = 40
    private val servers = listOf("de1", "fi1", "de2", "at1")
    private const val AGENT = "MusicPlayer/1.0"

    /** Lo que este aparato no sabe leer, por su formato. */
    @Volatile var plays: (codec: String, hls: Boolean) -> Boolean = { _, _ -> true }

    /** Lo que ha dicho una emisora que sonaba. */
    data class Aired(val station: String, val artist: String, val title: String, val at: Long) { val text get() = if (artist.isEmpty()) title else "$artist – $title" }

    private var file: File? = null
    private val met = LinkedHashMap<String, Station>()
    var recent by mutableStateOf<List<Station>>(emptyList()); private set
    /** Las canciones que han ido sonando, la última primero. */
    var aired by mutableStateOf<List<Aired>>(emptyList()); private set
    /** Lo que suena ahora mismo en la emisora puesta, si lo dice. */
    var now by mutableStateOf<Aired?>(null); private set

    fun isOne(id: String?) = id != null && id.startsWith(MARK)

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
        chosen = o.optString("cc").takeIf { it.length == 2 }
        each(o.optJSONArray("met")) { x -> read(x.optString("id"), x)?.let { met[it.id] = it } }
        recent = o.optJSONArray("recent")?.let { a -> (0 until a.length()).mapNotNull { met[a.optString(it)] } }.orEmpty()
        val songs = ArrayList<Aired>()
        each(o.optJSONArray("aired")) { x -> songs += Aired(x.optString("s"), x.optString("a"), x.optString("t"), x.optLong("at")) }
        aired = songs
    }

    // ------------------------------------------------------------------ Las tuyas

    private var version = -1L
    private var own = emptyList<Station>()

    /** Las que has guardado, la última primero. */
    val mine: List<Station> @Synchronized get() {
        val v = Extras.version
        if (v != version) { own = Extras.of(Extras.STATION).mapNotNull { x -> x.v?.let { read(x.id, it) } }; version = v }
        return own
    }
    fun isMine(songId: String?) = isOne(songId) && mine.any { it.id == songId!!.drop(MARK.length) }

    /** Devuelve si se queda guardada. */
    fun toggle(songId: String): Boolean {
        val id = songId.removePrefix(MARK)
        if (isMine(MARK + id)) { Extras.remove(Extras.STATION, id); return false }
        val s = known(songId) ?: return false
        Extras.put(Extras.STATION, id, json(s)); return true
    }

    @Synchronized
    fun known(songId: String?): Station? = songId?.removePrefix(MARK)?.let { id -> met[id] ?: mine.firstOrNull { it.id == id } }

    /** Antes de ponerlas: así el reproductor sabe de dónde salen, también al volver a abrir la app. */
    @Synchronized
    fun know(list: List<Station>) {
        list.forEach { met.remove(it.id); met[it.id] = it }
        val stay = recent.mapTo(HashSet()) { it.id }
        while (met.size > KEEP) met.keys.firstOrNull { it !in stay }?.let(met::remove) ?: break
        save()
    }

    /** Ha empezado a sonar. */
    @Synchronized
    fun started(songId: String?) {
        val s = known(songId) ?: return
        if (now?.station != s.name) now = null
        if (recent.firstOrNull()?.id == s.id) return
        met[s.id] = s
        recent = (listOf(s) + recent.filter { it.id != s.id }).take(12)
        save()
    }

    /** Ya no suena la radio. */
    fun stopped() { if (now != null) now = null }

    /** Lo que dice la emisora que suena: «Artista - Título». Los anuncios y su propio nombre no son canciones. */
    @Synchronized
    fun heard(songId: String?, raw: String?) {
        val s = known(songId) ?: return
        val song = song(s.name, raw, System.currentTimeMillis())
        if (song?.text == now?.text && song?.station == now?.station) return
        now = song
        if (song == null || aired.firstOrNull()?.text == song.text) return
        aired = (listOf(song) + aired.filter { it.text != song.text }).take(AIRED)
        save()
    }

    private val adverts = Regex("(?i)\\b(publicidad|anuncio|advert|commercial|spot ?block|promo|jingle|cu[nñ]a|unknown|desconocid[oa]|www\\.|https?:)|\\.(com|es|net|fm)\\b")

    /** Algunas emisoras escriben los signos como en una web: «Pa ti toa &lt;3», «Simon &amp; Garfunkel», «Don&#39;t». */
    private fun plainMarks(s: String): String = if ('&' !in s) s else marks.replace(s.replace("&amp;", "&", true)) { m ->
        when (val n = m.groupValues[1].lowercase()) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
            else -> (if (n.startsWith("#x")) n.drop(2).toIntOrNull(16) else n.drop(1).toIntOrNull())?.takeIf { it in 32..0xFFFF }?.toChar()?.toString() ?: m.value
        }
    }
    private val marks = Regex("&(amp|lt|gt|quot|apos|nbsp|#\\d{2,5}|#x[0-9a-f]{2,4});", RegexOption.IGNORE_CASE)

    internal fun song(station: String, raw: String?, at: Long): Aired? {
        val t = raw?.let(::plainMarks)?.replace('_', ' ')?.replace(Regex("\\s+"), " ")?.trim(' ', '-', '–', '"', '\'')?.takeIf { it.length in 5..160 } ?: return null
        if (adverts.containsMatchIn(t)) return null
        val at2 = Regex(" [-–—|] ").find(t) ?: return null // sin separar no se sabe si es una canción o el programa
        val artist = t.substring(0, at2.range.first).trim(); val title = t.substring(at2.range.last + 1).trim()
        if (artist.length < 2 || title.length < 2 || title.none { it.isLetter() }) return null
        val name = squash(station)
        if (name.isNotEmpty() && (squash(artist) == name || squash(title) == name)) return null
        return Aired(station, calm(artist.replace(Regex(",(?=\\S)"), ", ")), calm(title), at)
    }

    /** Muchas emisoras lo gritan todo en mayúsculas. */
    private fun calm(s: String) = if (s.length < 5 || s.any { it.isLowerCase() }) s else s.split(' ').joinToString(" ") { w -> if (w.any { it == '/' || it == '.' || it == '&' || it.isDigit() }) w else w.lowercase().replaceFirstChar { it.uppercase() } } // AC/DC, T.N.T. y B12, como están
    private fun squash(s: String) = SongList.plain(s).filter { it.isLetterOrDigit() }

    /** Quita una de las que has oído hace poco (las tuyas no se tocan). */
    fun forget(songId: String) { val id = songId.removePrefix(MARK); synchronized(this) { if (recent.none { it.id == id }) return; recent = recent.filter { it.id != id }; save() } }

    fun clear() { synchronized(this) { recent = emptyList(); aired = emptyList(); now = null; met.clear(); save() } }

    // ------------------------------------------------------------------ Buscar

    /** El país del aparato, para enseñar primero lo de aquí. */
    val home: String get() = Locale.getDefault().country.takeIf { it.length == 2 } ?: "ES"
    private var chosen by mutableStateOf<String?>(null)
    /** De qué país son las que se enseñan: el tuyo, si no has elegido otro. */
    val country: String get() = chosen ?: home
    fun move(code: String) { chosen = code.takeIf { it != home }; synchronized(this) { save() } }

    fun countryName(code: String): String = Locale("", code).getDisplayCountry(if (Lang.en) Locale.ENGLISH else Locale("es"))

    /** Los países con emisoras, por su nombre y el tuyo delante. */
    suspend fun countries(): List<Pair<String, String>> {
        val some = withContext(Dispatchers.IO) { get("countrycodes?hidebroken=true", "") }?.let { a -> ArrayList<String>().also { l -> each(a) { o -> if (o.optInt("stationcount") >= 5) l += o.optString("name").uppercase() } } }
        val all = (some ?: Locale.getISOCountries().toList()).filter { it.length == 2 }.distinct().map { it to countryName(it) }.filter { it.first != it.second }
        val order = java.text.Collator.getInstance()
        return listOf(home to countryName(home)) + all.filter { it.first != home }.sortedWith { a, b -> order.compare(a.second, b.second) }
    }

    private val cache = HashMap<String, Pair<Long, List<Station>>>()

    /** Las más oídas del país. null: no se ha podido. */
    suspend fun top(): List<Station>? = ask("countrycode" to country)

    /** Por tema: primero las del país y, si son pocas, también las de fuera. */
    suspend fun topic(tag: String): List<Station>? {
        val here = ask("countrycode" to country, "tag" to tag) ?: return null
        return if (here.size >= 15) here else join(here, ask("tag" to tag).orEmpty())
    }

    /** Por su nombre, con espacios o sin ellos («los 40» es «LOS40»); si ninguna se llama así, por tema. */
    suspend fun search(query: String): List<Station>? = coroutineScope {
        val q = query.trim(); if (q.length < 2) return@coroutineScope emptyList()
        val tight = q.filterNot { it.isWhitespace() }
        val asked = async { ask("name" to q) }
        val other = if (tight != q && tight.length <= 14) async { ask("name" to tight) } else null
        val a = asked.await(); val b = other?.await()
        if (a == null && b == null) return@coroutineScope null
        val all = join(a.orEmpty(), b.orEmpty()).ifEmpty { ask("tag" to q.lowercase()).orEmpty() }
        rank(all, tight)
    }

    /** Primero la que se llama justo así, luego las que empiezan así, y las de aquí antes que las de fuera. */
    internal fun rank(all: List<Station>, query: String): List<Station> {
        val q = squash(query); val here = Locale("", home).let { setOf(it.displayCountry, it.getDisplayCountry(Locale.ENGLISH)) }
        fun score(s: Station): Int { val n = squash(s.name); return (if (n == q) 0 else if (n.startsWith(q)) 2 else 4) + if (here.any { s.place.endsWith(it) }) 0 else 3 }
        return all.sortedBy(::score)
    }

    /** La que se llama como lo han dicho de viva voz, y detrás otras tuyas para pasar de una a otra. [sure]: se sabe que es una emisora. */
    suspend fun named(said: String, sure: Boolean): List<Station> {
        val yours = (mine + recent).distinctBy { it.id }
        if (said.isEmpty()) return yours.sortedBy { s -> recent.indexOfFirst { it.id == s.id }.let { if (it < 0) 99 else it } }
        val tries = listOf(said, said.split(' ').joinToString(" ") { digits[it] ?: it }).flatMap { listOf(it, it.removePrefix("radio ")) }.distinct()
        fun fits(s: Station, w: String) = w.length >= 2 && squash(s.name).let { n -> n == w || n == "radio" + w || w.length >= 3 && n.startsWith(w) || sure && w.length >= 4 && w in n }
        val found = tries.firstNotNullOfOrNull { t -> rank(yours, t).firstOrNull { fits(it, squash(t)) } } ?: tries.firstNotNullOfOrNull { t -> search(t)?.firstOrNull { fits(it, squash(t)) } } ?: return emptyList()
        return (listOf(found) + yours).distinctBy { it.id }.also(::know)
    }
    /**
     * Las que salen al buscar música: las tuyas que se llaman así y, solo si lo escrito es de una emisora («Cadena Dial»,
     * «Kiss FM»), las del directorio. Lo demás que se busca no se le manda a nadie más.
     */
    suspend fun matching(query: String): List<Station> {
        val q = squash(query); if (q.length < 3) return emptyList()
        val yours = (mine + recent).distinctBy { it.id }.filter { q in squash(it.name) }
        val ask = Voice.parse(query, Lang.en); val name = if (ask.kind == Ask.Kind.STATION) ask.what else if (q.startsWith("los40")) query else null
        return (yours + (if (name == null) emptyList() else rank(search(name).orEmpty(), name))).distinctBy { it.id }.take(4)
    }

    private val digits = mapOf("cuarenta" to "40", "cien" to "100", "uno" to "1", "dos" to "2", "tres" to "3", "cuatro" to "4", "cinco" to "5", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6")

    private fun join(a: List<Station>, b: List<Station>) = (a + b).distinctBy { it.id }.distinctBy { it.url }.distinctBy { squash(it.name) + it.place }

    /** Una que ha llegado de otro aparato y aquí no se conoce. */
    suspend fun find(songId: String): Station? = known(songId) ?: withContext(Dispatchers.IO) { get("byuuid/" + enc(songId.removePrefix(MARK))) }?.let(::stations)?.firstOrNull()?.also { know(listOf(it)) }

    /** La misma emisora apuntada otra vez en el directorio, con otra dirección: por si la suya no va. */
    suspend fun twins(s: Station): List<Station> {
        val name = squash(s.name); val land = s.place.substringAfterLast(", "); if (name.length < 3) return emptyList()
        val a = withContext(Dispatchers.IO) { get("search?name=" + enc(s.name) + "&hidebroken=true&order=clickcount&reverse=true&limit=40") } ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { stations(JSONArray().put(it)).firstOrNull() } }.filter { it.url != s.url && squash(it.name) == name && it.place.endsWith(land) }.distinctBy { it.url }
    }

    /**
     * Una lista «.m3u8» ya resuelta, para reproductores que se pierden si los mandan a otro sitio o si las rutas suben
     * de carpeta («../»). null: no la van a entender (y en el PC, una que falla estropea lo que suene después).
     */
    internal suspend fun direct(url: String): String? = if (".m3u8" !in url) url else withContext(Dispatchers.IO) {
        runCatching {
            val (at, text) = read(url) ?: return@runCatching null
            val lines = text.lines().map { it.trim() }
            if (!lines.first().startsWith("#EXTM3U")) return@runCatching null
            val i = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }
            if (i < 0) return@runCatching at.takeIf { flat(lines) }
            val to = java.net.URI(at).resolve(lines.drop(i + 1).first { it.isNotEmpty() && !it.startsWith("#") }).normalize().toString()
            val (last, list) = read(to) ?: return@runCatching null
            last.takeIf { flat(list.lines().map { it.trim() }) }
        }.getOrNull()
    }
    private fun flat(lines: List<String>) = lines.any { it.startsWith("#EXTINF") } && lines.none { "../" in it }
    private fun read(url: String): Pair<String, String>? {
        if (!url.startsWith("https://")) return null
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 4000; c.setRequestProperty("User-Agent", AGENT)
        return try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() }.let { c.url.toString() to it } else null } finally { c.disconnect() }
    }

    private suspend fun ask(vararg by: Pair<String, String>): List<Station>? {
        val q = by.joinToString("&") { (k, v) -> k + "=" + enc(v) }
        synchronized(cache) { cache[q] }?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return it.second }
        val a = withContext(Dispatchers.IO) { get("search?$q&hidebroken=true&order=clickcount&reverse=true&limit=100") } ?: return null
        return stations(a).also { synchronized(cache) { if (cache.size > 60) cache.clear(); cache[q] = System.currentTimeMillis() to it } }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun get(path: String, about: String = "stations/"): JSONArray? {
        for (server in servers) runCatching {
            val c = URL("https://$server.api.radio-browser.info/json/$about$path").openConnection() as HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 8000; c.setRequestProperty("User-Agent", AGENT)
            try { if (c.responseCode == 200) return JSONArray(c.inputStream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
        }
        return null
    }

    /** «(128k MP3)» y demás, que solo estorba en el nombre. */
    private val technical = Regex("(?i)\\s*[\\[(][^\\])]*\\b(?:\\d{2,3} ?k(?:bps|bit/s|b)?|mp3|aac|hls|ogg)\\b[^\\])]*[\\])]|\\s+-?\\s*\\d{2,3} ?kbps(?: (?:mp3|aac))?$")

    internal fun stations(a: JSONArray): List<Station> {
        val out = ArrayList<Station>()
        each(a) { o ->
            val hls = o.optInt("hls") == 1 || ".m3u8" in o.optString("url_resolved")
            val url = safe(o.optString("url_resolved").ifBlank { o.optString("url") })
            val name = o.optString("name").replace(technical, "").replace(Regex("\\s+"), " ").trim(' ', '-', '_', '\t')
            if (url == null || name.isEmpty() || !plays(o.optString("codec").uppercase(), hls)) return@each
            val country = o.optString("countrycode").takeIf { it.length == 2 }?.let { Locale("", it).getDisplayCountry(if (Lang.en) Locale.ENGLISH else Locale("es")) }.orEmpty()
            val state = o.optString("state").trim().takeIf { it.length in 2..30 && !it.equals(country, true) }
            out += Station(o.optString("stationuuid"), name.take(80), url, safe(o.optString("favicon")).orEmpty(), listOfNotNull(state, country.ifEmpty { null }).joinToString(", "), o.optString("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(", "), hls)
        }
        return out.filter { it.id.length == 36 }.distinctBy { it.url }.distinctBy { squash(it.name) + it.place }
    }

    /** Solo direcciones seguras; las cadenas grandes salen apuntadas sin la «s», pero también la tienen. */
    internal fun safe(url: String): String? {
        val u = url.trim()
        if (u.startsWith("https://")) return u
        if (!u.startsWith("http://")) return null
        val host = u.substring(7).substringBefore('/')
        return if (':' !in host && listOf("streamtheworld.com", "flumotion.com", "laut.fm", "zeno.fm", "rtve.es").any { host == it || host.endsWith(".$it") }) "https://" + u.substring(7) else null
    }

    /** La canción que ha dicho la emisora, para guardarla o ponerla. null: no se encuentra. */
    suspend fun track(a: Aired): Song? = tracked[a.text] ?: look(a)?.also { synchronized(tracked) { if (tracked.size > 200) tracked.clear(); tracked[a.text] = it } }
    private val tracked = java.util.concurrent.ConcurrentHashMap<String, Song>()

    /** Todas las que han sonado, de la primera a la última y sin repetir. Una a una y sin prisa, que YouTube frena a quien pregunta mucho. */
    suspend fun tracks(all: List<Aired>, onEach: (Int) -> Unit): List<Song> {
        val out = LinkedHashMap<String, Song>()
        all.asReversed().forEachIndexed { i, a -> onEach(i + 1); val fresh = !tracked.containsKey(a.text); track(a)?.let { out[it.id] = it }; if (fresh && i < all.size - 1) kotlinx.coroutines.delay(400) }
        return out.values.toList()
    }

    private suspend fun look(a: Aired): Song? {
        val found = runCatching { YouTubeMusic.searchSongs(a.artist + " " + a.title, 6) }.getOrNull().orEmpty().map { it.song }
        // Unas emisoras dicen «artista - título» y otras al revés: vale la que lleva las dos cosas
        val words = SongList.plain(a.artist + " " + a.title).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 }.toSet()
        fun score(s: Song) = SongList.plain(s.title + " " + s.artist).let { t -> words.count { it in t } }
        return found.maxByOrNull(::score)?.takeIf { words.isEmpty() || score(it) * 2 >= words.size }
    }

    // ------------------------------------------------------------------ Disco

    private fun json(s: Station) = JSONObject().put("n", s.name).put("u", s.url).put("i", s.icon).put("p", s.place).put("g", s.tags).put("h", s.hls)
    private fun read(id: String, o: JSONObject): Station? {
        val url = safe(o.optString("u")) ?: return null
        return Station(id, o.optString("n").ifBlank { return null }, url, safe(o.optString("i")).orEmpty(), o.optString("p"), o.optString("g"), o.optBoolean("h"))
    }
    private inline fun each(a: JSONArray?, f: (JSONObject) -> Unit) { if (a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let(f) }

    private val disk = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "stations").apply { isDaemon = true } }
    private fun save() {
        val f = file ?: return
        val text = JSONObject().put("cc", chosen).put("met", JSONArray(met.values.map { json(it).put("id", it.id) })).put("recent", JSONArray(recent.map { it.id }))
            .put("aired", JSONArray(aired.map { JSONObject().put("s", it.station).put("a", it.artist).put("t", it.title).put("at", it.at) })).toString()
        disk.execute { runCatching { val t = File(f.path + ".tmp"); t.writeText(text); if (!t.renameTo(f)) { f.delete(); t.renameTo(f) } } }
    }
}

/** Los temas de la radio: cómo se llama aquí y cómo lo apuntan las emisoras. */
fun radioTopics(): List<Pair<String, String>> = listOf(
    tr("Éxitos") to "hits", "Pop" to "pop", "Rock" to "rock", tr("Noticias") to "news", tr("Hablada") to "talk", tr("Deportes") to "sports", tr("Latina") to "latin", "Flamenco" to "flamenco",
    "Dance" to "dance", tr("Electrónica") to "electronic", "Reggaeton" to "reggaeton", "Hip hop" to "hip hop", "Jazz" to "jazz", tr("Clásica") to "classical", tr("Años 80") to "80s", tr("Años 90") to "90s", "Chill" to "chillout", "Metal" to "metal"
)
