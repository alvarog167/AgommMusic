package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.jna.NativeLibrary
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Suspender el PC cuando el temporizador para la música ([SleepTimer]). Vale para una vez. Antes se avisa, y si en ese rato se mueve
 * el ratón, se toca una tecla o vuelve la música, se queda encendido: hay alguien delante.
 */
object SleepPc {
    var wanted by mutableStateOf(false)
    val possible = System.getProperty("os.name").orEmpty().contains("Windows", true)

    /** Lo que se espera desde el aviso. */
    internal var wait = 30_000L
    internal var lastInput: () -> Int = { WinUser.LASTINPUTINFO().let { User32.INSTANCE.GetLastInputInfo(it); it.dwTime } }
    internal var suspendNow: () -> Boolean = { NativeLibrary.getInstance("powrprof").getFunction("SetSuspendState").invokeInt(arrayOf(0, 0, 0)) != 0 }
    private var job: Job? = null

    /** El temporizador acaba de parar la música. */
    fun musicStopped() {
        if (!wanted) return
        wanted = false; job?.cancel()
        job = CoroutineScope(Dispatchers.Main).launch {
            val input = runCatching(lastInput).getOrNull() ?: return@launch
            com.agomm.music.ui.Nav.offer(tr("El PC se va a suspender"), tr("Cancelar"), wait) { job?.cancel() }
            var left = wait
            while (left > 0) {
                delay(minOf(500L, left)); left -= 500
                if (Player.isPlaying || runCatching(lastInput).getOrNull() != input) { com.agomm.music.ui.Nav.toast(tr("El PC sigue encendido")); return@launch }
            }
            launch(Dispatchers.IO) { if (!runCatching(suspendNow).getOrDefault(false)) launch(Dispatchers.Main) { com.agomm.music.ui.Nav.toast(tr("Windows no ha dejado suspender el PC")) } }
        }
    }
}
