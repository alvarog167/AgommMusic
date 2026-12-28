package com.example.mussicbrave.playback

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.mussicbrave.R
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.TalkActivity

/** Botón en los ajustes rápidos del móvil para hablarle al asistente. */
class TalkTile : TileService() {
    override fun onStartListening() {
        val tile = qsTile ?: return
        tile.icon = Icon.createWithResource(this, R.drawable.ic_car_mic)
        tile.state = Tile.STATE_INACTIVE
        tile.label = tr("Pedir por voz")
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "AgommMusic"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val i = Intent(this, TalkActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE)) else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }

    companion object {
        /** Pide a Android que ofrezca poner el botón. Falso si el móvil no lo permite (antes de Android 13). */
        fun offer(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < 33) return false
            val bar = context.getSystemService(StatusBarManager::class.java) ?: return false
            bar.requestAddTileService(ComponentName(context, TalkTile::class.java), tr("Pedir por voz"), Icon.createWithResource(context, R.drawable.ic_car_mic), context.mainExecutor) { }
            return true
        }
    }
}
