package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Las playlists que quieres siempre arriba. Van con la cuenta ([Extras]); la última que se fija, la primera. */
object Pins {
    fun all(): List<String> { Extras.version; return Extras.of(Extras.PIN).map { it.id } }
    fun has(playlist: String?) = playlist != null && playlist in all()
    fun set(playlist: String, on: Boolean) { if (on != (Extras.get(Extras.PIN, playlist) != null)) if (on) Extras.put(Extras.PIN, playlist, JSONObject().put("on", true)) else Extras.remove(Extras.PIN, playlist) }

    /** Las fijadas delante; las demás, en su orden. */
    fun <T> first(lists: List<T>, id: (T) -> String?): List<T> {
        val order = all().withIndex().associate { it.value to it.index }
        return if (order.isEmpty()) lists else lists.sortedBy { order[id(it)] ?: Int.MAX_VALUE }
    }
}

/** La portada que has elegido para una playlist: la de una de sus canciones, en vez de las cuatro primeras. Va con la cuenta. */
object Faces {
    fun of(playlist: String?): String? { Extras.version; return playlist?.let { Extras.get(Extras.COVER, it) }?.optString("t")?.let(::good) }
    fun set(playlist: String, cover: String?) {
        if (cover != null) Extras.put(Extras.COVER, playlist, JSONObject().put("t", cover)) else if (of(playlist) != null) Extras.remove(Extras.COVER, playlist)
    }
    private fun good(url: String) = safeImage(url)

    /** Las portadas de cada playlist, con las elegidas en su sitio. */
    fun over(covers: Map<Long, List<String>>, uids: Map<Long, String>): Map<Long, List<String>> =
        if (Extras.of(Extras.COVER).isEmpty()) covers else covers + uids.mapNotNull { (id, uid) -> of(uid)?.let { id to listOf(it) } }
}

/**
 * Listas que se quieren siempre descargadas en este aparato: lo que se les añada, desde donde sea, se baja solo. De cada
 * una se apunta qué canciones ya se han bajado, para no volver a traer las que quites tú. No va con la cuenta: lo que
 * cabe en el PC puede no caber en el móvil.
 */
object KeepNew {
    const val LIKED = "liked"

    var on by mutableStateOf<Set<String>>(emptySet())
        private set
    private val seen = HashMap<String, HashSet<String>>()
    private var file: File? = null

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        runCatching { JSONObject(f.readText()) }.getOrNull()?.let { o ->
            o.keys().forEach { k -> val a = o.getJSONArray(k); seen[k] = (0 until a.length()).mapTo(HashSet()) { a.getString(it) } }
        }
        on = seen.keys.toSet()
    }

    @Synchronized
    fun start(list: String, songs: Collection<String>) { seen[list] = songs.toHashSet(); on = seen.keys.toSet(); save() }

    @Synchronized
    fun stop(list: String) { if (seen.remove(list) != null) { on = seen.keys.toSet(); save() } }

    /** De esas canciones, las que aún no se han bajado por estar en la lista. */
    @Synchronized
    fun <T> fresh(list: String, songs: List<T>, id: (T) -> String): List<T> = seen[list]?.let { s -> songs.filter { id(it) !in s } }.orEmpty()

    @Synchronized
    fun done(list: String, songs: Collection<String>) { if (seen[list]?.addAll(songs) == true) save() }

    private fun save() {
        val f = file ?: return
        runCatching {
            val tmp = File(f.path + ".tmp"); tmp.writeText(JSONObject().apply { seen.forEach { (k, v) -> put(k, JSONArray(v)) } }.toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }
}

/** De qué enlace salió cada playlist importada, para traer lo nuevo sin volver a buscarlo. Se queda en el aparato. */
object Origins {
    private var file: File? = null
    private val from = HashMap<String, String>()

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        runCatching { JSONObject(f.readText()) }.getOrNull()?.let { o -> o.keys().forEach { from[it] = o.getString(it) } }
    }

    @Synchronized
    fun of(list: String?): String? = list?.let { from[it] }

    /** Solo si es un enlace: las canciones pegadas o un archivo no se pueden volver a leer. */
    @Synchronized
    fun set(list: String?, link: String) {
        val clean = link.trim()
        if (list == null || !clean.startsWith("http") || clean.length > 500 || clean.any { it.isWhitespace() } || from[list] == clean) return
        from[list] = clean
        val f = file ?: return
        runCatching {
            val tmp = File(f.path + ".tmp"); tmp.writeText(JSONObject(from as Map<*, *>).toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }
}

/** En qué orden salen las playlists de la biblioteca. El de siempre: lo último, primero. */
enum class ListOrder {
    RECENT, NAME, SIZE;

    val label: String get() = when (this) { RECENT -> tr("Recientes"); NAME -> tr("Por nombre"); SIZE -> tr("Más canciones primero") }

    fun <T> sort(lists: List<T>, name: (T) -> String, size: (T) -> Int): List<T> = when (this) {
        RECENT -> lists
        NAME -> java.text.Collator.getInstance(Lang.locale).let { c -> lists.sortedWith { a, b -> c.compare(name(a), name(b)) } }
        SIZE -> lists.sortedByDescending(size)
    }
}
