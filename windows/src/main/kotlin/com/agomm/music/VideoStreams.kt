package com.agomm.music

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Videoclips al momento, sin bajarlos enteros:
 *  1) La dirección se pide a YouTube con una sola llamada (cliente visionOS), en unos 100 ms.
 *  2) Del vídeo solo se leen la cabecera, con la lista de sus trozos de unos 5 s, y los trozos que
 *     hacen falta desde el segundo en el que va la canción.
 * Los descodifica [VideoPlayer].
 */
object VideoStreams {
    private val UA get() = YtSetup.quick.ua
    private const val KEEP_MS = 4 * 3600_000L

    internal class Fragment(val start: Double, val seconds: Double, val offset: Long, val size: Int)

    class Video internal constructor(
        val id: String,
        @Volatile internal var url: String,
        private val itag: Int,
        private val bytes: String,
        internal val init: ByteArray,
        private val scale: Long,
        private val fragments: List<Fragment>,
        /** El audio del propio videoclip, si dura distinto que la canción y tiene que sonar el suyo. */
        internal val audioUrl: String?,
        /** Lo que dura la canción de solo audio (0 si no se sabe). */
        val songSeconds: Int,
        /** Ancho entre alto. */
        val aspect: Float
    ) : VideoSource {
        val ownAudio get() = audioUrl != null
        internal val at = System.currentTimeMillis()
        val seconds = fragments.last().let { it.start + it.seconds }
        override val count get() = fragments.size

        override fun indexAt(second: Double) = fragments.indexOfLast { it.start <= second }.coerceAtLeast(0)
        override fun start(index: Int) = fragments[index].start
        override fun end(index: Int) = fragments[index].let { it.start + it.seconds }
        override fun bytes(index: Int) = init + (ahead?.takeIf { index == 0 && it.first == id }?.second ?: fragment(index))

        internal fun fragment(index: Int): ByteArray {
            val f = fragments[index]
            val used = url
            return try { range(used, f.offset, f.offset + f.size - 1) } catch (e: IOException) {
                // Dirección caducada o corte: se pide otra del mismo archivo y se sigue por donde iba
                synchronized(this) {
                    if (url == used) formatOf(id).format.takeIf { it.optInt("itag") == itag && it.optString("contentLength") == bytes }?.let { url = it.getString("url") }
                }
                range(url, f.offset, f.offset + f.size - 1)
            }
        }

    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val found = ConcurrentHashMap<String, Deferred<Video?>>()

    /** El principio del vídeo de la siguiente canción, ya bajado. */
    @Volatile private var ahead: Pair<String, ByteArray>? = null

    /** El videoclip, o null si no se puede ver así. Se pide una sola vez y vale unas horas. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun find(videoId: String): Deferred<Video?> = found.compute(videoId) { _, old ->
        val good = old != null && (!old.isCompleted || (!old.isCancelled && old.getCompleted()?.let { System.currentTimeMillis() - it.at < KEEP_MS } == true))
        if (good) old else {
            if (found.size > 60) found.entries.removeIf { it.key != videoId && it.value.isCompleted }
            scope.async {
                runCatching { load(videoId) }.onSuccess { none.remove(videoId) }.onFailure {
                    if (it is NoVideo) none.add(videoId)
                    System.err.println("VideoStreams $videoId: $it")
                }.getOrNull()
            }
        }
    }!!

    fun forget(videoId: String) { found.remove(videoId) }

    /** El audio M4A de una canción por este camino, para cuando el normal se corta con un 403. Bloqueante. */
    fun audioUrl(videoId: String): String? = formatOf(videoId).audioUrl

    /** Lo que dura [videoId], en segundos; 0 si no se sabe. Bloqueante. */
    fun seconds(videoId: String): Int = runCatching { ((formatOf(videoId).format.optString("approxDurationMs").toLongOrNull() ?: 0) / 1000).toInt() }.getOrDefault(0)

    /** La descripción de [videoId]. Bloqueante. */
    fun about(videoId: String): String = formatOf(videoId).about

    /** Lo que ya se sabe de [videoId], sin esperar. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun known(videoId: String): Video? = found[videoId]?.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted()

    /** YouTube ha dicho que no hay vídeo (null en [find] también puede ser un fallo pasajero). */
    fun hasNone(videoId: String) = videoId in none
    private val none: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Deja lista la siguiente canción: su dirección y sus primeros segundos. */
    fun prefetch(videoId: String) {
        scope.launch {
            val v = find(videoId).await() ?: return@launch
            if (ahead?.first != v.id) runCatching { ahead = v.id to v.fragment(0) }
        }
    }

    // ------------------------------------------------------------------ YouTube

    /**
     * YouTube reparte a los visitantes en grupos y a algunos (más o menos 1 de cada 6) les corta
     * todos los vídeos con un 403 pasado el primer mega. Por eso se comprueba, y el que funciona se
     * guarda para las próximas veces.
     */
    @Volatile private var visitor: String? = null
    private val visitorFile by lazy { File(AppDirs.base, "video_visitor.txt") }

    private fun post(path: String, body: JSONObject): JSONObject {
        val req = okhttp3.Request.Builder().url("https://youtubei.googleapis.com/youtubei/v1/$path?prettyPrint=false")
            .header("User-Agent", UA).header("X-YouTube-Client-Name", YtSetup.quick.number).header("X-YouTube-Client-Version", YtSetup.quick.version)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return quick.newCall(req).execute().use { r ->
            if (!r.isSuccessful) { YtSetup.broken(); throw IOException("HTTP ${r.code} en $path") }
            JSONObject(r.body!!.string())
        }
    }

    @Synchronized private fun visitorData(bad: String?): String {
        val known = visitor ?: runCatching {
            visitorFile.takeIf { System.currentTimeMillis() - it.lastModified() < 7 * 24 * 3600_000L }?.readText()?.trim()
        }.getOrNull()
        if (!known.isNullOrBlank() && known != bad) return known.also { visitor = it }
        val v = post("visitor_id", JSONObject().put("context", JSONObject().put("client", YtSetup.quick.client())))
            .getJSONObject("responseContext").getString("visitorData")
        visitor = v
        runCatching { visitorFile.writeText(v) }
        return v
    }

    /** YouTube ha contestado que este vídeo no se puede ver o no tiene imagen (no es un fallo de conexión). */
    class NoVideo(why: String) : Exception(why)

    /** [song]: título, artista y segundos si es una canción de solo audio (canal «… - Topic»). */
    private class Answer(val format: JSONObject, val song: Triple<String, String, Int>?, val audioUrl: String?, val about: String)

    /** El H.264 más alto hasta 1080p (a igual altura, el de menos fotogramas), con una dirección que no se corta. */
    private fun formatOf(videoId: String): Answer {
        if (SoundCloud.isOne(videoId) || LocalMusic.isOne(videoId)) throw NoVideo(tr("sin vídeo"))
        var bad: String? = null
        var why = tr("sin vídeo")
        repeat(6) {
            val v = visitorData(bad)
            val r = post("player", JSONObject()
                .put("context", JSONObject().put("client", YtSetup.quick.client().put("visitorData", v)))
                .put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true))
            val formats = r.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
            if (formats == null) {
                why = r.optJSONObject("playabilityStatus")?.let { it.optString("status") + " " + it.optString("reason") } ?: why
                // «Inicia sesión / no eres un bot» sí depende del visitante; lo demás, del vídeo
                if (!why.startsWith("LOGIN_REQUIRED") || bad != null) { YtSetup.broken(); throw NoVideo(why) }
            } else {
                val f = pick(formats) ?: throw NoVideo(tr("sin H.264"))
                val d = r.optJSONObject("videoDetails")
                val author = d?.optString("author").orEmpty()
                val answer = Answer(f, if (author.endsWith(" - Topic")) Triple(d!!.optString("title"), author.removeSuffix(" - Topic"), d.optString("lengthSeconds").toIntOrNull() ?: 0) else null, pickAudio(formats), d?.optString("shortDescription").orEmpty())
                val size = f.optString("contentLength").toLongOrNull() ?: return answer
                val probe = size * 6 / 10
                if (size < 2_000_000 || runCatching { range(f.getString("url"), probe, probe + 1) }.exceptionOrNull()?.message != "HTTP 403") return answer
                why = "HTTP 403"
            }
            bad = v
        }
        throw IOException(why)
    }

