package com.example.mussicbrave.playback

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import com.example.mussicbrave.Best
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Un trozo de una canción como tono de llamada: el que se elija en Practicar o, si no, su estribillo. Se guarda en
 * Ringtones/AgommMusic con su sonido tal cual, así que también se puede elegir para un contacto en los ajustes del móvil.
 */
object Ringtone {
    /** Antes de Android 10 no se puede guardar sin pedir acceso a todos los archivos. */
    val possible get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** Más corto que esto no llega ni a reconocerse. */
    const val SHORTEST = 4_000L

    /** Lo prepara y lo guarda. [part]: el trozo elegido, en milisegundos; null, el estribillo. Si no se puede, null. */
    suspend fun build(context: Context, song: Song, part: LongRange?): Uri? = withContext(Dispatchers.IO) {
        if (!possible) return@withContext null
        val tmp = File(context.cacheDir, "ringtone").apply { deleteRecursively(); mkdirs() }
        try {
            val whole = File(tmp, "s.m4a")
            if (!NativeAlarmMix.downloadTo(context, song, whole)) return@withContext null
            // Sin elegir, lo mismo que suena en «Solo estribillos»
            val r = part ?: Best.fit(
                Best.spot(withTimeoutOrNull(6_000) { runCatching { LyricsRepository.timed(song) }.getOrNull() }.orEmpty().map { it.timeMs to it.text }),
                NativeAlarmMix.durationUs(whole) / 1000
            ).let { it.from..it.to }
            val out = File(tmp, "out")
            val made = NativeAlarmMix.remux(listOf(whole), out, r.first * 1000, r.last * 1000) ?: return@withContext null
            val name = (song.title + " - " + song.artist).replace(Regex("""[\\/:*?"<>|]"""), "").take(80)
            NativeAlarmMix.save(context, name + made.ext, song.title, out, made.mime, tone = true)
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** Lo pone de tono del móvil. false: falta el permiso. */
    fun use(context: Context, uri: Uri): Boolean = NativeAlarmMix.canSetDefault(context) &&
        runCatching { RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri); true }.getOrDefault(false)

    private fun prefs(c: Context) = c.getSharedPreferences("ringtone", Context.MODE_PRIVATE)

    /** Espera al permiso: al volver a la app se pone solo. */
    fun wait(c: Context, uri: Uri?) = prefs(c).edit().putString("uri", uri?.toString()).apply()

    /** Al volver a la app. true: había uno esperando y ya está puesto. */
    fun back(c: Context): Boolean {
        val uri = prefs(c).getString("uri", null)?.let(Uri::parse) ?: return false
        if (!use(c, uri)) return false
        wait(c, null)
        return true
    }
}
