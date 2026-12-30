package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Tu cuenta de AgommMusic en el PC (la misma que en el móvil y el iPhone).
 * La contraseña nunca sale del PC: se manda su huella lenta (PBKDF2, igual que en las otras apps).
 * La sesión se guarda protegida con la caja fuerte de Windows.
 */
object Account {
    /** Correo con la sesión iniciada (null = hay que entrar). */
    var email by mutableStateOf<String?>(null)
        private set
    /** El administrador puso una contraseña temporal: hay que cambiarla antes de seguir. */
    var mustChange by mutableStateOf(false)
        private set

    class Problem(message: String) : Exception(message)

    private val file = File(AppDirs.data, "account.json")
    private var token: String? = null

    init {
        runCatching {
            val o = JSONObject(file.readText())
            token = o.optString("token").ifBlank { null }?.let { WinVault.unprotect(it) }
            email = if (token != null) o.optString("email").ifBlank { null } else null
            mustChange = token != null && o.optBoolean("must")
        }
    }

    val available: Boolean get() = AppRelease.url.isNotBlank() && AppRelease.key.isNotBlank()

    // ------------------------------------------------------------------ Red

    /** PBKDF2-HMAC-SHA256, 100.000 vueltas, sal = "agommmusic|" + correo (idéntico en Android e iPhone). */
    fun pwHash(mail: String, password: String): String = slow("agommmusic|" + mail.trim().lowercase(), password)

    /** La segunda huella, para entrar con el @usuario: con [uk], una sal al azar, en vez del correo. */
    fun userHash(uk: String, password: String): String = slow("agommmusic-u|$uk", password)

    /**
     * Lo que se manda con la contraseña: las dos huellas. Así se puede entrar con el @usuario sin que el servidor tenga que
     * decir de quién es cada correo.
     */
    private fun secrets(o: JSONObject, mail: String, password: String): JSONObject {
        val uk = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        return o.put("pw", pwHash(mail, password)).put("uk", uk).put("upw", userHash(uk, password))
    }

    private fun slow(salt: String, password: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256")) }
        mac.update(salt.toByteArray(Charsets.UTF_8)); mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val out = u.copyOf()
        repeat(99_999) {
            u = mac.doFinal(u)
            for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
        }
        return out.joinToString("") { "%02x".format(it) }
    }

