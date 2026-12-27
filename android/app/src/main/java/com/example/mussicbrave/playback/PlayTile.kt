package com.example.mussicbrave.playback

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.KeyEvent
import com.example.mussicbrave.R
import com.example.mussicbrave.tr

/** Botón de AgommMusic en los ajustes rápidos del móvil: enseña lo que suena y, al tocarlo, reproduce o pausa. */
class PlayTile : TileService() {
    override fun onStartListening() {
        val tile = qsTile ?: return
        val song = WidgetUpdater.lastSong ?: PlaybackStore(this).load()?.let { it.queue.getOrNull(it.index) }
        val playing = WidgetUpdater.lastPlaying
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notif_logo)
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = song?.title ?: "AgommMusic"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (playing) tr("Sonando") else tr("En pausa")
        tile.contentDescription = if (playing) tr("Pausar") else tr("Reproducir")
        tile.updateTile()
    }

    override fun onClick() {
        // Igual que el botón del widget: arranca la música aunque la app esté cerrada
        runCatching { WidgetUpdater.mediaKey(this, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE).send() }
    }

    companion object {
        /** Ha cambiado la canción o se ha pausado: el botón se pone al día si está a la vista. */
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, PlayTile::class.java)) }
        }

        /** Pide a Android que ofrezca poner el botón. Falso si el móvil no lo permite (antes de Android 13). */
        fun offer(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 33) return false
            val bar = context.getSystemService(StatusBarManager::class.java) ?: return false
            bar.requestAddTileService(
                ComponentName(context, PlayTile::class.java), "AgommMusic",
                Icon.createWithResource(context, R.drawable.ic_notif_logo), context.mainExecutor
            ) { }
            return true
        }
    }
}
