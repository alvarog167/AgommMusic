package com.example.mussicbrave.playback

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Habla con un Chromecast (o altavoz o tele con Google Cast) sin las librerías de Google: un canal cifrado por la
 * Wi-Fi con mensajes cortos. Usa el reproductor normal que traen todos. Se bloquea: llamarlo fuera del hilo principal.
 */
class CastLink(private val host: String, private val port: Int, private val events: Events) {
    interface Events {
        fun onMedia(state: String, idle: String, id: String, seconds: Double)
        fun onVolume(level: Float)
        /** Se ha cortado, o han puesto otra cosa en el aparato. */
        fun onGone()
    }

    private var socket: SSLSocket? = null
    /** Por dónde llega el aparato hasta aquí. */
    val address: String get() = socket?.localAddress?.hostAddress.orEmpty().substringBefore('%').let { if (':' in it) "[$it]" else it }
    private val out = Executors.newSingleThreadExecutor { r -> Thread(r, "cast-out").apply { isDaemon = true } }
    private val requests = AtomicInteger(1)
    @Volatile private var transport: String? = null
    @Volatile private var session: String? = null
    @Volatile private var media = -1
    @Volatile private var closed = false
    private var waiting: (() -> Unit)? = null

    /** Conecta y abre el reproductor del aparato. [ready] se llama cuando ya se le puede mandar música. */
    fun open(ready: () -> Unit) {
        waiting = ready
        // Los aparatos usan un certificado propio (no uno de internet). Solo vale para esta conexión, dentro de casa.
        val any = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val s = SSLContext.getInstance("TLS").apply { init(null, arrayOf(any), SecureRandom()) }.socketFactory.createSocket() as SSLSocket
        s.connect(InetSocketAddress(host, port), 6_000)
        s.soTimeout = 20_000 // el aparato contesta a cada latido: si calla, es que ya no está
        s.startHandshake()
        socket = s
        Thread({ read(s) }, "cast-in").apply { isDaemon = true }.start()
        Thread({ while (!closed) { send(HEARTBEAT, JSONObject().put("type", "PING"), MAIN); Thread.sleep(5_000) } }, "cast-beat").apply { isDaemon = true }.start()
        send(CONNECTION, JSONObject().put("type", "CONNECT"), MAIN)
        send(RECEIVER, JSONObject().put("type", "LAUNCH").put("appId", PLAYER), MAIN, true)
    }

    fun load(id: String, url: String, mime: String, title: String, artist: String, cover: String, seconds: Double, play: Boolean) {
        media = -1
        val info = JSONObject().put("metadataType", 3).put("title", title).put("artist", artist).put("images", JSONArray().put(JSONObject().put("url", cover)))
        val m = JSONObject().put("contentId", url).put("contentType", mime).put("streamType", "BUFFERED").put("metadata", info).put("customData", JSONObject().put("id", id))
        toApp(JSONObject().put("type", "LOAD").put("media", m).put("autoplay", play).put("currentTime", seconds))
    }

    fun play() = command("PLAY")
    fun pause() = command("PAUSE")
    fun seek(seconds: Double) = command("SEEK") { put("currentTime", seconds) }
    fun ask() = command("GET_STATUS")
    fun volume(level: Float) = send(RECEIVER, JSONObject().put("type", "SET_VOLUME").put("volume", JSONObject().put("level", level.coerceIn(0f, 1f).toDouble())), MAIN, true)

    /** Lo deja como estaba: cierra el reproductor del aparato. */
    fun close() {
        if (closed) return
        session?.let { send(RECEIVER, JSONObject().put("type", "STOP").put("sessionId", it), MAIN, true) }
        send(CONNECTION, JSONObject().put("type", "CLOSE"), MAIN)
        closed = true
        runCatching { out.execute { runCatching { socket?.close() } }; out.shutdown() }
    }

    private fun command(type: String, more: JSONObject.() -> Unit = {}) {
        if (media >= 0) toApp(JSONObject().put("type", type).put("mediaSessionId", media).apply(more))
    }

    private fun toApp(o: JSONObject) { transport?.let { send(MEDIA, o, it, true) } }

