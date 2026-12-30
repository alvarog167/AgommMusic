package com.example.mussicbrave.playback

import android.content.Context
import com.example.mussicbrave.Song
import org.json.JSONArray
import org.json.JSONObject

/** Guarda la cola, la canción y la posición para retomar la reproducción al volver a abrir la app. */
class PlaybackStore(context: Context) {

    data class Session(val queue: List<Song>, val index: Int, val positionMs: Long, val source: String, val shuffle: Boolean = false, val repeat: Int = 0, val auto: Set<String> = emptySet())

    private val prefs = context.getSharedPreferences("playback_session", Context.MODE_PRIVATE)

    fun save(queue: List<Song>, index: Int, positionMs: Long, shuffle: Boolean, repeat: Int) {
        if (queue.isEmpty()) return
        val array = JSONArray()
        // Guardamos como mucho 300 canciones alrededor de la actual
        val start = (index - 50).coerceAtLeast(0)
        val slice = queue.subList(start, (start + 300).coerceAtMost(queue.size))
        slice.forEach { song ->
            array.put(
                JSONObject()
                    .put("id", song.id)
                    .put("title", song.title)
                    .put("artist", song.artist)
                    .put("thumb", song.thumbnailUrl)
                    .apply { if (song.id in PlaybackService.autoAdded) put("auto", true) }
            )
        }
        prefs.edit()
            .putString("queue", array.toString())
            .putInt("index", index - start)
            .putLong("position", positionMs)
            .putBoolean("shuffle", shuffle)
            .putInt("repeat", repeat)
            .apply()
    }

    fun saveSource(source: String) {
        prefs.edit().putString("source", source).apply()
    }

    fun load(): Session? {
        val json = prefs.getString("queue", null) ?: return null
        return try {
            val array = JSONArray(json); val auto = HashSet<String>()
            val queue = (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                if (o.optBoolean("auto")) auto += o.getString("id")
                Song(o.getString("id"), o.getString("title"), o.getString("artist"), o.getString("thumb"))
            }
            if (queue.isEmpty()) return null
            Session(
                queue = queue,
                index = prefs.getInt("index", 0).coerceIn(0, queue.lastIndex),
                positionMs = prefs.getLong("position", 0L),
                source = prefs.getString("source", "").orEmpty(),
                shuffle = prefs.getBoolean("shuffle", false),
                repeat = prefs.getInt("repeat", 0),
                auto = auto
            )
        } catch (e: Exception) {
            null
        }
    }

    fun loadSource(): String = prefs.getString("source", "").orEmpty()
}
