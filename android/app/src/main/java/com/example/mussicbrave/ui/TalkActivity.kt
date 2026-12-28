package com.example.mussicbrave.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.mussicbrave.CloudAccount
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.ui.theme.SpotifyTheme
import kotlinx.coroutines.delay

/**
 * Para hablarle al asistente sin abrir la app: solo se ve la burbuja, encima de lo que haya. Se llega desde los ajustes
 * rápidos, manteniendo pulsado el icono de la app o con el botón de asistente del móvil, si se ha elegido la app para eso.
 */
class TalkActivity : ComponentActivity() {
    /** Ya se le ha dicho que escuche. */
    private var asked by mutableStateOf(false)
    private var begun = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        // Hace falta cuenta: a la app, que es donde se entra
        if (CloudAccount.available && (CloudAccount.email == null || CloudAccount.mustChange)) { startActivity(Intent(this, MainActivity::class.java)); finish(); return }
        setContent {
            SpotifyTheme {
                val talk = rememberMic(::finish) { asked = Assistant.talk(this); if (!asked) finish() }
                val busy = Assistant.state == Assistant.State.LISTENING || Assistant.state == Assistant.State.WORKING || Assistant.says.isNotEmpty()
                LaunchedEffect(Unit) { if (!asked) talk() }
                // Al terminar se quita sola, cuando la burbuja ya se ha desvanecido
                LaunchedEffect(asked, busy) { if (busy) begun = true else if (asked) { delay(if (begun) 380 else 4000); finish() } }
                Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { if (busy) Assistant.cancel() else finish() }, Alignment.BottomCenter) { AssistantOverlay() }
            }
        }
    }

    /** Han vuelto a pulsar el botón: si estaba escuchando, es que han acabado de hablar. */
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); if (asked) Assistant.talk(this) }

    override fun onStart() { super.onStart(); Assistant.seen(this, true) }

    override fun onStop() { Assistant.seen(this, false); super.onStop(); if (!isChangingConfigurations) finish() }

    @Suppress("DEPRECATION")
    override fun finish() { super.finish(); overridePendingTransition(0, 0) }
}
