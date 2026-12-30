package com.example.mussicbrave.playback

import com.example.mussicbrave.YtSetup
import com.example.mussicbrave.tr
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Videoclips al momento (igual que VideoStreams en el PC): la dirección se pide a YouTube con una
 * sola llamada (cliente visionOS, unos 100 ms) en vez de con el extractor, que tarda 1-2 s, y el
 * reproductor lee solo los trozos que necesita desde el segundo en el que va la canción.
 */
@OptIn(UnstableApi::class)
object VideoFinder {
    private val UA get() = YtSetup.quick.ua
    private const val KEEP_MS = 4 * 3600_000L
    private const val SCHEME = "ytvideo"

    /** YouTube ha contestado que no hay vídeo (no es un fallo de conexión). */
    class NoVideo(why: String) : IOException(why)

    /**
     * [videoId]: el vídeo que se ve (el de la canción o su videoclip oficial). [clip]: el mismo, si
     * dura distinto que la canción y tiene que sonar su propio audio. [clipMs]: lo que dura.
     */
    class Found internal constructor(internal val url: String, val videoId: String, val clip: String? = null, val clipMs: Long = 0, val songSeconds: Int = 0) {
        internal val at = System.currentTimeMillis()
        /** Lo que se le da al reproductor. En la caché se guarda con el nombre del vídeo de verdad. */
        internal val cacheKey = "$SCHEME:$videoId"
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(20, TimeUnit.SECONDS).build()
    private val executor = Executors.newFixedThreadPool(3) { r -> Thread(r, "video-finder").apply { isDaemon = true } }
    /** Aparte: la precarga espera a la dirección, que se busca en [executor]. */
    private val ahead = Executors.newSingleThreadExecutor { r -> Thread(r, "video-ahead").apply { isDaemon = true } }
    private val found = ConcurrentHashMap<String, Future<Found>>()

    @Synchronized
    private fun start(videoId: String): Future<Found> {
        found[videoId]?.let { f ->
            if (!f.isDone) return f
            val ok = runCatching { f.get() }.getOrNull()
            if (ok != null && System.currentTimeMillis() - ok.at < KEEP_MS) return f
        }
        if (found.size > 60) found.entries.removeAll { it.value.isDone }
        return executor.submit<Found> { resolve(videoId) }.also { found[videoId] = it }
    }

    /** Pide ya la dirección, para tenerla lista cuando se pulse «Ver videoclip». */
    fun prepare(videoId: String) { if (!com.example.mussicbrave.Stations.isOne(videoId) && !com.example.mussicbrave.LocalMusic.isOne(videoId)) start(videoId) }

    fun forget(videoId: String) { found.remove(videoId) }

    /** El audio de una canción por este camino, mucho más rápido que el extractor. [sure]: comprobar que no se corta a medias. [kept]: si hay algo
     *  guardado, lo que pesa ese audio, para seguir con el mismo. Bloqueante. */
    fun audioUrl(videoId: String, sure: Boolean = false, kept: Long = 0): String =
        ask(videoId, sure, { pickAudio(it, kept) }) { _, _, f -> f.getString("url") }

    /** Lo que dura de verdad [videoId], en segundos. Bloqueante. */
    fun seconds(videoId: String): Int = ask(videoId, false, { pickAudio(it) }) { _, _, f -> ((f.optString("approxDurationMs").toLongOrNull() ?: 0) / 1000).toInt() }

    /** La descripción de [videoId]. Bloqueante. */
    fun about(videoId: String): String = ask(videoId, false, { pickAudio(it) }) { r, _, _ -> r.optJSONObject("videoDetails")?.optString("shortDescription").orEmpty() }

    /** Lo que ya se sabe de [videoId], sin esperar. */
    fun known(videoId: String): Found? = found[videoId]?.takeIf { it.isDone }?.let { runCatching { it.get() }.getOrNull() }

