package com.agomm.music

import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser

/**
 * Teclas multimedia del teclado (▶︎⏸, ⏭, ⏮) aunque la ventana no esté delante, como Spotify.
 * Se registran solo esas teclas con RegisterHotKey de Windows: no se mira el resto del teclado.
 * Si otra app ya las tiene (p. ej. Spotify abierto), simplemente no se registran.
 */
object MediaKeys {
    private const val VK_MEDIA_NEXT_TRACK = 0xB0
    private const val VK_MEDIA_PREV_TRACK = 0xB1
    private const val VK_MEDIA_STOP = 0xB2
    private const val VK_MEDIA_PLAY_PAUSE = 0xB3

    @Volatile var registered = 0
        private set

    fun start() {
        if (!System.getProperty("os.name").orEmpty().contains("Windows", true)) return
        val t = Thread {
            runCatching {
                val u = User32.INSTANCE
                val keys = mapOf(1 to VK_MEDIA_PLAY_PAUSE, 2 to VK_MEDIA_NEXT_TRACK, 3 to VK_MEDIA_PREV_TRACK, 4 to VK_MEDIA_STOP)
                keys.forEach { (id, vk) -> if (u.RegisterHotKey(null, id, 0, vk)) registered++ }
                println("Teclas multimedia registradas: $registered de 4")
                if (registered == 0) return@Thread
                val msg = WinUser.MSG()
                while (u.GetMessage(msg, null, 0, 0) > 0) {
                    if (msg.message == WinUser.WM_HOTKEY) {
                        val id = msg.wParam.toInt()
                        javax.swing.SwingUtilities.invokeLater {
                            when (id) {
                                1 -> Player.toggle()
                                2 -> Player.next()
                                3 -> Player.previous()
                                4 -> if (Player.isPlaying) Player.toggle()
                            }
                        }
                    }
                }
            }.onFailure { it.printStackTrace() }
        }
        t.isDaemon = true
        t.name = "teclas-multimedia"
        t.start()
    }
}
