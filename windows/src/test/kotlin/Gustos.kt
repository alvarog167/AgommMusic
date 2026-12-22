import com.agomm.music.*
import kotlinx.coroutines.*
import java.time.*
import java.util.prefs.Preferences

/**
 * ¿Aciertan las sugerencias? Con el oyente de mentira ([Oyente]) se comprueba que cada lista respeta
 * sus costumbres: horas, saltos, artistas que ha dejado, versiones repetidas y novedades de verdad.
 */
fun main() = runBlocking(Dispatchers.Default) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && "scratchpad" in AppDirs.base.path) { "solo en la carpeta de pruebas" }
    YouTubeMusic.init(AppDirs.base)
    var bad = 0
    fun ok(what: String, good: Boolean, extra: Any = "") { println((if (good) "  OK   " else "  MAL  ") + what + "  " + extra); if (!good) bad++ }
    val zone = ZoneId.systemDefault()
    val log = PlayLog.entries(0); val today = LocalDate.now()
    fun listens(until: Long) = log.filter { it.at < until }.map { Listen(it.song, it.at, it.listenedMs) }
    val now = System.currentTimeMillis()
    val listed = LibraryStore.playlists.flatMap { it.songs }
    var ms = System.nanoTime(); val t = Taste(listens(now), LibraryStore.liked, listed, now = now); ms = (System.nanoTime() - ms) / 1_000_000
    println("${log.size} escuchas en $ms ms · favoritos: " + t.ranked.take(8).joinToString { it.second })
    val key = { s: Song -> Taste.artistKey(s.artist) }
    val morning = setOf("aitana", "melendi", "dualipa"); val evening = setOf("quevedo", "saiko", "mora", "badbunny"); val night = setOf("estopa", "camarondelaisla", "pabloalboran", "camaron")
    val skippedAlways = log.groupBy { Taste.trackKey(it.song) }.filter { (_, l) -> l.count { it.listenedMs < 30_000 } >= 2 && l.count { it.listenedMs < 30_000 } > l.count { it.listenedMs >= 30_000 } }.keys
    ok("el artista que dejó no manda", t.ranked.take(5).none { it.first == "metallica" })

    suspend fun radios(l: List<Song>) = coroutineScope { l.map { s -> async(Dispatchers.IO) { s to YouTubeMusic.radio(s.id) } }.awaitAll() }.filter { it.second.isNotEmpty() }
    val day = today.toEpochDay()
    for ((h, set) in listOf(10 to morning, 18 to evening, 23 to night)) {
        val seeds = t.seeds(5, day, h, false); val mix = t.forNow(radios(seeds), h, false, day)!!
        val own = mix.songs.filter { t.known(it) }; val hit = own.count { key(it) in set } * 100 / own.size
        ok("a las $h: $hit % de las suyas son de esa hora", hit >= 65, "semillas ${seeds.map { key(it) }} · nuevas: " + mix.songs.filter { !t.known(it) }.take(5).joinToString { it.artist })
        ok("a las $h: nada que se salte, ni seguidas del mismo", mix.songs.none { Taste.trackKey(it) in skippedAlways } && mix.songs.zipWithNext().count { (a, b) -> key(a) == key(b) } <= 2)
        ok("a las $h: sin versiones repetidas", mix.songs.map { Taste.trackKey(it) }.let { it.size == it.toSet().size })
    }
    val r = radios(t.seeds(8, day)); val mixes = t.mixes(r, day)
    mixes.forEach { m -> println("       mix ${m.artists} → " + m.songs.take(6).joinToString { it.title.take(22) + " (" + it.artist.take(16) + ")" }) }
    ok("mezclas", mixes.size >= 3 && mixes.all { it.songs.size >= 20 }, mixes.map { it.songs.size })
    val groups = listOf(morning, evening, night)
    ok("cada mezcla junta artistas que pegan", mixes.all { m -> val k = m.artists.map { Taste.artistKey(it) }.filter { a -> groups.any { a in it } }; k.isEmpty() || groups.any { g -> k.count { it in g } * 2 > k.size } })
    val r2 = radios(t.seeds(8, day + 1)); val tomorrow = t.mixes(r2, day + 1, mixes.flatMap { m -> m.songs.map { it.id } }.toSet())
    val a = mixes.flatMap { it.songs }.map { it.id }.toSet(); val b = tomorrow.flatMap { it.songs }.map { it.id }.toSet()
    ok("mañana cambian", a.intersect(b).size * 100 / b.size <= 60, "se repite el ${a.intersect(b).size * 100 / b.size} %")
    val from = t.seeds(10, day); val related = coroutineScope { from.map { s -> async(Dispatchers.IO) { s to YouTubeMusic.related(s.id) } }.awaitAll() }
    val disc = t.discover(radios(from) + related.map { it.first to it.second.first }.filter { it.second.isNotEmpty() }, day)
    ok("descubrimiento: todo nuevo", disc.size >= 20 && disc.none { t.known(it) }, "${disc.size} canciones")
    ok("descubrimiento: artistas sin escuchar", disc.count { t.affinity(it) < 0.2 } * 100 / disc.size.coerceAtLeast(1) >= 70, disc.take(8).joinToString { it.artist })
    val arts = t.newArtists(related.map { it.second.second }) { it.name }
    ok("artistas nuevos", arts.size >= 6 && arts.none { x -> t.ranked.any { it.first == Taste.artistKey(x.name) && log.count { e -> key(e.song) == it.first } > 3 } }, arts.take(8).joinToString { it.name })
    val forgotten = t.forgotten(); ok("cápsula del tiempo: lo que dejó", forgotten.size >= 5 && forgotten.count { key(it) == "metallica" } * 2 > forgotten.size, forgotten.take(4).joinToString { it.title })
    ok("en repetición", t.onRepeat().size >= 10, t.onRepeat().take(5).joinToString { it.title.take(20) })
    // Se acaba la cola: que siga con lo mismo y sin repetir
    val seed = log.last { key(it.song) == "quevedo" }.song; val queue = listOf(seed)
    val nx = t.next(radios(queue), queue); ok("al acabar la cola", nx.size >= 15 && nx.none { Taste.trackKey(it) == Taste.trackKey(seed) || Taste.trackKey(it) in skippedAlways }, nx.take(6).joinToString { it.artist.take(18) })
    // Si saltas a un artista tres veces seguidas, se aparta
    nx.groupBy(key).maxByOrNull { it.value.size }?.let { (k, l) ->
        val mad = Taste(listens(now) + (1..3).map { i -> Listen(l.first().copy(id = "x$i", title = "x$i"), now - i * 60_000, 5_000, 200_000, true) }, LibraryStore.liked, listed, now = now)
        val after = mad.next(radios(queue), queue); ok("tras saltar 3 veces a ${l.first().artist}", after.take(10).count { key(it) == k } < nx.take(10).count { key(it) == k } || after.take(10).none { key(it) == k }, "${nx.take(10).count { key(it) == k }} → ${after.take(10).count { key(it) == k }}")
    }
    // A ciegas: sabiendo solo lo anterior, ¿qué artista toca? Los últimos 14 días, contra el método de antes (los que más pones)
    var new = 0; var old = 0; var n = 0
    for (d in 14 downTo 1) {
        val start = today.minusDays(d.toLong()).atStartOfDay(zone).toInstant().toEpochMilli(); val past = listens(start)
        val x = Taste(past, emptyList(), emptyList(), now = start)
        val count = past.groupingBy { key(it.song) }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
        log.filter { it.at in start until start + Taste.DAY && it.listenedMs > 60_000 }.forEach { e ->
            val h = Taste.hourOf(e.at); val w = Taste.weekendAt(e.at)
            val guess = past.map { it.song }.distinctBy { Taste.trackKey(it) }.groupBy(key).mapValues { (_, l) -> l.sumOf { s -> x.score(s).coerceAtLeast(0.0) } * Math.pow(x.fits(l.first(), h, w), 1.4) }.entries.sortedByDescending { it.value }.take(3).map { it.key }
            n++; if (key(e.song) in guess) new++; if (key(e.song) in count) old++
        }
    }
    println("       a ciegas, el artista está entre los 3 primeros: antes ${old * 100 / n} %, ahora ${new * 100 / n} % ($n escuchas)")
    ok("acierta más que antes", new > old)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
