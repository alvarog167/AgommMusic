import com.agomm.music.*

import kotlinx.coroutines.runBlocking

/** «Ir al disco»: de qué disco es una canción y sus canciones. Pocas búsquedas, que YouTube Music se cansa. */
fun main(): Unit = runBlocking {
    YouTubeMusic.init(AppDirs.base)
    var bad = 0
    for ((s, disc) in listOf(Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", "") to "Night At The Opera", Song("9bZkp7q19f0", "Gangnam Style", "PSY", "") to "SIX RULES")) {
        val a = YouTubeMusic.about(s); val songs = a?.let { YouTubeMusic.albumTracks(it.albumId) }.orEmpty()
        val ok = a != null && disc.lowercase() in a.album.lowercase() && songs.any { it.song.title.startsWith(s.title) }
        println("${if (ok) "ok " else "MAL"} ${s.title} -> ${a?.album} (${a?.year}), ${songs.size} canciones"); if (!ok) bad++
    }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); kotlin.system.exitProcess(bad)
}
