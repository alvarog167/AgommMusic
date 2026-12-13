package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Relevo por internet para cuando el móvil no está en casa y el router no deja entrar directo.
 *
 * Usa ntfy.sh (un servicio público de mensajes, gratis y sin cuentas; no hay que instalar nada en
 * el móvil ni en el PC) como buzón: el móvil deja una petición en un buzón secreto y el PC, que
 * está siempre escuchando, deja la respuesta en otro. Todo va cifrado de extremo a extremo con
 * AES-256-GCM usando la clave del QR, así que ntfy.sh no puede leer nada (sí ve la IP y cuándo hay
 * mensajes), y el nombre de los buzones también sale de la clave. Cada mensaje lleva su hora y un
 * id: los viejos o repetidos se descartan. Gratis da 250 mensajes al día por IP, por eso el móvil
 * lo usa con cuentagotas.
 */
object Relay {
    private const val SERVER = "https://ntfy.sh"
    var active by androidx.compose.runtime.mutableStateOf(false)
        private set
    private val startedAt = System.currentTimeMillis()
    fun started() = startedAt
    @Volatile private var generation = 0
    private val seen = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun start() {
        val gen = ++generation
        Thread({
            var backoff = 2_000L
            while (gen == generation) {
                val token = LinkServer.token
                if (token.isBlank() || !LinkServer.isLinked) { active = false; Thread.sleep(10_000); continue }
                try {
                    listen(token, gen)
                    backoff = 2_000L
                } catch (e: Exception) {
                    active = false
                    Thread.sleep(backoff)
                    backoff = (backoff * 2).coerceAtMost(60_000L)
                }
            }
        }, "relay").apply { isDaemon = true }.start()
    }

    private var nudgeTimer: java.util.Timer? = null
    private var lastNudge = 0L
    private var nudgesToday = 0
    private var nudgeDay = ""

    /**
     * Has cambiado algo aquí: si el móvil no está esperando por la Wi-Fi de casa, le dejamos un aviso
     * (vacío y cifrado) en su buzón para que lo recoja ya. Como mucho 80 al día, juntando cambios seguidos.
     */
    @Synchronized
    fun nudge(soon: Boolean = true) {
        // El resumen y cosas menores no gastan avisos: llegan con la siguiente sincronización
        if (!soon || !LinkServer.isLinked) return
        nudgeTimer?.cancel()
        val wait = maxOf(3_000L, lastNudge + 15_000L - System.currentTimeMillis())
        nudgeTimer = java.util.Timer("nudge", true).apply {
            schedule(object : java.util.TimerTask() {
                override fun run() {
                    if (LinkServer.someoneWaiting || !active) return
                    val today = java.time.LocalDate.now().toString()
                    if (today != nudgeDay) { nudgeDay = today; nudgesToday = 0 }
                    if (nudgesToday++ >= 80) return
                    lastNudge = System.currentTimeMillis()
                    val token = LinkServer.token
                    runCatching { publish(topic(token, "m"), seal(token, JSONObject().put("id", "nudge-" + java.util.UUID.randomUUID()).put("ts", lastNudge).put("nudge", true))) }
                }
            }, wait)
        }
    }

    private fun listen(token: String, gen: Int) {
        val c = URL("$SERVER/${topic(token, "p")}/json").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 90_000 // ntfy manda un "keepalive" cada ~45 s
        c.setRequestProperty("User-Agent", "AgommMusic")
        c.inputStream.bufferedReader().use { reader ->
            active = true
            while (gen == generation) {
                val line = reader.readLine() ?: break
                val ev = runCatching { JSONObject(line) }.getOrNull() ?: continue
                if (ev.optString("event") != "message") continue
                Thread({ runCatching { handle(token, ev) }.onFailure { it.printStackTrace() } }, "relay-msg").apply { isDaemon = true }.start()
            }
        }
        active = false
        Thread.sleep(2_000)
    }

    private fun handle(token: String, ev: JSONObject) {
        val url = ev.optJSONObject("attachment")?.optString("url")
        // Solo archivos del propio servicio: nadie puede hacernos pedir otra dirección
        if (url != null && !url.startsWith("$SERVER/file/")) return
        if (open(token, if (url != null) get(url) else ev.optString("message"))?.optString("path").let { it == "/wait" || it == "/acc/lan" }) return
        if (token != LinkServer.token) return // buzón de una vinculación anterior
        val answer = answer(token, if (url != null) get(url) else ev.optString("message")) ?: return
        publish(topic(token, "m"), answer)
        println("Relevo: petición contestada")
    }

    /**
     * Abre una petición cifrada y devuelve la respuesta cifrada; null si no es nuestra, es vieja o
     * ya se atendió (el móvil usa el mismo id al reintentar, así nada se ejecuta dos veces).
     */
    fun answer(token: String, text: String): String? {
        val req = open(token, text) ?: return null
        val id = req.optString("id")
        val now = System.currentTimeMillis()
        if (id.isBlank() || !req.has("path") || kotlin.math.abs(now - req.optLong("ts")) > 5 * 60_000L ||
            // Tras reiniciar se pierde la lista de repetidos: no se acepta nada anterior al arranque
            req.optLong("ts") < startedAt || seen.putIfAbsent(id, now) != null) return null
        if (seen.size > 2000) seen.entries.removeIf { now - it.value > 11 * 60_000L }
        val reply = LinkServer.dispatch(req.optString("path"), req.optJSONObject("body") ?: JSONObject()) ?: return null
        return seal(token, JSONObject().put("id", id).put("ts", System.currentTimeMillis()).put("body", reply))
    }

    // ------------------------------------------------------------------ Cifrado (igual que en el móvil)

    fun topic(token: String, side: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(token.toByteArray(), "HmacSHA256"))
        return "agm" + mac.doFinal("agomm-relay-topic".toByteArray()).joinToString("") { "%02x".format(it) }.take(28) + side
    }

    private fun key(token: String) = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(("agomm-relay-key:" + token).toByteArray()), "AES")

    fun seal(token: String, json: JSONObject): String {
        val zipped = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(json.toString().toByteArray(Charsets.UTF_8)) } }.toByteArray()
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(token), GCMParameterSpec(128, iv))
        return "A1:" + Base64.getEncoder().encodeToString(iv + cipher.doFinal(zipped))
    }

    fun open(token: String, text: String): JSONObject? = runCatching {
        if (!text.startsWith("A1:")) return null
        val raw = Base64.getDecoder().decode(text.removePrefix("A1:").trim())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(token), GCMParameterSpec(128, raw, 0, 12))
        val plain = cipher.doFinal(raw, 12, raw.size - 12)
        JSONObject(GZIPInputStream(ByteArrayInputStream(plain)).readBytes().toString(Charsets.UTF_8))
    }.getOrNull()

    // ------------------------------------------------------------------ Red

    private fun publish(topic: String, text: String) {
        val c = URL("$SERVER/$topic").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("User-Agent", "AgommMusic")
        c.setRequestProperty("Firebase", "no")
        c.outputStream.use { it.write(text.toByteArray()) }
        val code = c.responseCode
        if (code !in 200..299) println("Relevo: el servicio no ha aceptado la respuesta (HTTP $code)") else c.inputStream.close()
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "AgommMusic")
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}
