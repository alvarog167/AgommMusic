package com.example.mussicbrave.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import com.example.mussicbrave.Stations

/** Las canciones, por la caché de siempre; los archivos del móvil, de donde están; las emisoras, directas de internet: no se acaban nunca y llenarían el móvil. */
@OptIn(UnstableApi::class)
class SongsAndRadio(context: Context, private val songs: DefaultMediaSourceFactory) : MediaSource.Factory {
    private val radio = DefaultMediaSourceFactory(context).setDataSourceFactory(
        DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(false).setConnectTimeoutMs(8_000).setReadTimeoutMs(10_000)
    ).setLoadErrorHandlingPolicy(NoSignal.Policy(context))

    private val files = DefaultMediaSourceFactory(context).setDataSourceFactory(androidx.media3.datasource.DefaultDataSource.Factory(context))

    override fun createMediaSource(item: MediaItem): MediaSource = (if (Stations.isOne(item.mediaId)) radio else if (com.example.mussicbrave.LocalMusic.isOne(item.mediaId)) files else songs).createMediaSource(item)
    override fun getSupportedTypes(): IntArray = songs.supportedTypes
    override fun setDrmSessionManagerProvider(p: DrmSessionManagerProvider): MediaSource.Factory = apply { songs.setDrmSessionManagerProvider(p) }
    override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy): MediaSource.Factory = apply { songs.setLoadErrorHandlingPolicy(p) }
}

/** Lo que solo pasa con la radio: qué canción dice que suena, y volver al directo después de una pausa. */
@OptIn(UnstableApi::class)
class RadioWatch(private val player: Player) : Player.Listener {
    private var pausedAt = 0L

    override fun onMediaItemTransition(item: MediaItem?, reason: Int) { pausedAt = 0; if (Stations.isOne(item?.mediaId)) { if (player.playWhenReady) Stations.started(item?.mediaId) } else Stations.stopped() }

    override fun onMetadata(metadata: Metadata) {
        val id = player.currentMediaItem?.mediaId?.takeIf(Stations::isOne) ?: return
        var title: String? = null; var artist: String? = null
        for (i in 0 until metadata.length()) when (val e = metadata.get(i)) {
            is IcyInfo -> title = e.title
            is TextInformationFrame -> if (e.id == "TIT2") title = e.values.firstOrNull() else if (e.id == "TPE1") artist = e.values.firstOrNull()
        }
        if (title == null && artist == null) return
        Stations.heard(id, listOfNotNull(artist?.ifBlank { null }, title).joinToString(" - "))
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        val id = player.currentMediaItem?.mediaId?.takeIf(Stations::isOne) ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (!playWhenReady) { pausedAt = now; return }
        Stations.started(id)
        // Tras un rato en pausa, lo guardado ya es viejo y la emisora ha colgado: se vuelve al directo
        if (pausedAt > 0 && now - pausedAt > 8_000) fresh()
        pausedAt = 0
    }

    fun fresh() { player.stop(); player.seekToDefaultPosition(); player.prepare() }

}
