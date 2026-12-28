package com.example.mussicbrave.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.R
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.tr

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
}
