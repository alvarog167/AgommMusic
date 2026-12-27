package com.example.mussicbrave.playback

import com.example.mussicbrave.Spare
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Song
import com.example.mussicbrave.SoundCloud
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.tr
import kotlinx.coroutines.runBlocking
import java.io.File
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * Obtiene la URL directa del audio de un vídeo de YouTube usando NewPipeExtractor.
 *
 * Obtenerla tarda 1–2 s, así que se hace por adelantado ([prefetch]) para las canciones que van a
 * sonar a continuación: al pulsar "siguiente" la URL ya está lista y la canción empieza casi al instante.
 */
object StreamResolver {

    // Las URLs de YouTube caducan a las ~6 h; las guardamos un rato para no repetir la extracción
    private const val CACHE_MS = 4 * 60 * 60 * 1000L
    private val cache = ConcurrentHashMap<String, Pair<String, Long>>()

    /** Extracciones en curso: si se pide una URL que ya se está obteniendo, se espera a esa en vez de repetirla. */
    private val inFlight = ConcurrentHashMap<String, Future<String>>()
    private val executor = Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "stream-resolver").apply { isDaemon = true }
    }

    @Volatile
    private var initialized = false

    private fun ensureInit() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                NewPipe.init(NewPipeDownloader.instance, Localization("es", "ES"), ContentCountry("ES"))
                initialized = true
            }
        }
    }

    /** Inicializa el extractor en segundo plano para que la primera canción no pague el arranque. */
    fun warmUp() {
        executor.execute { ensureInit() }
    }

    private fun cached(videoId: String): String? = cache[videoId]?.let { (url, time) ->
        url.takeIf { System.currentTimeMillis() - time < CACHE_MS && (!it.startsWith("file:") || File(it.removePrefix("file://")).exists()) }
    }

    /** Empieza a obtener las URLs de estas canciones en segundo plano (si no las tenemos ya). */
    fun prefetch(videoIds: Collection<String>) {
        videoIds.forEach { id ->
            if (cached(id) == null) startResolving(id)
        }
    }

    @Synchronized
    private fun startResolving(videoId: String): Future<String> {
        // Reutilizamos la extracción en curso; si ya terminó (bien o mal) lanzamos una nueva
        inFlight[videoId]?.takeIf { !it.isDone }?.let { return it }
        val future = executor.submit<String> {
            extract(videoId).also { cache[videoId] = it to System.currentTimeMillis() }
        }
        inFlight[videoId] = future
        return future
    }

    /** Bloqueante: se llama desde el hilo de carga de ExoPlayer. */
    fun resolveAudioUrl(videoId: String): String {
        cached(videoId)?.let { return it }
        return try {
            startResolving(videoId).get(30, TimeUnit.SECONDS)
        } catch (e: ExecutionException) {
            throw IOException(tr("No se ha podido obtener el audio de {0}", videoId), e.cause ?: e)
        } catch (e: Exception) {
            throw IOException(tr("No se ha podido obtener el audio de {0}", videoId), e)
        }
    }

    /** Una dirección de audio que ya se ha obtenido por otro lado (la del videoclip). */
    fun remember(videoId: String, url: String) { cache[videoId] = url to System.currentTimeMillis() }

    /** Si una URL deja de funcionar (caducada), la olvidamos para volver a extraerla. */
    fun invalidate(videoId: String) {
        cache.remove(videoId)
        refused += videoId
        moved(videoId)?.let { refused += it }
    }

    /** Las que han fallado: YouTube corta a algunos visitantes, así que se piden con el que ya se sabe que funciona. */
    private val refused: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // ------------------------------------------------------------------ Respaldo

    /** Las canciones que YouTube no da y dónde está la misma: se guarda para que la caché no mezcle dos audios. */
    @Volatile var moves: android.content.SharedPreferences? = null
    private val songs = ConcurrentHashMap<String, Song>()
    private fun moved(id: String): String? = moves?.getString(id, null)

    /** Para poder buscarla en otro sitio si YouTube falla. */
    fun know(song: Song) { if (songs.size > 1000) songs.clear(); songs[song.id] = song }

    private fun extract(videoId: String): String {
        if (SoundCloud.isOne(videoId)) return cloud(SoundCloud.track(videoId))
        moved(videoId)?.let { return if (SoundCloud.isOne(it)) cloud(SoundCloud.track(it)) else youTube(it) }
        return try { youTube(videoId) } catch (e: Exception) { backup(videoId, e) }
    }

    /** La misma canción en otro vídeo de YouTube o en SoundCloud; si no la hay, el fallo de siempre. */
    private fun backup(id: String, why: Exception): String {
        val song = songs[id]
        // Con parte del audio ya guardado no se cambia: se mezclarían los dos (ver PlaybackService.onPlayerError)
        if (song == null || Podcasts.isEpisode(id) || Spare.offline(why) || AudioCache.hasSome(id)) throw why
        fun keep(other: String, url: String): String { moves?.edit()?.putString(id, other)?.apply(); android.util.Log.i("StreamResolver", "Respaldo de $id: $other"); return url }
        val same = runCatching { runBlocking { Spare.onYouTube(song) { q -> YouTubeMusic.searchSongs(q).map { it.song to it.durationSec } } } }.getOrDefault(Spare.Same(emptyList(), 0))
        for (other in same.ids) runCatching { youTube(other) }.getOrNull()?.let { return keep(other, it) }
        val t = runCatching { Spare.onSoundCloud(song, same.seconds) }.getOrNull() ?: throw why
        return keep(t.song.id, runCatching { cloud(t) }.getOrElse { throw why })
    }

    /** Las de SoundCloud se bajan enteras (son unos megas) y suenan del archivo; las últimas se quedan un rato. */
    private fun cloud(t: SoundCloud.Track): String {
        val dir = AudioCache.cloudDir ?: throw IOException("sin carpeta")
        val file = File(dir.apply { mkdirs() }, t.song.id + ".m4a")
        if (file.length() < 10_000) {
            SoundCloud.save(t, file)
            dir.listFiles()?.filter { it != file }?.sortedByDescending { it.lastModified() }?.drop(12)?.forEach { it.delete() }
        }
        file.setLastModified(System.currentTimeMillis())
        return android.net.Uri.fromFile(file).toString()
    }

    private fun youTube(videoId: String): String {
        if (refused.remove(videoId)) runCatching { VideoFinder.audioUrl(videoId) }.getOrNull()?.let { return it }
        ensureInit()
        // Solo el extractor (sin vídeos relacionados, comentarios, etc.): es lo mínimo para tener el audio
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        extractor.fetchPage()
        return pickBestAudio(extractor.audioStreams)?.content
            ?: throw IOException(tr("El vídeo {0} no tiene audio disponible", videoId))
    }

    /**
     * Reserva de [VideoFinder]: URL de SOLO la imagen del videoclip, en MP4 hasta 720p; si no hay
     * pista solo de vídeo, un vídeo normal (se reproduce sin sonido). Bloqueante.
     */
    fun extractVideo(videoId: String): String {
        ensureInit()
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        extractor.fetchPage()
        val only = extractor.videoOnlyStreams.filter { !it.content.isNullOrBlank() && it.isUrl && it.format == org.schabi.newpipe.extractor.MediaFormat.MPEG_4 }
        val height = { s: org.schabi.newpipe.extractor.stream.VideoStream -> s.height.takeIf { it > 0 } ?: s.getResolution().filter(Char::isDigit).toIntOrNull() ?: 0 }
        val pick = only.filter { height(it) in 1..720 }.maxByOrNull(height)
            ?: extractor.videoStreams.filter { !it.content.isNullOrBlank() && it.isUrl }.maxByOrNull(height)
            ?: throw IOException(tr("El vídeo {0} no tiene imagen disponible", videoId))
        return pick.content
    }

    /** Calidad de audio elegida en Ajustes: 0 = baja (ahorra datos), 1 = normal, 2 = alta. */
    @Volatile var quality: Int = 2
        set(value) {
            if (field != value) cache.clear() // las próximas canciones ya con la nueva calidad
            field = value
        }

    /** Preferimos M4A/AAC (compatible con todo) y, dentro de eso, la calidad elegida. */
    private fun pickBestAudio(streams: List<AudioStream>): AudioStream? {
        val usable = streams.filter { !it.content.isNullOrBlank() && it.isUrl }
        val m4a = usable.filter { it.format?.name == "M4A" }.ifEmpty { usable }
        return when (quality) {
            0 -> m4a.minByOrNull { it.averageBitrate }
            1 -> m4a.minByOrNull { kotlin.math.abs(it.averageBitrate - 128) }
            else -> m4a.maxByOrNull { it.averageBitrate }
        }
    }
}
