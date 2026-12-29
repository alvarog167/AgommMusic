package com.agomm.music

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("a", artist).put("th", thumbnailUrl)

    companion object {
        // El id se usa como nombre de archivo: solo letras, números, - y _ (así nadie puede salirse de la carpeta)
        private val idRegex = Regex("[A-Za-z0-9_-]{6,64}")

        fun fromJson(o: JSONObject): Song {
            val id = o.getString("id")
            require(idRegex.matches(id)) { "id no válido" }
            return Song(id, o.optString("t").take(300), o.optString("a").take(300), safeImage(o.optString("th")) ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        }
    }
}

private val imageHosts = listOf("ytimg.com", "googleusercontent.com", "ggpht.com", "gstatic.com", "youtube.com", "scdn.co", "sndcdn.com")

/** Solo portadas por https de los servicios de música: nada que llegue de fuera puede hacer que el PC abra otra dirección. */
fun safeImage(url: String): String? {
    val u = runCatching { java.net.URI(url) }.getOrNull() ?: return null
    val h = u.host?.lowercase() ?: return null
    return url.takeIf { u.scheme == "https" && u.userInfo == null && (u.port == -1 || u.port == 443) && imageHosts.any { h == it || h.endsWith(".$it") } }
}

data class Playlist(val id: Long, val name: String, val songs: List<Song>) {
    /** Para pintar su portada: la elegida o sus canciones. */
    val face: List<Song> get() = Faces.of(LibraryStore.cloudId(id))?.let { listOf(Song("", name, "", it)) } ?: songs
}

fun JSONArray?.songs(): List<Song> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let { o -> runCatching { Song.fromJson(o) }.getOrNull() } }

fun List<Song>.toJsonArray(): JSONArray = JSONArray().also { a -> forEach { a.put(it.toJson()) } }

private val featuringRegex = Regex("""\s*(,|\s+ft\.?\s|\s+feat\.?\s|\s+x\s)\s*""", RegexOption.IGNORE_CASE)

/** "Bad Bunny ft. Chencho, Jhay Cortez" -> "Bad Bunny" */
fun primaryArtist(artist: String): String =
    artist.split(featuringRegex).firstOrNull()?.trim()?.ifBlank { null } ?: artist.trim()

/** Separadores entre artistas: "A, B & C", "A feat. B", "A x B", "A · B"... */
private val artistSeparators = Regex("""\s*(?:,|&|·|•|\s(?:ft\.?|feat\.?|featuring|x|with|con)\s)\s*""", RegexOption.IGNORE_CASE)

/** "Bad Bunny, Jhay Cortez & Chencho" -> ["Bad Bunny", "Jhay Cortez", "Chencho"] (sin repetir). */
fun splitArtists(artist: String): List<String> =
    artist.split(artistSeparators).map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf(artist.trim()) }

fun songsLabel(count: Int) = if (count == 1) tr("1 canción") else tr("{0} canciones", count)

fun formatTime(ms: Long): String {
    if (ms < 0) return "0:00"
    val total = ms / 1000
    return if (total >= 3600) "%d:%02d:%02d".format(total / 3600, total / 60 % 60, total % 60) else "%d:%02d".format(total / 60, total % 60)
}

/** Carpetas de la app en %LOCALAPPDATA%\AgommMusic */
object AppDirs {
    val base: File by lazy {
        val root = System.getenv("LOCALAPPDATA")?.let(::File) ?: File(System.getProperty("user.home"), ".agommmusic")
        File(root, "AgommMusic").apply { mkdirs() }
    }
    val audio: File by lazy { File(base, "audio").apply { mkdirs() } }
    val data: File by lazy { File(base, "data").apply { mkdirs() } }
}

/** [now] con [song] otra vez en su sitio: detrás de la que tenía delante en [before]. */
fun putBack(now: List<Song>, before: List<Song>, song: Song): List<Song> {
    val at = before.take(before.indexOfFirst { it.id == song.id }).asReversed().firstNotNullOfOrNull { p -> now.indexOfFirst { it.id == p.id }.takeIf { it >= 0 } }?.plus(1) ?: 0
    return now.take(at) + song + now.drop(at)
}
