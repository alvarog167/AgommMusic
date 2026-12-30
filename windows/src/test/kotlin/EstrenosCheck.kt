import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDate

/** Los estrenos de tus artistas: qué se avisa, por turnos, sin internet y al reabrir. */
fun main(args: Array<String>) = runBlocking {
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val f = File(args[0], "discs-prueba.json").also { it.delete() }; val y = LocalDate.now().year; val H = 60 * 60_000L; val t = System.currentTimeMillis()
    fun r(id: String, year: Int? = y, single: Boolean = true) = Release(id, "Disco $id", year, single, null)
    val out = HashMap<String, List<Release>?>(); val asked = ArrayList<String>()
    suspend fun look(who: List<String>, at: Long) = NewDiscs.check(who.map { it to "Artista $it" }, at, 0) { asked += it; out[it] }
    NewDiscs.init(f)
    out["a"] = listOf(r("a1"), r("a2", 2010)); out["b"] = listOf(r("b1"))
    ok("la primera vez no avisa", look(listOf("a", "b"), t).isEmpty() && NewDiscs.news.isEmpty())
    out["a"] = listOf(r("a3"), r("a1"), r("a0", 1999))
    ok("antes de 12 h no mira", look(listOf("a", "b"), t + 2 * H).isEmpty() && asked.size == 2)
    val one = look(listOf("a", "b"), t + 13 * H)
    ok("avisa del nuevo y no del antiguo", one.map { it.release.browseId } == listOf("a3"), NewDiscs.label(one))
    ok("no lo repite", look(listOf("a", "b"), t + 26 * H).isEmpty() && NewDiscs.news.size == 1)
    NewDiscs.init(f); ok("sigue al reabrir", NewDiscs.news.single().let { it.release.browseId == "a3" && it.artist == "Artista a" })
    out["a"] = null; out["b"] = null; asked.clear()
    ok("sin internet no avisa", look(listOf("a", "b"), t + 39 * H).isEmpty()); out["a"] = listOf(r("a4"), r("a3")); out["b"] = listOf(r("b2", null, false), r("b1"))
    val two = look(listOf("a", "b"), t + 40 * H); ok("y vuelve a mirar enseguida", two.size == 2, NewDiscs.label(two))
    ok("lo nuevo, delante", NewDiscs.news.map { it.release.browseId } == listOf("a4", "b2", "a3"))
    val many = (1..70).map { "m$it" }; many.forEach { out[it] = listOf(r("$it-1")) }; asked.clear()
    look(many, t + 60 * H); look(many, t + 80 * H); look(many, t + 100 * H)
    ok("setenta artistas, por turnos", asked.toSet().size == 70 && asked.size == 90, asked.size)
    look(many, t + 40 * 24 * H); ok("al mes se quitan", NewDiscs.news.isEmpty())
    f.writeText("{roto"); NewDiscs.init(f); ok("un archivo roto no rompe nada", NewDiscs.news.isEmpty())
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
