package com.example.mussicbrave.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.LyricsSound
import com.example.mussicbrave.Podcasts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Sigue la letra de lo que suena para enseñarla fuera de la app. [step] recibe lo que suena y su letra con tiempos (null: no tiene, o aún
 * se está buscando) y dice en cuántos milisegundos de canción cambia algo. Entre medias no hace nada.
 */
internal suspend fun followLyrics(player: Player, step: (MediaItem?, Lyrics?) -> Long?): Unit = coroutineScope {
    val changes = PlayerChanges(player); val now = MutableStateFlow<String?>(null)
    var found: Pair<String, Lyrics?>? = null
    val search = launch {
        now.collectLatest { id ->
            if (id == null || found?.first == id) return@collectLatest
            val song = player.currentMediaItem?.toSong() ?: return@collectLatest
            var wait = 0; while (player.duration <= 0 && wait++ < 40) delay(100)
            val l = if (Podcasts.isEpisode(id)) null else runCatching { LyricsRepository.lyricsFor(song, player.duration.coerceAtLeast(0) / 1000f) }.getOrNull()?.takeIf { it.isSynced }
            found = id to l?.let { if (LyricsSound.on) LyricsSound.add(it) else it }; changes.again()
        }
    }
    try {
        while (true) {
            val item = player.currentMediaItem
            now.value = item?.mediaId
            changes.await(step(item, found?.takeIf { it.first == item?.mediaId }?.second)?.plus(10))
        }
    } finally { changes.release(); search.cancel() }
}

/** Si la pantalla está encendida, mientras dure [scope]. */
internal fun screenOn(context: Context, scope: CoroutineScope): StateFlow<Boolean> {
    val lit = MutableStateFlow(context.getSystemService(PowerManager::class.java).isInteractive)
    val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { lit.value = i.action == Intent.ACTION_SCREEN_ON } }
    context.registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
    scope.launch { try { kotlinx.coroutines.awaitCancellation() } finally { runCatching { context.unregisterReceiver(screen) } } }
    return lit
}

/**
 * «Letra en la notificación»: el verso que suena, donde pone el artista. También lo ven el reloj y los aparatos Bluetooth con pantalla.
 * En Android Auto no: quien conduce no debe ir leyendo. Con la pantalla apagada y sin Bluetooth no lo ve nadie, y no se mira.
 */
internal fun lyricsOutside(player: Player, scope: CoroutineScope, wanted: StateFlow<Boolean>, lit: StateFlow<Boolean>, auto: () -> Boolean, show: (String?) -> Unit) = scope.launch {
    combine(wanted, lit, AppEqualizer.output) { w, l, o -> w && (l || o.key.startsWith("bt:")) }.distinctUntilChanged().collectLatest { on ->
        if (!on) { show(null); return@collectLatest }
        try {
            followLyrics(player) { _, l ->
                if (l == null || !player.isPlaying) { show(null); return@followLyrics null }
                // Un pelín antes, que llegar a la otra pantalla cuesta
                val ms = player.currentPosition + 250; val i = l.synced.indexOfLast { it.timeMs <= ms }
                show(l.synced.getOrNull(i)?.takeIf { it.text.isNotBlank() && !auto() }?.let { if (it.alt.isNotBlank()) it.alt else it.text })
                l.synced.getOrNull(i + 1)?.timeMs?.minus(ms)
            }
        } finally { show(null) }
    }
}