    /** El vídeo de una canción. Bloqueante. Lanza [NoVideo] si YouTube dice que no lo hay. */
    fun find(videoId: String): Found = try {
        start(videoId).get(40, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        throw e.cause as? IOException ?: IOException(tr("No se ha podido obtener el vídeo de {0}", videoId), e.cause)
    } catch (e: Exception) {
        throw IOException(tr("No se ha podido obtener el vídeo de {0}", videoId), e)
    }

    private fun resolve(videoId: String): Found {
        val asked = try { formatOf(videoId) } catch (e: IOException) {
            if (com.example.mussicbrave.SoundCloud.isOne(videoId)) throw e
            // Otro camino (el extractor) para los que este cliente no puede ver
            return Found(runCatching { StreamResolver.extractVideo(videoId) }.getOrElse { throw e }, videoId)
        }
        // Canción de solo audio: en YouTube es una portada fija, así que se busca su videoclip oficial
        val official = asked.song?.let { (title, artist, seconds) ->
            runCatching { runBlocking { YouTubeMusic.officialVideo(title, artist, seconds) } }.getOrNull()
        }?.let { v ->
            // Solo se descarta si YouTube dice que no se puede ver; un fallo pasajero se reintenta
            try { v to formatOf(v.id) } catch (e: NoVideo) { android.util.Log.w("VideoFinder", "$videoId: videoclip ${v.id} no disponible: ${e.message}"); null }
        }
        val seconds = asked.song?.third ?: 0
        if (official == null) return Found(asked.url, videoId, songSeconds = seconds)
        val (v, answer) = official
        if (v.sameLength) return Found(answer.url, v.id, songSeconds = seconds)
        // Dura distinto: tiene que sonar su propio audio, que ya viene en la misma respuesta
        val audio = answer.audioUrl ?: return Found(asked.url, videoId, songSeconds = seconds)
        StreamResolver.remember(v.id, audio)
        return Found(answer.url, v.id, v.id, answer.ms, seconds)
    }

    // ------------------------------------------------------------------ YouTube

    /**
     * YouTube reparte a los visitantes en grupos y a algunos (más o menos 1 de cada 6) les corta
     * todos los vídeos con un 403 pasado el primer mega. Por eso se comprueba, y el que funciona se
     * guarda para las próximas veces.
     */
    @Volatile private var visitor: String? = null
    @Volatile private var visitorFile: File? = null

    private fun post(path: String, body: JSONObject): JSONObject {
        val req = Request.Builder().url("https://youtubei.googleapis.com/youtubei/v1/$path?prettyPrint=false")
            .header("User-Agent", UA).header("X-YouTube-Client-Name", YtSetup.quick.number).header("X-YouTube-Client-Version", YtSetup.quick.version)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) { YtSetup.broken(); throw IOException("HTTP ${r.code} en $path") }
            JSONObject(r.body!!.string())
        }
    }

    @Synchronized private fun visitorData(bad: String?): String {
        val known = visitor ?: runCatching {
            visitorFile?.takeIf { System.currentTimeMillis() - it.lastModified() < 7 * 24 * 3600_000L }?.readText()?.trim()
        }.getOrNull()
        if (!known.isNullOrBlank() && known != bad) return known.also { visitor = it }
        val v = post("visitor_id", JSONObject().put("context", JSONObject().put("client", YtSetup.quick.client())))
            .getJSONObject("responseContext").getString("visitorData")
        visitor = v
        runCatching { visitorFile?.writeText(v) }
        return v
    }

    /** [song]: título, artista y segundos si es una canción de solo audio (canal «… - Topic»). */
    private class Answer(val url: String, val song: Triple<String, String, Int>?, val audioUrl: String?, val ms: Long)

    /** El H.264 más alto hasta 720p (a igual altura, el de menos fotogramas), con una dirección que no se corta. */
    private fun formatOf(videoId: String): Answer = ask(videoId, true, ::pick) { r, formats, f ->
        val d = r.optJSONObject("videoDetails")
        val author = d?.optString("author").orEmpty()
        Answer(f.getString("url"), if (author.endsWith(" - Topic")) Triple(d!!.optString("title"), author.removeSuffix(" - Topic"), d.optString("lengthSeconds").toIntOrNull() ?: 0) else null,
            pickAudio(formats)?.getString("url"), f.optString("approxDurationMs").toLongOrNull() ?: 0)
    }

