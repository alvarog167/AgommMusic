package com.agomm.music

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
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
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

/**
 * Videoclips al momento, sin bajarlos enteros:
 *  1) La dirección se pide a YouTube con una sola llamada (cliente visionOS), en unos 100 ms.
 *  2) Del vídeo solo se leen la cabecera, con la lista de sus trozos de unos 5 s, y los trozos que
 *     hacen falta desde el segundo en el que va la canción.
 * JavaFX no abre estos MP4 desde internet, pero sí listas HLS: un servidor local, solo accesible
 * desde este ordenador, le da la lista y los trozos.
 */
object VideoStreams {
    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private const val VERSION = "1.02"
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
        val songSeconds: Int
    ) {
        val ownAudio get() = audioUrl != null
        internal val at = System.currentTimeMillis()
        val seconds = fragments.last().let { it.start + it.seconds }
        val count get() = fragments.size

        /** Prepara el vídeo para empezar justo en [second] (o en el principio de su trozo si no se puede recortar). */
        internal fun cutAt(second: Double): Cut {
            val i = fragments.indexOfLast { it.start <= second }.coerceAtLeast(0)
            val f = fragments[i]
            val data = ahead?.takeIf { i == 0 && it.first == id }?.second ?: fragment(i)
            val start = (f.start * scale).roundToLong()
            val inside = ((second - f.start).coerceIn(0.0, f.seconds - 0.1) * scale).roundToLong()
            val (first, skipped) = (if (inside > 0) runCatching { trim(data, inside) }.getOrNull() else null) ?: (data to 0L)
            val back = start + skipped
            return Cut(i, shifted(first, back), back, back.toDouble() / scale)
        }

        internal fun playlist(cut: Cut) = buildString {
            // TARGETDURATION a 0 a propósito: JavaFX pinta la imagen esos segundos por delante de su reloj
            append("#EXTM3U\n#EXT-X-VERSION:7\n#EXT-X-TARGETDURATION:0\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MAP:URI=\"init.mp4\"\n")
            for (i in cut.index until fragments.size) {
                val f = fragments[i]
                val seconds = if (i == cut.index) f.start + f.seconds - cut.start else f.seconds
                append(String.format(Locale.US, "#EXTINF:%.5f,\n%d.m4s\n", seconds, i))
            }
            append("#EXT-X-ENDLIST\n")
        }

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

        /** El trozo con su reloj atrasado [back]: la lista empieza a contar en su principio. */
        internal fun shifted(data: ByteArray, back: Long): ByteArray {
            if (back == 0L) return data
            val out = data.copyOf()
            val b = ByteBuffer.wrap(out)
            for (i in 0 until minOf(out.size - 16, 4096)) {
                if (b.getInt(i) != TFDT) continue
                // En el primer trozo recortado el reloj se queda en 0
                if (out[i + 4].toInt() == 1) b.putLong(i + 8, (b.getLong(i + 8) - back).coerceAtLeast(0))
                else b.putInt(i + 8, ((b.getInt(i + 8).toLong() and 0xffffffffL) - back).coerceAtLeast(0).toInt())
                break
            }
            return out
        }
    }

    /** El vídeo abierto en un punto: su primer trozo recortado y el segundo exacto en el que empieza. */
    class Cut internal constructor(internal val index: Int, internal val first: ByteArray, internal val back: Long, val start: Double)

    /**
     * Hace que el trozo empiece en [skip] (en unidades de su reloj). Para dibujar un fotograma hacen
     * falta todos los anteriores del trozo, así que no se quitan: se les da una duración mínima y
     * JavaFX los pasa de golpe. Devuelve el trozo y cuánto se ha saltado, o null si no tiene la
     * forma esperada.
     */
    private fun trim(data: ByteArray, skip: Long): Pair<ByteArray, Long>? {
        val b = ByteBuffer.wrap(data)
        fun box(from: Int, to: Int, type: Int): Int? {
            var at = from
            while (at + 8 <= to) { val size = b.getInt(at); if (size < 8) return null; if (b.getInt(at + 4) == type) return at; at += size }
            return null
        }
        val moof = box(0, data.size, 0x6d6f6f66) ?: return null
        val moofEnd = moof + b.getInt(moof)
        val traf = box(moof + 8, moofEnd, 0x74726166) ?: return null
        val trafEnd = traf + b.getInt(traf)
        val tfhd = box(traf + 8, trafEnd, 0x74666864) ?: return null
        val trun = box(traf + 8, trafEnd, 0x7472756e) ?: return null
        val trunEnd = trun + b.getInt(trun)
        if (box(trunEnd, trafEnd, 0x7472756e) != null) return null // más de una tanda: no es lo de siempre

        val hf = b.getInt(tfhd + 8) and 0xffffff
        if (hf and 1 != 0) return null
        val defaultDuration = if (hf and 8 != 0) b.getInt(tfhd + 16 + (if (hf and 2 != 0) 4 else 0)) else 0
        val rf = b.getInt(trun + 8) and 0xffffff
        if (rf and 1 == 0) return null
        val hasDuration = rf and 0x100 != 0
        if (!hasDuration && defaultDuration == 0) return null
        val n = b.getInt(trun + 12)
        val extra = java.lang.Integer.bitCount(rf and 0x600) * 4 // tamaño y marcas: se copian igual
        var p = trun + 20 + if (rf and 4 != 0) 4 else 0
        val header = p
        val dts = LongArray(n + 1); val pts = LongArray(n); val copied = IntArray(n)
        for (i in 0 until n) {
            val d = if (hasDuration) b.getInt(p).also { p += 4 } else defaultDuration
            copied[i] = p; p += extra
            dts[i + 1] = dts[i] + d
            pts[i] = dts[i] + if (rf and 0x800 != 0) b.getInt(p).also { p += 4 } else 0
        }
        val delay = pts[0]
        val limit = skip + delay
        val squeezed = 2L * n // lo que ocupan todos los fotogramas saltados: milésimas
        if (limit <= squeezed) return null
        fun clock(t: Long) = if (t < limit) t * squeezed / limit else t - limit + squeezed

        val sample = 8 + extra
        val newTrun = header - trun + n * sample
        val grown = newTrun - (trunEnd - trun)
        val out = ByteBuffer.allocate(data.size + grown)
        out.put(data, 0, header)
        for (i in 0 until n) {
            out.putInt((clock(dts[i + 1]) - clock(dts[i])).toInt())
            out.put(data, copied[i], extra)
            out.putInt((clock(pts[i]) - clock(dts[i])).toInt())
        }
        out.put(data, trunEnd, data.size - trunEnd)
        out.putInt(moof, b.getInt(moof) + grown).putInt(traf, b.getInt(traf) + grown).putInt(trun, newTrun)
        out.putInt(trun + 8, b.getInt(trun + 8) or 0x900).putInt(trun + 16, b.getInt(trun + 16) + grown)
        return out.array() to limit - squeezed
    }

    private const val TFDT = 0x74666474 // "tfdt": el reloj de cada trozo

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

    private fun client() = JSONObject().put("clientName", "VISIONOS").put("clientVersion", VERSION)
        .put("deviceMake", "Apple").put("deviceModel", "RealityDevice17,1").put("userAgent", UA)
        .put("osName", "visionOS").put("osVersion", "26.5.23O471").put("hl", "es").put("gl", "ES")

    private fun post(path: String, body: JSONObject): JSONObject {
        val req = okhttp3.Request.Builder().url("https://youtubei.googleapis.com/youtubei/v1/$path?prettyPrint=false")
            .header("User-Agent", UA).header("X-YouTube-Client-Name", "101").header("X-YouTube-Client-Version", VERSION)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return quick.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code} en $path")
            JSONObject(r.body!!.string())
        }
    }

    @Synchronized private fun visitorData(bad: String?): String {
        val known = visitor ?: runCatching {
            visitorFile.takeIf { System.currentTimeMillis() - it.lastModified() < 7 * 24 * 3600_000L }?.readText()?.trim()
        }.getOrNull()
        if (!known.isNullOrBlank() && known != bad) return known.also { visitor = it }
        val v = post("visitor_id", JSONObject().put("context", JSONObject().put("client", client())))
            .getJSONObject("responseContext").getString("visitorData")
        visitor = v
        runCatching { visitorFile.writeText(v) }
        return v
    }

    /** YouTube ha contestado que este vídeo no se puede ver o no tiene imagen (no es un fallo de conexión). */
    class NoVideo(why: String) : Exception(why)

    /** [song]: título, artista y segundos si es una canción de solo audio (canal «… - Topic»). */
    private class Answer(val format: JSONObject, val song: Triple<String, String, Int>?, val audioUrl: String?)

    /** El H.264 más alto hasta 720p (a igual altura, el de menos fotogramas), con una dirección que no se corta. */
    private fun formatOf(videoId: String): Answer {
        var bad: String? = null
        var why = "sin vídeo"
        repeat(6) {
            val v = visitorData(bad)
            val r = post("player", JSONObject()
                .put("context", JSONObject().put("client", client().put("visitorData", v)))
                .put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true))
            val formats = r.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
            if (formats == null) {
                why = r.optJSONObject("playabilityStatus")?.let { it.optString("status") + " " + it.optString("reason") } ?: why
                // «Inicia sesión / no eres un bot» sí depende del visitante; lo demás, del vídeo
                if (!why.startsWith("LOGIN_REQUIRED") || bad != null) throw NoVideo(why)
            } else {
                val f = pick(formats) ?: throw NoVideo("sin H.264")
                val d = r.optJSONObject("videoDetails")
                val author = d?.optString("author").orEmpty()
                val answer = Answer(f, if (author.endsWith(" - Topic")) Triple(d!!.optString("title"), author.removeSuffix(" - Topic"), d.optString("lengthSeconds").toIntOrNull() ?: 0) else null, pickAudio(formats))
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
        .filter { f -> f.optString("mimeType").let { it.startsWith("video/mp4") && "avc1" in it } && f.optInt("height") in 1..720 && f.has("url") && f.has("indexRange") && f.has("initRange") }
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
            official?.takeIf { !it.first.sameLength }?.second?.audioUrl, asked.song?.third ?: 0)
    }

    // ------------------------------------------------------------------ Servidor local para JavaFX

    /** Parte secreta de la dirección: otros programas o páginas no pueden pedirle nada. */
    private val secret = UUID.randomUUID().toString()

    private val server: HttpServer by lazy {
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            executor = Executors.newCachedThreadPool { r -> Thread(r, "video-local").apply { isDaemon = true } }
            createContext("/$secret/") { serve(it) }
            start()
        }
    }

    private val opened = ConcurrentHashMap<Int, Pair<Video, Cut>>()
    private val openCount = java.util.concurrent.atomic.AtomicInteger()

    /** Abre [video] en [second]: su dirección local y el segundo exacto en el que empieza. */
    suspend fun open(video: Video, second: Double): Pair<String, Double> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val cut = video.cutAt(second)
        val n = openCount.incrementAndGet()
        opened[n] = video to cut
        opened.keys.removeIf { it < n - 3 }
        "http://127.0.0.1:${server.address.port}/$secret/$n/v.m3u8" to cut.start
    }

    private fun serve(x: HttpExchange) {
        try {
            val (n, name) = x.requestURI.path.removePrefix("/$secret/").split('/')
            val (video, cut) = opened[n.toInt()] ?: throw IOException("vídeo cerrado")
            if (x.requestMethod == "HEAD") {
                x.responseHeaders.add("Content-Type", if (name.endsWith("m3u8")) "application/vnd.apple.mpegurl" else "video/mp4")
                x.sendResponseHeaders(200, -1)
                return
            }
            val body = when {
                name.endsWith("m3u8") -> { x.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl"); video.playlist(cut).toByteArray() }
                name == "init.mp4" -> { x.responseHeaders.add("Content-Type", "video/mp4"); video.init }
                else -> {
                    val i = name.substringBefore('.').toInt()
                    x.responseHeaders.add("Content-Type", "video/mp4")
                    if (i == cut.index) cut.first else video.shifted(video.fragment(i), cut.back)
                }
            }
            x.sendResponseHeaders(200, body.size.toLong())
            x.responseBody.write(body)
        } catch (e: Exception) {
            // Si ya se cerró el vídeo no hay a quién contestar
            if (System.getenv("AGOMM_TEST") != null) println("    servidor ${x.requestURI.path.substringAfterLast('/')}: $e")
            runCatching { x.sendResponseHeaders(502, -1) }
        } finally { x.close() }
    }
}
