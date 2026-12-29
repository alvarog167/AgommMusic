package com.example.mussicbrave

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cuenta de AgommMusic (correo + contraseña) y copia de la biblioteca en tu servidor.
 * La contraseña nunca sale del móvil: se manda su huella lenta (PBKDF2), y el servidor guarda una
 * huella de esa huella. La sesión se guarda cifrada con la caja fuerte de Android.
 */
object CloudAccount {
    /** Correo de la cuenta con la sesión iniciada (null = sin cuenta). */
    var email by mutableStateOf<String?>(null)
        private set
    /** Cuándo se subió la última copia desde este móvil (0 = nunca). */
    var lastUpload by mutableStateOf(0L)
        private set
    /** El administrador puso una contraseña temporal: hay que poner una nueva antes de seguir. */
    var mustChange by mutableStateOf(false)
        private set
    /** Abre la hoja de la cuenta (desde Ajustes). */
    var showSheet by mutableStateOf(false)

    class CloudError(message: String) : Exception(message)
    data class Info(val email: String, val backups: List<Copy>)
    data class Copy(val at: Long, val size: Long, val device: String)

    private const val DAY = 24 * 3600_000L
    private fun prefs(c: Context) = c.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    private var token: String? = null
    @Volatile private var loaded = false

    fun init(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        token = p.getString("token", null)?.let { KeyVault.open(it) }
        email = if (token != null) p.getString("email", null) else null
        mustChange = token != null && p.getBoolean("must", false)
        lastUpload = p.getLong("last_upload", 0L)
    }

    val available: Boolean get() = BuildConfig.REL_URL.isNotBlank()

    // ------------------------------------------------------------------ Red

    /**
     * Huella lenta de la contraseña: PBKDF2-HMAC-SHA256, 100.000 vueltas, sal = "agommmusic|" + correo,
     * todo en UTF-8. Hecho a mano para que sea idéntico en Android (también el 7), PC e iPhone.
     */
    internal fun pwHash(email: String, password: String): String =
        pbkdf2(password.toByteArray(Charsets.UTF_8), ("agommmusic|" + email.trim().lowercase()).toByteArray(Charsets.UTF_8), 100_000)
            .joinToString("") { "%02x".format(it) }

    /**
     * Lo que se manda con la contraseña. La huella de siempre lleva dentro el correo; la segunda ([uk], al azar) sirve para
     * entrar con el @usuario sin que el servidor tenga que decir de quién es cada correo.
     */
    private fun secrets(o: JSONObject, mail: String, password: String): JSONObject {
        val uk = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        return o.put("pw", pwHash(mail, password)).put("uk", uk).put("upw", userHash(uk, password))
    }
    internal fun userHash(uk: String, password: String): String =
        pbkdf2(password.toByteArray(Charsets.UTF_8), "agommmusic-u|$uk".toByteArray(Charsets.UTF_8), 100_000).joinToString("") { "%02x".format(it) }

