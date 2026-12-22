import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.File

/** Con qué nombre y artista sale cada canción al buscarla, y qué letra saca la app con ellos. args: archivo con "id título artista" */
fun main(args: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base); val gate = kotlinx.coroutines.sync.Semaphore(3)
    File(args[0]).readLines().filter { it.isNotBlank() }.map { row -> async(Dispatchers.IO) {
        val (id, title, artist) = row.split('\t'); gate.acquire()
        try {
            val found = YouTubeMusic.searchSongs("$title ${splitArtists(artist)[0]}", 4).take(3)
            // La misma grabación, con el nombre que le da el buscador
            val t = found.firstOrNull { it.song.id == id } ?: found.firstOrNull()?.takeIf { it.song.title.take(6).equals(title.take(6), true) }
            println("BUSCADA\t$id\t${t?.song?.id}\t$title\t${t?.song?.title}\t$artist\t${t?.song?.artist}\t${t?.durationSec}")
        } catch (e: Exception) { println("$title: $e") } finally { gate.release() }
    } }.awaitAll()
    Runtime.getRuntime().halt(0)
}
