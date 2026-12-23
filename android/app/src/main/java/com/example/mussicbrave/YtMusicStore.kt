package com.example.mussicbrave

import android.content.Context

/** La sesión de YouTube Music, cifrada con una llave del almacén seguro de Android. No va en la copia de seguridad (ver backup_rules). */
class YtMusicStore(context: Context) : YtMusicAccount.Store {
    private val prefs = context.applicationContext.getSharedPreferences("yt_music", Context.MODE_PRIVATE)
    override fun read(): String? = prefs.getString("session", null)?.let { KeyVault.open(it) }
    override fun write(session: String?) {
        val sealed = session?.let { KeyVault.seal(it) }
        prefs.edit().apply { if (sealed == null) remove("session") else putString("session", sealed) }.apply()
    }
}
