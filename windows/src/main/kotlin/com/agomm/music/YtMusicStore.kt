package com.agomm.music

import java.io.File

/** La sesión de YouTube Music, cifrada con tu cuenta de Windows: copiada a otro PC no sirve. */
object YtMusicStore : YtMusicAccount.Store {
    private val file get() = File(AppDirs.data, "ytmusic.dat")
    override fun read(): String? = runCatching { file.takeIf { it.exists() }?.readText()?.let { WinVault.unprotect(it) } }.getOrNull()
    override fun write(session: String?) {
        val sealed = session?.let { WinVault.protect(it) }
        runCatching { if (sealed == null) file.delete() else file.writeText(sealed) }
    }
}
