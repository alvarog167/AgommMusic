import com.agomm.music.*
import java.io.File

/** Cada pódcast recuerda su velocidad, también al volver a abrir; los que no se han tocado van a la de antes. arg: carpeta. */
fun main(args: Array<String>) {
    var bad = 0
    fun ok(c: Boolean, m: String) { println((if (c) "OK   " else "MAL  ") + m); if (!c) bad++ }
    val f = File(args[0], "pod-${System.nanoTime()}.json").apply { writeText("""{"speed":1.2,"shows":[],"heard":[]}""") }
    fun ep(n: Int, show: String) = Song("episodio00$n", "Episodio $n", show, "")
    Podcasts.init(f)
    ok(Podcasts.tune(ep(1, "Uno")) == 1.2f, "sin tocarlo, la que había"); Podcasts.changeSpeed(1.5f)
    ok(Podcasts.tune(ep(2, "Dos")) == 1.2f, "el otro no cambia"); Podcasts.changeSpeed(0.8f)
    ok(Podcasts.tune(ep(3, "Uno")) == 1.5f && Podcasts.speed == 1.5f, "otro episodio del primero, a la suya"); ok(Podcasts.tune(ep(2, "Dos")) == 0.8f, "y el segundo a la suya")
    Thread.sleep(500)
    val o = org.json.JSONObject(f.readText()); ok(o.getDouble("speed") in 1.19..1.21 && o.getJSONObject("rates").getDouble("Uno") == 1.5, "guardado: ${o.getJSONObject("rates")}")
    Podcasts.clear(); ok(Podcasts.tune(ep(1, "Uno")) == 1f, "al borrar la cuenta, a la normal")
    println(if (bad == 0) "TODO BIEN" else "MAL $bad"); Runtime.getRuntime().halt(0)
}
