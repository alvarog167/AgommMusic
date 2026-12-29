package com.example.mussicbrave

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Avisos de fallos: si la app se cierra sola o se queda colgada, al volver a abrirla se manda qué ha pasado
 * al servidor. Es anónimo: solo el fallo, la versión de la app, la de Android y el modelo. Sin cuenta,
 * sin identificador y sin lo que estabas escuchando.
 */
object CrashReport {
    private const val MAX = 7000

    private fun file(c: Context) = File(c.filesDir, "fallo.json")

    fun install(c: Context) {
        val app = c.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // Solo se apunta: con la app cayéndose no se puede contar con la red
            runCatching { file(app).writeText(report(e, t.name).toString()) }
            previous?.uncaughtException(t, e)
        }
        Thread({
            runCatching { Thread.sleep(6_000); sendPending(app) }
        }, "fallos").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun report(e: Throwable, thread: String): JSONObject {
        var root = e
        while (root.cause != null && root.cause !== root) root = root.cause!!
        val at = root.stackTrace.firstOrNull { it.className.startsWith("com.example.mussicbrave") } ?: root.stackTrace.firstOrNull()
        // El mensaje puede llevar títulos o rutas: fuera del título, y sin él se agrupan mejor
        val title = root.javaClass.simpleName + (at?.let { " en ${it.fileName}:${it.lineNumber}" } ?: "")
        return build(title, "Hilo: $thread\n" + e.stackTraceToString())
    }

    private fun build(title: String, text: String) = JSONObject().put("kind", "android").put("ver", Updater.plainVersion)
        .put("os", "Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}").put("title", title).put("sig", title).put("text", text.take(MAX))

    /** Las que no han sonado en la última hora. Solo en memoria, y al servidor no va cuáles son. */
    private val mute = HashMap<String, Long>()

    /**
     * Una canción no ha sonado, habiendo conexión y después de probar todos los caminos. Una suelta puede estar bloqueada;
     * tres distintas en una hora es que algo va mal (casi siempre, un cambio de YouTube): se avisa, una vez al día.
     */
    fun noSound(c: Context, id: String, e: Throwable) {
        val app = c.applicationContext; val now = System.currentTimeMillis()
        val many = synchronized(mute) { mute[id] = now; mute.values.removeAll { now - it > 3600_000L }; mute.size }
        val p = app.getSharedPreferences("fallos", Context.MODE_PRIVATE); val day = now / 86400_000L
        if (many < 3 || p.getLong("sin_sonido", 0) == day) return
        p.edit().putLong("sin_sonido", day).apply()
        val (title, text) = silence(e)
        if (BuildConfig.DEBUG) { android.util.Log.w("Fallos", "$title\n$text"); return }
        Thread({ runCatching { post(build(title, text)) } }, "fallos").apply { isDaemon = true }.start()
    }

    /** Título y texto de «no suenan». De los mensajes solo quedan los códigos: pueden llevar qué canción es. */
    internal fun silence(e: Throwable): Pair<String, String> {
        val chain = generateSequence(e) { it.cause }.take(6).toList()
        val codes = chain.flatMap { Regex("HTTP \\d{3}|\\b(?:LOGIN_REQUIRED|UNPLAYABLE|ERROR|CONTENT_CHECK_REQUIRED|AGE_CHECK_REQUIRED|LIVE_STREAM_OFFLINE)\\b").findAll(it.message.orEmpty()).map { m -> m.value } }.distinct()
        val title = "No suenan las canciones: " + (codes.lastOrNull() ?: chain.last().javaClass.simpleName)
        return title to "Tres canciones distintas en una hora\nCódigos: ${codes.joinToString().ifEmpty { "ninguno" }}\n" +
            chain.joinToString("\n") { x -> x.javaClass.name + x.stackTrace.take(8).joinToString("") { "\n\tat $it" } }
    }

    private fun sendPending(c: Context) {
        val f = file(c)
        if (f.exists()) {
            val o = runCatching { JSONObject(f.readText()) }.getOrNull()
            if (o == null || post(o)) f.delete()
        }
        if (Build.VERSION.SDK_INT >= 30) sendHangs(c)
    }

    /** Cuelgues («la app no responde») y cierres del sistema por código nativo: los apunta Android. */
    @androidx.annotation.RequiresApi(30)
    private fun sendHangs(c: Context) {
        val p = c.getSharedPreferences("fallos", Context.MODE_PRIVATE)
        val since = p.getLong("visto", 0)
        val all = c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, 0, 8)
        // La primera vez no se manda lo antiguo: sería de otra versión
        if (since > 0) for (x in all.filter { it.timestamp > since }) {
            val what = when (x.reason) {
                ApplicationExitInfo.REASON_ANR -> "Se ha quedado colgada"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Cierre nativo"
                else -> continue
            }
            val trace = if (x.reason == ApplicationExitInfo.REASON_ANR) runCatching {
                x.traceInputStream?.bufferedReader()?.use { r -> r.lineSequence().dropWhile { !it.startsWith("\"main\"") }.take(60).joinToString("\n") }
            }.getOrNull().orEmpty() else ""
            val at = Regex("""at com\.example\.mussicbrave\.[^\n(]*\(([^)]*)\)""").find(trace)?.groupValues?.get(1)
            if (!post(build(what + (at?.let { " en $it" } ?: ""), (x.description ?: "") + "\n" + trace))) return
        }
        p.edit().putLong("visto", all.maxOfOrNull { it.timestamp }?.coerceAtLeast(since) ?: since.coerceAtLeast(1)).apply()
    }

    private fun post(o: JSONObject): Boolean {
        if (BuildConfig.REL_URL.isBlank()) return true
        val body = o.toString()
        val ts = System.currentTimeMillis().toString()
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(BuildConfig.REL_KEY.toByteArray(), "HmacSHA256")) }
        val sig = mac.doFinal((ts + "\n" + body).toByteArray()).joinToString("") { "%02x".format(it) }
        val u = URL(BuildConfig.REL_URL + "/crash").openConnection() as HttpURLConnection
        u.requestMethod = "POST"
        u.doOutput = true
        u.connectTimeout = 10_000
        u.readTimeout = 10_000
        u.setRequestProperty("x-agomm", "$ts.$sig")
        u.setRequestProperty("Content-Type", "application/json")
        u.outputStream.use { it.write(body.toByteArray()) }
        // 404 = el servidor no lo acepta: no insistir con él para siempre
        return u.responseCode.let { it == 200 || it == 404 }
    }
}
