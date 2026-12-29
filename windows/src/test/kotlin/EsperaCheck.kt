import com.agomm.music.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Lo fijado no se pierde si el servidor aún no lo entiende: espera y sube cuando lo entiende. args: carpeta */
fun main(args: Array<String>) {
    var bad = 0
    fun ok(c: Boolean, m: String) { println((if (c) "OK   " else "MAL  ") + m); if (!c) bad++ }
    val f = File(args[0], "espera${System.nanoTime()}.json")
    // Como lo dejó la versión de prueba: fijada y dada por enviada a un servidor que no la entendía
    f.writeText("""{"since":3,"items":[{"k":"pin","id":"uno","at":5,"v":{"a":1},"sent":true},{"k":"hide","id":"s:x","at":4,"v":{"a":1},"sent":true}]}""")
    val got = ArrayList<String>(); var calls = 0; var kinds: List<String>? = null
    Extras.init(f, { true }) { o ->
        calls++; val l = o.getJSONArray("items"); for (i in 0 until l.length()) l.getJSONObject(i).let { got += it.getString("k") + ":" + it.getString("id") }
        200 to JSONObject().put("seq", 3).put("more", false).put("items", JSONArray()).apply { kinds?.let { put("kinds", JSONArray(it)) } }
    }
    ok(Extras.sync() && calls == 1 && got.isEmpty(), "servidor antiguo: una sola llamada y lo fijado espera ($calls, $got)")
    ok(Extras.of("pin").size == 1, "sigue fijada aquí")
    kinds = listOf("hide", "pod", "ep", "dir", "pld", "pin", "cov"); calls = 0
    ok(Extras.sync() && got == listOf("pin:uno") && calls == 2, "servidor nuevo: sube sola ($calls, $got)")
    got.clear(); calls = 0; ok(Extras.sync() && got.isEmpty() && calls == 1, "y no se repite ($calls, $got)")
    Extras.save(); val o = JSONObject(f.readText()); ok(o.has("kinds") && (0 until 2).all { o.getJSONArray("items").getJSONObject(it).getBoolean("sent") }, "guardado como enviado")
    println(if (bad == 0) "TODO BIEN" else "MAL $bad"); Runtime.getRuntime().halt(0)
}
