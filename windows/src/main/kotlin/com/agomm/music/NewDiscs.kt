package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Estrenos de los artistas que sigues: dos veces al día se mira, poco a poco, si han sacado algo. Lo nuevo sale el primero en
 * «Lo último de tus artistas» durante un mes y se avisa. La primera vez que se mira un artista solo se apunta lo que ya tenía.
 * La playlist con sus canciones la hace el móvil y llega con la cuenta: aquí no se crea otra.
 */
object NewDiscs {
    data class New(val release: Release, val artist: String, val at: Long)

    private const val EVERY = 12 * 60 * 60_000L
    private const val KEEP = 30 * 24 * 60 * 60_000L
    /** Artistas por pasada, por turnos: como en el móvil. */
    private const val PER_RUN = 30

    private var file: File? = null
    private var seen = HashMap<String, Set<String>>()
    private var cursor = 0
    private var last = 0L

    /** Lo que ha salido este último mes, lo más nuevo primero. */
    var news by mutableStateOf<List<New>>(emptyList())
        private set

    @Synchronized
    fun init(f: File) {
        file = f; seen = HashMap(); cursor = 0; last = 0; news = emptyList()
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
        o.optJSONObject("seen")?.let { s -> s.keys().forEach { k -> seen[k] = s.optJSONArray(k)?.let { a -> (0 until a.length()).mapTo(HashSet()) { a.optString(it) } }.orEmpty() } }
        cursor = o.optInt("cursor"); last = o.optLong("last")
        news = o.optJSONArray("news")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty().map {
            New(Release(it.optString("id"), it.optString("title"), it.optInt("year").takeIf { y -> y > 0 }, it.optBoolean("single"), it.optString("thumb").ifEmpty { null }), it.optString("artist"), it.optLong("at"))
        }
    }

    /** Mira a los siguientes [artists] (id y nombre) y devuelve lo que ha salido. Sin respuesta de uno, no se apunta nada de él. */
    suspend fun check(artists: List<Pair<String, String>>, now: Long = System.currentTimeMillis(), pause: Long = 1500, read: suspend (String) -> List<Release>?): List<New> {
        if (artists.isEmpty() || now - last in 0 until EVERY) return emptyList()
        val start = cursor.takeIf { it < artists.size } ?: 0
        val batch = (artists.drop(start) + artists.take(start)).take(PER_RUN)
        val year = LocalDate.now().year; val found = ArrayList<New>(); var answers = 0
        for ((id, name) in batch) {
            val all = runCatching { read(id) }.getOrNull()
            if (!all.isNullOrEmpty()) {
                answers++
                val had = seen[id]
                if (had != null) all.filter { it.browseId !in had && (it.year == null || it.year >= year - 1) }.forEach { found += New(it, name, now) }
                seen[id] = had.orEmpty() + all.map { it.browseId }
            }
            delay(pause)
        }
        if (answers == 0) return emptyList() // sin internet: se vuelve a probar en la próxima vuelta
        cursor = (start + batch.size) % artists.size; last = now
        news = (found + news).distinctBy { it.release.browseId }.filter { now - it.at < KEEP }
        save()
        return found.distinctBy { it.release.browseId }
    }

    /** Título y texto del aviso. */
    fun label(new: List<New>): Pair<String, String> = new.first().let { n ->
        if (new.size == 1) tr("Nuevo {0} de {1}", if (n.release.isSingle) tr("sencillo") else tr("disco"), n.artist) to n.release.title
        else tr("{0} estrenos de tus artistas", new.size) to new.take(4).joinToString(" · ") { "${it.artist}: ${it.release.title}" }
    }

    @Synchronized
    private fun save() {
        val o = JSONObject().put("cursor", cursor).put("last", last).put("seen", JSONObject().also { s -> seen.forEach { (k, v) -> s.put(k, JSONArray(v.toList())) } })
        o.put("news", JSONArray().also { a -> news.forEach { a.put(JSONObject().put("id", it.release.browseId).put("title", it.release.title).put("year", it.release.year ?: 0).put("single", it.release.isSingle).put("thumb", it.release.thumbnailUrl ?: "").put("artist", it.artist).put("at", it.at)) } })
        runCatching { file?.writeText(o.toString()) }
    }
}
