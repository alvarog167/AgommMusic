import com.agomm.music.*
import kotlinx.coroutines.runBlocking

/** «Quién la hizo» y «Sobre el artista», de verdad y con pocas búsquedas. */
fun main(): Unit = runBlocking {
    YouTubeMusic.init(AppDirs.base); Lang.choose("es"); var bad = 0
    fun ok(b: Boolean, what: String) { println((if (b) "ok  " else "MAL ") + what); if (!b) bad++ }
    val s = Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", "") // el videoclip: sus créditos están en la canción
    val c = YouTubeMusic.credits(s); ok(c != null && c.rows.any { "Freddie Mercury" in it.names } && c.source.isNotEmpty(), "créditos: " + c?.rows?.joinToString(" | ") { it.title + ": " + it.names } + " (" + c?.source + ")")
    val id = "UCEPMVbUzImPl4p8k4LkGevA"
    val r = YouTubeMusic.artistReleases(id); val before = System.currentTimeMillis(); val b = YouTubeMusic.bio(id)
    ok(r != null && b != null && b.text.startsWith("Queen es") && "Fuente" !in b.text && b.url == "https://es.wikipedia.org/wiki/Queen" && System.currentTimeMillis() - before < 60, "biografía sin pedirla otra vez: ${b?.text?.take(60)}… [${b?.text?.takeLast(40)}] ${b?.url}")
    Lang.choose("en"); val e = YouTubeMusic.bio(id); ok(e != null && e.text.startsWith("Queen are") && "Wikipedia" !in e.text && e.url == "https://en.wikipedia.org/wiki/Queen_(band)", "en inglés: ${e?.text?.take(50)}… [${e?.text?.takeLast(40)}] ${e?.url}")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