    /** Pide [videoId] y, de lo que ofrece, se queda con lo que diga [pick]. Con [sure], comprueba que a este visitante no se le corta y, si no, prueba con otro. */
    private fun <T> ask(videoId: String, sure: Boolean, pick: (JSONArray) -> JSONObject?, take: (JSONObject, JSONArray, JSONObject) -> T): T {
        if (com.example.mussicbrave.SoundCloud.isOne(videoId) || com.example.mussicbrave.LocalMusic.isOne(videoId)) throw NoVideo(tr("sin vídeo"))
        var bad: String? = null
        var why = tr("sin vídeo")
        repeat(6) {
            val v = visitorData(bad)
            val r = try {
                post("player", JSONObject()
                    .put("context", JSONObject().put("client", YtSetup.quick.client().put("visitorData", v)))
                    .put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true))
            } catch (e: org.json.JSONException) { throw IOException(e) }
            val formats = r.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
            if (formats == null) {
                why = r.optJSONObject("playabilityStatus")?.let { it.optString("status") + " " + it.optString("reason") } ?: why
                // «Inicia sesión / no eres un bot» sí depende del visitante; lo demás, del vídeo
                if (!why.startsWith("LOGIN_REQUIRED") || bad != null) { YtSetup.broken(); throw NoVideo(why) }
            } else {
                val f = pick(formats) ?: throw NoVideo(tr("sin vídeo"))
                val size = f.optString("contentLength").toLongOrNull()
                if (!sure || size == null || size < 1_100_000 || !refused(f.getString("url"), maxOf(size * 6 / 10, 1_090_000))) return take(r, formats, f)
                why = "HTTP 403"
            }
            bad = v
        }
        throw IOException(why)
    }

    private fun refused(url: String, at: Long): Boolean = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", UA).header("Range", "bytes=$at-${at + 1}").build())
            .execute().use { it.code == 403 }
    }.getOrDefault(false)

    private fun pick(formats: JSONArray): JSONObject? = (0 until formats.length()).map { formats.getJSONObject(it) }
        .filter { f -> f.optString("mimeType").let { it.startsWith("video/mp4") && "avc1" in it } && f.optInt("height") in 1..720 && f.has("url") }
        .maxWithOrNull(compareBy({ it.optInt("height") }, { -it.optInt("fps") }))

    /** El audio con la calidad elegida, y en el idioma original si está doblado. */
    internal fun pickAudio(formats: JSONArray, kept: Long = 0): JSONObject? = (0 until formats.length()).map { formats.getJSONObject(it) }
        .filter { f -> f.optString("mimeType").startsWith("audio/") && f.optInt("itag") in StreamResolver.RATES && f.has("url") && !f.optBoolean("isDrc") }
        .minWithOrNull(compareBy({ kept <= 0 || it.optString("contentLength") != kept.toString() }, { it.optJSONObject("audioTrack")?.optBoolean("audioIsDefault") == false }, { StreamResolver.farFrom(StreamResolver.RATES.getValue(it.optInt("itag"))) }))

    // ------------------------------------------------------------------ Lectura con caché

    @Volatile private var cache: SimpleCache? = null

    /** Los últimos vídeos vistos (200 MB): repetir uno, o volver atrás, no gasta datos. */
    private fun cache(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: context.applicationContext.let { app ->
            SimpleCache(File(app.cacheDir, "video"), LeastRecentlyUsedCacheEvictor(200L * 1024 * 1024), StandaloneDatabaseProvider(app))
        }.also { cache = it }
    }

    fun init(context: Context) {
        if (visitorFile == null) visitorFile = File(context.applicationContext.filesDir, "video_visitor.txt")
    }

    /** Lo que se le da al reproductor: la dirección de verdad se busca al abrirlo. */
    fun uri(videoId: String): Uri = Uri.parse("$SCHEME:$videoId")

    fun mediaItem(songId: String, video: Found): androidx.media3.common.MediaItem =
        androidx.media3.common.MediaItem.Builder().setUri(uri(songId)).setCustomCacheKey(video.cacheKey).build()

    fun sourceFactory(context: Context): DataSource.Factory {
        init(context)
        val net = ResolvingDataSource.Factory(
            DefaultHttpDataSource.Factory().setUserAgent(UA).setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(6_000).setReadTimeoutMs(8_000)
        ) { spec -> if (spec.uri.scheme == SCHEME) spec.withUri(Uri.parse(find(spec.uri.schemeSpecificPart).url)) else spec }
        return CacheDataSource.Factory().setCache(cache(context)).setUpstreamDataSourceFactory(net)
            .setCacheKeyFactory { it.key ?: it.uri.toString() }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Deja lista la siguiente canción: su dirección y sus primeros segundos. */
    fun prefetch(context: Context, videoId: String) {
        val app = context.applicationContext
        ahead.execute {
            runCatching {
                val spec = DataSpec.Builder().setUri(uri(videoId)).setKey(find(videoId).cacheKey).setLength(1_500_000L).build()
                CacheWriter((sourceFactory(app) as CacheDataSource.Factory).createDataSource(), spec, null, null).cache()
            }
        }
    }
}
