package com.example.mussicbrave

import org.json.JSONObject
import java.io.File

/**
 * Cómo se presenta la app a YouTube. De vez en cuando YouTube deja de aceptar una versión y las canciones tardan o no
 * suenan: estos datos se pueden cambiar desde el servidor de la app (youtube.json en AgommRelease) sin publicar otra
 * versión. Llegan firmados por el autor, como las actualizaciones; sin ellos valen los de aquí. Igual en Android y en el PC.
 */
object YtSetup {
    /** El cliente con el que se piden el audio y el vídeo en una sola llamada. */
    class Quick(val name: String, val number: String, val version: String, val ua: String, val make: String, val model: String, val os: String, val osVersion: String) {
        fun client(): JSONObject = JSONObject().put("clientName", name).put("clientVersion", version)
            .put("deviceMake", make).put("deviceModel", model).put("userAgent", ua)
            .put("osName", os).put("osVersion", osVersion).put("hl", "es").put("gl", "ES")
    }
    /** [music]: la versión de la web de YouTube Music, con la que se busca. */
    class Setup(val at: Long, val quick: Quick, val music: String)

    /** De cuándo son los de aquí: unos del servidor más viejos no los cambian. */
    private const val MADE = 1_798_502_400_000L // 29-12-2026
    private val own = Setup(MADE, Quick("VISIONOS", "101", "1.02",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
        "Apple", "RealityDevice17,1", "visionOS", "26.5.23O471"), "1.20241023.01.00")

    @Volatile var now: Setup = own
        private set
    val quick get() = now.quick
    val music get() = now.music

    private const val EVERY = 6 * 3600_000L
    private const val HURRY = 15 * 60_000L
    @Volatile private var asked = 0L
    private var file: File? = null
    private var fetch: () -> String? = { null }
    private var verify: (String) -> JSONObject? = { null }
    private var changed: () -> Unit = {}

    /** [fetch]: lo que hay en el servidor. [verify]: lo de dentro, solo si lo ha firmado el autor. [changed]: ya hay datos nuevos. */
    fun init(file: File, fetch: () -> String?, verify: (String) -> JSONObject?, changed: () -> Unit) {
        this.file = file; this.fetch = fetch; this.verify = verify; this.changed = changed
        Thread({
            runCatching { if (file.isFile) read(file.readText(), verify, now.at)?.let { now = it } }
            ask(EVERY)
        }, "youtube-datos").apply { isDaemon = true }.start()
    }

    /** YouTube ha rechazado algo: puede que ya haya datos nuevos. */
    fun broken() {
        if (System.currentTimeMillis() - asked > HURRY) Thread({ ask(HURRY) }, "youtube-datos").apply { isDaemon = true }.start()
    }

    @Synchronized private fun ask(gap: Long) {
        val t = System.currentTimeMillis()
        if (file == null || t - asked in 0..gap) return
        asked = t
        val text = runCatching { fetch() }.getOrNull() ?: return
        val new = read(text, verify, now.at) ?: return
        now = new
        runCatching { file?.writeText(text) }
        changed()
    }

    /** null si no vale: sin firma buena, de otra cosa, incompleto o no más nuevo que [than]. */
    internal fun read(text: String, verify: (String) -> JSONObject?, than: Long): Setup? = runCatching {
        val o = verify(text) ?: return null
        val at = o.getLong("at")
        if (o.optString("kind") != "youtube" || at <= than) return null
        fun JSONObject.text(k: String, max: Int = 60) = getString(k).also { require(it.isNotBlank() && it.length <= max && it.all { c -> c in ' '..'~' }) }
        val q = o.getJSONObject("quick")
        Setup(at, Quick(q.text("name"), q.text("number"), q.text("version"), q.text("ua", 300), q.text("make"), q.text("model"), q.text("os"), q.text("osVersion")), o.text("music"))
    }.getOrNull()
}
