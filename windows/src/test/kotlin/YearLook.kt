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
        if (d >= today) null else PlayLog.Entry(songs[(Math.abs(rnd.nextGaussian()) * 4).toInt().coerceAtMost(11)], d.atTime(if (rnd.nextInt(3) > 0) 18 + rnd.nextInt(6) else rnd.nextInt(24), rnd.nextInt(60)).atZone(zone).toInstant().toEpochMilli(), 150_000L + rnd.nextInt(90_000))
    }
    var bad = 0
    fun ok(c: Boolean, m: String) { if (!c) bad++; println((if (c) "OK   " else "MAL  ") + m) }
    val all = plays(2024, 300) + plays(2025, 1500) + plays(2026, 2600)
    fun years(y: Int, m: Int, d: Int) = YearRecap.years(all, LocalDate.of(y, m, d))
    ok(years(2026, 12, 23) == listOf(2026, 2025, 2024), "en diciembre de 2026: 2026 y los anteriores")
    ok(years(2027, 1, 15) == listOf(2026, 2025, 2024), "en enero de 2027 aún manda 2026")
    ok(years(2027, 2, 1) == listOf(2027, 2026, 2025, 2024), "en febrero sale 2027 solo, y 2026 se puede seguir viendo")
    ok(years(2031, 6, 1).first() == 2031, "y en 2031 también")
    val r = YearRecap.compute(2026, all)
    ok(r.days.values.sum() in (r.minutes - 366)..r.minutes && r.topSongs.size == 10 && r.topArtists.size == 5, "las cuentas cuadran (${r.minutes} min)")
    ok(YearRecap.compute(2025, all).plays + YearRecap.compute(2024, all).plays + r.plays == all.size, "ninguna escucha se cuenta en dos años")

    File(AppDirs.data, "plays.jsonl").writeText(all.joinToString("\n") { it.song.toJson().put("at", it.at).put("ms", it.listenedMs).toString() } + "\n")
    val want = (args.getOrNull(1) ?: "s,0,1,2,3,4,5,6,7,8").split(",")
    // Unas cuantas a la vez, para no esperar una por una
    for (group in want.chunked(5)) {
        val scenes = group.map { p ->
            val scene = ImageComposeScene(1180, if (p == "s") 1500 else 760, Density(1f)) { AgommTheme(Green) { AmbientBackground { if (p == "s") StatsScreen() else YearScreen() } } }
            if (p != "s") Nav.yearPage = p.toInt()
            scene.render(0L); p to scene
        }
        var t = 0L
        repeat(45) { t += 90_000_000; scenes.forEach { it.second.render(t) }; Thread.sleep(50) } // que carguen las portadas y acaben las entradas
        scenes.forEach { (p, sc) -> File(args[0], "ano-$p.png").writeBytes(sc.render(t).encodeToData()!!.bytes); sc.close() }
    }
    println("TOTAL ${if (bad == 0) "TODO BIEN" else "$bad MAL"}")
    Runtime.getRuntime().halt(0)
}
