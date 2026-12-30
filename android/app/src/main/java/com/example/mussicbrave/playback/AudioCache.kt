package com.example.mussicbrave.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import java.util.concurrent.Executors
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Almacenamiento del audio:
 *  - [streaming]: caché de lo escuchado (1 GB, se renueva sola borrando lo más antiguo).
 *  - [downloads]: canciones descargadas a propósito para escuchar sin conexión (no se borran solas).
 */
@OptIn(UnstableApi::class)
object AudioCache {

    private const val MB = 1024L * 1024
    /** Tamaños que se pueden elegir en Ajustes (por defecto 1 GB). */
    val SIZE_OPTIONS = listOf(250 * MB, 500 * MB, 1024 * MB)
    private const val PREFS = "audio_cache"
    private val evictor = ResizableLruEvictor(1024 * MB)

    /** Tope de la caché de lo escuchado; si se baja, se borra al momento lo más antiguo. */
    fun maxBytes(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("max", 1024 * MB)

    fun setMaxBytes(context: Context, bytes: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("max", bytes).apply()
        evictor.maxBytes = bytes
        Thread { runCatching { evictor.trim(streaming(context)) } }.start()
    }

    @Volatile private var databaseProvider: StandaloneDatabaseProvider? = null
    @Volatile private var streamingCache: SimpleCache? = null
    @Volatile private var downloadsCache: SimpleCache? = null

    private fun provider(context: Context) = databaseProvider ?: synchronized(this) {
        databaseProvider ?: StandaloneDatabaseProvider(context.applicationContext).also { databaseProvider = it }
    }

    /** Donde se dejan las canciones de SoundCloud que están sonando. */
    @Volatile var cloudDir: File? = null

    /** Si hay algo guardado de esa canción. */
    fun hasSome(id: String): Boolean = listOf(streamingCache, downloadsCache).any { c -> c != null && runCatching { c.getCachedSpans(id).isNotEmpty() }.getOrDefault(false) }
    private const val SIZE = "agomm_size"
    private const val QUALITY = "agomm_quality"
    /** Lo que pesa entero el audio del que hay un trozo guardado, para seguir con ese mismo aunque ahora toque otra calidad; 0 = no hay nada o no se sabe. */
    fun keptSize(id: String): Long = listOf(downloadsCache, streamingCache).firstNotNullOfOrNull { c ->
        if (c == null) null else runCatching {
            if (c.getCachedSpans(id).isEmpty()) null
            else c.getContentMetadata(id).let { m -> m.get(SIZE, 0L).takeIf { it > 0 } ?: androidx.media3.datasource.cache.ContentMetadata.getContentLength(m).takeIf { it > 0 } }
        }.getOrNull()
    } ?: 0
    private fun started(id: String, size: Long) {
        if (size > 0 && !hasSome(id)) runCatching { streamingCache?.applyContentMetadataMutations(id, androidx.media3.datasource.cache.ContentMetadataMutations().set(SIZE, size).set(QUALITY, StreamResolver.quality.toLong())) }
    }
    /** Olvida lo escuchado con menos calidad que [quality] (con los datos móviles), menos [busy]: así en casa vuelve a sonar, y se descarga, en la buena. */
    fun dropBelow(quality: Int, busy: Set<String>) {
        val c = streamingCache ?: return
        runCatching { c.keys.toList() }.getOrDefault(emptyList()).filter { it !in busy }.forEach { id ->
            runCatching { if (c.getContentMetadata(id).get(QUALITY, 9L) < quality) { c.removeResource(id); StreamResolver.drop(id) } }
        }
    }
    /** Olvida lo escuchado de esa canción (no toca las descargas). */
    fun forget(id: String) { runCatching { streamingCache?.removeResource(id) } }

    /** Solo puede existir una instancia por carpeta en todo el proceso. */
    fun streaming(context: Context): SimpleCache = streamingCache ?: synchronized(this) {
        streamingCache ?: SimpleCache(
            File(context.applicationContext.cacheDir, "audio"),
            evictor.also { it.maxBytes = maxBytes(context) },
            provider(context)
        ).also { streamingCache = it }
    }

    fun downloads(context: Context): SimpleCache = downloadsCache ?: synchronized(this) {
        downloadsCache ?: SimpleCache(
            File(context.applicationContext.filesDir, "downloads"),
            NoOpCacheEvictor(),
            provider(context)
        ).also { downloadsCache = it }
    }

    /** La clave de caché es el ID del vídeo (las URLs reales cambian y caducan). */
    val keyFactory = CacheKeyFactory { spec ->
        if (spec.uri.scheme == PlaybackService.YT_SCHEME) spec.uri.schemeSpecificPart else spec.key ?: spec.uri.toString()
    }

    /** Convierte "yt:<id>" en la URL real del audio justo al empezar a descargarlo. */
    fun resolvingFactory(context: Context): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(NewPipeDownloader.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        VideoFinder.init(context) // el visitante que funciona se guarda de una vez para otra
        val net = DefaultDataSource.Factory(context.applicationContext, http)
        return DataSource.Factory { InPieces(net.createDataSource()) }
    }

    /**
     * Pide el audio de YouTube a trozos: si se le pide de una vez lo que queda de uno largo lo da a cámara lenta (32 KB/s: un pódcast
     * a mitad tardaba 6 segundos en arrancar, y al doble de velocidad ni alcanzaba). Y si no da por buena la dirección, pide otra al
     * momento en vez de insistir con la misma. Mientras valga, se sigue con ella: si se cambia la calidad a media canción, no se mezclan.
     */
    private class InPieces(private val net: DataSource) : DataSource {
        private lateinit var spec: DataSpec
        private val id: String get() = spec.uri.schemeSpecificPart
        private var url: Uri = Uri.EMPTY
        private var all = 0L // lo que pesa entero, según la dirección; 0 si no lo dice
        private var at = 0L
        private var end = 0L
        private var left = -1L // lo que queda del trozo abierto; -1, va de una vez

        override fun open(dataSpec: DataSpec): Long {
            spec = dataSpec; at = dataSpec.position; left = -1
            if (dataSpec.uri.scheme != PlaybackService.YT_SCHEME) return net.open(dataSpec)
            var tries = 3
            while (true) {
                find()
                end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) all else minOf(all, at + dataSpec.length)
                try { if (all <= at) return net.open(dataSpec.withUri(url)); next(); return end - at }
                catch (e: HttpDataSource.InvalidResponseCodeException) { if (!dead(e) || tries-- <= 0) throw e }
                another()
            }
        }

        private fun find() { url = Uri.parse(StreamResolver.resolveAudioUrl(id)); all = url.getQueryParameter("clen")?.toLongOrNull() ?: 0; started(id, all) }
        private fun dead(e: HttpDataSource.InvalidResponseCodeException) = e.responseCode in setOf(403, 404, 410)
        private fun another() { left = -1; runCatching { net.close() }; StreamResolver.invalidate(id) }

        private fun next() {
            // El primero, pequeño: al empezar y al saltar solo se lee un poco, y así la conexión vale para lo siguiente
            val n = if (at == spec.position && end - at > PIECE) PIECE / 8 else minOf(PIECE, end - at)
            net.open(spec.buildUpon().setUri(url).setPosition(at).setLength(n).build()); left = n
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left < 0 || length == 0) return net.read(buffer, offset, length)
            if (left == 0L) {
                if (at >= end) return C.RESULT_END_OF_INPUT
                net.close()
                try { next() } catch (e: HttpDataSource.InvalidResponseCodeException) {
                    // Con otra dirección del mismo audio se sigue; por la mitad de otro, no
                    if (!dead(e)) throw e
                    val had = all; another(); find(); if (all != had) throw e
                    next()
                }
            }
            val n = net.read(buffer, offset, minOf(length.toLong(), left).toInt())
            if (n == C.RESULT_END_OF_INPUT) throw java.io.EOFException("Se ha cortado en $at de $end")
            at += n; left -= n
            return n
        }

