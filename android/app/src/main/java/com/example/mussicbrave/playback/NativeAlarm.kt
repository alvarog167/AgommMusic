package com.example.mussicbrave.playback

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Usar una canción en la alarma NATIVA del móvil (la app Reloj de Samsung, Google, Xiaomi…).
 *
 * El reloj del sistema no deja elegir otra app como origen, pero sí cualquier sonido guardado en
 * el móvil. Así que guardamos la canción como sonido de alarma (carpeta Alarms/AgommMusic) y
 * abrimos el Reloj para crear la alarma con ella ya elegida. Aparece también en la lista de
 * sonidos del Reloj para usarla en cualquier otra alarma.
 */
@OptIn(UnstableApi::class)
object NativeAlarm {

    private const val FOLDER = "Alarms/AgommMusic/"

    /** Guarda la canción como tono de alarma. Devuelve su URI (o null si no se pudo). */
    suspend fun exportAsAlarmSound(context: Context, song: Song, onProgress: (Float) -> Unit = {}): Uri? =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
            val resolver = context.contentResolver
            val name = (song.title + " - " + song.artist).replace(Regex("""[\\/:*?"<>|]"""), "").take(80) + ".m4a"
            existing(context, name)?.let { return@withContext it }

            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.TITLE, song.title)
                put(MediaStore.Audio.Media.ARTIST, song.artist)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, FOLDER)
                put(MediaStore.Audio.Media.IS_ALARM, 1)
                put(MediaStore.Audio.Media.IS_MUSIC, 0)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
            try {
                // Mismo camino que la reproducción: descargas → caché → YouTube (sin anuncios)
                val source = AudioCache.playbackFactory(context).createDataSource()
                val length = source.open(AudioCache.dataSpecFor(song.id))
                resolver.openOutputStream(uri, "w")!!.use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer, 0, buffer.size)
                        if (read == C.RESULT_END_OF_INPUT) break
                        out.write(buffer, 0, read)
                        total += read
                        if (length > 0) onProgress(total.toFloat() / length)
                    }
                }
                source.close()
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                uri
            } catch (e: Exception) {
                android.util.Log.w("NativeAlarm", "No se pudo guardar el sonido", e)
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        }

    private fun existing(context: Context, name: String): Uri? = runCatching {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Audio.Media._ID),
            MediaStore.Audio.Media.DISPLAY_NAME + "=? AND " + MediaStore.Audio.Media.RELATIVE_PATH + "=?",
            arrayOf(name, FOLDER), null
        )?.use { c ->
            if (c.moveToFirst()) android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0)) else null
        }
    }.getOrNull()

    /**
     * Abre el Reloj del móvil para crear una alarma con ese sonido (tú eliges la hora allí).
     * Devuelve false si el móvil no tiene app de reloj compatible.
     */
    fun openClockWithSound(context: Context, sound: Uri, label: String): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_RINGTONE, sound.toString())
            .putExtra(AlarmClock.EXTRA_MESSAGE, label.take(40))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent); true }.getOrElse {
            runCatching {
                context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }.getOrDefault(false)
        }
    }
}
