package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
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
        url.takeIf { System.currentTimeMillis() - time < CACHE_MS }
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
    }

    /** Las que han fallado: YouTube corta a algunos visitantes, así que se piden con el que ya se sabe que funciona. */
    private val refused: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun extract(videoId: String): String {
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