    private fun pbkdf2(pw: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(pw, "HmacSHA256")) }
        mac.update(salt); mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val out = u.copyOf()
        repeat(iterations - 1) {
            u = mac.doFinal(u)
            for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
        }
        return out
    }

    private fun sign(path: String): String {
        val ts = System.currentTimeMillis().toString()
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(BuildConfig.REL_KEY.toByteArray(), "HmacSHA256")) }
        return ts + "." + mac.doFinal((ts + "\n" + path).toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private class Reply(val code: Int, val body: ByteArray) {
        val json: JSONObject? get() = runCatching { JSONObject(String(body)) }.getOrNull()
    }

    private fun call(path: String, method: String = "POST", json: JSONObject? = null, raw: ByteArray? = null, auth: Boolean = false, device: String? = null): Reply {
        val c = URL(BuildConfig.REL_URL + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "AgommMusic")
        c.setRequestProperty("x-agomm", sign(path))
        if (auth) token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        device?.let { c.setRequestProperty("x-device", it) }
        val body = raw ?: json?.toString()?.toByteArray()
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", if (raw != null) "application/octet-stream" else "application/json")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        val bytes = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
        return Reply(code, bytes)
    }

    /** Dónde están las versiones de prueba, si el autor ha apuntado esta cuenta; null si no. */
    internal fun trialPath(): String? = if (token == null) null else call("/acc/beta", json = JSONObject().put("kind", "android"), auth = true).takeIf { it.code == 200 }?.json?.optString("path")?.ifEmpty { null }

    /** Lo que cuenta quien prueba una versión. Devuelve qué ha fallado, o null si ha llegado. */
    internal suspend fun sayTrial(text: String): String? = withContext(Dispatchers.IO) {
        val code = runCatching { authed("/acc/beta/say", JSONObject().put("kind", "android").put("ver", BuildConfig.VERSION_NAME).put("text", text)).first }.getOrDefault(0)
        when (code) { 200 -> null; 403 -> tr("Tu cuenta ya no está en la lista de pruebas"); 429 -> tr("Ya has mandado muchos hoy. Mañana más"); else -> tr("No se ha podido enviar. Prueba en un momento") }
    }

    /** Llamada con sesión que devuelve (código, JSON) — la usa la sincronización de la biblioteca. */
    /** Firma y sesión para una conexión abierta (Jam). null = no hay sesión. */
    internal fun socketHeaders(path: String): Map<String, String>? = token?.let { mapOf("x-agomm" to sign(path), "Authorization" to "Bearer $it") }

    internal fun authed(path: String, body: JSONObject): Pair<Int, JSONObject?> {
        val r = call(path, json = body, auth = true)
        return r.code to r.json
    }

    /** GET sin sesión (playlists compartidas): (código, JSON). */
    internal fun publicGet(path: String): Pair<Int, JSONObject?> {
        val r = call(path, method = "GET")
        return r.code to r.json
    }

    /** La sesión ya no vale (caducada o cerrada en otro sitio): vuelve a salir la pantalla de entrar. */
    internal fun sessionExpired(c: Context) = clearLocal(c)

        /** Traduce los errores del servidor a algo que se entienda. */
    private fun fail(r: Reply): Nothing = throw CloudError(
        when (r.json?.optString("error")) {
            "bad" -> tr("Correo o contraseña incorrectos")
            "exists" -> tr("Ese correo ya tiene cuenta: inicia sesión")
            "slow" -> tr("Demasiados intentos. Espera un minuto")
            "mail" -> tr("La recuperación por correo aún no está activada")
            "code" -> tr("Código incorrecto o caducado")
            "big" -> tr("Tu biblioteca es demasiado grande para la copia")
            "none" -> tr("Aún no hay ninguna copia en la nube")
            "auth" -> tr("La sesión ha caducado: vuelve a iniciar sesión")
            else -> tr("No se ha podido conectar con el servidor (") + r.code + ")"
        }
    )

    private fun saveSession(c: Context, r: Reply) {
        val o = r.json ?: fail(r)
        val t = o.optString("token")
        Names.forget(); Friends.forget()
        token = t
        email = o.optString("email")
        mustChange = o.optBoolean("mustChange")
        prefs(c).edit().putString("token", KeyVault.seal(t)).putString("email", email).putBoolean("must", mustChange).apply()
    }

    private fun isEmail(e: String) = Regex("^[^\\s@]+@[^\\s@]+\\.[A-Za-z]{2,}$").matches(e.trim())
    private fun checkEmail(e: String) { if (!isEmail(e)) throw CloudError(tr("Ese correo no parece válido")) }
    private fun checkPassword(p: String) { if (p.length < 8) throw CloudError(tr("La contraseña tiene que tener al menos 8 caracteres")) }

    // ------------------------------------------------------------------ Acciones (todas fuera del hilo principal)

    suspend fun register(c: Context, mail: String, password: String) = withContext(Dispatchers.IO) {
        checkEmail(mail); checkPassword(password)
        val r = call("/acc/register", json = secrets(JSONObject().put("email", mail.trim()).put("device", Presence.deviceName(c)), mail, password))
        if (r.code != 200) fail(r)
        saveSession(c, r)
    }

    /** Con el correo o con el @usuario. */
    suspend fun login(c: Context, who: String, password: String) = withContext(Dispatchers.IO) {
        val device = Presence.deviceName(c)
        val r = if (isEmail(who)) call("/acc/login", json = secrets(JSONObject().put("email", who.trim()).put("device", device), who, password))
        else {
            val user = Names.login(who) ?: throw CloudError(tr("Escribe tu correo o tu @usuario"))
            val k = call("/acc/who", json = JSONObject().put("user", user))
            val uk = k.json?.optString("uk").orEmpty()
            if (k.code != 200 || uk.isEmpty()) fail(k)
            call("/acc/login", json = JSONObject().put("user", user).put("pw", userHash(uk, password)).put("device", device))
                .also { if (it.code == 401) throw CloudError(tr("@usuario o contraseña incorrectos. Prueba con tu correo")) }
        }
        if (r.code != 200) fail(r)
        saveSession(c, r)
    }

    suspend fun forgot(mail: String) = withContext(Dispatchers.IO) {
        checkEmail(mail)
        val r = call("/acc/forgot", json = JSONObject().put("email", mail.trim()))
        if (r.code != 200) fail(r)
    }

    suspend fun reset(c: Context, mail: String, code: String, password: String) = withContext(Dispatchers.IO) {
        checkEmail(mail); checkPassword(password)
        val r = call("/acc/reset", json = secrets(JSONObject().put("email", mail.trim()).put("code", code.trim()).put("device", Presence.deviceName(c)), mail, password))
        if (r.code != 200) fail(r)
        saveSession(c, r)
    }

    /** Contraseña nueva con la sesión abierta (obligatoria tras una temporal del administrador). */
    suspend fun changePassword(c: Context, password: String) = withContext(Dispatchers.IO) {
        val mail = email ?: throw CloudError(tr("Inicia sesión primero"))
        checkPassword(password)
        val r = call("/acc/password", json = secrets(JSONObject(), mail, password), auth = true)
        if (r.code == 401) { clearLocal(c); fail(r) }
        if (r.code != 200) fail(r)
        mustChange = false
        prefs(c).edit().putBoolean("must", false).apply()
    }

    suspend fun info(c: Context): Info = withContext(Dispatchers.IO) {
        val r = call("/acc/me", method = "GET", auth = true)
        if (r.code == 401) { clearLocal(c); fail(r) }
        if (r.code != 200) fail(r)
        val o = r.json ?: fail(r)
        val a = o.optJSONArray("backups")
        Info(o.optString("email"), (0 until (a?.length() ?: 0)).map { i -> a!!.getJSONObject(i).let { Copy(it.optLong("at"), it.optLong("size"), it.optString("device")) } })
    }

    /** Sube la biblioteca (comprimida). */
    suspend fun upload(c: Context) = withContext(Dispatchers.IO) {
        if (token == null) throw CloudError(tr("Inicia sesión primero"))
        val (json, _) = Backup.buildJson(c)
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toByteArray()) } }.toByteArray()
        val r = call("/acc/backup", method = "PUT", raw = gz, auth = true, device = Presence.deviceName(c))
        if (r.code == 401) { clearLocal(c); fail(r) }
        if (r.code != 200) fail(r)
        lastUpload = System.currentTimeMillis()
        prefs(c).edit().putLong("last_upload", lastUpload).putInt("last_hash", json.hashCode()).apply()
    }

    /** Sustituye la biblioteca de este móvil por la última copia de la nube. */
    suspend fun restore(c: Context): Backup.Summary = withContext(Dispatchers.IO) {
        val r = call("/acc/backup", method = "GET", auth = true)
        if (r.code == 401) { clearLocal(c); fail(r) }
        if (r.code != 200) fail(r)
        val json = GZIPInputStream(r.body.inputStream()).use { it.readBytes().decodeToString() }
        Backup.restoreJson(c, json)
    }

    suspend fun logout(c: Context) = withContext(Dispatchers.IO) {
        PcLink.forgetAccount(c)
        runCatching { call("/acc/logout", auth = true) }
        clearLocal(c)
    }

    suspend fun deleteAccount(c: Context, password: String) = withContext(Dispatchers.IO) {
        val mail = email ?: throw CloudError(tr("Inicia sesión primero"))
        val r = call("/acc/delete", json = JSONObject().put("pw", pwHash(mail, password)), auth = true)
        if (r.code != 200) fail(r)
        clearLocal(c)
    }

    private fun clearLocal(c: Context) {
        token = null
        email = null
        mustChange = false
        Names.forget(); Friends.forget()
        prefs(c).edit().remove("token").remove("email").remove("last_hash").remove("must").apply()
    }

    /**
     * Copia automática: una vez al día si hay sesión y la biblioteca ha cambiado (y al menos una vez
     * por semana aunque no cambie). Nunca sube una biblioteca vacía (no machaca una copia buena).
     */
    fun autoBackupIfDue(c: Context) {
        init(c)
        if (token == null || !available) return
        val p = prefs(c)
        val since = System.currentTimeMillis() - p.getLong("last_upload", 0L)
        if (since < DAY) return
        runCatching {
            val (json, s) = Backup.buildJson(c)
            if (json.length < 200 || (s.playlists == 0 && s.liked == 0)) return
            if (json.hashCode() == p.getInt("last_hash", 0) && since < 7 * DAY) return
            kotlinx.coroutines.runBlocking { upload(c) }
        }
    }
}
