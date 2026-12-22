import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.File
import java.time.*
import java.util.prefs.Preferences

/**
 * Un oyente de mentira con dos meses de escuchas creíbles, solo en la carpeta de pruebas: de mañana
 * pop, por la tarde reggaeton y trap, de noche flamenco y calma; repite sus favoritas, salta
 * canciones a los pocos segundos y hay un artista que tuvo su racha y ya no pone.
 */
fun main() = runBlocking(Dispatchers.Default) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && "scratchpad" in AppDirs.base.path) { "solo en la carpeta de pruebas" }
    YouTubeMusic.init(AppDirs.base)
    val r = java.util.Random(11)
    // artista, peso, horas en las que lo pone, últimos días en los que lo escucha
    data class Gusto(val q: String, val w: Double, val h: IntRange, val days: IntRange)
    val gustos = listOf(
        Gusto("Quevedo", 10.0, 16..21, 0..60), Gusto("Saiko", 7.0, 16..22, 0..35), Gusto("Mora", 4.0, 17..23, 0..60), Gusto("Bad Bunny", 5.0, 15..22, 0..60),
        Gusto("Aitana", 5.0, 8..12, 0..60), Gusto("Melendi", 4.0, 9..13, 0..60), Gusto("Dua Lipa", 3.0, 8..11, 0..60),
        Gusto("Estopa", 4.0, 22..23, 0..60), Gusto("Camarón de la Isla", 3.0, 22..23, 0..60), Gusto("Pablo Alborán", 3.0, 22..23, 0..60),
        Gusto("Metallica", 9.0, 10..20, 42..60)
    )
    val songs = gustos.map { g -> async(Dispatchers.IO) { YouTubeMusic.searchSongs(g.q, 25).map { it.song }.filter { g.q.substringBefore(' ').lowercase() in it.artist.lowercase() }.take(14) } }.awaitAll()
    songs.forEachIndexed { i, l -> println("${gustos[i].q}: ${l.size}") }
    val out = ArrayList<Pair<Long, String>>()
    val zone = ZoneId.systemDefault()
    for (day in 60 downTo 0) repeat(9 + r.nextInt(9)) {
        val can = gustos.indices.filter { day in gustos[it].days && songs[it].isNotEmpty() }
        var x = r.nextDouble() * can.sumOf { gustos[it].w }; val i = can.first { x -= gustos[it].w; x <= 0 }
        val g = gustos[i]
        // Las primeras de cada artista son sus favoritas; la penúltima siempre la salta
        val k = (Math.abs(r.nextGaussian()) * songs[i].size / 2.2).toInt().coerceAtMost(songs[i].size - 1)
        val hour = if (r.nextInt(8) == 0) 8 + r.nextInt(15) else g.h.random(kotlin.random.Random(r.nextLong()))
        val at = LocalDate.now().minusDays(day.toLong()).atTime(hour, r.nextInt(60), r.nextInt(60)).atZone(zone).toInstant().toEpochMilli()
        if (at > System.currentTimeMillis()) return@repeat
        val ms = if (k == songs[i].size - 2) 11_000L + r.nextInt(9000) else if (r.nextInt(9) == 0) 15_000L + r.nextInt(30_000) else 150_000L + r.nextInt(70_000)
        out += at to songs[i][k].toJson().put("at", at).put("ms", ms).toString()
    }
    out.sortBy { it.first }
    File(AppDirs.data, "plays.jsonl").writeText(out.joinToString("\n") { it.second } + "\n")
    if (LibraryStore.playlists.isEmpty()) {
        fun lista(n: String, vararg i: Int) = LibraryStore.addManyToPlaylist(LibraryStore.createPlaylist(n), i.flatMap { songs[it].take(8) }.shuffled(r))
        lista("Coche", 0, 1, 3); lista("Mañanas", 4, 5, 6); lista("De noche", 7, 8, 9); lista("Gimnasio", 10, 3, 2); lista("Con los colegas", 0, 2, 7); lista("Domingo", 9, 5)
        LibraryStore.likeAll(listOf(0, 1, 4, 7, 5).flatMap { songs[it].take(3) })
    }
    val art = listOf("Quevedo", "Aitana", "Estopa", "Saiko").mapNotNull { YouTubeMusic.searchArtists(it).firstOrNull() }
    art.filter { !Followed.isFollowing(it.channelId) }.forEach { Followed.toggle(it) }
    delay(1500)
    println("${out.size} escuchas · ${LibraryStore.playlists.size} listas · ${LibraryStore.liked.size} me gusta · ${LibraryStore.followed.size} artistas")
    Runtime.getRuntime().halt(0)
}
