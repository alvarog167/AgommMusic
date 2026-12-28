package com.example.mussicbrave

import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Con la app abierta y navegando por ella desde fuera: obliga a Compose a recalcular lo que hay en pantalla desde otro
 * hilo, miles de veces. Si algo de la pantalla le pregunta al reproductor desde ahí, la app se cierra (y se ve aquí).
 */
@RunWith(AndroidJUnit4::class)
class HiloTest {
    @Test fun desdeOtroHilo() = runBlocking {
        val seconds = InstrumentationRegistry.getArguments().getString("segundos")?.toInt() ?: 40
        var n = 0
        withContext(Dispatchers.Default) {
            val end = System.nanoTime() + seconds * 1_000_000_000L
            while (System.nanoTime() < end) { snapshotFlow { n }.first(); n++; Thread.sleep(1) } // sin pausa no deja ni dibujar
        }
        Log.i("Hilo", "aguanta $n veces"); Unit
    }
}
