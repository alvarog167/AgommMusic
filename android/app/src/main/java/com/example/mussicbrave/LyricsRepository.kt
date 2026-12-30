package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** Una palabra (o un trozo: «cu», «ri», «dad »), con el espacio de detrás si lo lleva. */
data class LyricWord(val timeMs: Long, val endMs: Long, val text: String)

/** [words]: el tiempo de cada palabra, si se sabe. [backing]: los coros, que se cantan a la vez. [duet]: la segunda voz. */
data class LyricLine(
    val timeMs: Long, val text: String, val words: List<LyricWord> = emptyList(),
    val backing: List<LyricWord> = emptyList(), val duet: Boolean = false,
    /** Cuándo se acaba de cantar, si no lo dicen las palabras (0 = no se sabe). */
    val endAt: Long = 0,
    /** En tu idioma ([LyricsTranslator]). */
    val alt: String = ""
) {
    /** Cuándo se acaba de cantar. */
    val endMs: Long get() = maxOf(if (endAt > 0) endAt else words.lastOrNull()?.endMs ?: (timeMs + 300 + text.length * 70L), backing.lastOrNull()?.endMs ?: 0)

    fun shift(ms: Long) = if (ms == 0L) this else copy(
        timeMs = (timeMs + ms).coerceAtLeast(0), endAt = if (endAt > 0) endAt + ms else 0,
        words = words.map { LyricWord(it.timeMs + ms, it.endMs + ms, it.text) }, backing = backing.map { LyricWord(it.timeMs + ms, it.endMs + ms, it.text) }
    )
}

