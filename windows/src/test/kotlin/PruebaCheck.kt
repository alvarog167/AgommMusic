import com.agomm.music.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import kotlin.system.exitProcess

/**
 * Las versiones de prueba solo le llegan a quien está en la lista del panel. Contra wrangler dev en :8799 con BETA_PATH.
 * args: clave de administrador del servidor local.
 */
private var bad = 0
private fun ok(c: Boolean, m: String) { println((if (c) "OK   " else "MAL  ") + m); if (!c) bad++ }

fun main(args: Array<String>) {
    val admin = args[0]
    fun http(path: String, body: JSONObject? = null, auth: Boolean = true): Pair<Int, String> {
        val c = URL(AppRelease.url + path).openConnection() as HttpURLConnection
        if (auth) c.setRequestProperty("Authorization", "Bearer $admin")
        if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toString().toByteArray()) } }
        val code = c.responseCode
        return code to ((if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: "")
    }
    fun set(o: JSONObject) = http("/admin/beta", o)
    val seen = Updater::class.java.getDeclaredMethod("trial").apply { isAccessible = true }
    fun test() = seen.invoke(Updater) as Pair<*, *>?

    ok(AppRelease.rank(37, 1) < AppRelease.rank(37, 2) && AppRelease.rank(37, 2) < AppRelease.rank(37, 0) && AppRelease.rank(36, 0) < AppRelease.rank(37, 1), "orden: 3.15 < 3.16 prueba 1 < prueba 2 < 3.16")
    ok(test() == null, "sin sesión no hay pruebas")
    val mail = "prueba${System.currentTimeMillis()}@prueba.local"
    Account.register(mail, "prueba-local-1")
    ok(test() == null, "una cuenta cualquiera no las ve")
    ok(http("/admin/beta", auth = false).first != 200, "la lista no se ve sin ser administrador")
    ok(set(JSONObject().put("email", mail).put("android", true).put("windows", false)).first == 200, "apuntada solo al móvil")
    ok(test() == null, "y en el PC sigue sin verla")
    ok(set(JSONObject().put("email", mail.uppercase()).put("android", true).put("windows", true)).first == 200, "apuntada también al PC (con el correo en mayúsculas)")
    val t = test()?.second as JSONObject?
    ok(t?.optJSONObject("windows")?.optString("name")?.contains("prueba") == true, "la ve: ${t?.optJSONObject("windows")?.optString("name")}")

    val row = JSONObject(http("/admin/beta").second).getJSONArray("people").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.first { it.getString("email") == mail }
    val link = row.getString("link").substringAfter("/prueba/")
    ok(row.optLong("seen") > 0, "el panel sabe cuándo ha preguntado su app")
    val page = http("/prueba/$link", auth = false)
    ok(page.first == 200 && "Para el PC" in page.second && "Para el móvil" in page.second, "su página trae las dos descargas")
    for ((k, magic) in listOf("android" to "PK", "windows" to "MZ")) {
        val c = URL(AppRelease.url + "/prueba/$link/$k").openConnection() as HttpURLConnection
        val f = c.inputStream.use { it.readBytes() }
        ok(f.size.toLong() == c.contentLengthLong && String(f, 0, 2) == magic, "descarga $k entera: ${f.size / 1048576} MB")
    }
    ok(Account.sayTrial("Al girar la pantalla\nse corta la canción") == null, "cuenta qué le falla"); ok(Account.sayTrial("a") != null, "vacío no se manda")
    ok("se corta la canci" in http("/admin/beta").second, "y le llega al panel")
    // La actualización de verdad: baja la prueba y la deja lista, como cualquier otra versión
    Updater.checkNow(); val end = System.currentTimeMillis() + 60_000
    while (Updater.available == null && System.currentTimeMillis() < end && Updater.status.isBlank().not()) Thread.sleep(200)
    val limit = System.currentTimeMillis() + 8_000; while (Updater.available == null && System.currentTimeMillis() < limit) Thread.sleep(200)
    val w = t!!.getJSONObject("windows"); val newer = AppRelease.rank(w.optInt("code"), w.optInt("beta")) > AppRelease.rank // la definitiva no baja a sus pruebas
    ok(if (newer) Updater.available?.contains("prueba") == true else Updater.available == null, (if (newer) "" else "ya tiene una más nueva y no ") + "le sale el aviso de siempre: ${Updater.available} · ${Updater.status} · ${Updater.notes}")

    ok(set(JSONObject().put("email", mail).put("del", true)).first == 200, "quitada")
    ok(Account.sayTrial("Ya no estoy") == tr("Tu cuenta ya no está en la lista de pruebas"), "fuera de la lista no puede escribir")
    ok(test() == null, "ya no la ve"); ok(http("/prueba/$link", auth = false).first == 404, "y su enlace ya no vale")
    ok(http("/prueba/$link/windows", auth = false).first == 404, "ni la descarga directa")
    set(JSONObject().put("email", mail).put("android", true).put("windows", true)); Account.deleteAccount("prueba-local-1")
    ok(JSONObject(http("/admin/beta").second).getJSONArray("people").toString().contains(mail).not() && "se corta la canci" !in http("/admin/beta").second, "al borrar la cuenta sale también de la lista, con lo que escribió")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); exitProcess(if (bad == 0) 0 else 1)
}
