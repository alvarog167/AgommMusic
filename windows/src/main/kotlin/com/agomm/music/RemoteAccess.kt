package com.agomm.music

import java.net.Inet6Address
import java.net.InetAddress
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Quién puede hablar con el PC.
 *
 *  - Por red solo se atiende a la red de casa, y solo mensajes cifrados (ruta /x).
 *  - Desde fuera de casa nadie puede conectarse al PC: es el PC quien sale al buzón ([Relay]).
 */
object RemoteAccess {
    fun isLan(addr: InetAddress): Boolean =
        addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress ||
            (addr is Inet6Address && (addr.address[0].toInt() and 0xFE) == 0xFC)

    private val fails = java.util.concurrent.ConcurrentHashMap<String, List<Long>>()

    /** Demasiados fallos en 15 min desde esa dirección: no se le contesta un rato. */
    fun blocked(addr: InetAddress): Boolean {
        val now = System.currentTimeMillis()
        return fails[addr.hostAddress].orEmpty().count { now - it < 15 * 60_000L } >= 8
    }

    fun failed(addr: InetAddress) {
        val now = System.currentTimeMillis()
        if (fails.size > 2000) fails.clear()
        fails.compute(addr.hostAddress) { _, l -> l.orEmpty().filter { now - it < 15 * 60_000L } + now }
    }

    fun succeeded(addr: InetAddress) { fails.remove(addr.hostAddress) }
}

/** Acuerdo de claves al vincular: la clave definitiva nace en los dos aparatos y nunca viaja ni sale en el QR. */
object Pairing {
    class Keys(val publicB64: String, private val private: java.security.PrivateKey) {
        fun secret(qrToken: String, phonePubB64: String): String {
            val other: PublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(java.util.Base64.getDecoder().decode(phonePubB64)))
            val shared = KeyAgreement.getInstance("ECDH").run { init(private); doPhase(other, true); generateSecret() }
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(qrToken.toByteArray(), "HmacSHA256"))
            mac.update("agomm-pair-v3".toByteArray())
            mac.update(shared)
            mac.update(phonePubB64.toByteArray())
            mac.update(publicB64.toByteArray())
            return mac.doFinal().joinToString("") { "%02x".format(it) }
        }
    }

    fun newKeys(): Keys {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        return Keys(java.util.Base64.getEncoder().encodeToString(kp.public.encoded), kp.private)
    }
}

/** Cifra la clave guardada en el disco con tu cuenta de Windows: copiada a otro PC o usuario no sirve. */
object WinVault {
    fun protect(text: String): String? = runCatching {
        java.util.Base64.getEncoder().encodeToString(com.sun.jna.platform.win32.Crypt32Util.cryptProtectData(text.toByteArray()))
    }.getOrNull()

    fun unprotect(b64: String): String? = runCatching {
        String(com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(java.util.Base64.getDecoder().decode(b64)))
    }.getOrNull()
}
