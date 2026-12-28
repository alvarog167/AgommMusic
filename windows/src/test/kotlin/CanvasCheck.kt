import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** En qué canciones encuentra la portada animada oficial, y dónde se queda en las que no. [a]: un archivo con «artista|canción» por línea. */
object CanvasCheck {
    @JvmStatic fun main(a: Array<String>) = runBlocking {
        YouTubeMusic.init(AppDirs.base)
        val book = File(AppDirs.data, "cover_motion.json"); var yes = 0; var all = 0
        for (line in File(a[0]).readLines().filter { '|' in it }) {
            val (who, what) = line.split("|"); val t = System.currentTimeMillis()
            val song = YouTubeMusic.searchSongs("$who $what", 3).firstOrNull()?.song ?: run { println("?? $line: no está en YouTube Music"); null } ?: continue
            val file = CoverMotion.file(song); val ms = System.currentTimeMillis() - t; all++
            val b = runCatching { JSONObject(book.readText()) }.getOrDefault(JSONObject())
            val names = YouTubeMusic.albumsOf(song.title, primaryArtist(song.artist))
            val albums = b.optJSONObject("artist:" + CoverMotion.plain(primaryArtist(song.artist)))?.optString("v")?.let(::JSONArray)
            val pages = (0 until (albums?.length() ?: 0)).map { albums!!.getJSONArray(it) }.filter { x -> names.any { CoverMotion.plain(it) == CoverMotion.plain(x.getString(0)) } }
            if (file != null) yes++
            println("${if (file != null) "SÍ" else "no"} ${song.artist} – ${song.title} · YouTube dice $names · Apple tiene ${albums?.length()} discos, casan ${pages.map { it.getString(0) }}${if (file != null) " · ${file.length() / 1024} kB" else ""} · $ms ms")
            Thread.sleep(5000)
        }
        println("con vídeo oficial: $yes de $all")
    }
}
