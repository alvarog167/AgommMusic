package com.example.mussicbrave.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.R
import com.example.mussicbrave.tr

/** Lo que sale al mantener pulsado el icono de la app: «Me gusta», buscar, Jam y alarmas. */
object AppShortcuts {
    const val LIKED = "agomm://open/liked"
    const val SEARCH = "agomm://open/search"
    const val JAM = "agomm://open/jam"
    /** La ha abierto Gemini porque se lo has pedido. */
    const val GEMINI = "agomm://open/gemini"

    /** Se vuelven a poner al abrir la app, por si ha cambiado el idioma. */
    fun set(context: Context) {
        val app = context.applicationContext
        val all = listOf(
            Triple(LIKED, tr("Tus me gusta"), R.drawable.ic_shortcut_heart),
            Triple(SEARCH, tr("Buscar"), R.drawable.ic_shortcut_search),
            Triple(JAM, "Jam", R.drawable.ic_shortcut_jam),
            Triple(MainActivity.OPEN_ALARMS_LINK, tr("Alarmas"), R.drawable.ic_shortcut_alarm)
        ).mapIndexed { i, (link, name, icon) ->
            ShortcutInfoCompat.Builder(app, link.substringAfterLast('/'))
                .setShortLabel(name)
                .setIcon(IconCompat.createWithResource(app, icon))
                .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(link), app, MainActivity::class.java))
                .setRank(i)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(app, all)
    }
}
