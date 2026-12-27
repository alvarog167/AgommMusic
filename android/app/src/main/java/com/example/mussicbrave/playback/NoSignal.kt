package com.example.mussicbrave.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.example.mussicbrave.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Sin cobertura la música espera en su sitio y sigue sola cuando vuelve. Antes cada canción que no se podía
 * cargar pasaba a la siguiente, y al salir de un túnel la cola se había ido entera.
 */
@OptIn(UnstableApi::class)
class NoSignal(private val context: Context, private val player: ExoPlayer, private val scope: CoroutineScope) : Player.Listener {
    private var watch: Job? = null

    init { player.addListener(this) }

    override fun onPlaybackStateChanged(playbackState: Int) = check()
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = check()

    private fun check() {
        val waiting = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
        if (!waiting) { watch?.cancel(); watch = null; notice.value = null; return }
        if (watch?.isActive == true) return
        watch = scope.launch {
            delay(PATIENCE_MS)
            if (online(context) || Casting.active) return@launch
            // Si más adelante hay algo guardado en el móvil, suena eso
            val next = nextSaved()
            if (next != C.INDEX_UNSET) {
                notice.value = tr("Sin conexión: suena lo que tienes descargado")
                player.seekToDefaultPosition(next)
            } else notice.value = tr("Sin conexión: la música seguirá sola en cuanto vuelva")
        }
    }

    private fun nextSaved(): Int {
        // La que suena está en el móvil: no es cosa de la cobertura
        if (player.currentMediaItem?.mediaId?.let(OfflineDownloads::isDownloaded) != false) return C.INDEX_UNSET
        val t = player.currentTimeline
        return generateSequence(player.currentMediaItemIndex) { t.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled) }
            .drop(1).takeWhile { it != C.INDEX_UNSET }.firstOrNull { OfflineDownloads.isDownloaded(player.getMediaItemAt(it).mediaId) } ?: C.INDEX_UNSET
    }

    /** Sin red se reintenta sin rendirse; con red mala, con más paciencia; y lo que YouTube no deja oír, como siempre. */
    class Policy(private val context: Context) : DefaultLoadErrorHandlingPolicy() {
        override fun getMinimumLoadableRetryCount(dataType: Int): Int = Int.MAX_VALUE
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val tries = loadErrorInfo.errorCount
            if (!online(context)) return 2_000
            val delay = super.getRetryDelayMsFor(loadErrorInfo)
            return if (tries > (if (isNetwork(loadErrorInfo.exception)) 8 else 3)) C.TIME_UNSET else delay
        }
    }

    companion object {
        private const val PATIENCE_MS = 5_000L

        /** Para avisar en pantalla; la app lo enseña una vez y lo borra. */
        val notice = MutableStateFlow<String?>(null)

        fun online(context: Context): Boolean = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrDefault(true)

        internal fun isNetwork(e: Throwable): Boolean = generateSequence(e) { it.cause.takeIf { c -> c !== it } }.take(8).any {
            it is java.net.UnknownHostException || it is java.net.SocketTimeoutException || it is java.net.ConnectException || it is java.net.NoRouteToHostException || it is java.net.SocketException
        }
    }
}
