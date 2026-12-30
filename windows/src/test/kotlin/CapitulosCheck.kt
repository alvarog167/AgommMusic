import com.agomm.music.*
import kotlinx.coroutines.runBlocking

/** Los capítulos: cómo se leen de una descripción y los de unos vídeos largos de verdad. */
fun main(): Unit = runBlocking {
    YouTubeMusic.init(AppDirs.base); Lang.choose("es"); var bad = 0
    fun ok(b: Boolean, what: String) { println((if (b) "ok  " else "MAL ") + what); if (!b) bad++ }
    val h = 3_600_000L
    fun p(t: String, len: Long = 2 * h) = Chapters.parse(t.trimIndent(), len)
    val a = p("""
        Hoy hablamos con una invitada. Escríbenos a las 12:30.
        00:00 Introducción
        02:15 - La infancia
        (15:40) El primer disco
        1:02:03 | Preguntas
        Nos vemos el 20:00 del jueves
    """)
    ok(a.map { it.title } == listOf("Introducción", "La infancia", "El primer disco", "Preguntas") && a[3].at == 3_723_000L, "normal: $a")
    ok(p("Tracklist\nUno 0:00\nDos (3:20)\nTres - 7:45").map { it.title } == listOf("Uno", "Dos", "Tres"), "la hora al final")
    ok(p("00:00 - 03:10 Uno\n03:10 – 06:00 Dos\n06:00 - 09:00 Tres").map { it.title } == listOf("Uno", "Dos", "Tres"), "con principio y fin")
    ok(p("🎵 1:00 Uno\n🎵 2:00 Dos\n🎵 3:00 Tres").let { it.size == 4 && it[0].at == 0L && it[0].title == "Principio" }, "sin el 0:00 se le pone un principio")
    ok(p("0:00\n5:00\n9:00").map { it.title } == listOf("Parte 1", "Parte 2", "Parte 3"), "sin nombre")
    ok(p("0:00 Uno\n5:00 Dos").isEmpty() && p("Hola").isEmpty() && p("").isEmpty(), "dos no son capítulos")
    ok(p("0:00 Uno\n5:00 Dos\n9:00 Tres\n59:00 Fuera", h / 2).size == 3, "lo que no cabe, fuera")
    ok(p("90:00 Cuatro\n95:75 Mal\n100:10 Cinco\n110:00 Seis").map { it.title } == listOf("Principio", "Cuatro", "Cinco", "Seis"), "minutos de más de una hora, y una hora imposible")
    ok(Chapters.jump(a, 20_000, 1) == 135_000L && Chapters.jump(a, 136_000, -1) == 0L && Chapters.jump(a, 200_000, -1) == 135_000L && Chapters.jump(a, 2 * h, 1) == null && Chapters.jump(emptyList(), 5, 1) == null, "saltar")
    // De verdad
    Chapters.describe = VideoStreams::about
    var with = 0
    val shows = Podcasts.search("the wild project").orEmpty().take(1) + Podcasts.search("huberman lab").orEmpty().take(1)
    val some = shows.flatMap { Podcasts.page(it)?.episodes.orEmpty().take(3) }.map { it.song } + YouTubeMusic.searchSongs("dj mix 1 hour", 20).map { it.song }.take(2)
    for (s in some) {
        val len = VideoStreams.seconds(s.id) * 1000L; val t = System.currentTimeMillis(); val c = Chapters.of(s.id, len)
        if (c.isNotEmpty()) with++
        println("     ${s.id} ${len / 60000} min, ${c.size} partes en ${System.currentTimeMillis() - t} ms: ${s.title.take(50)} → ${c.take(3).map { it.title }}")
    }
    ok(with > 0, "$with vídeos con partes")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
