package com.agomm.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.agomm.music.windowFocused
import com.agomm.music.windowShown
import kotlinx.coroutines.delay

/**
 * Reloj (ms) para lo que se mueve sin parar: la onda, las barritas, la letra. Cada paso vuelve a
 * dibujar la ventana entera, y al ritmo de la pantalla (60-144 veces por segundo) eso se comía un
 * núcleo; así van a [fps], a menos si estás en otra ventana, y parado del todo si no se ve.
 * Léelo al dibujar (dentro de Canvas o drawBehind), no al componer, siempre que se pueda.
 */
@Composable
fun rememberTicker(active: Boolean, fps: Int = 30): State<Long> {
    val on = active && (windowShown || Nav.miniPlayer)
    val rate = if (windowFocused) fps else minOf(fps, 12)
    return produceState(System.nanoTime() / 1_000_000, on, rate) {
        while (on) {
            value = System.nanoTime() / 1_000_000
            // Al mismo compás que los demás relojes: entre todos, un solo dibujo
            val step = 1000L / rate
            delay(step - System.nanoTime() / 1_000_000 % step)
        }
    }
}