    private fun pick(formats: JSONArray): JSONObject? = (0 until formats.length()).map { formats.getJSONObject(it) }
        .filter { f -> f.optString("mimeType").let { it.startsWith("video/mp4") && "avc1" in it } && minOf(f.optInt("height"), f.optInt("width")) in 1..1080 && f.has("url") && f.has("indexRange") && f.has("initRange") }
        .maxWithOrNull(compareBy({ it.optInt("height") }, { -it.optInt("fps") }))

    /** El mejor audio M4A, en el idioma original si está doblado. */
    private fun pickAudio(formats: JSONArray): String? = (0 until formats.length()).map { formats.getJSONObject(it) }
        .filter { f -> f.optString("mimeType").startsWith("audio/mp4") && f.has("url") }
        .maxWithOrNull(compareBy({ it.optJSONObject("audioTrack")?.optBoolean("audioIsDefault") ?: true }, { it.optInt("bitrate") }))?.getString("url")

    /** Plazos cortos: si una conexión se cuelga, mejor probar otra que dejar el vídeo parado. */
    private val quick = http.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS).build()

    private fun range(url: String, from: Long, to: Long): ByteArray {
        val req = okhttp3.Request.Builder().url(url).header("User-Agent", UA).header("Range", "bytes=$from-$to").build()
        return quick.newCall(req).execute().use { r ->
            if (r.code != 206) throw IOException("HTTP ${r.code}")
            r.body!!.bytes().also { if (it.size.toLong() != to - from + 1) throw IOException("trozo incompleto") }
        }
    }

    private fun load(videoId: String): Video? {
        val asked = formatOf(videoId)
        // Canción de solo audio: en YouTube es una portada fija, así que se busca su videoclip oficial
        val official = asked.song?.let { (title, artist, seconds) ->
            runCatching { kotlinx.coroutines.runBlocking { YouTubeMusic.officialVideo(title, artist, seconds) } }.getOrNull()
        }?.let { v ->
            // Solo se descarta si YouTube dice que no se puede ver; un fallo pasajero se reintenta
            try { v to formatOf(v.id) } catch (e: NoVideo) { null }
        }?.takeIf { it.first.sameLength || it.second.audioUrl != null }
        val id = official?.first?.id ?: videoId
        val f = (official?.second ?: asked).format
        val url = f.getString("url")
        val index = f.getJSONObject("indexRange")
        val indexStart = index.getString("start").toInt()
        val indexEnd = index.getString("end").toLong()
        val head = range(url, 0, indexEnd)
        // Caja "sidx": tamaño y duración de cada trozo
        val b = ByteBuffer.wrap(head, indexStart, head.size - indexStart).slice()
        val v0 = b.get(8).toInt() == 0
        val scale = b.getInt(16).toLong() and 0xffffffffL
        var offset = indexEnd + 1 + if (v0) (b.getInt(24).toLong() and 0xffffffffL) else b.getLong(28)
        var p = if (v0) 30 else 38
        val n = b.getShort(p).toInt() and 0xffff
        p += 2
        var ticks = 0L
        val fragments = List(n) {
            val size = b.getInt(p) and 0x7fffffff
            val d = b.getInt(p + 4).toLong() and 0xffffffffL
            p += 12
            Fragment(ticks.toDouble() / scale, d.toDouble() / scale, offset, size).also { offset += size; ticks += d }
        }
        if (fragments.isEmpty() || scale == 0L) return null
        val initEnd = f.getJSONObject("initRange").getString("end").toInt()
        return Video(id, url, f.optInt("itag"), f.optString("contentLength"), head.copyOf(initEnd + 1), scale, fragments,
            official?.takeIf { !it.first.sameLength }?.second?.audioUrl, asked.song?.third ?: 0,
            if (f.optInt("width") > 0 && f.optInt("height") > 0) f.getInt("width").toFloat() / f.getInt("height") else 16f / 9)
    }

}
