package com.example.mussicbrave.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Jam
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Song

/**
 * Lo que sonaba antes de poner otra cosa, para volver a ello por donde iba: tocar una canción sin querer ya no
 * se lleva por delante la lista que estabas oyendo. Todo en el hilo principal.
 */
@OptIn(UnstableApi::class)
object LastQueue {
    class Was(val songs: List<Song>, val index: Int, val ms: Long, val source: String, val shuffle: Boolean) {
        val song get() = songs[index]
        /** Cómo se llama: la lista o, si no se sabe, la canción. */
        val name get() = source.ifBlank { song.title }
    }

    var was by mutableStateOf<Was?>(null)
        private set
    /** Cuándo se puso lo que suena. */
    var since = 0L
        private set

    /** Se va a poner [coming] en lugar de lo que suena, que venía de [source]. */
    fun leaving(coming: List<Song>, source: String) {
        val p = PlaybackService.live ?: return
        val now = SystemClock.elapsedRealtime()
        // Yendo de una canción a otra en poco rato, lo que se quiere recuperar sigue siendo lo primero
        val brief = was != null && now - since < 60_000
        since = now
        val all = CarQueue.all()
        if (brief || Jam.active || all.isEmpty()) return
        // Una canción suelta recién puesta no cuenta, aunque la app ya le haya puesto parecidas detrás
        if (p.currentMediaItemIndex == 0 && p.currentPosition < 30_000 && all.drop(1).all { it.id in PlaybackService.autoAdded }) return
        if (all.size == coming.size && all.map { it.id } == coming.map { it.id }) return
        was = Was(all, p.currentMediaItemIndex.coerceIn(all.indices), p.currentPosition, source, p.shuffleModeEnabled)
    }

    /** Vuelve a lo de antes, y lo que suena ahora pasa a ser lo de antes. Devuelve lo que se ha puesto. */
    fun back(source: String): Was? {
        val p = PlaybackService.live ?: return null
        val w = was ?: return null
        was = null; since = 0
        leaving(w.songs, source); since = 0
        p.shuffleModeEnabled = w.shuffle
        p.setMediaItems(w.songs.map { it.toMediaItem() }, w.index, if (com.example.mussicbrave.Stations.isOne(w.song.id)) androidx.media3.common.C.TIME_UNSET else if (Podcasts.isEpisode(w.song.id)) Podcasts.resumeAt(w.song.id) else w.ms)
        p.prepare(); p.play()
        return w
    }
}