        override fun addTransferListener(transferListener: TransferListener) = net.addTransferListener(transferListener)
        override fun getUri(): Uri? = net.uri
        override fun getResponseHeaders(): Map<String, List<String>> = net.responseHeaders
        override fun close() = net.close()
    }

    /**
     * Cadena de lectura para el reproductor:
     *  1) Si la canción está descargada, suena directamente de su único archivo en Música/AgommMusic
     *     (no se copia a ninguna caché: un solo archivo, sin duplicados).
     *  2) Si no, la caché de las descargas antiguas, luego lo escuchado y, si no, internet.
     */
    fun playbackFactory(context: Context): DataSource.Factory {
        val app = context.applicationContext
        val cacheChain = cacheChainFactory(app)
        return DataSource.Factory { LocalFirstDataSource(app, cacheChain.createDataSource()) }
    }

    private fun cacheChainFactory(context: Context): CacheDataSource.Factory {
        val streamingLayer = CacheDataSource.Factory()
            .setCache(streaming(context))
            .setUpstreamDataSourceFactory(resolvingFactory(context))
            .setCacheKeyFactory(keyFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return CacheDataSource.Factory()
            .setCache(downloads(context))
            .setUpstreamDataSourceFactory(streamingLayer)
            .setCacheWriteDataSinkFactory(null)
            .setCacheKeyFactory(keyFactory)
    }

    /**
     * Elige al abrir: si hay archivo descargado para ese "yt:<id>", lee de él; si no, de la cadena
     * de cachés. Así una canción descargada tiene un único archivo y nunca se duplica en la caché.
     */
    private class LocalFirstDataSource(
        context: Context,
        private val cacheChain: DataSource
    ) : DataSource {
        private val app = context.applicationContext
        private val fileSource = DefaultDataSource.Factory(app).createDataSource()
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            cacheChain.addTransferListener(transferListener)
            fileSource.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val id = if (dataSpec.uri.scheme == PlaybackService.YT_SCHEME) dataSpec.uri.schemeSpecificPart else null
            val fileUri = id?.let { DownloadFiles.fileUri(app, it) }
            if (fileUri != null) {
                try {
                    active = fileSource
                    return fileSource.open(dataSpec.withUri(fileUri))
                } catch (e: Exception) {
                    // El archivo falló (borrado a mano, etc.): seguimos por la cadena normal.
                    runCatching { fileSource.close() }
                }
            }
            active = cacheChain
            return cacheChain.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            return (active ?: return -1).read(buffer, offset, length)
        }

        override fun getUri(): Uri? = active?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()
        override fun close() {
            try { active?.close() } finally { active = null }
        }
    }

    fun dataSpecFor(videoId: String): DataSpec =
        DataSpec.Builder().setUri("${PlaybackService.YT_SCHEME}:$videoId").setKey(videoId).build()

    // ------------------------------------------------------------------ Precarga de la siguiente canción

    /** Lo que se baja por adelantado: ~1 min de audio, suficiente para que empiece al instante. */
    private const val PRELOAD_BYTES = 1_200_000L
    private const val PIECE = 2L * 1024 * 1024
    private val preloadExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "audio-preload").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    @Volatile private var preloadWriter: CacheWriter? = null
    @Volatile private var preloadId: String? = null

    /**
     * Baja en segundo plano el principio de [videoId] a la caché de lo escuchado. Así, al pasar a
     * esa canción suena al momento aunque la cobertura sea mala (túneles, coche…).
     */
    fun preload(context: Context, videoId: String) {
        if (videoId == preloadId || com.example.mussicbrave.LocalMusic.isOne(videoId)) return
        val app = context.applicationContext
        preloadWriter?.cancel() // la que se estaba precargando ya no es la siguiente
        preloadId = videoId
        preloadExecutor.execute {
            try {
                // Ya descargada como archivo (suena al instante) o ya en caché: no hay nada que precargar
                if (DownloadFiles.has(app, videoId) || downloads(app).isCached(videoId, 0, PRELOAD_BYTES) || streaming(app).isCached(videoId, 0, PRELOAD_BYTES)) return@execute
                if (preloadId != videoId) return@execute // ya se pidió otra
                val source = CacheDataSource.Factory()
                    .setCache(streaming(app))
                    .setUpstreamDataSourceFactory(resolvingFactory(app))
                    .setCacheKeyFactory(keyFactory)
                    .createDataSource()
                val spec = DataSpec.Builder().setUri("${PlaybackService.YT_SCHEME}:$videoId").setKey(videoId)
                    .setLength(PRELOAD_BYTES).build()
                val writer = CacheWriter(source, spec, null, null)
                preloadWriter = writer
                writer.cache()
            } catch (e: Exception) {
                // Solo es una mejora: si falla, la canción se cargará normalmente al llegar
                if (preloadId == videoId) preloadId = null
            }
        }
    }

    /** Es casi seguro que [song] va a sonar: ir viendo ya de dónde sacarla. */
    fun ready(context: Context, song: com.example.mussicbrave.Song) {
        if (com.example.mussicbrave.LocalMusic.isOne(song.id) || DownloadFiles.has(context.applicationContext, song.id) || streaming(context).isCached(song.id, 0, PRELOAD_BYTES)) return
        StreamResolver.know(song); StreamResolver.prefetch(listOf(song.id))
    }

    fun cancelPreload() {
        preloadWriter?.cancel()
    }

    /** Espacio ocupado por la caché de lo escuchado, en bytes. */
    fun usedBytes(context: Context): Long = streaming(context).cacheSpace

    fun downloadedBytes(context: Context): Long = downloads(context).cacheSpace

    /** Borra la caché de lo escuchado (no toca las descargas). */
    fun clear(context: Context) {
        val cache = streaming(context)
        cache.keys.toList().forEach { cache.removeResource(it) }
        cloudDir?.listFiles()?.forEach { it.delete() }
        StreamResolver.moves?.edit()?.clear()?.apply()
    }
}

