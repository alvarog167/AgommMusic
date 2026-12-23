import com.agomm.music.Listen
import com.agomm.music.MusicTrack
import com.agomm.music.Song
import com.agomm.music.Taste

/** Sin internet: ¿salen 10 mezclas distintas con gustos variados, y menos (sin repetir) con pocos? */
fun main() {
    val now = System.currentTimeMillis(); var bad = 0
    fun ok(n: String, c: Boolean, x: Any = "") { println((if (c) "OK   " else "MAL  ") + n + "  " + x); if (!c) bad++ }
    fun name(a: Int) = "Grupo " + ('A' + a % 26) + ('a' + a / 26) + "nto"
    fun song(a: Int, i: Int) = Song("s%04d%06d".format(a, i), "Tema ${('a' + i % 26)}${('a' + a % 26)}${('a' + i / 26)} número", name(a), "https://x/$a")
    // La radio de un artista: los suyos y los diez de al lado
    fun radio(s: Song): Pair<Song, List<MusicTrack>> { val a = s.id.substring(1, 5).toInt(); return s to (0 until 50).map { i -> MusicTrack(song((a / 5) * 5 + i % 10, 30 + i + a % 5), emptyList(), 200) } }
    for ((artists, min, max) in listOf(Triple(40, 10, 10), Triple(18, 9, 10), Triple(4, 1, 4), Triple(1, 1, 1))) {
        val listens = (0 until artists).flatMap { a -> (0 until 400 / (a + 4)).map { k -> Listen(song(a, k % 20), now - (k * 7L + a) * 3_600_000L, 200_000, 210_000) } }
        val t = Taste(listens, emptyList(), emptyList(), now = now)
        val day = 20_000L; val mixes = t.mixes(t.seeds(Taste.MIX_SEEDS, day).map(::radio), day)
        val all = mixes.flatMap { it.songs }.map { Taste.trackKey(it) }
        ok("$artists artistas: entre $min y $max mezclas", mixes.size in min..max, "${mixes.size} de ${mixes.map { it.songs.size }}")
        ok("  ninguna canción en dos", all.size == all.toSet().size, "${all.size - all.toSet().size} repetidas")
        ok("  nombres distintos", mixes.map { it.artists.firstOrNull() }.toSet().size == mixes.size)
        val next = t.mixes(t.seeds(Taste.MIX_SEEDS, day + 1).map(::radio), day + 1, mixes.flatMap { m -> m.songs.map { it.id } }.toSet())
        ok("  mañana cambian", artists < 5 || next.flatMap { it.songs }.toSet() != mixes.flatMap { it.songs }.toSet())
    }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
