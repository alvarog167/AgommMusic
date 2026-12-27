package com.example.mussicbrave

import com.example.mussicbrave.recommend.Taste
import org.json.JSONObject

/**
 * «No me interesa»: canciones y artistas que no salen en mixes, radios, reproducción automática ni recomendaciones.
 * Si los buscas o los tienes en una playlist, suenan igual. Va con la cuenta.
 */
object Hidden {
    /** [key]: el id de la canción, o el nombre del artista como lo compara [Taste]. */
    data class Entry(val isArtist: Boolean, val key: String, val label: String, val cover: String, val at: Long)

    val all: List<Entry> get() { Extras.version; return Extras.of(Extras.HIDE).map { x -> Entry(x.id.startsWith("a:"), x.id.drop(2), x.v!!.optString("name"), x.v.optString("cover"), x.at) } }
    val songs: Set<String> get() = all.filter { !it.isArtist }.mapTo(HashSet()) { it.key }
    val artists: Set<String> get() = all.filter { it.isArtist }.mapTo(HashSet()) { it.key }

    fun hide(song: Song) = Extras.put(Extras.HIDE, "s:" + song.id, JSONObject().put("name", song.title + " · " + song.artist).put("cover", song.thumbnailUrl))
    /** false: sin un nombre con el que reconocerlo no se puede. */
    fun hideArtist(name: String): Boolean {
        val key = Taste.artistKey(name).ifBlank { return false }
        Extras.put(Extras.HIDE, "a:$key", JSONObject().put("name", primaryArtist(name).trim()))
        return true
    }
    fun put(isArtist: Boolean, key: String, name: String) = Extras.put(Extras.HIDE, (if (isArtist) "a:" else "s:") + key, JSONObject().put("name", name))
    fun show(e: Entry) = Extras.remove(Extras.HIDE, (if (e.isArtist) "a:" else "s:") + e.key)

    /** Para limpiar una lista ya hecha. */
    fun filter(list: List<Song>): List<Song> {
        val s = songs; val a = artists
        return if (s.isEmpty() && a.isEmpty()) list else list.filter { it.id !in s && splitArtists(it.artist).none { n -> Taste.artistKey(n) in a } && Taste.artistKey(it.artist) !in a }
    }
    fun isHidden(artist: String) = Taste.artistKey(artist) in artists
}

fun hiddenLabel(n: Int): String = when (n) { 0 -> tr("Nada marcado"); 1 -> tr("1 canción o artista que no te recomendamos"); else -> tr("{0} canciones y artistas que no te recomendamos", n) }