/**
 * Como el "menos usado recientemente" de Media3, pero con el tope cambiable en marcha:
 * cuando la caché pasa del tope, se borra lo que hace más tiempo que no se escucha.
 */
@OptIn(UnstableApi::class)
private class ResizableLruEvictor(@Volatile var maxBytes: Long) : androidx.media3.datasource.cache.CacheEvictor {
    private val spans = java.util.TreeSet<androidx.media3.datasource.cache.CacheSpan> { a, b ->
        val t = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
        if (t != 0) t else a.compareTo(b)
    }
    private var currentSize = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() {}
    override fun onStartFile(cache: androidx.media3.datasource.cache.Cache, key: String, position: Long, length: Long) {
        if (length != androidx.media3.common.C.LENGTH_UNSET.toLong()) evict(cache, length)
    }
    @Synchronized override fun onSpanAdded(cache: androidx.media3.datasource.cache.Cache, span: androidx.media3.datasource.cache.CacheSpan) {
        spans.add(span); currentSize += span.length; evict(cache, 0)
    }
    @Synchronized override fun onSpanRemoved(cache: androidx.media3.datasource.cache.Cache, span: androidx.media3.datasource.cache.CacheSpan) {
        spans.remove(span); currentSize -= span.length
    }
    override fun onSpanTouched(cache: androidx.media3.datasource.cache.Cache, oldSpan: androidx.media3.datasource.cache.CacheSpan, newSpan: androidx.media3.datasource.cache.CacheSpan) {
        onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan)
    }
    fun trim(cache: androidx.media3.datasource.cache.Cache) = evict(cache, 0)

    @Synchronized private fun evict(cache: androidx.media3.datasource.cache.Cache, requiredSpace: Long) {
        while (currentSize + requiredSpace > maxBytes && spans.isNotEmpty()) {
            runCatching { cache.removeSpan(spans.first()) }.onFailure { spans.pollFirst() }
        }
    }
}
