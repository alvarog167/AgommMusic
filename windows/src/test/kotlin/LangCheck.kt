import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import java.io.File

/** El idioma de la app y las letras traducidas (esto último, con el traductor de verdad). */
fun main() {
    var bad = 0
    fun ok(n: String, v: Boolean) { println((if (v) "ok    " else "MAL   ") + n); if (!v) bad++ }
    val dir = File(System.getProperty("java.io.tmpdir"), "agomm-lang-" + System.nanoTime()).apply { mkdirs() }
    Lang.init(dir)
    for ((l, en) in listOf("es" to false, "ca" to false, "eu" to false, "gl" to false, "en" to true, "fr" to true, "de" to true)) {
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag(l)); ok("aparato en $l → ${if (en) "inglés" else "español"}", Lang.en == en)
    }
    Lang.choose("es"); ok("elegido español", !Lang.en && tr("Descargas") == "Descargas" && !LyricsTranslator.offered)
    Lang.choose("en"); ok("elegido inglés", tr("Descargas") == "Downloads" && LyricsTranslator.offered)
    ok("se guarda", File(dir, "lang").readText() == "en")
    ok("huecos", tr("Añadidas {0} de {1} a {2}", "{1}", "$1", "C") == "Added {1} from $1 to C")
    ok("espacios", tr(" · desde ") == " · from "); ok("sin traducir", tr("Esto no está") == "Esto no está")
    ok("cifras", "%,d".format(Lang.locale, 12345) == "12,345"); ok("días", Lang.day("X") == "W")
    LyricsTranslator.init(dir); LyricsTranslator.turn(true)
    val l = Lyrics(synced = listOf("Quiero bailar contigo", "Oh, oh", "Hasta que salga el sol").mapIndexed { i, t -> LyricLine(i * 1000L, t) }, plain = "")
    val r = runBlocking { LyricsTranslator.add("prueba", l) }
    println("      " + r?.synced?.map { it.alt }); ok("letra traducida", r != null && r.synced[0].alt.contains("dance", true) && r.synced[1].alt.isEmpty() && r.synced[2].alt.contains("sun", true))
    ok("guardada", File(dir, "translations").list().orEmpty().any { it.startsWith("prueba") })
    dir.deleteRecursively()
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); kotlin.system.exitProcess(bad)
}
