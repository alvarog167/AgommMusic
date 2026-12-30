package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Las playlists que has borrado, un mes más por si te arrepientes. Se quedan en este aparato: no van a la cuenta.
 * El mismo archivo en el PC y en el móvil.
 */
object Trash {
    class Item(val name: String, val songs: List<Song>, val at: Long)

    const val DAYS = 30
    private const val KEEP_MS = DAYS * 24 * 3600_000L
    private const val MOST = 40
    @Volatile private var file: File? = null

    /** La última borrada, la primera. */
    var all by mutableStateOf<List<Item>>(emptyList())
        private set

    fun init(f: File) { file = f; all = runCatching { read(f.readText()) }.getOrDefault(emptyList()).filter { alive(it) } }

    /** [name] se va a borrar. Vacía no hay nada que recuperar. */
    fun put(name: String, songs: List<Song>, now: Long = System.currentTimeMillis()) { if (file != null && songs.isNotEmpty()) change { l -> (listOf(Item(name, songs, now)) + l.filterNot { same(it, name, songs) }).filter { alive(it, now) }.take(MOST) } }

    /** Se ha recuperado con «Deshacer»: ya no está borrada. */
    fun back(name: String, songs: List<Song>) = change { l -> l.firstOrNull { same(it, name, songs) }?.let { l - it } ?: l }

    private fun same(i: Item, name: String, songs: List<Song>) = i.name == name && i.songs.map(Song::id) == songs.map(Song::id)

    /** Fuera de aquí, y cómo dejarla como estaba. */
    fun remove(i: Item): () -> Unit { change { it - i }; return { change { l -> (l + i).sortedByDescending { it.at } } } }

    fun clear() = change { emptyList() }

    /** Los días que le quedan. */
    fun left(i: Item, now: Long = System.currentTimeMillis()): Int = ((i.at + KEEP_MS - now + DAY - 1) / DAY).toInt().coerceIn(1, DAYS)
    private const val DAY = 24 * 3600_000L
    private fun alive(i: Item, now: Long = System.currentTimeMillis()) = now - i.at < KEEP_MS

    @Synchronized private fun change(f: (List<Item>) -> List<Item>) {
        val new = f(all); if (new === all) return
        all = new
        runCatching { file?.let { to -> if (new.isEmpty()) to.delete() else File(to.path + ".tmp").let { t -> t.writeText(write(new)); if (!t.renameTo(to)) { to.delete(); t.renameTo(to) } } } }
    }

    internal fun write(l: List<Item>): String = JSONArray().apply {
        l.forEach { i -> put(JSONObject().put("n", i.name).put("at", i.at).put("s", JSONArray().apply { i.songs.forEach { put(JSONArray().put(it.id).put(it.title).put(it.artist).put(it.thumbnailUrl)) } })) }
    }.toString()
    internal fun read(t: String): List<Item> = JSONArray(t).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { o ->
        val s = o.getJSONArray("s"); Item(o.getString("n"), (0 until s.length()).map { s.getJSONArray(it) }.map { Song(it.getString(0), it.getString(1), it.getString(2), it.optString(3)) }, o.getLong("at"))
    }
}