    private fun sign(path: String): String {
        val ts = System.currentTimeMillis().toString()
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(AppRelease.key.toByteArray(), "HmacSHA256")) }
        return ts + "." + mac.doFinal((ts + "\n" + path).toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** Firma y sesión para una conexión abierta (Jam). null = no hay sesión. */
    fun socketHeaders(path: String): Map<String, String>? = token?.let { mapOf("x-agomm" to sign(path), "Authorization" to "Bearer $it") }

    /** Dónde están las versiones de prueba, si el autor ha apuntado esta cuenta; null si no. */
    internal fun trialPath(): String? = if (token == null) null else post("/acc/beta", JSONObject().put("kind", "windows"), auth = true).takeIf { it.first == 200 }?.second?.optString("path")?.ifEmpty { null }

    /** Lo que cuenta quien prueba una versión. Devuelve qué ha fallado, o null si ha llegado. */
    internal fun sayTrial(text: String): String? {
        val code = runCatching { post("/acc/beta/say", JSONObject().put("kind", "windows").put("ver", AppRelease.name).put("text", text), auth = true).first }.getOrDefault(0)
        return when (code) { 200 -> null; 403 -> tr("Tu cuenta ya no está en la lista de pruebas"); 429 -> tr("Ya has mandado muchos hoy. Mañana más"); else -> tr("No se ha podido enviar. Prueba en un momento") }
    }

    /** POST con la firma de la app (y la sesión si [auth]). Devuelve (código, JSON). */
    fun post(path: String, body: JSONObject, auth: Boolean = false): Pair<Int, JSONObject?> {
        val c = URL(AppRelease.url.trimEnd('/') + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15_000
        c.readTimeout = 40_000
        c.setRequestProperty("User-Agent", "AgommMusic-PC")
        c.setRequestProperty("x-agomm", sign(path))
        c.setRequestProperty("Content-Type", "application/json")
        if (auth) token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
        val bytes = body.toString().toByteArray()
        c.doOutput = true
        c.outputStream.use { it.write(bytes) }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: ""
        return code to runCatching { JSONObject(text) }.getOrNull()
    }

    private fun fail(code: Int, o: JSONObject?): Nothing = throw Problem(
        when (o?.optString("error")) {
            "bad" -> tr("Correo o contraseña incorrectos")
            "exists" -> tr("Ese correo ya tiene cuenta: inicia sesión")
            "slow" -> tr("Demasiados intentos. Espera un minuto")
            "mail" -> tr("La recuperación por correo aún no está activada")
            "code" -> tr("Código incorrecto o caducado")
            "auth" -> tr("La sesión ha caducado: vuelve a iniciar sesión")
            else -> tr("No se ha podido conectar con el servidor ({0})", code)
        }
    )

    private fun isEmail(e: String) = Regex("^[^\\s@]+@[^\\s@]+\\.[A-Za-z]{2,}$").matches(e.trim())
    private fun checkEmail(e: String) { if (!isEmail(e)) throw Problem(tr("Ese correo no parece válido")) }
    private fun checkPassword(p: String) { if (p.length < 8) throw Problem(tr("La contraseña tiene que tener al menos 8 caracteres")) }

    private fun save() {
        runCatching {
            file.writeText(JSONObject().put("email", email ?: "").put("token", token?.let { WinVault.protect(it) } ?: "").put("must", mustChange).toString())
        }
    }

    private fun session(code: Int, o: JSONObject?) {
        if (code != 200 || o == null || o.optString("token").isBlank()) fail(code, o)
        Names.forget(); Friends.forget()
        token = o.optString("token")
        email = o.optString("email")
        mustChange = o.optBoolean("mustChange")
        save()
    }

    // ------------------------------------------------------------------ Acciones (fuera del hilo de la pantalla)

    fun register(mail: String, password: String) {
        checkEmail(mail); checkPassword(password)
        val (c, o) = post("/acc/register", secrets(JSONObject().put("email", mail.trim()).put("device", Presence.deviceName), mail, password))
        session(c, o)
    }

    /** Con el correo o con el @usuario. */
    fun login(who: String, password: String) {
        val (c, o) = if (isEmail(who)) post("/acc/login", secrets(JSONObject().put("email", who.trim()).put("device", Presence.deviceName), who, password))
        else {
            val user = Names.login(who) ?: throw Problem(tr("Escribe tu correo o tu @usuario"))
            val (k, r) = post("/acc/who", JSONObject().put("user", user))
            val uk = r?.optString("uk").orEmpty()
            if (k != 200 || uk.isEmpty()) fail(k, r)
            post("/acc/login", JSONObject().put("user", user).put("pw", userHash(uk, password)).put("device", Presence.deviceName))
                .also { if (it.first == 401) throw Problem(tr("@usuario o contraseña incorrectos. Prueba con tu correo")) }
        }
        session(c, o)
    }

    fun forgot(mail: String) {
        checkEmail(mail)
        val (c, o) = post("/acc/forgot", JSONObject().put("email", mail.trim()))
        if (c != 200) fail(c, o)
    }

    fun reset(mail: String, code: String, password: String) {
        checkEmail(mail); checkPassword(password)
        val (c, o) = post("/acc/reset", secrets(JSONObject().put("email", mail.trim()).put("code", code.trim()).put("device", Presence.deviceName), mail, password))
        session(c, o)
    }

    /** Contraseña nueva (obligatoria después de una temporal del administrador). */
    fun changePassword(password: String) {
        val mail = email ?: throw Problem(tr("Inicia sesión primero"))
        checkPassword(password)
        val (c, o) = post("/acc/password", secrets(JSONObject(), mail, password), auth = true)
        if (c == 401) { expired(); fail(c, o) }
        if (c != 200) fail(c, o)
        mustChange = false
        save()
    }

    fun deleteAccount(password: String) {
        val mail = email ?: throw Problem(tr("Inicia sesión primero"))
        val (c, o) = post("/acc/delete", JSONObject().put("pw", pwHash(mail, password)), auth = true)
        if (c != 200) fail(c, o)
        LibraryStore.clear()
        PlayLog.clearPhone()
        clearLocal()
    }

    /** Cerrar sesión: primero se manda lo pendiente; luego la biblioteca de este PC se vacía (está en la cuenta). */
    fun logout() {
        val r = AccountSync.syncNow(full = false)
        if (r != AccountSync.OK) throw Problem(tr("No se ha podido sincronizar. Conéctate a internet antes de cerrar sesión para no perder cambios"))
        Extras.sync()
        AccountLink.forget()
        runCatching { post("/acc/logout", JSONObject(), auth = true) }
        LibraryStore.clear()
        PlayLog.clearPhone()
        clearLocal()
        // El móvil de esta cuenta deja de mandar en el PC
        LinkServer.unlink()
    }

    /** La sesión ya no vale: vuelve a salir la pantalla de entrar. */
    fun expired() = clearLocal()

    private fun clearLocal() {
        token = null
        val show = { email = null; mustChange = false; Names.forget(); Friends.forget() }
        if (javax.swing.SwingUtilities.isEventDispatchThread()) show() else javax.swing.SwingUtilities.invokeAndWait(show)
        save()
    }
}

/**
 * Sincroniza la biblioteca con la cuenta: una vez al día al abrir la app (y al entrar), o cuando
 * pulsas «Sincronizar ahora». Protocolo: AgommRelease/SYNC.md.
 */
object AccountSync {
    const val OK = "Sincronizado"
    private const val DAY = 24 * 3600_000L
    private const val MAX_OPS = 10
    private val running = Any()

    var syncing by mutableStateOf(false)
        private set
    var lastSync by mutableStateOf(LibraryStore.lastSync)
        private set

    /** Al abrir la ventana: si aún no se subió lo de este PC, o si hace más de un día. */
    fun syncIfDue() {
        if (Account.email == null || Account.mustChange || syncing) return
        // Aunque no toque sincronizar, el PC dice a tu cuenta dónde está (para que el móvil lo encuentre)
        if (LibraryStore.merged && System.currentTimeMillis() - LibraryStore.lastSync < DAY) { Extras.soon(1000); return AccountLink.refreshInBackground() }
        background()
    }

    /** Justo después de entrar: lo de este PC se suma a la cuenta y se trae la biblioteca entera. */
    fun afterLogin() {
        LibraryStore.prepareMerge()
        // Las escuchas de otros dispositivos llegan ahora de la cuenta
        PlayLog.clearPhone()
        background()
    }

    fun background(then: ((String) -> Unit)? = null) = Thread({
        val r = syncNow()
        runCatching { Extras.sync() }
        runCatching { AccountLink.refresh() }
        then?.let { f -> javax.swing.SwingUtilities.invokeLater { f(r) } }
    }, "account-sync").apply { isDaemon = true }.start()

    /** Manda lo pendiente y trae lo de tus otros dispositivos. Devuelve [OK] o el problema. */
    fun syncNow(full: Boolean = true): String = synchronized(running) {
        if (Account.email == null) return tr("Inicia sesión primero")
        set { syncing = true }
        try {
            run(full)
        } catch (e: Account.Problem) {
            e.message ?: tr("No se ha podido sincronizar")
        } catch (e: Exception) {
            e.printStackTrace()
            tr("No se ha podido conectar con el servidor")
        } finally {
            set { syncing = false }
        }
    }

    /**
     * Borra la biblioteca entera: aquí, en la cuenta y en tus otros dispositivos. Primero la cuenta: sin conexión no
     * se borra nada (si no, volvería todo al sincronizar). [then] recibe null si ha ido bien, o el problema.
     */
    fun clearLibrary(then: (String?) -> Unit) = Thread({
        val r = clearLibraryNow()
        javax.swing.SwingUtilities.invokeLater { then(r) }
    }, "clear-library").apply { isDaemon = true }.start()

    fun clearLibraryNow(): String? = synchronized(running) {
        val offline = tr("No se ha borrado nada: hace falta conexión para borrarla también en tu cuenta")
        // Antes, lo pendiente: si luego algo falla, la cuenta tiene la biblioteca al día y no se pierde nada
        if (syncNow(full = false) != OK) return offline
        LibraryStore.askClear()
        val said = syncNow(full = true)
        val left = LibraryStore.forgetClear()
        if (left || said != OK) offline
        // El servidor contesta con la biblioteca que queda: tiene que estar vacía
        else if (LibraryStore.playlists.isNotEmpty() || LibraryStore.liked.isNotEmpty()) tr("No se ha podido borrar. Inténtalo más tarde")
        else { Podcasts.clear(); Extras.wipe(Extras.SHOW, Extras.EPISODE, Extras.FOLDER, Extras.PLACED, Extras.PIN, Extras.COVER, Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC); Trash.clear(); null }
    }

    private fun set(f: () -> Unit) = if (javax.swing.SwingUtilities.isEventDispatchThread()) f() else javax.swing.SwingUtilities.invokeLater(f)

    // Playlists compartidas: lo que cambias se manda a los pocos segundos (juntando cambios seguidos)
    private var soonTimer: java.util.Timer? = null
    private var lastShared = 0L

    fun soon() = synchronized(this) {
        soonTimer?.cancel()
        soonTimer = java.util.Timer("share-sync", true).apply {
            schedule(object : java.util.TimerTask() { override fun run() { syncNow(full = false) } }, 4000)
        }
    }

    /** Al abrir una playlist compartida: trae lo que hayan añadido los demás (como mucho cada 20 s). */
    fun refreshShared() {
        if (Account.email == null || System.currentTimeMillis() - lastShared < 20_000) return
        lastShared = System.currentTimeMillis()
        Thread({ syncNow(full = false) }, "share-refresh").apply { isDaemon = true }.start()
    }

    private fun run(fullFirst: Boolean): String {
        val L = LibraryStore
        var askFull = fullFirst
        var rounds = 0
        while (rounds++ < 300) {
            // Hasta 10 cambios por vuelta (la fusión inicial va sola)
            val all = L.pendingOps()
            val batch = JSONArray()
            for ((i, op) in all.withIndex()) {
                if (op.optString("type") == "merge" && batch.length() > 0) break
                batch.put(op.put("cid", i))
                if (op.optString("type") == "merge" || batch.length() >= MAX_OPS) break
            }
            val own = PlayLog.ownAfter(L.playAt, 500)
            val plays = JSONArray().also { a ->
                own.forEach { e -> a.put(JSONObject().put("id", L.device + "-" + e.at).put("at", e.at).put("ms", e.listenedMs).put("song", e.song.toJson())) }
            }
            val body = JSONObject().put("dev", L.device).put("since", L.since).put("psince", L.psince)
                .put("full", askFull).put("ops", batch).put("plays", plays)
            val (code, r) = Account.post("/acc/lib", body, auth = true)
            if (code == 401) { Account.expired(); throw Account.Problem(tr("La sesión ha caducado: vuelve a iniciar sesión")) }
            if (code != 200 || r == null) throw Account.Problem(tr("No se ha podido sincronizar ({0})", code))
            askFull = false
            if (batch.length() > 0) L.dropSent(batch.length())
            if (own.isNotEmpty()) L.playAt = own.last().at

            var needFull = false
            r.optJSONObject("snapshot")?.let { L.applySnapshot(it) }
            r.optJSONArray("ops")?.let { ops -> for (i in 0 until ops.length()) if (L.applyRemote(ops.optJSONObject(i) ?: continue)) needFull = true }
            r.optJSONArray("plays")?.let { PlayLog.addCloudPlays(it) }
            L.since = r.optLong("seq", L.since)
            L.psince = r.optLong("pseq", L.psince)
            if (batch.length() > 0 && batch.optJSONObject(0)?.optString("type") == "merge") L.merged = true
            L.syncSaved()

            val more = r.optBoolean("more") || r.optBoolean("pmore") || own.size >= 500 || L.pendingOps().isNotEmpty()
            if (needFull) askFull = true
            if (!more && !needFull) break
        }
        if (!L.merged && L.pendingOps().none { it.optString("type") == "merge" }) L.merged = true
        L.lastSync = System.currentTimeMillis()
        L.syncSaved()
        set { lastSync = L.lastSync }
        return OK
    }
}
