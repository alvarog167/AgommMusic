package com.example.mussicbrave.playback

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * Tu playlist en el Reloj de Samsung (o cualquier reloj): el reloj no deja elegir apps, pero sí
 * cualquier sonido. Así que juntamos ~30 min de la playlist en UN archivo de sonido de alarma
 * ("AgommMusic · Nombre") que se elige en el reloj como cualquier melodía.
 *
 * Cada noche (con Wi-Fi) se rehace con otras canciones de la playlist, con el mismo nombre y en el
 * mismo sitio: el reloj sigue apuntando a él y cada mañana suena distinto, como una playlist.
 *
 * Las canciones no se recodifican: se copia su audio (AAC) tal cual a un MP4 normal, así no se
 * pierde calidad y tarda poco.
 */
@OptIn(UnstableApi::class)
object NativeAlarmMix {

    private const val FOLDER = "Alarms/AgommMusic/"
    private const val PREFS = "native_alarm_mix"
    private const val TARGET_MINUTES = 30
    private const val MAX_SONGS = 12
    private const val JOB_ID = 7301

    /** Qué playlist alimenta el sonido diario: "liked" o "playlist:<id>". */
    data class Source(val key: String, val title: String)

    /** Nombre base (sin extensión): la extensión depende del formato del audio (.m4a u .ogg). */
    fun baseName(title: String) = ("AgommMusic · " + title).replace(Regex("""[\\/:*?"<>|]"""), "").take(60)

    /** Resultado de juntar: extensión y tipo del archivo final. */
    internal data class Mixed(val ext: String, val mime: String)

    /** Canciones actuales de la fuente (leídas de la biblioteca, siempre al día). */
    fun songsOf(context: Context, source: Source): List<Song> {
        val db = PlaylistDatabaseHelper(context)
        return when {
            source.key == "liked" -> db.getLikedSongs()
            source.key.startsWith("playlist:") -> source.key.removePrefix("playlist:").toLongOrNull()?.let { db.getSongsForPlaylist(it) }.orEmpty()
            else -> emptyList()
        }
    }

