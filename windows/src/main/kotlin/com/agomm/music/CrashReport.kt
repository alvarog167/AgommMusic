package com.agomm.music

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Avisos de fallos del PC. Anónimos: solo el fallo, la versión de la app y la de Windows; sin cuenta, sin
 * nombre del PC y sin lo que estabas escuchando. Cada fallo distinto se manda una vez por sesión.
 */
object CrashReport {
    private val sent = ConcurrentHashMap.newKeySet<String>()

    fun report(e: Throwable, thread: String) {
        if (System.getenv("AGOMM_TEST") != null && System.getenv("AGOMM_RELEASE_URL") == null) return
        var root = e
        while (root.cause != null && root.cause !== root) root = root.cause!!
        // Quedarse sin internet o cancelar algo no es un fallo de la app
        if (root is java.io.IOException || root is java.util.concurrent.CancellationException || root is InterruptedException) return
        val at = root.stackTrace.firstOrNull { it.className.startsWith("com.agomm.music") } ?: root.stackTrace.firstOrNull()
        val title = root.javaClass.simpleName + (at?.let { " en ${it.fileName}:${it.lineNumber}" } ?: "")
        if (sent.size >= 5 || !sent.add(title)) return
        val o = JSONObject().put("kind", "windows").put("ver", AppRelease.plain).put("os", System.getProperty("os.name") + " " + System.getProperty("os.version"))
            .put("title", title).put("sig", title).put("text", ("Hilo: $thread\n" + e.stackTraceToString()).take(7000))
        Thread({ runCatching { post(o.toString()) } }, "fallos").start()
    }

    /** Las que no han sonado en la última hora. Solo en memoria, y al servidor no va cuáles son. */
    private val mute = HashMap<String, Long>()
    private val prefs by lazy { java.util.prefs.Preferences.userRoot().node("agommmusic/fallos") }

    /**
     * Una canción no ha sonado, habiendo conexión y después de probar todos los caminos. Una suelta puede estar bloqueada;
     * tres distintas en una hora es que algo va mal (casi siempre, un cambio de YouTube): se avisa, una vez al día.
     */
    fun noSound(id: String, e: Throwable) {
        val now = System.currentTimeMillis(); val day = now / 86400_000L
        val many = synchronized(mute) { mute[id] = now; mute.values.removeAll { now - it > 3600_000L }; mute.size }
        if (many < 3 || prefs.getLong("sin_sonido", 0) == day) return
        if (System.getenv("AGOMM_TEST") != null && System.getenv("AGOMM_RELEASE_URL") == null) return
        prefs.putLong("sin_sonido", day)
        val (title, text) = silence(e)
        val o = JSONObject().put("kind", "windows").put("ver", AppRelease.plain).put("os", System.getProperty("os.name") + " " + System.getProperty("os.version"))
            .put("title", title).put("sig", title).put("text", text.take(7000))
        Thread({ runCatching { post(o.toString()) } }, "fallos").apply { isDaemon = true }.start()
    }

    /** Título y texto de «no suenan». De los mensajes solo quedan los códigos: pueden llevar qué canción es. */
    internal fun silence(e: Throwable): Pair<String, String> {
        val chain = generateSequence(e) { it.cause }.take(6).toList()
        val codes = chain.flatMap { Regex("HTTP \\d{3}|\\b(?:LOGIN_REQUIRED|UNPLAYABLE|ERROR|CONTENT_CHECK_REQUIRED|AGE_CHECK_REQUIRED|LIVE_STREAM_OFFLINE)\\b").findAll(it.message.orEmpty()).map { m -> m.value } }.distinct()
        val title = "No suenan las canciones: " + (codes.lastOrNull() ?: chain.last().javaClass.simpleName)
        return title to "Tres canciones distintas en una hora\nCódigos: ${codes.joinToString().ifEmpty { "ninguno" }}\n" +
            chain.joinToString("\n") { x -> x.javaClass.name + x.stackTrace.take(8).joinToString("") { "\n\tat $it" } }
    }

    private fun post(body: String) {
        if (AppRelease.url.isBlank()) return
        val ts = System.currentTimeMillis().toString()
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(AppRelease.key.toByteArray(), "HmacSHA256")) }
        val sig = mac.doFinal((ts + "\n" + body).toByteArray()).joinToString("") { "%02x".format(it) }
        val c = URL(AppRelease.url + "/crash").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("x-agomm", "$ts.$sig")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toByteArray()) }
        c.responseCode
    }
}
