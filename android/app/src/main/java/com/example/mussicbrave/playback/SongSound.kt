package com.example.mussicbrave.playback

import android.content.Context
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadata
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ShortBuffer
import java.util.concurrent.Executors

/**
 * Lo que se aprende escuchando el audio de una canción de una sola pasada: por dónde va la voz, para
 * ajustar la letra. Va en un hilo de poca prioridad.
 * Con datos móviles espera a que la canción esté entera en el móvil: no gasta ni un mega de más.
 */
@OptIn(UnstableApi::class)
object SongSound {
    private const val CHUNK = 1024L * 1024
    private lateinit var app: Context
    internal val root: File get() = app.filesDir
    private val lock = Mutex()
    private var last: Pair<String, Array<FloatArray>>? = null
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE); r.run() }, "song-sound").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    fun init(context: Context) { app = context.applicationContext }

    /** La voz del audio [id]. */
    suspend fun voice(id: String): Array<FloatArray>? = lock.withLock { last?.takeIf { it.first == id }?.second ?: listen(id) }

    private suspend fun listen(id: String): Array<FloatArray>? {
        var track: VoiceTrack? = null
        val ok = decode(id) { rate, channels -> VoiceTrack(rate, channels).let { t -> track = t; { pcm, n -> t.add(pcm, n) } } }
        val heard = track?.takeIf { ok } ?: return null
        return heard.bands().also { last = id to it }
    }

    // ------------------------------------------------------------------ El audio

    /** Está entera en el móvil (descargada o ya escuchada). */
    private fun whole(id: String): Boolean = DownloadFiles.has(app, id) || listOf(AudioCache.downloads(app), AudioCache.streaming(app)).any { c ->
        val size = ContentMetadata.getContentLength(c.getContentMetadata(id))
        size > 0 && c.isCached(id, 0, size)
    }

    /** Se lee por la misma caché que el reproductor y a trozos, que es como YouTube lo da deprisa. */
    private fun bytes(id: String): ByteArray {
        val out = ByteArrayOutputStream(4 shl 20); val buffer = ByteArray(64 * 1024)
        while (true) {
            val source = AudioCache.playbackFactory(app).createDataSource()
            var got = 0L
            try {
                source.open(AudioCache.dataSpecFor(id).buildUpon().setPosition(out.size().toLong()).setLength(CHUNK).build())
                while (got < CHUNK) { val n = source.read(buffer, 0, minOf(buffer.size.toLong(), CHUNK - got).toInt()); if (n < 0) break; out.write(buffer, 0, n); got += n }
            } finally { source.close() }
            if (got < CHUNK) return out.toByteArray()
        }
    }

    /**
     * Pasa a sonido el audio [id]. [start] recibe las muestras por segundo y los canales, y devuelve
     * quien se queda con el sonido. false si no se ha podido.
     */
    internal suspend fun decode(id: String, start: (Int, Int) -> (ShortBuffer, Int) -> Unit): Boolean {
        val net = app.getSystemService(ConnectivityManager::class.java)
        while (net.isActiveNetworkMetered && !whole(id)) delay(4000)
        return withContext(worker) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                val data = bytes(id)
                extractor.setDataSource(object : MediaDataSource() {
                    override fun getSize() = data.size.toLong()
                    override fun readAt(at: Long, into: ByteArray, offset: Int, size: Int): Int {
                        if (at >= data.size) return -1
                        val n = minOf(size, data.size - at.toInt()); data.copyInto(into, offset, at.toInt(), at.toInt() + n); return n
                    }
                    override fun close() {}
                })
                val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
                extractor.selectTrack(index)
                val format = extractor.getTrackFormat(index)
                val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
                c.configure(format, null, null, 0); c.start()
                var sink: ((ShortBuffer, Int) -> Unit)? = null
                val info = MediaCodec.BufferInfo(); var fed = false
                while (true) {
                    ensureActive()
                    while (!fed) {
                        val i = c.dequeueInputBuffer(0); if (i < 0) break
                        val n = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                        else { c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                    }
                    val o = c.dequeueOutputBuffer(info, 5_000)
                    if (o < 0) continue
                    if (info.size > 0) {
                        val to = sink ?: c.outputFormat.let { start(it.getInteger(MediaFormat.KEY_SAMPLE_RATE), it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) }.also { sink = it }
                        val b = c.getOutputBuffer(o)!!; b.position(info.offset); b.limit(info.offset + info.size)
                        to(b.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer(), info.size / 2)
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                sink != null
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                android.util.Log.w("SongSound", "$id: $e")
                false
            } finally { runCatching { codec?.release() }; extractor.release() }
        }
    }
}