/** Letra de una canción: sincronizada (con tiempos) o, si no hay, solo el texto. */
data class Lyrics(
    val synced: List<LyricLine>, val plain: String,
    /** Los tiempos de otra letra independiente, para contrastar. */
    val check: List<Long> = emptyList(),
    /** Ya se ha ajustado oyendo la canción ([LyricsFit]). */
    val fitted: Boolean = false,
    /** Trae el tiempo de cada palabra; si no, cada línea se enciende entera. */
    val byWord: Boolean = false,
    /** Corregida a mano: ya no se cambia sola por otra. */
    val mine: Boolean = false
) {
    val isSynced get() = synced.isNotEmpty()
    fun shift(ms: Long) = if (ms == 0L) this else copy(synced = synced.map { it.shift(ms) })

    /** Índice de la línea que está sonando en [positionMs] (-1 si aún no ha empezado). */
    fun currentIndex(positionMs: Long): Int {
        var low = 0
        var high = synced.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) / 2
            if (synced[mid].timeMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}

/**
 * Letras de dos sitios a la vez: LyricsPlus, que trae el tiempo de cada palabra, y LRCLIB
 * (lrclib.net), una base de datos abierta que trae el de cada línea, por si la primera no la tiene
 * o no responde.
 *
 * Rápido: las consultas van a la vez y con tiempo límite, lo encontrado se guarda en disco (una
 * canción ya escuchada sale al instante, también tras reiniciar) y la letra de la siguiente canción
 * se busca mientras suena la actual ([prefetch]).
 */
object LyricsRepository {

    /** Carpeta de la app, puesta al arrancar ([init]). */
    @Volatile private var root: java.io.File? = null

    fun init(context: android.content.Context) { root = context.filesDir }

    private val cache = ConcurrentHashMap<String, Lyrics>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val timeRegex = Regex("""\[(\d+):(\d+)(?:[.:](\d+))?]""")
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    /** Búsquedas en marcha: la de la pantalla y la anticipada comparten la misma. */
    private val inFlight = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Sources?>>()
    private val dir: java.io.File by lazy { java.io.File(root ?: java.io.File(System.getProperty("java.io.tmpdir")), "lyrics").apply { mkdirs() } }
    /** «Esta canción no tiene letra» se cree 3 días; luego se vuelve a mirar. */
    private const val MISS_TTL_MS = 3L * 24 * 3600 * 1000
    /** Si solo se encontró por líneas, de vez en cuando se mira si ya está por palabras. */
    private const val RETRY_MS = 14L * 24 * 3600 * 1000
    private const val UNSURE_MS = 20L * 60 * 1000

    /** En la pantalla del coche, la letra la da AgommMusic, que tiene el audio para cuadrarla. El último dato: ya cuadrada. */
    @Volatile var remote: (suspend (Song, Float, Boolean) -> Lyrics?)? = null

    suspend fun lyricsFor(song: Song, durationSec: Float): Lyrics? = withContext(Dispatchers.IO) {
        if (Podcasts.isEpisode(song.id)) return@withContext null // un pódcast no tiene letra
        cache[song.id]?.let { return@withContext it }
        remote?.let { ask -> return@withContext ask(song, durationSec, false)?.also { cache[song.id] = it } }
        if (song.id in missing) return@withContext null
        val saved = readDisk(song.id)
        if (saved != null && !saved.old) {
            if (saved.lyrics != null) cache[song.id] = saved.lyrics else missing += song.id
            return@withContext saved.lyrics
        }
        var sources = sources(song).await()
        if (sources == null || !sources.sure && !sources.any) { delay(2500); sources = sources(song).await() } // no ha contestado: otra vez
        if (sources == null) return@withContext saved?.lyrics // sin conexión: se reintentará
        var found = pick(sources.words, sources.lines, durationSec)
        // La de palabras no es de esta versión de la canción: se pide otra vez con la duración
        if (found?.first?.byWord != true && sources.words?.byWord == true && durationSec > 0) words(song, durationSec).found?.let { found = pick(it, sources.lines, durationSec) }
        val lyrics = found?.first ?: saved?.lyrics
        if (lyrics != null) cache[song.id] = lyrics else if (sources.sure) missing += song.id else return@withContext null
        found?.second?.takeIf { it.isNotEmpty() }?.let { options[song.id] = it }
        // Al disco solo si se eligió sabiendo la duración (o no había dónde elegir)
        if (durationSec > 0 || sources.lines.size <= 1) writeDisk(song.id, lyrics, sources.sure)
        lyrics
    }

    /** La letra que se enseña de entrada y, si tiene tiempos, todas las posibles (ella la primera) para elegir al oír la canción. */
    internal fun pick(heard: Candidate?, found: List<Candidate>, durationSec: Float): Pair<Lyrics, List<LyricsFit.Option>>? {
        val known = if (heard == null) emptySet() else found.flatMapTo(HashSet()) { LyricsMend.words(it.plain + " " + it.synced.joinToString(" ") { l -> l.text }) }
        val timed = heard?.synced?.map { LyricsMend.mend(it, known) }?.let { l -> heard.copy(synced = l, plain = l.joinToString("\n") { it.text }) }
        // Preferimos letra sincronizada y con la duración más parecida (los vídeos a veces llevan intro)
        val ranked = found
            .filter { it.synced.isNotEmpty() || it.plain.isNotBlank() }
            .sortedBy { c ->
                val durationPenalty = if (durationSec > 0 && c.duration > 0) abs(c.duration - durationSec) else 30f
                durationPenalty + (if (c.synced.isEmpty()) 1000f else 0f)
            }
        val lines = ranked.firstOrNull()
        val words = timed?.takeIf { it.sameText(lines) }
        val check = lines?.synced.orEmpty().filter { it.text.isNotBlank() }.map { it.timeMs }
        fun option(c: Candidate) = LyricsFit.Option(
            Lyrics(complete(c.synced), c.plain, if (c === words) check else emptyList(), byWord = c.byWord),
            c.duration, if (c.byWord) 4.0 else if (c === words) 1.5 else 0.0
        )
        // De entrada, solo si es de esta grabación (al oírla ya se sabrá si es que lleva una introducción)
        val shown = (if (words != null && words.fits(durationSec) && (words.byWord || lines == null || lines.synced.isEmpty())) words else lines) ?: return null
        val rest = (listOfNotNull(words) + ranked.filter { it.synced.size >= 6 }.distinctBy { c -> c.synced.size to c.synced[0].timeMs / 50 }.take(8)).filter { it !== shown }
        val all = listOf(option(shown)) + rest.map(::option)
        return all[0].lyrics to (if (all[0].lyrics.isSynced) all else emptyList())
    }

    /** Las letras posibles de cada canción, hasta que se oye y se elige una. */
    private val options = ConcurrentHashMap<String, List<LyricsFit.Option>>()

    /** La letra que mejor va con la voz de la canción, en su sitio; [lyrics] tal cual si no se puede oír. */
    suspend fun fit(song: Song, lyrics: Lyrics, voice: suspend () -> Array<FloatArray>?): Lyrics = withContext(Dispatchers.Default) {
        if (lyrics.fitted || !lyrics.isSynced) return@withContext lyrics
        remote?.let { ask -> return@withContext ask(song, 0f, true)?.also { cache[song.id] = it } ?: lyrics }
        val heard = voice() ?: return@withContext lyrics
        val all = options.remove(song.id)?.takeIf { it[0].lyrics === lyrics } ?: listOf(LyricsFit.Option(lyrics, 0f, 0.0))
        LyricsFit.fit(all, heard).copy(fitted = true, mine = lyrics.mine).let { l ->
            // Si mientras tanto se ha corregido a mano, vale lo que se corrigió
            val now = cache[song.id]
            if (now != null && now !== lyrics || now == null && lyrics.mine) return@let now ?: l
            cache[song.id] = l; withContext(Dispatchers.IO) { writeDisk(song.id, l, true) }; l
        }
    }

    /** Los renglones con su tiempo, sin dejar elegida ninguna letra: para cuando aún no se sabe cuánto dura la canción. */
    suspend fun timed(song: Song): List<LyricLine> = withContext(Dispatchers.IO) {
        (cache[song.id] ?: readDisk(song.id)?.lyrics ?: sources(song).await()?.let { pick(it.words, it.lines, 0f)?.first })?.synced.orEmpty()
    }

    // ------------------------------------------------------------------ Corregida a mano

    private val _changed = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Cambia cuando se corrige una letra: la que se está viendo se vuelve a leer. */
    val changed: kotlinx.coroutines.flow.StateFlow<Int> = _changed

    /** La letra sale [ms] después (o antes, si es negativo). */
    suspend fun nudge(id: String, ms: Long) { cache[id]?.takeIf { it.isSynced }?.let { mine(id, it.shift(ms).copy(fitted = true, mine = true)) } }

    /** Todas las que hay para esta canción, la que saldría sola la primera. */
    suspend fun others(song: Song, seconds: Float): List<Lyrics> = withContext(Dispatchers.IO) {
        val s = sources(song).await() ?: return@withContext emptyList()
        pick(s.words, s.lines, seconds)?.second.orEmpty().map { it.lyrics }.filter { it.isSynced }
            .distinctBy { l -> l.byWord to l.synced.joinToString("") { it.text }.lowercase().filter(Char::isLetterOrDigit) } // la hora se cuadra sola: solo cuentan los textos
    }

    /** Desde ahora, [lyrics] para esta canción (al verla se cuadra con la voz). */
    suspend fun use(id: String, lyrics: Lyrics) = mine(id, lyrics.copy(fitted = false, mine = true))

    /** Como si no se hubiera tocado: se busca y se cuadra otra vez. */
    suspend fun reset(id: String) {
        withContext(Dispatchers.IO) { java.io.File(dir, "$id.json").delete() }
        cache.remove(id); missing.remove(id); options.remove(id); _changed.value++
    }

    private suspend fun mine(id: String, l: Lyrics) {
        cache[id] = l; options.remove(id); _changed.value++
        withContext(Dispatchers.IO) { writeDisk(id, l, true) }
    }

    /** Busca ya la letra de [song] (la siguiente de la cola) para que salga al instante. */
    fun prefetch(song: Song) {
        if (remote != null || Podcasts.isEpisode(song.id) || cache.containsKey(song.id) || song.id in missing) return
        scope.launch {
            if (readDisk(song.id)?.old != false) sources(song).await()
        }
    }

    /** La que está guardada aquí, sin buscarla. */
    fun saved(id: String): Lyrics? = cache[id] ?: readDisk(id)?.lyrics
    /** Las que hay guardadas y cuándo se guardó cada una. */
    fun savedAt(): Map<String, Long> = dir.listFiles().orEmpty().associate { it.name.removeSuffix(".json") to it.lastModified() }

    /** Ya se buscó alguna vez la de esta canción, la haya o no. */
    fun looked(id: String) = java.io.File(dir, "$id.json").isFile

    /** Deja guardada la letra de [song], para verla sin conexión. Falso: no ha contestado nadie. */
    suspend fun keep(song: Song, seconds: Float): Boolean {
        if (remote != null || Podcasts.isEpisode(song.id)) return true
        val held = cache.containsKey(song.id)
        lyricsFor(song, seconds)
        if (!held) cache.remove(song.id) // en memoria, solo las que se ven
        return looked(song.id)
    }

    /** [sure]: han contestado todos; si no, que falte algo no significa que no exista. */
    private class Sources(val words: Candidate?, val lines: List<Candidate>, val sure: Boolean) {
        val any get() = words != null || lines.any { it.synced.isNotEmpty() || it.plain.isNotBlank() }
    }
    private class Answer(val found: Candidate?, val sure: Boolean)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun sources(song: Song): kotlinx.coroutines.Deferred<Sources?> =
        inFlight[song.id]?.takeIf { !it.isCompleted || it.getCompleted()?.sure == true } ?: scope.async {
            val title = cleanTitle(song.title)
            val artists = splitArtists(song.artist)
            val words = async { words(song, 0f) }
            // A la vez: por título y artista, y por texto libre (por si el título viene raro)
            val exact = async { search("track_name=${enc(title)}&artist_name=${enc(artists[0])}") }
            val loose = async { search("q=${enc("${artists[0]} $title")}") }
            // Y la letra de la propia YouTube Music, de reserva (sin sincronizar)
            val youtube = async { runCatching { com.example.mussicbrave.recommend.YouTubeMusic.lyrics(song.id) }.getOrNull() }
            val first = exact.await()
            if (first != null && first.any { it.synced.isNotEmpty() }) { loose.cancel(); youtube.cancel(); words.await().let { Sources(it.found, first, it.sure) } }
            else {
                val second = loose.await()
                val timed = words.await()
                var found = first.orEmpty() + second.orEmpty(); var sure = first != null && second != null && timed.sure
                // El primero puede ser la discográfica: con el siguiente
                if (timed.found == null && found.none { it.synced.isNotEmpty() } && artists.size > 1) search("track_name=${enc(title)}&artist_name=${enc(artists[1])}").let { if (it == null) sure = false else found = found + it }
                if (timed.found != null || found.any { it.synced.isNotEmpty() || it.plain.isNotBlank() }) { youtube.cancel(); Sources(timed.found, found, sure) }
                else {
                    val plain = youtube.await()
                    if (plain != null) Sources(null, listOf(Candidate(0f, emptyList(), plain)), sure)
                    else if (first == null && second == null) null else Sources(null, found, sure)
                }
            }
        }.also { inFlight[song.id] = it }

    // ------------------------------------------------------------------ Por palabras

    /**
     * La letra de LyricsPlus. Se prueba con cada artista: YouTube Music pone a veces primero a la
     * discográfica («Hear This Music, Bad Bunny…») y con ese nombre no está.
     */
    private fun words(song: Song, seconds: Float): Answer {
        for (artist in splitArtists(song.artist).take(4)) {
            val a = words(cleanTitle(song.title), artist, seconds)
            if (a.found != null || !a.sure) return a
        }
        return Answer(null, true)
    }

    private fun words(title: String, artist: String, seconds: Float): Answer {
        val duration = if (seconds > 0) "&duration=${seconds.toInt()}" else ""
        repeat(2) { attempt ->
            try {
                val connection = URL("https://lyricsplus.binimum.org/v2/lyrics/get?title=${enc(title)}&artist=${enc(artist)}$duration").openConnection() as HttpURLConnection
                connection.connectTimeout = 3_000
                connection.readTimeout = 6_000
                when (connection.responseCode) {
                    200 -> return Answer(parseWords(org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() })), true)
                    404 -> return Answer(null, true)
                }
            } catch (e: Exception) { return Answer(null, false) }
            if (attempt == 0) Thread.sleep(700) // va muy cargado: un momento y otra vez
        }
        return Answer(null, false)
    }

    internal fun parseWords(json: org.json.JSONObject): Candidate? {
        val rows = json.optJSONArray("lyrics") ?: return null
        if (json.optString("type") == "None" || rows.length() == 0) return null
        val meta = json.optJSONObject("metadata")
        val people = meta?.optJSONObject("agents")
        val lead = (0 until rows.length()).firstNotNullOfOrNull { rows.optJSONObject(it)?.optJSONObject("element")?.optString("singer")?.takeIf { s -> people?.optJSONObject(s)?.optString("type") == "person" } }
        val lines = (0 until rows.length()).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val parts = row.optJSONArray("syllabus") ?: JSONArray()
            val sung = (0 until parts.length()).map { parts.getJSONObject(it) }.partition { !it.optBoolean("isBackground") }
            fun List<org.json.JSONObject>.words() = map { LyricWord(it.getLong("time"), it.getLong("time") + it.optLong("duration").coerceAtLeast(40), it.optString("text")) }
            var main = sung.first.words(); var backing = sung.second.words()
            if (main.isEmpty()) { main = backing; backing = emptyList() }
            val singer = row.optJSONObject("element")?.optString("singer").orEmpty()
            LyricLine(
                timeMs = main.firstOrNull()?.timeMs ?: row.optLong("time"),
                text = if (main.isEmpty()) row.optString("text").trim() else main.joinToString("") { it.text }.trim(),
                words = main, backing = backing,
                duet = lead != null && singer != lead && people?.optJSONObject(singer)?.optString("type") == "person",
                endAt = if (main.isEmpty()) row.optLong("time") + row.optLong("duration") else 0
            )
        }.filter { it.text.isNotBlank() }.sortedBy { it.timeMs }
        if (lines.isEmpty() || lines.last().timeMs == 0L) return null // sin tiempos
        val total = meta?.optString("totalDuration")?.split(':')?.fold(0f) { all, part -> all * 60 + (part.toFloatOrNull() ?: 0f) } ?: 0f
        return Candidate(total, lines, lines.joinToString("\n") { it.text })
    }

    /** Es la letra de esta grabación: dura lo mismo. */
    private fun Candidate.fits(seconds: Float) = seconds <= 0 || (duration <= 0 || abs(duration - seconds) <= 6) && synced.last().timeMs <= seconds * 1000 + 1500

    /** Dice lo mismo que la otra. */
    private fun Candidate.sameText(other: Candidate?): Boolean {
        val theirs = other?.plain?.ifBlank { other.synced.joinToString(" ") { it.text } }?.let(::vocabulary).orEmpty()
        val mine = vocabulary(plain)
        return theirs.size < 15 || mine.size < 15 || mine.count { it in theirs } > minOf(mine.size, theirs.size) * 0.35
    }

    private fun vocabulary(text: String) = Regex("""[\p{L}\p{N}]{3,}""").findAll(text.lowercase()).map { it.value }.toSet()

    /** Lo que falta para cantarla: el tiempo de cada palabra si no viene, y las pausas largas sin voz. */
    private fun complete(lines: List<LyricLine>): List<LyricLine> {
        val sung = lines.filter { it.text.isNotBlank() && it.text.trim() !in setOf("♪", "♫", "...", "…") }
        val out = ArrayList<LyricLine>()
        var end = 0L
        sung.forEachIndexed { i, line ->
            // La línea vacía de LRCLIB marca dónde se calla la voz
            val silent = lines.firstOrNull { it.text.isBlank() && it.timeMs in end..line.timeMs }?.timeMs ?: end
            if (line.timeMs - silent >= PAUSE_MS) out += LyricLine(if (out.isEmpty()) 0 else silent + 150, "")
            out += if (line.words.isNotEmpty()) line else {
                val next = sung.getOrNull(i + 1)?.timeMs ?: (line.timeMs + 6000)
                // El final que trae la letra solo dice algo si no es, sin más, el principio de la siguiente
                line.copy(words = LyricsFit.sweep(line), endAt = line.endAt.takeIf { it > line.timeMs + 300 && it < next - 50 } ?: LyricsFit.words(line, next).last().endMs)
            }
            end = maxOf(end, out.last().endMs)
        }
        return out
    }
    private const val PAUSE_MS = 4500L

    // ------------------------------------------------------------------ Por líneas

    internal data class Candidate(val duration: Float, val synced: List<LyricLine>, val plain: String) {
        val byWord get() = synced.any { it.words.isNotEmpty() }
    }

    /** null = no ha respondido (sin conexión o tarda demasiado). */
    private fun search(query: String): List<Candidate>? = try {
        val connection = URL("https://lrclib.net/api/search?$query").openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("User-Agent", "AgommMusic (Android)")
        if (connection.responseCode != 200) {
            // 429 = le hemos pedido demasiado seguido: no significa que no la tenga
            if (connection.responseCode >= 500 || connection.responseCode == 429) null else emptyList()
        } else parseSearch(JSONArray(connection.inputStream.bufferedReader().use { it.readText() }))
    } catch (e: Exception) {
        null
    }

    internal fun parseSearch(array: JSONArray): List<Candidate> = (0 until array.length()).mapNotNull { i ->
        val item = array.optJSONObject(i) ?: return@mapNotNull null
        if (item.optBoolean("instrumental")) return@mapNotNull null
        Candidate(
            duration = item.optDouble("duration", 0.0).toFloat(),
            synced = parseSynced(item.optString("syncedLyrics").takeIf { it != "null" }.orEmpty()),
            plain = item.optString("plainLyrics").takeIf { it != "null" }.orEmpty()
        )
    }.take(10)

    // ------------------------------------------------------------------ Disco

    /** [old]: conviene volver a buscarla, pero vale si no hay conexión. */
    private class Saved(val lyrics: Lyrics?, val old: Boolean)

    private fun readDisk(id: String): Saved? = runCatching {
        val file = java.io.File(dir, "$id.json").takeIf { it.isFile } ?: return null
        val json = org.json.JSONObject(file.readText())
        val age = System.currentTimeMillis() - json.optLong("at")
        if (!json.optBoolean("found")) {
            if (age > MISS_TTL_MS || json.optInt("v") < 3) { file.delete(); return null }
            return Saved(null, false)
        }
        fun words(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { i -> a!!.getJSONArray(i).let { LyricWord(it.getLong(0), it.getLong(1), it.getString(2)) } }
        val lines = json.optJSONArray("synced") ?: JSONArray()
        val synced = (0 until lines.length()).map { i -> lines.getJSONArray(i).let { LyricLine(it.getLong(0), it.getString(1), words(it.optJSONArray(2)), words(it.optJSONArray(3)), it.optBoolean(4), it.optLong(5)).let { l -> LyricsMend.mend(l) } } }
        val check = json.optJSONArray("check").let { c -> (0 until (c?.length() ?: 0)).map { c!!.getLong(it) } }
        // Las de antes no se elegían oyendo la canción; y si alguien no contestó, se le vuelve a preguntar
        val v = json.optInt("v"); val byWord = json.optBoolean("words")
        val mine = json.optBoolean("mine")
        val old = !mine && (v < 3 || (!byWord && age > RETRY_MS) || (!json.optBoolean("sure", true) && age > UNSURE_MS))
        Saved(Lyrics(if (v < 3 && !byWord) complete(synced.map { LyricLine(it.timeMs, it.text) }) else synced, json.optString("plain"), check, json.optBoolean("fitted"), byWord, mine), old)
    }.getOrNull()

    private fun writeDisk(id: String, lyrics: Lyrics?, sure: Boolean) {
        runCatching {
            val json = org.json.JSONObject().put("v", 3).put("found", lyrics != null).put("sure", sure).put("at", System.currentTimeMillis())
            if (lyrics != null) put(json, lyrics)
            java.io.File(dir, "$id.json").writeText(json.toString())
        }
    }

    fun toJson(lyrics: Lyrics): String = org.json.JSONObject().also { put(it, lyrics) }.toString()

    fun fromJson(text: String): Lyrics = org.json.JSONObject(text).let { json ->
        fun words(a: JSONArray?) = (0 until (a?.length() ?: 0)).map { i -> a!!.getJSONArray(i).let { LyricWord(it.getLong(0), it.getLong(1), it.getString(2)) } }
        val lines = json.optJSONArray("synced") ?: JSONArray()
        val check = json.optJSONArray("check") ?: JSONArray()
        Lyrics(
            (0 until lines.length()).map { i -> lines.getJSONArray(i).let { LyricLine(it.getLong(0), it.getString(1), words(it.optJSONArray(2)), words(it.optJSONArray(3)), it.optBoolean(4), it.optLong(5)).let { l -> LyricsMend.mend(l) } } },
            json.optString("plain"), (0 until check.length()).map { check.getLong(it) }, json.optBoolean("fitted"), json.optBoolean("words")
        )
    }

    private fun put(json: org.json.JSONObject, lyrics: Lyrics) {
                fun words(w: List<LyricWord>) = JSONArray().apply { w.forEach { put(JSONArray().put(it.timeMs).put(it.endMs).put(it.text)) } }
                json.put("plain", lyrics.plain).put("fitted", lyrics.fitted).put("words", lyrics.byWord).put("mine", lyrics.mine)
                json.put("check", JSONArray(lyrics.check))
                json.put("synced", JSONArray().apply { lyrics.synced.forEach { put(JSONArray().put(it.timeMs).put(it.text).put(words(it.words)).put(words(it.backing)).put(it.duet).put(it.endAt)) } })
    }

    /** Convierte el formato LRC ("[01:23.45] texto") en líneas con su tiempo. */
    private fun parseSynced(lrc: String): List<LyricLine> =
        lrc.lines().flatMap { line ->
            val times = timeRegex.findAll(line).toList()
            if (times.isEmpty()) return@flatMap emptyList()
            val text = line.substring(times.last().range.last + 1).trim()
            times.map { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                LyricLine(minutes * 60_000 + seconds * 1000 + millis, text)
            }
        }.sortedBy { it.timeMs }

    /** "Despacito (feat. X) - Remastered 2011" -> "Despacito" */
    private fun cleanTitle(title: String) = title
        .replace(Regex("""\s*[(\[](feat|ft|with|con)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+-\s+.*(remaster|version|versión|live|edit|mix).*$""", RegexOption.IGNORE_CASE), "")
        .trim()

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
}
