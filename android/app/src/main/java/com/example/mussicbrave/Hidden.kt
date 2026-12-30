package com.example.mussicbrave

import com.example.mussicbrave.recommend.Taste
import org.json.JSONObject

/**
 * «No me interesa»: canciones y artistas que no salen en mixes, radios, reproducción automática ni recomendaciones.
 * Si los buscas o los tienes en una playlist, suenan igual. Va con la cuenta.
 */
object Hidden {
    /** [key]: el id de la canción, o el nombre del artista como lo compara [Taste]. */
    data class Entry(val isArtist: Boolean, val key: String, val label: String, val cover: String, val at: Long, /** Hasta cuándo se descansa de ella; 0: para siempre. */ val until: Long = 0)

    /** «Descansar de ella un mes». */
    const val REST = 30 * 86_400_000L
    private fun over(x: Extras.Item) = (x.v?.optLong("until") ?: 0).let { it > 0 && it < System.currentTimeMillis() }

    val all: List<Entry> get() { Extras.version; return Extras.of(Extras.HIDE).filterNot(::over).map { x -> Entry(x.id.startsWith("a:"), x.id.drop(2), x.v!!.optString("name"), x.v.optString("cover"), x.at, x.v.optLong("until")) } }
    val songs: Set<String> get() = all.filter { !it.isArtist }.mapTo(HashSet()) { it.key }
    val artists: Set<String> get() = all.filter { it.isArtist }.mapTo(HashSet()) { it.key }

    fun hide(song: Song) = Extras.put(Extras.HIDE, "s:" + song.id, JSONObject().put("name", song.title + " · " + song.artist).put("cover", song.thumbnailUrl))
    /** Un mes sin que se la recomienden. Vuelve sola. Devuelve hasta cuándo. */
    fun rest(song: Song): Long {
        tidy()
        val until = System.currentTimeMillis() + REST
        Extras.put(Extras.HIDE, "s:" + song.id, JSONObject().put("name", song.title + " · " + song.artist).put("cover", song.thumbnailUrl).put("until", until))
        return until
    }
    /** Las que ya han descansado se quitan del todo, también para un aparato con una versión que no sabe de descansos. */
    fun tidy() = Extras.of(Extras.HIDE).filter(::over).forEach { Extras.remove(Extras.HIDE, it.id) }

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

private fun day(ms: Long) = SongStory.date(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
fun restLabel(until: Long): String = tr("No te la recomendaremos hasta el {0}", day(until))
/** En la lista de ocultas: cuándo vuelve. */
fun Hidden.Entry.back(): String? = if (until > 0) tr("Vuelve el {0}", day(until)) else null

fun hiddenLabel(n: Int): String = when (n) { 0 -> tr("Nada marcado"); 1 -> tr("1 canción o artista que no te recomendamos"); else -> tr("{0} canciones y artistas que no te recomendamos", n) }
