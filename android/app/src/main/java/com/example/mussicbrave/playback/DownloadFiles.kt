package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.datasource.cache.CacheDataSource
import com.example.mussicbrave.Song
import org.json.JSONObject
import java.io.File
import java.io.OutputStream

/**
 * Copia de las descargas como archivos normales en Música/AgommMusic, con el nombre de la canción,
 * para verlas en el explorador o pasarlas. (La app sigue usando su propia copia para sonar.)
 */
@OptIn(UnstableApi::class)
object DownloadFiles {
    const val FOLDER = "AgommMusic"

    /** Copiando las que ya estaban descargadas: (hechas, total). */
    var exporting by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("download_files", Context.MODE_PRIVATE)

    @Synchronized
    private fun index(c: Context) = runCatching { JSONObject(prefs(c).getString("files", "{}")!!) }.getOrDefault(JSONObject())

    @Synchronized
    private fun put(c: Context, id: String, uri: String?) {
        val o = index(c)
        if (uri == null) o.remove(id) else o.put(id, uri)
        prefs(c).edit().putString("files", o.toString()).apply()
    }

    fun has(c: Context, id: String) = index(c).has(id)

    /** URI del archivo descargado (el único que hay), o null si no está. El reproductor suena de aquí. */
    fun fileUri(c: Context, id: String): Uri? =
        index(c).optString(id).ifBlank { null }?.let { runCatching { Uri.parse(it) }.getOrNull() }

    /** "Artista - Título" sin caracteres raros. */
    fun fileName(s: Song): String {
        val raw = if (s.artist.isBlank() || s.artist == "Desconocido") s.title else s.artist + " - " + s.title
        return raw.map { if (it in "\\/:*?\"<>|%" || it.isISOControl()) ' ' else it }.joinToString("")
            .replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ').take(120).trim().ifBlank { tr("Canción ") + s.id }
    }

