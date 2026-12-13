package com.agomm.music

import org.json.JSONArray
import org.json.JSONObject

/**
 * Biblioteca de la cuenta entre el PC y el móvil por la red de casa, sin pasar por la base de datos.
 *
 * Con los dos en la misma Wi-Fi, el móvil le pasa al PC sus cambios (y el PC los sube a la cuenta en
 * su próxima sincronización, junto con los suyos) y recibe del PC los cambios hechos aquí y los que
 * le han llegado de la cuenta. Así el móvil casi no necesita hablar con el servidor mientras está en
 * casa. Fuera de casa todo sigue yendo por la cuenta, como siempre.
 *
 * - Cada cambio lleva un id ("oid"): el PC no lo apunta dos veces y le dice al móvil cuáles ya
 *   están en la cuenta ("done") para que deje de guardarlos, o cuáles se perdieron ("lost") para
 *   que los suba él mismo.
 * - "Buzón": lista numerada de cambios para el móvil. Su número ("epoch:seq") lo guarda el móvil;
 *   si no cuadra (el PC se reinició o recibió la biblioteca entera de la cuenta) se le manda la
 *   biblioteca entera del PC, solo si el PC no va por detrás de la cuenta que ya tiene el móvil.
 * Solo por la red de casa (nunca por el relevo) y solo con la misma cuenta en los dos.
 */
object LanSync {
    private val epoch = java.util.UUID.randomUUID().toString().replace("-", "").take(10)
    private val lock = Any()
    private val outbox = ArrayDeque<JSONObject>()
    private var seq = 0L
    /** El número más bajo que aún está en el buzón (los anteriores ya no se pueden mandar sueltos). */
    private var lowest = 1L
    private const val MAX_OUTBOX = 1000
    private var lastCloudAsk = 0L

    fun newOid(): String = java.util.UUID.randomUUID().toString().replace("-", "")

    /** La cuenta, sin mandar el correo: los dos lados comparan esta huella. */
    fun accountKey(email: String?): String? {
        val e = email?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(("agomm-lan:" + e).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    // ------------------------------------------------------------------ Lo que entra en el buzón

    /** Un cambio hecho en este PC. */
    fun own(op: JSONObject) = push(JSONObject(op.toString()))

    /** Un cambio que ha llegado de la cuenta (de otro dispositivo). */
    fun fromCloud(op: JSONObject) = push(JSONObject(op.toString()).put("c", 1))

    /** Ha llegado la biblioteca entera de la cuenta: al móvil se le manda la biblioteca entera. */
    fun reset() = synchronized(lock) {
        seq++
        outbox.clear()
        lowest = seq + 1
    }

    private fun push(op: JSONObject) {
        if (op.optString("type") in setOf("merge", "refresh")) return reset()
        synchronized(lock) {
            seq++
            outbox.addLast(op.put("s", seq))
            while (outbox.size > MAX_OUTBOX) { outbox.removeFirst(); lowest++ }
        }
    }

    private fun parseAck(ack: String): Pair<String, Long>? {
        val i = ack.indexOf(':')
        if (i <= 0) return null
        return ack.substring(0, i) to (ack.substring(i + 1).toLongOrNull() ?: return null)
    }

    /** ¿Hay algo nuevo para el móvil que espera en casa? (para contestarle al momento) */
    fun changedSince(ack: String): Boolean {
        if (Account.email == null) return false
        val (e, s) = parseAck(ack) ?: return false
        return synchronized(lock) { e == epoch && s < seq }
    }

    // ------------------------------------------------------------------ Petición del móvil

    fun reply(body: JSONObject): JSONObject {
        val mine = accountKey(Account.email)
        if (mine == null || Account.mustChange || body.optString("acct") != mine) return JSONObject().put("err", "acct")
        val L = LibraryStore
        val took = L.takeFromPhone(body.optJSONArray("ops") ?: JSONArray())
        val wait = body.optJSONArray("wait")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().take(5000)
        val (done, lost) = L.lanStatus(wait)
        val out = JSONObject()
            .put("took", JSONArray(took))
            .put("done", JSONArray(done))
            .put("lost", JSONArray(lost))
            .put("since", L.since)
        val phoneSince = body.optLong("since")
        val ack = parseAck(body.optString("ack"))
        synchronized(lock) {
            if (ack != null && ack.first == epoch && ack.second >= lowest - 1 && ack.second <= seq) {
                out.put("ops", JSONArray().also { a -> outbox.forEach { if (it.optLong("s") > ack.second) a.put(it) } })
                out.put("ack", "$epoch:$seq")
            } else if (L.merged && L.since >= phoneSince) {
                out.put("library", L.currentLibrary())
                out.put("ack", "$epoch:$seq")
            }
            // Si no, el PC va por detrás de la cuenta: se pone al día y luego le manda todo
        }
        // El móvil tiene cambios de la cuenta que el PC aún no: el PC se sincroniza (como mucho cada 10 min)
        if ((phoneSince > L.since || !out.has("ack")) && System.currentTimeMillis() - lastCloudAsk > 10 * 60_000L && !AccountSync.syncing) {
            lastCloudAsk = System.currentTimeMillis()
            AccountSync.background()
        }
        return out
    }
}
