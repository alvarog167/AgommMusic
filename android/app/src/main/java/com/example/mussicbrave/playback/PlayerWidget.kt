package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.view.KeyEvent
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.R
import com.example.mussicbrave.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Widget de la pantalla de inicio (como el de Spotify): portada, canción y ⏮ ⏯ ⏭. */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Recién añadido (o tras reiniciar el móvil): mostramos lo último que sonaba
        val song = WidgetUpdater.lastSong ?: PlaybackStore(context).load()?.let { it.queue.getOrNull(it.index) }
        WidgetUpdater.update(context, song, WidgetUpdater.lastPlaying)
    }
}

/**
 * Pinta el widget. Lo llama el servicio de reproducción cada vez que cambia la canción o se
 * pausa/reanuda. Los botones mandan "teclas multimedia" al servicio (como unos auriculares),
 * así funcionan aunque la app esté cerrada: si no había nada sonando, retoma lo último.
 */
@OptIn(UnstableApi::class)
object WidgetUpdater {
    @Volatile var lastSong: Song? = null
    @Volatile var lastPlaying: Boolean = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var coverJob: Job? = null
    private var coverUrl: String? = null
    private var cover: Bitmap? = null
    private var blurred: Bitmap? = null

    fun update(context: Context, song: Song?, playing: Boolean) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val ids = manager.getAppWidgetIds(ComponentName(app, PlayerWidget::class.java))
        lastSong = song
        lastPlaying = playing
        PlayTile.refresh(app)
        if (ids.isEmpty()) return // no hay widget puesto: no gastamos nada

        manager.updateAppWidget(ids, build(app, song, playing))

        // Portada: se carga aparte y se vuelve a pintar al llegar
        val url = song?.thumbnailUrl
        if (url != null && url != coverUrl) {
            coverUrl = url
            cover = null
            blurred = null
            coverJob?.cancel()
            coverJob = scope.launch {
                val request = ImageRequest.Builder(app).data(url).allowHardware(false).size(240).build()
                val bitmap = ((app.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null && coverUrl == url) {
                    cover = squareCrop(bitmap)
                    blurred = cover?.let(::fakeBlur)
                    manager.updateAppWidget(ids, build(app, lastSong, lastPlaying))
                }
            }
        }
    }

    private fun build(context: Context, song: Song?, playing: Boolean): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_player).apply {
            setTextViewText(R.id.widget_title, song?.title ?: "AgommMusic")
            setTextViewText(R.id.widget_artist, song?.artist ?: tr("Toca ▶ para escuchar"))
            setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            val art = cover
            if (art != null && song?.thumbnailUrl == coverUrl) {
                setImageViewBitmap(R.id.widget_cover, art)
                blurred?.let { setImageViewBitmap(R.id.widget_bg_art, it) }
            } else {
                setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_note)
                setImageViewBitmap(R.id.widget_bg_art, null)
            }

            setOnClickPendingIntent(R.id.widget_play, mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            setOnClickPendingIntent(R.id.widget_next, mediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT))
            setOnClickPendingIntent(R.id.widget_prev, mediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            setOnClickPendingIntent(R.id.widget_cover, open)
            setOnClickPendingIntent(R.id.widget_title, open)
            setOnClickPendingIntent(R.id.widget_artist, open)
        }

    /**
     * Igual que los botones de la notificación de Media3: "play" pasa por el receptor de botones
     * (puede arrancar el servicio aunque la app esté cerrada); siguiente/anterior van directos al
     * servicio, que es quien los atiende (el receptor ignora esas teclas para no fallar en segundo plano).
     */
    internal fun mediaKey(context: Context, keyCode: Int): PendingIntent {
        val event = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setClass(context, MediaButtonReceiver::class.java)
                .putExtra(Intent.EXTRA_KEY_EVENT, event)
            PendingIntent.getBroadcast(context, keyCode, intent, flags)
        } else {
            val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
                .setClass(context, PlaybackService::class.java)
                .putExtra(Intent.EXTRA_KEY_EVENT, event)
            PendingIntent.getService(context, keyCode, intent, flags)
        }
    }

    /**
     * Difuminado barato (los widgets no pueden difuminar): la portada reducida a 12×12 y vuelta a
     * ampliar con suavizado queda como un fondo de color borroso, sin coste apreciable.
     */
    private fun fakeBlur(bitmap: Bitmap): Bitmap {
        val tiny = Bitmap.createScaledBitmap(bitmap, 12, 12, true)
        return Bitmap.createScaledBitmap(tiny, 160, 160, true)
    }

    /** Las miniaturas de YouTube vienen con franjas negras: nos quedamos con el centro cuadrado. */
    private fun squareCrop(bitmap: Bitmap): Bitmap {
        val contentHeight = minOf(bitmap.height, bitmap.width * 9 / 16)
        val side = minOf(bitmap.width, if (bitmap.height > bitmap.width * 9 / 16 + 4) contentHeight else bitmap.height)
        return Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    }
}