    /** Crea el archivo de una canción ya descargada. Devuelve true si está. */
    fun export(c: Context, song: Song): Boolean {
        if (has(c, song.id)) return true
        // Solo se lee de lo descargado: nunca de internet
        val source = CacheDataSource.Factory().setCache(AudioCache.downloads(c)).setCacheKeyFactory(AudioCache.keyFactory)
            .setUpstreamDataSourceFactory(PlaceholderDataSource.FACTORY).createDataSource()
        return try {
            source.open(DataSpec.Builder().setUri(AudioCache.dataSpecFor(song.id).uri).setKey(song.id).build())
            val buf = ByteArray(64 * 1024)
            var n = 0
            while (n < 12) { val r = source.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            if (n < 12) return false
            val webm = buf[0] == 0x1A.toByte() && buf[1] == 0x45.toByte()
            val tmp = File(c.cacheDir, "export_" + song.id)
            val ogg = File(c.cacheDir, "export_" + song.id + ".ogg")
            val uri = try {
                tmp.outputStream().use { out ->
                    var r = n
                    while (r >= 0) { out.write(buf, 0, r); r = source.read(buf, 0, buf.size) }
                }
                // YouTube da Opus dentro de .webm, que Android no admite en Música: se cambia el envoltorio a .ogg (mismo audio)
                if (webm && Build.VERSION.SDK_INT >= 29) {
                    toOgg(tmp, ogg)
                    write(c, song, fileName(song) + ".ogg", "audio/ogg") { out -> ogg.inputStream().use { it.copyTo(out) } }
                } else write(c, song, fileName(song) + if (webm) ".webm" else ".m4a", if (webm) "audio/webm" else "audio/mp4") { out -> tmp.inputStream().use { it.copyTo(out) } }
            } finally {
                tmp.delete()
                ogg.delete()
            } ?: return false
            put(c, song.id, uri)
            true
        } catch (e: Exception) {
            android.util.Log.w("DownloadFiles", "No se pudo crear el archivo: $e")
            false
        } finally {
            runCatching { source.close() }
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun toOgg(from: File, to: File) {
        val ex = android.media.MediaExtractor()
        var muxer: android.media.MediaMuxer? = null
        try {
            ex.setDataSource(from.path)
            val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            ex.selectTrack(track)
            muxer = android.media.MediaMuxer(to.path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
            val out = muxer.addTrack(ex.getTrackFormat(track))
            muxer.start()
            val b = java.nio.ByteBuffer.allocate(256 * 1024)
            val info = android.media.MediaCodec.BufferInfo()
            while (true) {
                val size = ex.readSampleData(b, 0)
                if (size < 0) break
                info.set(0, size, ex.sampleTime, android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(out, b, info)
                ex.advance()
            }
            muxer.stop()
        } finally {
            runCatching { muxer?.release() }
            ex.release()
        }
    }

    private fun write(c: Context, song: Song, name: String, mime: String, body: (OutputStream) -> Unit): String? {
        if (Build.VERSION.SDK_INT >= 29) {
            val r = c.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.TITLE, song.title)
                put(MediaStore.Audio.Media.ARTIST, song.artist)
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = r.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: return null
            try {
                (r.openOutputStream(uri) ?: throw java.io.IOException("sin salida")).use(body)
                r.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                return uri.toString()
            } catch (e: Exception) {
                runCatching { r.delete(uri, null, null) }
                throw e
            }
        }
        // Android 9 y anteriores: en la carpeta de la app (no hace falta permiso)
        val dir = File(c.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: return null, FOLDER).apply { mkdirs() }
        val f = File(dir, name).let { if (it.exists()) File(dir, song.id + " " + name) else it }
        f.outputStream().use(body)
        MediaScannerConnection.scanFile(c, arrayOf(f.path), arrayOf(mime), null)
        return Uri.fromFile(f).toString()
    }

    /** Al quitar la descarga se quita también su archivo. */
    fun remove(c: Context, id: String) {
        val uri = index(c).optString("" + id).ifBlank { return }
        runCatching {
            val u = Uri.parse(uri)
            if (u.scheme == "file") File(u.path!!).delete() else c.contentResolver.delete(u, null, null)
        }
        put(c, id, null)
    }

    /**
     * Si la descarga tiene dos audios mezclados (ver OfflineDownloads.mend). null: puede ser, por lo que ocupa.
     * El M4A de YouTube va en trozos numerados: en un .webm no puede haber ninguno, y en un .m4a van seguidos.
     */
    fun isCut(c: Context, s: Song): Boolean? = runCatching {
        val file = fileUri(c, s.id)
        val stream = if (file != null) c.contentResolver.openInputStream(file) else {
            if (AudioCache.downloads(c).getCachedBytes(s.id, 0, Long.MAX_VALUE) <= 0) return false
            androidx.media3.datasource.DataSourceInputStream(CacheDataSource.Factory().setCache(AudioCache.downloads(c)).setCacheKeyFactory(AudioCache.keyFactory)
                .setUpstreamDataSourceFactory(PlaceholderDataSource.FACTORY).createDataSource(), DataSpec.Builder().setUri(AudioCache.dataSpecFor(s.id).uri).setKey(s.id).build())
        }
        val size = if (file != null) c.contentResolver.openFileDescriptor(file, "r")?.use { it.statSize } ?: -1 else -1
        if (stream == null) false else stream.buffered(1 shl 16).use { cut(it, size) }
    }.getOrDefault(false)

    /** [bytes]: lo que ocupa, si ya se sabe. */
    internal fun cut(input: java.io.InputStream, bytes: Long = -1): Boolean? {
        val name = intArrayOf(0, 0, 0, 16, 'm'.code, 'f'.code, 'h'.code, 'd'.code) // así empieza el número de cada trozo
        var size = 0L; var first = 0; var at = 0; var last = -1
        while (true) {
            val b = input.read(); if (b < 0) break
            if (size < 4) first = (first shl 8) or b
            size++
            if (first == 0x4F676753 && size >= 4) { // .ogg («OggS»): ya convertido, solo queda lo que se podía leer
                if (bytes > 0) size = bytes else { val buf = ByteArray(1 shl 16); while (true) { val n = input.read(buf); if (n < 0) break; size += n } }
                return if (size in 900_000L..1_300_000L) null else false
            }
            at = if (b == name[at]) at + 1 else if (b != 0) 0 else if (at == 3) 3 else 1
            if (at == name.size) {
                at = 0; if (first == 0x1A45DFA3) return true
                var n = 0; repeat(8) { n = (n shl 8) or input.read(); size++ } // versión y número de trozo
                if (last >= 0 && n != last + 1) return true
                last = n
            }
        }
        return false
    }

    /** Lo que dura el archivo de una descarga, en segundos. */
    fun seconds(c: Context, id: String): Int = android.media.MediaExtractor().run {
        try { setDataSource(c, fileUri(c, id)!!, null); (getTrackFormat(0).getLong(android.media.MediaFormat.KEY_DURATION) / 1_000_000).toInt() } finally { release() }
    }

    /** Lo que ocupa el archivo de una descarga y cuándo se guardó. */
    class Info(val bytes: Long, val saved: Long)

    /** Los de todas las descargas, de una vez. */
    fun info(c: Context): Map<String, Info> {
        val byId = HashMap<Long, Info>()
        if (Build.VERSION.SDK_INT >= 29) runCatching {
            val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_ADDED)
            c.contentResolver.query(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), columns, null, null, null)?.use { q ->
                while (q.moveToNext()) byId[q.getLong(0)] = Info(q.getLong(1), q.getLong(2) * 1000)
            }
        }
        val o = index(c); val all = HashMap<String, Info>()
        for (id in o.keys()) {
            val u = runCatching { Uri.parse(o.getString(id)) }.getOrNull() ?: continue
            (if (u.scheme == "file") File(u.path.orEmpty()).takeIf { it.exists() }?.let { Info(it.length(), it.lastModified()) } else runCatching { byId[android.content.ContentUris.parseId(u)] }.getOrNull())?.let { all[id] = it }
        }
        return all
    }

    /** Canciones descargadas que aún no tienen archivo. */
    fun missing(c: Context): List<Song> { val o = index(c); return OfflineDownloads.downloaded.value.values.filter { !o.has(it.id) && it.id !in OfflineDownloads.auto.value } }

    fun exportAll(c: Context): Int {
        val list = missing(c)
        var ok = 0
        try {
            list.forEachIndexed { i, s -> exporting = i to list.size; if (export(c, s)) ok++ }
        } finally {
            exporting = null
        }
        return ok
    }

    /** Abre Música/AgommMusic en el explorador de archivos (el de Samsung o el de Android). */
    fun openFolder(c: Context): Boolean {
        val path = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).path + "/" + FOLDER
        val intents = listOf(
            Intent("samsung.myfiles.intent.action.LAUNCH_MY_FILES").setPackage("com.sec.android.app.myfiles")
                .putExtra("samsung.myfiles.intent.extra.START_PATH", path),
            Intent(Intent.ACTION_VIEW).setDataAndType(
                DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:" + Environment.DIRECTORY_MUSIC + "/" + FOLDER),
                DocumentsContract.Document.MIME_TYPE_DIR
            ).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        for (i in intents) {
            if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }.isSuccess) return true
        }
        return false
    }
}