    /**
     * Crea (o rehace) el sonido de alarma con canciones al azar de la fuente. Devuelve su URI.
     * [onProgress] recibe (hechas, total).
     */
    suspend fun build(context: Context, source: Source, onProgress: (Int, Int) -> Unit = { _, _ -> }): Uri? =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
            val songs = songsOf(context, source).shuffled()
            if (songs.isEmpty()) return@withContext null
            val tmp = File(context.cacheDir, "alarm_mix").apply { deleteRecursively(); mkdirs() }
            try {
                // 1) Bajamos canciones hasta llegar a ~30 minutos
                val files = mutableListOf<File>()
                var totalUs = 0L
                val target = TARGET_MINUTES * 60_000_000L
                val planned = songs.take(MAX_SONGS)
                for ((i, song) in planned.withIndex()) {
                    if (totalUs >= target) break
                    onProgress(i, planned.size)
                    val f = File(tmp, "$i.m4a")
                    if (downloadTo(context, song, f)) {
                        files += f
                        totalUs += durationUs(f)
                    }
                }
                onProgress(planned.size, planned.size)
                if (files.isEmpty()) return@withContext null
                // 2) Las juntamos en un solo archivo
                val mix = File(tmp, "mix")
                val mixed = remux(files, mix) ?: return@withContext null
                // 3) Lo guardamos como sonido de alarma (sustituyendo el anterior si existe)
                val uri = saveAsAlarm(context, baseName(source.title) + mixed.ext, "AgommMusic · " + source.title, mix, mixed.mime)
                if (uri != null) remember(context, source)
                uri
            } catch (e: Exception) {
                Log.w("NativeAlarmMix", "No se pudo crear el sonido", e)
                null
            } finally {
                tmp.deleteRecursively()
            }
        }

    /** Una sola canción (para "Despertarme con esta canción"), también como MP4 normal. */
    suspend fun buildSingle(context: Context, song: Song): Uri? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
        val tmp = File(context.cacheDir, "alarm_single").apply { deleteRecursively(); mkdirs() }
        try {
            val f = File(tmp, "s.m4a")
            if (!downloadTo(context, song, f)) return@withContext null
            val out = File(tmp, "out")
            val mixed = remux(listOf(f), out) ?: return@withContext null
            val name = (song.title + " - " + song.artist).replace(Regex("""[\\/:*?"<>|]"""), "").take(80) + mixed.ext
            saveAsAlarm(context, name, song.title, out, mixed.mime)
        } finally {
            tmp.deleteRecursively()
        }
    }

    /**
     * Mismo camino que la reproducción (descargas → caché → YouTube, sin anuncios), pero por trozos
     * de 1 MB: YouTube frena a velocidad de reproducción las peticiones del archivo entero.
     */
    internal fun downloadTo(context: Context, song: Song, file: File): Boolean = try {
        val chunk = 1024L * 1024
        var position = 0L
        file.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val source = AudioCache.playbackFactory(context).createDataSource()
                val spec = AudioCache.dataSpecFor(song.id).buildUpon().setPosition(position).setLength(chunk).build()
                var got = 0L
                try {
                    source.open(spec)
                    while (true) {
                        val read = source.read(buffer, 0, buffer.size)
                        if (read == C.RESULT_END_OF_INPUT) break
                        out.write(buffer, 0, read)
                        got += read
                    }
                } catch (e: java.io.IOException) {
                    // Pedir más allá del final da error de rango: es que ya hemos terminado
                    if (got == 0L && position > 0) break else throw e
                } finally {
                    runCatching { source.close() }
                }
                position += got
                if (got < chunk) break
            }
        }
        Log.d("NativeAlarmMix", "Bajada " + song.title + ": " + (file.length() / 1024) + " KB")
        file.length() > 50_000
    } catch (e: Exception) {
        Log.w("NativeAlarmMix", "Descarga fallida: " + song.title, e)
        false
    }

    internal fun durationUs(file: File): Long = runCatching {
        val ex = MediaExtractor()
        ex.setDataSource(file.path)
        val d = (0 until ex.trackCount).map { ex.getTrackFormat(it) }
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }?.getLong(MediaFormat.KEY_DURATION) ?: 0L
        ex.release()
        d
    }.getOrDefault(0L)

    /** Copia el audio de varias canciones, una tras otra, a un único MP4 (sin recodificar). De cada una, solo de [fromUs] a [toUs]. */
    internal fun remux(files: List<File>, out: File, fromUs: Long = 0, toUs: Long = Long.MAX_VALUE): Mixed? {
        var muxer: MediaMuxer? = null
        try {
            // El códec de la primera canción decide el contenedor: AAC → .m4a, Opus → .ogg (como los tonos de Android)
            val firstMime = files.firstNotNullOfOrNull { f ->
                runCatching {
                    val e = MediaExtractor(); e.setDataSource(f.path)
                    val m = (0 until e.trackCount).map { e.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() }.firstOrNull { it.startsWith("audio/") }
                    e.release(); m
                }.getOrNull()
            } ?: return null
            val (format, result) = when {
                firstMime == MediaFormat.MIMETYPE_AUDIO_AAC -> MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4 to Mixed(".m4a", "audio/mp4")
                firstMime == MediaFormat.MIMETYPE_AUDIO_OPUS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG to Mixed(".ogg", "audio/ogg")
                else -> MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM to Mixed(".webm", "audio/webm")
            }
            muxer = MediaMuxer(out.path, format)
            var track = -1
            var refRate = 0
            var refChannels = 0
            var offsetUs = 0L
            val buffer = ByteBuffer.allocate(1 shl 20)
            val info = MediaCodec.BufferInfo()
            for (file in files) {
                val ex = MediaExtractor()
                try {
                    ex.setDataSource(file.path)
                    Log.d("NativeAlarmMix", "remux " + file.name + ": pistas=" + ex.trackCount + " " +
                        (0 until ex.trackCount).joinToString { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty() })
                    val idx = (0 until ex.trackCount).firstOrNull {
                        ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == firstMime
                    } ?: continue
                    val fmt = ex.getTrackFormat(idx)
                    val rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (track == -1) {
                        track = muxer.addTrack(fmt)
                        muxer.start()
                        refRate = rate
                        refChannels = channels
                    } else if (rate != refRate || channels != refChannels) {
                        continue // formato distinto: no se puede pegar sin recodificar
                    }
                    ex.selectTrack(idx)
                    if (fromUs > 0) {
                        ex.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                        while (ex.sampleTime in 0 until fromUs) if (!ex.advance()) break
                    }
                    val startUs = if (fromUs > 0) ex.sampleTime.coerceAtLeast(0) else 0L
                    var lastUs = 0L
                    while (true) {
                        val size = ex.readSampleData(buffer, 0)
                        if (size < 0 || ex.sampleTime > toUs) break
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = offsetUs + ex.sampleTime - startUs
                        info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                        muxer.writeSampleData(track, buffer, info)
                        lastUs = ex.sampleTime - startUs
                        ex.advance()
                    }
                    // Siguiente canción justo detrás (una trama ≈ 20 ms)
                    offsetUs += lastUs + 20_000L
                } finally {
                    ex.release()
                }
            }
            if (track == -1) return null
            muxer.stop()
            return result.takeIf { out.length() > 50_000 }
        } catch (e: Exception) {
            Log.w("NativeAlarmMix", "No se pudieron juntar las canciones", e)
            return null
        } finally {
            runCatching { muxer?.release() }
        }
    }

    /** Guarda el archivo en Alarms/AgommMusic como sonido de alarma; si ya existía, lo sustituye (misma URI). */
    private fun saveAsAlarm(context: Context, name: String, title: String, file: File, mime: String): Uri? = save(context, name, title, file, mime, tone = false)

    /** [tone]: de llamada, en Ringtones/AgommMusic, en vez de alarma. */
    internal fun save(context: Context, name: String, title: String, file: File, mime: String, tone: Boolean): Uri? {
        val folder = if (tone) "Ringtones/AgommMusic/" else FOLDER
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val existing = runCatching {
            resolver.query(
                collection, arrayOf(MediaStore.Audio.Media._ID),
                MediaStore.Audio.Media.DISPLAY_NAME + "=? AND " + MediaStore.Audio.Media.RELATIVE_PATH + "=?",
                arrayOf(name, folder), null
            )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(collection, c.getLong(0)) else null }
        }.getOrNull()
        val uri = existing ?: resolver.insert(collection, ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.ARTIST, "AgommMusic")
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
            put(if (tone) MediaStore.Audio.Media.IS_RINGTONE else MediaStore.Audio.Media.IS_ALARM, 1)
            put(MediaStore.Audio.Media.IS_MUSIC, 0)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }) ?: return null
        return try {
            resolver.openOutputStream(uri, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
                put(MediaStore.Audio.Media.TITLE, title)
            }, null, null)
            uri
        } catch (e: Exception) {
            Log.w("NativeAlarmMix", "No se pudo guardar", e)
            if (existing == null) runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    // ------------------------------------------------------------------ Sonido predeterminado del móvil

    /** ¿Tenemos permiso para cambiar el sonido de alarma del sistema? */
    fun canSetDefault(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || android.provider.Settings.System.canWrite(context)

    /**
     * Lo pone como sonido de alarma predeterminado del móvil: las alarmas nuevas del Reloj (y las que
     * usan "predeterminado") sonarán con tu música sin elegir nada.
     */
    fun makeDefault(context: Context, uri: Uri): Boolean = canSetDefault(context) && runCatching {
        android.media.RingtoneManager.setActualDefaultRingtoneUri(context, android.media.RingtoneManager.TYPE_ALARM, uri)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("default_uri", uri.toString()).apply()
        true
    }.getOrDefault(false)

    /** Pendiente de ponerse como predeterminado en cuanto el usuario dé el permiso. */
    fun setPendingDefault(context: Context, uri: Uri?, title: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("pending_uri", uri?.toString()).putString("pending_title", title).apply()
    }

    fun pendingDefault(context: Context): Pair<Uri, String>? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val u = p.getString("pending_uri", null) ?: return null
        return Uri.parse(u) to p.getString("pending_title", "").orEmpty()
    }

    // ------------------------------------------------------------------ Renovación diaria

    private fun remember(context: Context, source: Source) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val keys = p.getStringSet("keys", emptySet())!!.toMutableSet().apply { add(source.key) }
        p.edit().putStringSet("keys", keys).putString("title_" + source.key, source.title).apply()
        scheduleDaily(context)
    }

    fun sources(context: Context): List<Source> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getStringSet("keys", emptySet())!!.map { Source(it, p.getString("title_$it", "Playlist")!!) }
    }

    fun forget(context: Context, key: String) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putStringSet("keys", p.getStringSet("keys", emptySet())!! - key).apply()
    }

    /** Una vez al día, con Wi-Fi y batería suficiente, se rehacen los sonidos (otras canciones). */
    fun scheduleDaily(context: Context) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, NativeAlarmMixJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .apply { if (android.os.Build.VERSION.SDK_INT >= 26) setRequiresBatteryNotLow(true) }
                .setPersisted(true)
                .setPeriodic(TimeUnit.HOURS.toMillis(24), TimeUnit.HOURS.toMillis(6))
                .build()
        )
    }
}

/** Trabajo diario: rehace cada sonido "AgommMusic · …" con otras canciones de su playlist. */
class NativeAlarmMixJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        val sources = NativeAlarmMix.sources(this)
        if (sources.isEmpty()) return false
        scope.launch {
            sources.forEach { runCatching { NativeAlarmMix.build(this@NativeAlarmMixJob, it) } }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
