package com.agomm.music

import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Vincular el móvil sin QR, con la cuenta.
 *
 * Cada aparato tiene una clave ECDH fija y la publica en su cuenta (`/acc/devices`, solo la parte
 * pública) junto con, en el PC, sus direcciones de casa. El móvil hace ECDH con la pública del PC y el
 * PC con la del móvil: los dos llegan a la misma clave de vinculación sin que viaje nunca (misma
 * derivación que el QR, con una etiqueta fija en vez de la clave del QR). El servidor solo ve claves
 * públicas, así que no puede leer lo que se mandan.
 */
object AccountLink {
    const val LABEL = "agomm-account-v1"
    private val file = File(AppDirs.data, "linkkey.json")
    private const val REFRESH_GAP = 30_000L

    private val keys: Pairing.Keys? by lazy { load() ?: create() }

    /** Clave de vinculación → nombre del móvil, para cada móvil de tu cuenta (el más reciente primero). */
    @Volatile private var phones: List<Pair<String, String>> = emptyList()
    @Volatile private var lastRefresh = 0L

    private fun load(): Pairing.Keys? = runCatching {
        val o = JSONObject(file.readText())
        val pkcs8 = WinVault.unprotect(o.getString("priv")) ?: return null
        val priv = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(java.util.Base64.getDecoder().decode(pkcs8)))
        Pairing.Keys(o.getString("pub"), priv)
    }.getOrNull()

    private fun create(): Pairing.Keys? = runCatching {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val pub = java.util.Base64.getEncoder().encodeToString(kp.public.encoded)
        val priv = WinVault.protect(java.util.Base64.getEncoder().encodeToString(kp.private.encoded)) ?: return null
        file.writeText(JSONObject().put("pub", pub).put("priv", priv).toString())
        Pairing.Keys(pub, kp.private)
    }.getOrNull()

    /**
     * Dice a tu cuenta «este PC está aquí» y aprende tus móviles. Si el PC aún no está vinculado, se
     * vincula solo con el móvil que hayas usado más recientemente. Llamar fuera del hilo de la ventana.
     */
    @Synchronized
    fun refresh() {
        if (Account.email == null || Account.mustChange) return
        val k = keys ?: return
        lastRefresh = System.currentTimeMillis()
        val port = LinkServer.port
        val addr = if (port > 0) LinkServer.localIps().joinToString(",") { "$it:$port" } else ""
        val body = JSONObject().put("dev", LibraryStore.device).put("kind", "windows").put("name", LinkServer.pcName).put("pub", k.publicB64).put("addr", addr)
        val (code, r) = runCatching { Account.post("/acc/devices", body, auth = true) }.getOrNull() ?: return
        if (code == 401) return Account.expired()
        val list = r?.optJSONArray("devices") ?: return
        phones = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .filter { it.optString("kind") in setOf("android", "iphone") && it.optString("pub").isNotBlank() }
            .mapNotNull { d -> runCatching { k.secret(LABEL, d.getString("pub")) to d.optString("name").ifBlank { tr("Tu móvil") } }.getOrNull() }
        val first = phones.firstOrNull() ?: return
        if (!LinkServer.isLinked) LinkServer.adoptAccountLink(first.first, first.second)
    }

    fun refreshInBackground() = Thread({ runCatching { refresh() } }, "account-link").apply { isDaemon = true }.start()

    /**
     * Una petición que no abre la vinculación actual: ¿viene de otro móvil de tu cuenta? Si sí, el PC
     * pasa a vincularse con ese y contesta. Si no conocemos aún ese móvil (acaba de entrar en la cuenta),
     * se pregunta a la cuenta una vez (como mucho cada 30 s).
     */
    fun answer(text: String): String? {
        if (Account.email == null) return null
        fun tryAll(): String? {
            for ((secret, name) in phones) {
                if (secret == LinkServer.token) continue
                if (Relay.open(secret, text) == null) continue
                LinkServer.adoptAccountLink(secret, name)
                return Relay.answer(secret, text)
            }
            return null
        }
        tryAll()?.let { return it }
        if (System.currentTimeMillis() - lastRefresh < REFRESH_GAP) return null
        refresh()
        return tryAll()
    }

    /** Al cerrar sesión: este PC deja de aparecer en la cuenta y se olvidan sus móviles. */
    fun forget() {
        phones = emptyList()
        runCatching { Account.post("/acc/devices", JSONObject().put("dev", LibraryStore.device).put("kind", "windows").put("bye", true), auth = true) }
    }
}