    private fun send(space: String, o: JSONObject, to: String, numbered: Boolean = false) {
        if (closed) return
        if (numbered) o.put("requestId", requests.getAndIncrement())
        val bytes = pack(space, o.toString(), to)
        runCatching { out.execute { runCatching { socket!!.outputStream.let { it.write(bytes); it.flush() } }.onFailure { gone() } } }
    }

    private fun gone() { if (!closed) { closed = true; runCatching { socket?.close() }; runCatching { out.shutdown() }; events.onGone() } }

    private fun read(s: SSLSocket) {
        runCatching {
            val i = DataInputStream(s.inputStream.buffered())
            while (!closed) {
                val n = i.readInt()
                check(n in 1..1_000_000)
                val b = ByteArray(n); i.readFully(b)
                val (space, text) = unpack(b)
                runCatching { onMessage(space, JSONObject(text)) }
            }
        }
        gone()
    }

    private fun onMessage(space: String, o: JSONObject) {
        when (o.optString("type")) {
            "PING" -> send(HEARTBEAT, JSONObject().put("type", "PONG"), MAIN)
            "CLOSE" -> if (space == CONNECTION && transport != null) gone()
            "LAUNCH_ERROR" -> gone()
            "RECEIVER_STATUS" -> {
                val st = o.optJSONObject("status") ?: return
                st.optJSONObject("volume")?.takeIf { it.has("level") }?.let { events.onVolume(it.getDouble("level").toFloat()) }
                val apps = st.optJSONArray("applications") ?: JSONArray()
                val app = (0 until apps.length()).map { apps.getJSONObject(it) }.firstOrNull { it.optString("appId") == PLAYER }
                if (app == null) { if (transport != null) gone(); return }
                if (transport == null) {
                    session = app.getString("sessionId"); transport = app.getString("transportId")
                    send(CONNECTION, JSONObject().put("type", "CONNECT"), transport!!)
                    waiting?.invoke(); waiting = null
                }
            }
            "MEDIA_STATUS" -> {
                val st = o.optJSONArray("status")?.optJSONObject(0) ?: return
                media = st.optInt("mediaSessionId", media)
                val id = st.optJSONObject("media")?.optJSONObject("customData")?.optString("id").orEmpty()
                events.onMedia(st.optString("playerState"), st.optString("idleReason"), id, st.optDouble("currentTime", 0.0))
            }
            "LOAD_FAILED", "LOAD_CANCELLED" -> events.onMedia("IDLE", o.optString("type"), "", 0.0)
        }
    }

    companion object {
        private const val MAIN = "receiver-0"
        /** El reproductor normal de Google Cast, abierto a cualquiera. */
        private const val PLAYER = "CC1AD845"
        private const val CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
        private const val HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        private const val RECEIVER = "urn:x-cast:com.google.cast.receiver"
        private const val MEDIA = "urn:x-cast:com.google.cast.media"

        /** El sobre de cada mensaje (protobuf): versión, de quién, para quién, tema, tipo y texto; delante, lo que mide. */
        fun pack(space: String, text: String, to: String): ByteArray {
            val o = ByteArrayOutputStream()
            fun number(v: Int) { var n = v; while (n > 0x7F) { o.write(n and 0x7F or 0x80); n = n ushr 7 }; o.write(n) }
            fun string(field: Int, v: String) { val b = v.toByteArray(); o.write(field shl 3 or 2); number(b.size); o.write(b) }
            o.write(1 shl 3); o.write(0)
            string(2, "sender-0"); string(3, to); string(4, space)
            o.write(5 shl 3); o.write(0)
            string(6, text)
            val b = o.toByteArray()
            return byteArrayOf((b.size ushr 24).toByte(), (b.size ushr 16).toByte(), (b.size ushr 8).toByte(), b.size.toByte()) + b
        }

        /** (tema, texto) */
        fun unpack(b: ByteArray): Pair<String, String> {
            var i = 0; var space = ""; var text = "{}"
            fun number(): Int { var r = 0; var s = 0; while (true) { val c = b[i++].toInt(); r = r or (c and 0x7F shl s); if (c and 0x80 == 0) return r; s += 7 } }
            while (i < b.size) {
                val tag = number()
                if (tag and 7 == 2) { val n = number(); val v = String(b, i, n); i += n; if (tag shr 3 == 4) space = v else if (tag shr 3 == 6) text = v } else number()
            }
            return space to text
        }
    }
}
