package com.example.mussicbrave.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.R
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.isLetterboxed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lo que sale al mantener pulsado el icono de la app: hablarle al asistente (si está encendido), «Me gusta», buscar, alarmas y Jam. */
object AppShortcuts {
    /** Detrás va la pantalla que abrir: «queue», «settings», «lyrics»… Lo usa el asistente. */
    const val OPEN = "agomm://open/"
    const val LIKED = "agomm://open/liked"
    const val SEARCH = "agomm://open/search"
    const val JAM = "agomm://open/jam"
    private const val TALK = "agomm://open/talk"
    /** La ha abierto Gemini porque se lo has pedido. */
    const val GEMINI = "agomm://open/gemini"

    /** Se vuelven a poner al abrir la app, por si ha cambiado el idioma. */
    fun set(context: Context) {
        val app = context.applicationContext
        // Los móviles suelen enseñar cuatro: con el asistente encendido, el que se queda fuera es el último
        val talk = if (Assistant.on) listOf(Triple(TALK, tr("Hablar"), R.drawable.ic_shortcut_mic)) else emptyList()
        val all = (talk + listOf(
            Triple(LIKED, tr("Tus me gusta"), R.drawable.ic_shortcut_heart),
            Triple(SEARCH, tr("Buscar"), R.drawable.ic_shortcut_search),
            Triple(MainActivity.OPEN_ALARMS_LINK, tr("Alarmas"), R.drawable.ic_shortcut_alarm),
            Triple(JAM, "Jam", R.drawable.ic_shortcut_jam)
        )).take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(app)).mapIndexed { i, (link, name, icon) ->
            ShortcutInfoCompat.Builder(app, link.substringAfterLast('/'))
                .setShortLabel(name)
                .setIcon(IconCompat.createWithResource(app, icon))
                .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(link), app, if (link == TALK) TalkActivity::class.java else MainActivity::class.java))
                .setRank(i)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(app, all)
    }

    // ------------------------------------------------------------------ Una playlist en la pantalla de inicio

    /** Detrás, el id de la playlist en la cuenta: el del móvil puede cambiar. */
    const val LIST = "agomm://open/pl/"

    fun canPin(context: Context) = runCatching { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }.getOrDefault(false)

    /** Pide al móvil un icono con su portada: tocarlo la pone. El móvil pregunta antes de dejarlo. */
    suspend fun pin(context: Context, uid: String, name: String, cover: String?): Boolean {
        val app = context.applicationContext
        val icon = cover?.let { withContext(Dispatchers.IO) { runCatching { square(app, it) }.getOrNull() } }
        val s = ShortcutInfoCompat.Builder(app, "pl-$uid")
            .setShortLabel(name.ifBlank { "Playlist" }).setLongLabel(name.ifBlank { "Playlist" })
            .setIcon(if (icon != null) IconCompat.createWithAdaptiveBitmap(icon) else IconCompat.createWithResource(app, R.mipmap.ic_launcher))
            .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(LIST + uid), app, MainActivity::class.java))
            .build()
        return runCatching { ShortcutManagerCompat.requestPinShortcut(app, s, null) }.getOrDefault(false)
    }

    /** Detrás, el id de la emisora en el directorio. */
    const val STATION = "agomm://open/fm/"

    /** Lo mismo con una emisora, con su logotipo entero sobre blanco. */
    suspend fun pin(context: Context, station: com.example.mussicbrave.Song): Boolean {
        val app = context.applicationContext; val id = station.id.removePrefix(com.example.mussicbrave.Stations.MARK)
        val icon = station.thumbnailUrl.takeIf { it.isNotEmpty() }?.let { withContext(Dispatchers.IO) { runCatching { logo(app, it) }.getOrNull() } }
        val s = ShortcutInfoCompat.Builder(app, "fm-$id").setShortLabel(station.title).setLongLabel(station.title)
            .setIcon(if (icon != null) IconCompat.createWithAdaptiveBitmap(icon) else IconCompat.createWithResource(app, R.mipmap.ic_launcher))
            .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(STATION + id), app, MainActivity::class.java)).build()
        return runCatching { ShortcutManagerCompat.requestPinShortcut(app, s, null) }.getOrDefault(false)
    }

    private suspend fun logo(context: Context, url: String): Bitmap? {
        val from = ((context.imageLoader.execute(ImageRequest.Builder(context).data(url).allowHardware(false).build()) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return null
        val out = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        c.drawColor(android.graphics.Color.WHITE)
        val room = ICON * 0.54f; val k = minOf(room / from.width, room / from.height); val w = from.width * k; val h = from.height * k
        c.drawBitmap(from, null, RectF((ICON - w) / 2, (ICON - h) / 2, (ICON + w) / 2, (ICON + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    /** La portada en cuadrado, sin las franjas negras de YouTube. Los iconos solo enseñan el centro: se deja un borde de su mismo tono. */
    private suspend fun square(context: Context, url: String): Bitmap? {
        val from = ((context.imageLoader.execute(ImageRequest.Builder(context).data(url).allowHardware(false).build()) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return null
        val side = (minOf(from.width, from.height) / if (isLetterboxed(url)) 1.34f else 1f).toInt().coerceAtLeast(1)
        val left = (from.width - side) / 2; val top = (from.height - side) / 2
        val out = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888); val c = Canvas(out); val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Bitmap.createScaledBitmap(from, 1, 1, true).getPixel(0, 0))
        val edge = ICON * 0.12f
        c.drawBitmap(from, Rect(left, top, left + side, top + side), RectF(edge, edge, ICON - edge, ICON - edge), soft)
        return out
    }
    private const val ICON = 432
}
