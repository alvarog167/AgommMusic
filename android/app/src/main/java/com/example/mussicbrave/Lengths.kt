package com.example.mussicbrave

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Lo que dura cada canción, para decir lo que dura una playlist o a qué hora se acaba la cola. YouTube Music lo dice de muchas de
 * una vez; se guarda para no volver a preguntarlo. El mismo archivo en el PC y en el móvil.
 */
object Lengths {
    private const val GROUP = 50
    /** Peticiones por lista: una de 2.000 canciones se va sabiendo en varias visitas. */
    private const val MOST = 14
    private const val REST = 10 * 60_000L

    /** Segundos. 0: se preguntó y no se sabe (ya no existe). */
    private val all = ConcurrentHashMap<String, Int>()
    private var file: File? = null
    private val asking = Mutex()
    @Volatile private var restUntil = 0L
    private val _changed = MutableStateFlow(0)
    /** Cambia cuando se saben más. */
    val changed: StateFlow<Int> = _changed

    fun init(root: File) {
        val f = File(root, "lengths.txt"); file = f
        runCatching {
            if (!f.exists()) return
            var lines = f.readLines()
            // Con los años, solo las últimas
            if (lines.size > 40_000) { lines = lines.takeLast(25_000); f.writeText(lines.joinToString("") { it + "\n" }) }
            for (l in lines) { val at = l.lastIndexOf(' '); if (at > 0) l.substring(at + 1).toIntOrNull()?.let { all[l.substring(0, at)] = it } }
        }
    }

    fun of(id: String): Int? = all[id]?.takeIf { it > 0 }

    /** «3:34», «1:02:03». null: no se sabe. */
    fun clock(id: String): String? = of(id)?.let { s -> if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

    /** Lo que dura una que está sonando: lo sabe el reproductor. */
    fun note(id: String, ms: Long) {
        val s = ((ms + 500) / 1000).toInt()
        if (s in 1..86_400 && of(id) == null) save(mapOf(id to s))
    }

    /** Las que ya venían con su duración, en una búsqueda o en una lista de YouTube Music. */
    fun keep(found: Map<String, Int>) = found.filter { it.value in 1..86_400 && of(it.key) == null }.let { if (it.isNotEmpty()) save(it) }

    /** Lo que duran todas, en segundos. Si faltan unas pocas se cuentan como las demás; si faltan más, null: mejor no decir nada. */
    fun total(songs: List<Song>): Int? {
        val known = songs.mapNotNull { of(it.id) }
        if (known.isEmpty() || known.size < songs.size * 0.9f) return null
        val sum = known.sumOf { it.toLong() }
        return (sum + sum / known.size * (songs.size - known.size)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /** «48 canciones · 2 h 50 min». */
    fun label(songs: List<Song>): String = songsLabel(songs.size) + (total(songs)?.let { " · " + spanLabel(it) } ?: "")

    /** Lo que queda de cola: «41 min · hasta las 21:45». [restMs]: lo que le falta a la que suena. */
    fun left(songs: List<Song>, restMs: Long): String? = total(songs)?.let { s -> spanLabel(s + (restMs / 1000).toInt()) + " · " + till(until(s, restMs)) }
    private fun until(s: Int, restMs: Long) = Until.label(System.currentTimeMillis() + s * 1000L + restMs)
    private fun till(h: String) = if (h.startsWith("1:")) tr("hasta la {0}", h) else tr("hasta las {0}", h)

    /** Para decirlo hablando. Vacío: no se sabe. */
    suspend fun told(songs: List<Song>, restMs: Long? = null): String {
        withTimeoutOrNull(4_000) { learn(songs) }
        val s = total(songs) ?: return ""
        return ", " + (if (restMs == null) tr("dura {0}", spanLabel(s)) else till(until(s, restMs)))
    }

    /** Pregunta por las que no se saben de [songs]. */
    suspend fun learn(songs: List<Song>) = withContext(Dispatchers.IO) {
        fun missing() = songs.map { it.id }.distinct().filter { !all.containsKey(it) && it.length == 11 && !SoundCloud.isOne(it) && !Podcasts.isEpisode(it) }
        if (missing().isEmpty()) return@withContext
        asking.withLock {
            if (System.currentTimeMillis() < restUntil) return@withLock
            val left = ArrayDeque(missing().chunked(GROUP)); var asked = 0
            try {
                while (left.isNotEmpty() && asked++ < MOST) {
                    val ids = left.removeFirst()
                    val got = ask(ids)
                    when {
                        got != null -> save(ids.associateWith { got[it] ?: 0 })
                        ids.size == 1 -> save(mapOf(ids[0] to 0))
                        // Falla el grupo entero si falta una: por mitades hasta dar con ella
                        else -> { left.addLast(ids.take(ids.size / 2)); left.addLast(ids.drop(ids.size / 2)) }
                    }
                    if (left.isNotEmpty()) delay(250)
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { restUntil = System.currentTimeMillis() + REST }
        }
    }

    /** null: en ese grupo hay alguna que ya no existe. */
    internal var ask: suspend (List<String>) -> Map<String, Int>? = { ids ->
        LibraryCleaner.post("music/get_queue", JSONObject().put("videoIds", JSONArray(ids)))?.let(::read)
    }

    internal fun read(o: JSONObject): Map<String, Int> {
        val out = HashMap<String, Int>()
        fun walk(x: Any?) {
            when (x) {
                is JSONArray -> for (i in 0 until x.length()) walk(x.opt(i))
                is JSONObject -> {
                    x.optJSONObject("playlistPanelVideoRenderer")?.let { v ->
                        val t = v.optJSONObject("lengthText")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text").orEmpty()
                        val s = t.split(":").map { it.trim().toIntOrNull() }.takeIf { null !in it }?.fold(0) { a, n -> a * 60 + n!! } ?: 0
                        if (s > 0) out.putIfAbsent(v.optString("videoId"), s)
                    } ?: x.keys().forEach { walk(x.opt(it)) }
                }
            }
        }
        walk(o)
        return out
    }

    @Synchronized
    private fun save(new: Map<String, Int>) {
        all.putAll(new); _changed.value++
        runCatching { file?.appendText(new.entries.joinToString("") { "${it.key} ${it.value}\n" }) }
    }

    internal fun forget() { all.clear(); file = null; restUntil = 0 }
}
