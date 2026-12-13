package com.example.mussicbrave.ui

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.AlarmReceiver
import com.example.mussicbrave.playback.MusicAlarm
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.WidgetUpdater
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTheme
import kotlinx.coroutines.delay
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantalla que aparece al sonar el despertador (también encima de la pantalla de bloqueo). */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val alarm = MusicAlarm.get(this, MusicAlarm.ringingId)
        val title = alarm?.let { it.label.ifBlank { it.title } } ?: "Despertador"
        setContent {
            SpotifyTheme {
                AlarmScreen(
                    sourceTitle = title,
                    snoozeMinutes = alarm?.snoozeMinutes?.takeIf { alarm.canSnooze },
                    onSnooze = { AlarmReceiver.stop(this, snooze = true); finish() },
                    onStop = { AlarmReceiver.stop(this, snooze = false); finish() },
                    onKeepListening = {
                        AlarmReceiver.stop(this, snooze = false, keepPlaying = true)
                        // Desbloquea (si hace falta) y abre la app con la música sonando
                        val km = getSystemService(KeyguardManager::class.java)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) km?.requestDismissKeyguard(this, null)
                        startActivity(android.content.Intent(this, com.example.mussicbrave.MainActivity::class.java)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    companion object {
        private var current: WeakReference<AlarmActivity>? = null
        fun finishIfOpen() {
            current?.get()?.finish()
        }
    }
}

@Composable
private fun AlarmScreen(sourceTitle: String, snoozeMinutes: Int?, onSnooze: () -> Unit, onStop: () -> Unit, onKeepListening: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var song by remember { mutableStateOf<Song?>(WidgetUpdater.lastSong) }
    val ringing by PlaybackService.alarmRinging.collectAsState()
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            song = WidgetUpdater.lastSong
            delay(1_000)
        }
    }
    // Si se para desde la notificación, esta pantalla se cierra sola
    var wasRinging by remember { mutableStateOf(false) }
    LaunchedEffect(ringing) {
        if (ringing) wasRinging = true
        else if (wasRinging) onStop()
    }

    // Color de la portada para el fondo (cambia suave con cada canción)
    val dominant = com.example.mussicbrave.ui.components.rememberDominantColor(song?.thumbnailUrl)
    val accent by androidx.compose.animation.animateColorAsState(dominant, tween(1200), label = "alarmAccent")

    val infinite = rememberInfiniteTransition(label = "alarm")
    // Disco girando despacio, como un vinilo
    val spin by infinite.animateFloat(
        0f, 360f, infiniteRepeatable(tween(16_000, easing = androidx.compose.animation.core.LinearEasing)), label = "spin"
    )
    // Ondas que salen del disco (tres, desfasadas)
    val wave by infinite.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2_400, easing = androidx.compose.animation.core.LinearEasing)), label = "wave"
    )
    // El fondo "respira" un poco
    val glow by infinite.animateFloat(
        0.55f, 0.85f, infiniteRepeatable(tween(2_200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow"
    )

    // Entrada: todo aparece subiendo y con fundido
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 120f)) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF070707))
            .drawBehind {
                // Resplandor del color de la portada detrás del disco
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = glow), accent.copy(alpha = 0.18f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.46f),
                        radius = size.maxDimension * 0.75f
                    )
                )
            }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * 80f
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Alarm, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(sourceTitle, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)),
                color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.semantics { contentDescription = "Hora actual" }
            )
            Text(
                SimpleDateFormat("EEEE, d 'de' MMMM", Locale("es", "ES")).format(Date(now)).replaceFirstChar { it.uppercase() },
                color = Color.White.copy(alpha = 0.8f), fontSize = 17.sp
            )

            Spacer(Modifier.weight(1f))

            // Disco con la portada y ondas
            Box(
                Modifier
                    .size(300.dp)
                    .drawBehind {
                        val base = size.minDimension * 0.36f
                        repeat(3) { i ->
                            val p = (wave + i / 3f) % 1f
                            drawCircle(
                                color = accent.copy(alpha = (1f - p) * 0.45f),
                                radius = base + p * size.minDimension * 0.24f,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx())
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(216.dp)
                        .graphicsLayer { rotationZ = spin }
                        .clip(CircleShape)
                        .background(Color(0xFF111111)),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.mussicbrave.ui.components.Artwork(
                        song?.thumbnailUrl,
                        Modifier.fillMaxSize().semantics { contentDescription = song?.let { "Portada de " + it.title } ?: "Portada" },
                        CircleShape
                    )
                    // Agujero del vinilo
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF0B0B0B)))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)))
                }
            }
            Spacer(Modifier.height(18.dp))
            AnimatedContent(
                targetState = song,
                transitionSpec = { (fadeIn(tween(400)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(200)) },
                label = "alarmSong"
            ) { s ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        s?.title ?: "Buenos días",
                        color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
                    )
                    Text(
                        s?.artist ?: "",
                        color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (snoozeMinutes != null) Button(
                    onClick = onSnooze,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.16f), contentColor = Color.White),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                ) {
                    Icon(Icons.Default.Snooze, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Posponer $snoozeMinutes min", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                // Detener: el botón grande, con un brillo que lo recorre para que se vea a la primera
                val shine by infinite.animateFloat(-1f, 2f, infiniteRepeatable(tween(2_600)), label = "shine")
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .clip(RoundedCornerShape(50))
                        .drawWithContent {
                            drawContent()
                            val x = shine * size.width
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                                    start = androidx.compose.ui.geometry.Offset(x - 120f, 0f),
                                    end = androidx.compose.ui.geometry.Offset(x + 120f, size.height)
                                )
                            )
                        }
                ) { Text("Detener", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                TextButton(onClick = onKeepListening, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Seguir escuchando", color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
