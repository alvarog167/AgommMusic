package com.example.mussicbrave.playback

import android.content.Context
import com.example.mussicbrave.OldDownloads
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Podcasts

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
/** Quita solas las descargas que llevan meses sin sonar (ver [OldDownloads]). Apagado mientras no lo pidas en Ajustes. */
object CleanDownloads {
    private const val DAY = 24 * 60 * 60 * 1000L

    private fun prefs(c: Context) = c.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    /** 0: nunca. */
    fun months(c: Context): Int = prefs(c).getInt("clean_months", 0)
    fun change(c: Context, months: Int) = prefs(c).edit().putInt("clean_months", months).apply()

    /** Cuántas se quitaron la última vez que hubo alguna, y lo que ocupaban. */
    fun last(c: Context): Pair<Int, Long>? = prefs(c).run { getInt("clean_count", 0).takeIf { it > 0 }?.let { it to getLong("clean_bytes", 0) } }

    /** Las que se irían ahora mismo. */
    fun look(c: Context, months: Int): OldDownloads.Found {
        OfflineDownloads.init(c)
        val files = DownloadFiles.info(c); val inside = AudioCache.downloads(c); val kept = Podcasts.kept
        val heard = HashMap(PlaylistDatabaseHelper(c).lastHeard())
        Podcasts.heard.values.forEach { if (it.at > 0 || it.done) heard.merge(it.song.id, it.on, ::maxOf) }
        // Lo que suena y lo que viene detrás se queda
        val next = PlaybackStore(c).load()?.let { s -> s.queue.drop(s.index).take(50).mapTo(HashSet()) { it.id } }.orEmpty()
        val mine = OfflineDownloads.downloaded.value.values.filter { it.id !in OfflineDownloads.auto.value }
        // Los episodios no tienen archivo aparte: están en la copia de la app
        return OldDownloads.find(mine, months, heard, { files[it]?.saved ?: kept[it]?.on ?: 0 }, { files[it]?.bytes ?: inside.getCachedBytes(it, 0, Long.MAX_VALUE).coerceAtLeast(0) }, next)
    }

    fun clean(c: Context, old: OldDownloads.Found) {
        if (old.songs.isEmpty()) return
        OfflineDownloads.remove(old.songs)
        prefs(c).edit().putInt("clean_count", old.songs.size).putLong("clean_bytes", old.bytes).apply()
    }

    /** Una vez al día. */
    fun run(c: Context) {
        val months = months(c); val now = System.currentTimeMillis()
        if (months == 0 || now - prefs(c).getLong("clean_at", 0) in 0 until DAY) return
        clean(c, look(c, months))
        prefs(c).edit().putLong("clean_at", now).apply()
    }
}
