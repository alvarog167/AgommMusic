import com.agomm.music.YouTubeMusic
import kotlinx.coroutines.runBlocking

/** Los álbumes que se encuentran al buscar llevan su año y su artista (el año no salía nunca). */
fun main() {
    val all = runBlocking { YouTubeMusic.searchAlbums("rosalia motomami") }
    all.take(5).forEach { println("${it.title} · ${it.year} · ${YouTubeMusic.albumArtists[it.browseId]}") }
    check(all.isNotEmpty() && all.count { it.year != null } > all.size / 2) { "sin año" }
    println("TODO BIEN"); Runtime.getRuntime().halt(0)
}
