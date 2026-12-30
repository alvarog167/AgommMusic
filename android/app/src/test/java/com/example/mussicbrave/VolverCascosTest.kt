package com.example.mussicbrave

import androidx.media3.common.Player
import com.example.mussicbrave.playback.AudioOutput
import com.example.mussicbrave.playback.BackOn
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

/** «Seguir al volver a conectar»: solo si la paró la desconexión, con el mismo aparato y en unos minutos. */
class VolverCascosTest {
    private val cascos = AudioOutput("bt:Cascos", "Cascos", AudioOutput.Kind.BLUETOOTH); private val coche = AudioOutput("bt:Coche", "Coche", AudioOutput.Kind.BLUETOOTH)

    private fun sigue(wanted: Boolean = true, minutes: Int = 1, back: AudioOutput = cascos, between: (BackOn) -> Unit = {}, reason: Int = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY): Boolean = runBlocking {
        var playing = true; var now = 1_000_000L
        val player = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, m, _ ->
            when (m.name) { "getPlayWhenReady" -> playing; "getMediaItemCount" -> 3; "play" -> { playing = true; null }; else -> error(m.name) }
        } as Player
        val out = MutableStateFlow(AudioOutput.SPEAKER); val b = BackOn(player, { now }) { wanted }; val job = b.watch(out, this)
        delay(20); out.value = cascos; delay(20)
        playing = false; b.onPlayWhenReadyChanged(false, reason); out.value = AudioOutput.SPEAKER; delay(20)
        now += minutes * 60_000L; between(b); out.value = back
        delay(200); if (playing) error("ha empezado antes de que el aparato esté listo")
        delay(BackOn.SETTLE); job.cancel(); playing
    }

    @Test fun vuelve() = assertEquals(true, sigue())
    @Test fun sinElAjuste() = assertEquals(false, sigue(wanted = false))
    @Test fun tarde() = assertEquals(false, sigue(minutes = 12))
    @Test fun otroAparato() = assertEquals(false, sigue(back = coche))
    @Test fun laParoQuienEscucha() = assertEquals(false, sigue(reason = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST))
    @Test fun haTocadoAlgoMientras() = assertEquals(false, sigue(between = { it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) }))
}
