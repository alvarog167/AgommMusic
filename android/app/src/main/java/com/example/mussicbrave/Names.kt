package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

/**
 * El @usuario (único) y el nombre visible de tu cuenta: es lo que ven los demás en las Jam, las mezclas y las playlists
 * que compartes. El correo no lo ve nadie. Igual en el móvil y en el PC (servidor: AgommRelease/names.js).
 */
object Names {
    var user by mutableStateOf("")
        private set
    var name by mutableStateOf("")
        private set
    /** Hasta cuándo no se puede cambiar el @usuario (0 = ya se puede). */
    var next by mutableLongStateOf(0L)
        private set
    /** Ya se puede entrar en la cuenta con el @usuario. */
    var direct by mutableStateOf(false)
        private set
    /** Hay que ofrecer elegirlo: la cuenta no tiene y en este aparato aún no se ha preguntado. */
    var offer by mutableStateOf(false)
        private set
    /** Abre la ventana de elegirlo o cambiarlo. */
    var open by mutableStateOf(false)

    /** Cómo te ven los demás; vacío si aún no has elegido nada. */
    val shown: String get() = name.ifBlank { user }

    private var file: File? = null
    private var asked = false
    private var signed: () -> Boolean = { false }
    private var call: (String, JSONObject) -> Pair<Int, JSONObject?> = { _, _ -> 0 to null }

    fun init(f: File, signed: () -> Boolean, call: (String, JSONObject) -> Pair<Int, JSONObject?>) {
        file = f; this.signed = signed; this.call = call
        runCatching { JSONObject(f.readText()) }.getOrNull()?.let { asked = it.optBoolean("asked"); take(it) }
    }

    private fun take(o: JSONObject) { user = o.optString("uname"); name = o.optString("name"); next = o.optLong("next"); direct = o.optBoolean("direct") }
    private fun keep() { runCatching { file?.writeText(JSONObject().put("uname", user).put("name", name).put("next", next).put("direct", direct).put("asked", asked).toString()) } }

    /** Cómo están en la cuenta (se pueden haber cambiado en otro aparato). Fuera de la pantalla. */
    fun refresh() {
        if (!signed()) return
        val (code, o) = runCatching { call("/acc/name", JSONObject()) }.getOrNull() ?: return
        if (code != 200 || o == null || !signed()) return
        take(o); offer = user.isEmpty() && !asked; keep()
    }

    /** Ya se le ha preguntado: no se insiste. Sigue estando en su cuenta. */
    fun answered() { asked = true; offer = false; keep() }

    /** Otra cuenta, o ninguna. */
    fun forget() { asked = false; offer = false; open = false; take(JSONObject()); file?.delete() }

    /** Guarda lo que cambie (null = se queda como está). Devuelve qué ha fallado, o null si está hecho. */
    fun save(user: String?, name: String?): String? {
        val o = JSONObject(); user?.let { o.put("uname", it) }; name?.let { o.put("name", it.trim()) }
        val (code, r) = runCatching { call("/acc/name", o) }.getOrElse { 0 to null }
        if (code == 200 && r != null) { take(r); answered(); return null }
        return problem(code, r)
    }

    class Check(val problem: String?, val tips: List<String>)

    /** ¿Está libre? Con ideas parecidas si no. */
    fun check(user: String): Check {
        if (!valid(user)) return Check(rule(user), emptyList())
        val (code, r) = runCatching { call("/acc/name/check", JSONObject().put("uname", user)) }.getOrElse { 0 to null }
        val tips = r?.optJSONArray("tips")
        return Check(if (code == 200) null else problem(code, r), (0 until (tips?.length() ?: 0)).map { tips!!.optString(it) })
    }

    private fun problem(code: Int, r: JSONObject?): String = when (r?.optString("error")) {
        "taken" -> tr("Ese @usuario ya está cogido")
        "reserved" -> tr("Ese nombre no se puede usar")
        "wait" -> tr("Podrás cambiar tu @usuario el {0}", day(r.optLong("next")))
        "bad" -> tr("De 3 a 20 letras o números. También valen el punto y _")
        "slow" -> tr("Demasiados intentos. Espera un minuto")
        "auth" -> tr("La sesión ha caducado: vuelve a iniciar sesión")
        else -> if (code == 0) tr("No se ha podido conectar. Revisa tu conexión") else tr("No se ha podido conectar con el servidor ({0})", code)
    }

    fun day(at: Long): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, if (Lang.en) java.util.Locale.UK else java.util.Locale("es")).format(java.util.Date(at))

    // ------------------------------------------------------------------ Escribirlo (sin red)

    private val RE = Regex("""^(?=.{3,20}$)(?=.*[a-z])[a-z0-9_]+(?:\.[a-z0-9_]+)*$""")
    fun valid(user: String) = RE.matches(user)

    /** Qué le falta a lo que se está escribiendo. */
    fun rule(user: String): String = when {
        user.length < 3 -> tr("Al menos 3 letras o números")
        user.none { it in 'a'..'z' } -> tr("Tiene que llevar alguna letra")
        else -> tr("El punto va entre letras o números")
    }

    private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).lowercase()

    /** Lo que se va escribiendo, ya como puede ir: sin @, acentos ni espacios. */
    fun typed(text: String): String = plain(text).filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }.take(20)

    /** Una idea a partir del nombre visible («Ana María» → «ana.maria»). Nunca sale del correo: lo delataría. */
    fun from(name: String): String =
        plain(name).trim().replace(Regex("\\s+"), ".").filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }.replace(Regex("\\.{2,}"), ".").trim('.').take(20).trim('.')

    /** Un @usuario escrito para entrar («@Ana» → «ana»), o null si no lo parece. */
    fun login(text: String): String? = text.trim().removePrefix("@").lowercase().takeIf(::valid)
}
