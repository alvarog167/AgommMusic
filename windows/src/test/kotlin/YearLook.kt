import androidx.compose.foundation.layout.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** «Tu resumen» y «Tu año»: que el año salga solo por la fecha, y fotos de cada pantalla. YearLookKt <carpeta> [páginas, p. ej. s,0,3] (LOCALAPPDATA de pruebas) */
fun main(args: Array<String>) {
    fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    val songs = listOf(s("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd"), s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi, Daddy Yankee"), s("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), s("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"),
        s("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson, Bruno Mars"), s("hT_nvWreIhg", "Counting Stars", "OneRepublic"), s("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), s("09R8_2nJtjg", "Sugar", "Maroon 5"),
        s("RgKAFK5djSk", "See You Again", "Wiz Khalifa"), s("CevxZvSJLk8", "Roar", "Katy Perry"), s("YQHsXMglC9A", "Hello", "Adele"), s("60ItHLz5WEA", "Faded", "Alan Walker"))
    val zone = ZoneId.systemDefault(); val rnd = java.util.Random(7); val today = LocalDate.now()
    fun plays(year: Int, n: Int) = (0 until n).mapNotNull {
        val d = LocalDate.of(year, if (rnd.nextInt(4) == 0) 11 else 1 + rnd.nextInt(12), 1 + rnd.nextInt(28))
        // Cada mes manda uno, Katy Perry llega en mayo de 2026 y hay un día entero con la misma
        val pick = if (rnd.nextInt(3) == 0) d.monthValue % 11 else (Math.abs(rnd.nextGaussian()) * 4).toInt().coerceAtMost(11)
        if (d >= today || pick == 9 && d < LocalDate.of(2026, 5, 9)) null else PlayLog.Entry(songs[pick], d.atTime(if (rnd.nextInt(3) > 0) 18 + rnd.nextInt(6) else rnd.nextInt(24), rnd.nextInt(60)).atZone(zone).toInstant().toEpochMilli(), 150_000L + rnd.nextInt(90_000))
    }
    var bad = 0
    fun ok(c: Boolean, m: String) { if (!c) bad++; println((if (c) "OK   " else "MAL  ") + m) }
    val all = plays(2024, 300) + plays(2025, 1500) + plays(2026, 2600) + (0 until 23).map { PlayLog.Entry(songs[7], LocalDate.of(2026, 3, 12).atTime(9, 0).atZone(zone).toInstant().toEpochMilli() + it * 240_000L, 200_000L) }
    fun years(y: Int, m: Int, d: Int) = YearRecap.years(all, LocalDate.of(y, m, d))
    ok(years(2026, 12, 23) == listOf(2026, 2025, 2024), "en diciembre de 2026: 2026 y los anteriores")
    ok(years(2027, 1, 15) == listOf(2026, 2025, 2024), "en enero de 2027 aún manda 2026")
    ok(years(2027, 2, 1) == listOf(2027, 2026, 2025, 2024), "en febrero sale 2027 solo, y 2026 se puede seguir viendo")
    ok(years(2031, 6, 1).first() == 2031, "y en 2031 también")
    val r = YearRecap.compute(2026, all)
    ok(r.days.values.sum() in (r.minutes - 366)..r.minutes && r.topSongs.size == 10 && r.topArtists.size == 5, "las cuentas cuadran (${r.minutes} min)")
    ok(YearRecap.compute(2025, all).plays + YearRecap.compute(2024, all).plays + r.plays == all.size, "ninguna escucha se cuenta en dos años")

    // Lo nuevo de «Tu año»
    val tale = YearTale(2026, r.minutes, r.plays, r.songsCount, r.artistsCount, r.topArtists.map { YearTale.Star(it.first, it.second, songs[0]) }, r.topSongs, r.months, r.hours, r.moment, YearRecap.parts[r.moment], r.bestDay, r.bestDayMinutes, r.days, r.playlist, all.map { Heard(it.song, it.at, it.listenedMs) })
    ok(tale.found?.star?.name == "Katy Perry" && tale.found!!.since.monthValue == 5, "el descubrimiento es quien llegó en mayo")
    ok(tale.loop?.song?.title == "Sugar" && tale.loop!!.times >= 23, "la repetida en un día")
    ok(tale.monthly.count { it != null } == 12 && tale.monthly.mapNotNull { it?.name }.distinct().size >= 4, "cada mes, el suyo: ${tale.monthly.map { it?.name }}")
    println("  racha ${tale.streak?.days} · cambio ${tale.change} % · ${tale.kind} · ${tale.bond?.percent} % del primero")
    val top = r.topSongs[0].first.id
    ok(listOf(tale.introSong, tale.rhythmSong, tale.monthsSong, tale.artistsSong).none { it?.id == top }, "la del año no suena antes de tiempo")
    fun l(vararg x: Pair<Int, String>) = x.map { it.first * 1000L to it.second }
    ok(YearTale.hook(l(10 to "primera estrofa aquí", 20 to "sigue la historia", 40 to "este es el estribillo", 44 to "que se canta siempre", 80 to "otra estrofa más", 100 to "este es el estribillo", 104 to "que se canta siempre"), 200_000) == 39_300L, "empieza por el estribillo")
    ok(YearTale.hook(emptyList(), 200_000) == 70_000L, "y sin letra, pasado un tercio")

    File(AppDirs.data, "plays.jsonl").writeText(all.joinToString("\n") { it.song.toJson().put("at", it.at).put("ms", it.listenedMs).toString() } + "\n")
    val want = (args.getOrNull(1) ?: "s,0,1,2,3,4,5,6,7,8,9,10,11,12,13,14").split(",")
    // Unas cuantas a la vez, para no esperar una por una
    for (group in want.chunked(5)) {
        val scenes = group.map { p ->
            if (p != "s") Nav.yearPage = p.toInt()
            val scene = ImageComposeScene(1180, if (p == "s") 1500 else 760, Density(1f)) { AgommTheme(Green) { AmbientBackground { if (p == "s") StatsScreen() else YearScreen() } } }
            scene.render(0L); p to scene
        }
        var t = 0L
        repeat(60) { t += 90_000_000; scenes.forEach { it.second.render(t) }; Thread.sleep(50) } // que carguen las portadas y acaben las entradas
        scenes.forEach { (p, sc) -> File(args[0], "ano-$p.png").writeBytes(sc.render(t).encodeToData()!!.bytes); sc.close() }
    }
    println("TOTAL ${if (bad == 0) "TODO BIEN" else "$bad MAL"}")
    Runtime.getRuntime().halt(0)
}
