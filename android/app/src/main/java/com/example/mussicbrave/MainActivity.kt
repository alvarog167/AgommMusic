package com.example.mussicbrave

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.mussicbrave.playback.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.mussicbrave.ui.MussicApp
import com.example.mussicbrave.ui.theme.SpotifyTheme

class MainActivity : ComponentActivity() {

    /** Conexión con el servicio de reproducción en segundo plano. */
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? by mutableStateOf(null)

    /** Texto compartido desde otra app (p. ej. el enlace de una playlist de YouTube). */
    private var sharedText: String? by mutableStateOf(null)

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    /** Con la música en un Chromecast, las teclas de volumen suben y bajan el suyo. */
    override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
        val up = when (e.keyCode) { android.view.KeyEvent.KEYCODE_VOLUME_UP -> true; android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> false; else -> return super.dispatchKeyEvent(e) }
        val cast = com.example.mussicbrave.playback.Casting
        if (!cast.active) return super.dispatchKeyEvent(e)
        if (e.action == android.view.KeyEvent.ACTION_DOWN) cast.changeVolume(cast.volume.value + if (up) 0.05f else -0.05f)
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({
                mediaController = runCatching { future.get() }.getOrNull()
            }, ContextCompat.getMainExecutor(this))
        }

        handleShareIntent(getIntent())
        if (savedInstanceState == null) checkGemini(getIntent())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            SpotifyTheme {
                val controller = mediaController
                // Desde la 2.5 hace falta cuenta: lo primero que se ve al abrir es entrar o crearla
                if (CloudAccount.available && (CloudAccount.email == null || CloudAccount.mustChange)) {
                    com.example.mussicbrave.ui.AccountGate()
                } else if (controller != null) {
                    MussicApp(
                        mediaController = controller,
                        sharedLink = sharedText,
                        onSharedLinkConsumed = { sharedText = null }
                    )
                } else {
                    // Mientras se conecta con el reproductor (un instante) solo se ve el fondo negro
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    )
                }
            }
        }
    }

    companion object {
        const val OPEN_ALARMS_LINK = "agomm://alarms"
        const val OPEN_PODCASTS_LINK = "agomm://podcasts"
        /** Gemini va dentro de la app de Google; la suya propia solo es la puerta. */
        private val GEMINI = setOf("com.google.android.googlequicksearchbox", "com.google.android.apps.bard")
    }

    override fun onStart() { super.onStart(); com.example.mussicbrave.playback.Assistant.seen(this, true) }

    override fun onStop() { com.example.mussicbrave.playback.Assistant.seen(this, false); super.onStop() }

    override fun onResume() {
        super.onResume()
        runCatching { com.example.mussicbrave.ui.AppShortcuts.set(this) }
        if (com.example.mussicbrave.playback.Ringtone.back(this)) android.widget.Toast.makeText(this, tr("Listo: ya es tu tono de llamada"), android.widget.Toast.LENGTH_LONG).show()
        val pending = com.example.mussicbrave.playback.NativeAlarmMix.pendingDefault(this) ?: return
        if (com.example.mussicbrave.playback.NativeAlarmMix.makeDefault(this, pending.first)) {
            com.example.mussicbrave.playback.NativeAlarmMix.setPendingDefault(this, null, null)
            android.widget.Toast.makeText(this, tr("Listo: tu música es el sonido de alarma del móvil"), android.widget.Toast.LENGTH_LONG).show()
            com.example.mussicbrave.playback.NativeAlarm.openClockWithSound(this, pending.first, pending.second)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
        checkGemini(intent)
    }

    /**
     * «Abre AgommMusic»: Gemini sabe abrir la app, pero no pedirle música. Si la abre él, la app te escucha (o hace lo
     * que hayas elegido en Ajustes).
     */
    private fun checkGemini(intent: Intent?) {
        if (intent?.action != Intent.ACTION_MAIN || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (CloudAccount.available && (CloudAccount.email == null || CloudAccount.mustChange)) return
        fun named(i: Intent?) = i?.let { androidx.core.content.IntentCompat.getParcelableExtra(it, Intent.EXTRA_REFERRER, android.net.Uri::class.java) ?: it.getStringExtra(Intent.EXTRA_REFERRER_NAME)?.let(android.net.Uri::parse) }
        // getReferrer() mira antes el intent con el que se creó la pantalla: si aquel traía un nombre, diría siempre ese
        val who = named(intent) ?: if (named(getIntent()) == null) referrer else null
        if (who?.scheme == "android-app" && who.host in GEMINI) sharedText = com.example.mussicbrave.ui.AppShortcuts.GEMINI
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.getStringExtra(com.example.mussicbrave.playback.AlarmWidgetUpdater.EXTRA_OPEN) == com.example.mussicbrave.playback.AlarmWidgetUpdater.OPEN_ALARMS) {
            sharedText = OPEN_ALARMS_LINK
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        }
        // Enlace tocado (playlist compartida desde AgommMusic)
        if (intent?.action == Intent.ACTION_VIEW && intent.dataString != null) {
            sharedText = intent.dataString
        }
        if (intent?.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            playFromVoice(intent.getStringExtra(SearchManager.QUERY).orEmpty(), intent.extras)
        }
    }

    /** "Ok Google, pon … en AgommMusic": el servicio busca la canción y empieza a sonar. */
    private fun playFromVoice(query: String, extras: Bundle?) {
        val future = controllerFuture ?: return
        future.addListener({
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            val request = MediaItem.Builder()
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).setExtras(extras).build())
                .build()
            controller.setMediaItem(request)
            controller.prepare()
            controller.play()
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        // Soltamos la conexión; si hay música sonando, el servicio sigue en primer plano y no se corta
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onDestroy()
    }
}
