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

/** Ctrl + Alt + J desde cualquier programa: hablar con el asistente. Solo se registra mientras está encendido, y solo esa combinación. */
object AssistantKey {
    private const val ID = 5
    private const val WM_QUIT = 0x0012
    @Volatile private var thread = 0
    /** La tiene esta app; si la usa otro programa, no se puede. */
    @Volatile var mine = false
        private set

    @Synchronized fun set(on: Boolean) {
        if (!System.getProperty("os.name").orEmpty().contains("Windows", true) || on == (thread != 0)) return
        if (!on) { User32.INSTANCE.PostThreadMessage(thread, WM_QUIT, null, null); thread = 0; mine = false; return }
        val ready = java.util.concurrent.CountDownLatch(1)
        Thread {
            runCatching {
                val u = User32.INSTANCE; val me = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentThreadId()
                val got = u.RegisterHotKey(null, ID, 0x4003, 0x4A) // Ctrl + Alt, sin repetir al dejarla pulsada
                mine = got; thread = if (got) me else 0
                ready.countDown()
                if (!got) return@Thread
                val msg = WinUser.MSG()
                while (u.GetMessage(msg, null, 0, 0) > 0) if (msg.message == WinUser.WM_HOTKEY) javax.swing.SwingUtilities.invokeLater { Assistant.press(far = !windowFocused) }
                u.UnregisterHotKey(null, ID)
            }
            ready.countDown()
        }.apply { isDaemon = true; name = "tecla-asistente" }.start()
        ready.await(2, java.util.concurrent.TimeUnit.SECONDS)
    }

    /** Como si se pulsara, para las pruebas. */
    internal fun fake() { User32.INSTANCE.PostThreadMessage(thread, WinUser.WM_HOTKEY, com.sun.jna.platform.win32.WinDef.WPARAM(ID.toLong()), com.sun.jna.platform.win32.WinDef.LPARAM(0)) }
}
