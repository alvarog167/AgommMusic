import com.agomm.music.Taste
import com.agomm.music.YouTubeMusic
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking

/** Búsquedas reales (pocas): lo que sigue, en dos tandas, tiene que ser del artista o de su radio. */
fun main() = runBlocking {
    val taste = Taste(emptyList(), emptyList(), emptyList(), now = System.currentTimeMillis())
    var bad = 0
    val texts = listOf("Bohemian Rhapsody Queen", "Bad Bunny", "Estopa Como Camarón", "Hans Zimmer Time").map { q ->
        async(kotlinx.coroutines.Dispatchers.IO) {
            val song = YouTubeMusic.searchSongs(q, 5).first().song
            val radio = YouTubeMusic.radio(song.id); val mine = YouTubeMusic.searchSongs(song.artist.split(",", " & ").first().trim(), 30).map { it.song }
            val first = taste.follow(listOf(song to radio), mine, listOf(song))
            // Segunda tanda: la cola ya va por la última que se añadió sola
            val second = taste.follow(listOf(song to radio, first.last() to YouTubeMusic.radio(first.last().id)), mine, listOf(song) + first)
            val circle = radio.map { Taste.artistKey(it.song.artist) }.toSet() + Taste.artistKey(song.artist)
            val main = song.artist.split(",", " & ").first().trim()
            val all = first + second; val own = all.count { it.artist.contains(main, true) }
            val far = all.filter { !it.artist.contains(main, true) && Taste.artistKey(it.artist) !in circle }
            val rep = all.size - all.distinctBy { Taste.trackKey(it) }.size
            val good = first.size >= 20 && first.first().artist.contains(main, true) && own >= 8 && far.size <= 2 && rep == 0
            if (!good) bad++
            "${if (good) "OK  " else "MAL "} «$q» → ${song.title} (${song.artist}): ${first.size}+${second.size}, suyas $own, de fuera ${far.size}, repetidas $rep\n" + first.take(9).joinToString("\n") { "        ${it.title} — ${it.artist}" }
        }
    }.awaitAll()
    texts.forEach(::println); println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
