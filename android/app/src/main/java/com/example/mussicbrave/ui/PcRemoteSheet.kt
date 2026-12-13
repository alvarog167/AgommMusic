package com.example.mussicbrave.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.mussicbrave.PcLink
import com.example.mussicbrave.formatTime
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Mando a distancia del PC: lo que suena en AgommMusic para Windows y sus controles
 * (reproducir/pausa, anterior, siguiente, aleatorio, volumen y adelantar).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PcRemoteSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<JSONObject?>(null) }
    var offline by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var volume by remember { mutableFloatStateOf(0.7f) }
    var draggingVolume by remember { mutableStateOf(false) }

    var updatedAt by remember { mutableLongStateOf(0L) }
    var refreshing by remember { mutableStateOf(false) }

    fun apply(s: JSONObject?) {
        if (s != null) updatedAt = System.currentTimeMillis()
        if (s == null) { offline = true; return }
        offline = false
        state = s
        position = s.optLong("pos")
        if (!draggingVolume) volume = s.optDouble("volume", 0.7).toFloat()
    }

    // En casa pregunta al PC cada segundo; por el relevo, al abrir, al acabar cada canción y de vez en
    // cuando (los mensajes son limitados). Entre medias la barra avanza sola
    LaunchedEffect(Unit) {
        var first = true
        val opened = System.currentTimeMillis()
        while (true) {
            val s = PcLink.remote(context, relayGapMs = if (first) 0L else 5_000L)
            first = false
            if (s != null || !PcLink.relaySkipped) apply(s)
            val dur = state?.optLong("dur") ?: 0L
            val waitMs = when {
                s != null && !PcLink.viaRelay -> 1_000L
                offline -> 10_000L
                System.currentTimeMillis() - opened > 5 * 60_000L -> 180_000L
                else -> 60_000L
            }
            var waited = 0L
            while (waited < waitMs) {
                delay(250)
                waited += 250
                if (state?.optBoolean("playing") == true) {
                    if (dur > 0 && position >= dur) { delay(2_500); break } // ha cambiado de canción
                    position += 250
                }
            }
        }
    }
    val send: (String, JSONObject.() -> Unit) -> Unit = { cmd, extra -> scope.launch { apply(PcLink.remote(context, cmd, extra = extra)) } }

    SpotifySheet(onDismiss) { _ ->
        val song = state?.optJSONObject("song")
        val playing = state?.optBoolean("playing") == true
        val dur = state?.optLong("dur") ?: 0L
        Column(
            Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Computer, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (offline) "No llego al PC" else "Sonando en " + (state?.optString("pc") ?: PcLink.linkedName ?: "el PC"),
                    color = if (offline) Color(0xFFE35A5A) else SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
            }
            // Fuera de casa no se pregunta cada segundo: se ve de cuándo es y se puede refrescar
            if (PcLink.viaRelay && !offline && updatedAt > 0) {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
                val secs = ((now - updatedAt) / 1000).coerceAtLeast(0)
                Text(
                    if (refreshing) "Actualizando…" else (if (secs < 5) "Actualizado ahora" else if (secs < 60) "Actualizado hace $secs s" else "Actualizado hace " + secs / 60 + " min") + " · toca para refrescar",
                    color = SpotifyTextSecondary, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).clickable(enabled = !refreshing) {
                        refreshing = true
                        scope.launch { apply(PcLink.remote(context)); refreshing = false }
                    }.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            if (offline && !refreshing) {
                androidx.compose.material3.TextButton(onClick = {
                    refreshing = true
                    scope.launch { apply(PcLink.remote(context)); refreshing = false }
                }) { Text("Reintentar", color = SpotifyGreen, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(16.dp))
            if (state == null && !offline) {
                LinearProgressIndicator(Modifier.fillMaxWidth(0.4f), color = SpotifyGreen)
                return@Column
            }
            if (offline) {
                Text(if (PcLink.relayQuota) "Por hoy se han acabado los mensajes gratis para usar el PC fuera de casa. En casa funciona igual." else "Abre AgommMusic en el PC (funciona en casa y también fuera, por internet).", color = SpotifyTextSecondary, fontSize = 14.sp)
                return@Column
            }
            if (song == null) {
                Text("En el PC no suena nada ahora mismo.", color = SpotifyTextSecondary, fontSize = 14.sp)
                return@Column
            }
            val coverScale by animateFloatAsState(if (playing) 1f else 0.88f, tween(400, easing = FastOutSlowInEasing))
            AnimatedContent(song.optString("th"), transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(250)) }) { url ->
                AsyncImage(
                    url, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(210.dp).scale(coverScale).clip(RoundedCornerShape(12.dp)).background(Color(0xFF282828))
                        .graphicsLayer { val z = if (url.contains("i.ytimg.com")) 1.34f else 1f; scaleX = z; scaleY = z }
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(song.optString("t"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.optString("a"), color = SpotifyTextSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            // Progreso (se puede adelantar)
            if (dur > 0) {
                RemoteSlider((position.toFloat() / dur).coerceIn(0f, 1f), Color.White, { position = (it * dur).toLong() }) {
                    send("seek") { put("value", position) }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime(position / 1000f), color = SpotifyTextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(formatTime(dur / 1000f), color = SpotifyTextSecondary, fontSize = 12.sp)
                }
            } else Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val shuffle = state?.optBoolean("shuffle") == true
                val shuffleColor by animateColorAsState(if (shuffle) SpotifyGreen else Color.White, tween(200))
                IconButton({ send("shuffle") {} }) { Icon(Icons.Default.Shuffle, "Aleatorio", tint = shuffleColor) }
                IconButton({ send("prev") {} }) { Icon(Icons.Default.SkipPrevious, "Anterior", tint = Color.White, modifier = Modifier.size(36.dp)) }
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(Color.White).clickable { send("toggle") {} },
                    contentAlignment = Alignment.Center
                ) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Reproducir", tint = Color.Black, modifier = Modifier.size(38.dp)) }
                IconButton({ send("next") {} }) { Icon(Icons.Default.SkipNext, "Siguiente", tint = Color.White, modifier = Modifier.size(36.dp)) }
                Spacer(Modifier.size(48.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeDown, null, tint = SpotifyTextSecondary)
                Box(Modifier.weight(1f)) {
                    RemoteSlider(volume, SpotifyGreen, { draggingVolume = true; volume = it }) {
                        draggingVolume = false; send("volume") { put("value", volume.toDouble()) }
                    }
                }
                Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = SpotifyTextSecondary)
            }
            // Traer al móvil lo que suena en el PC (mismo segundo)
            androidx.compose.material3.Button(
                onClick = {
                    scope.launch {
                        if (PcLink.remote(context, "handoff") != null) {
                            PcLink.sync(context, com.example.mussicbrave.PlaylistDatabaseHelper(context))
                            onDismiss()
                        }
                    }
                },
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Icon(androidx.compose.material.icons.Icons.Default.PhoneAndroid, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Escuchar en este móvil", fontWeight = FontWeight.Bold)
            }
            // Temporizador para dormir del PC (la música baja poco a poco y se para)
            val sleepMs = state?.optLong("sleepMs") ?: 0L
            var sleepMenu by remember { mutableStateOf(false) }
            Box {
                androidx.compose.material3.TextButton(onClick = { sleepMenu = true }) {
                    Icon(androidx.compose.material.icons.Icons.Default.Bedtime, null, tint = if (sleepMs != 0L) SpotifyGreen else Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            sleepMs > 0 -> "El PC se para en " + formatTime(sleepMs / 1000f)
                            sleepMs < 0 -> "El PC se para al acabar la canción"
                            else -> "Temporizador del PC"
                        },
                        color = if (sleepMs != 0L) SpotifyGreen else Color.White, fontWeight = FontWeight.SemiBold
                    )
                }
                androidx.compose.material3.DropdownMenu(sleepMenu, { sleepMenu = false }) {
                    listOf(15, 30, 45, 60, 90).forEach { m ->
                        androidx.compose.material3.DropdownMenuItem({ Text("$m minutos") }, onClick = { sleepMenu = false; send("sleep") { put("value", m) } })
                    }
                    androidx.compose.material3.DropdownMenuItem({ Text("Al acabar la canción") }, onClick = { sleepMenu = false; send("sleep") { put("value", -1) } })
                    if (sleepMs != 0L) androidx.compose.material3.DropdownMenuItem({ Text("Desactivar") }, onClick = { sleepMenu = false; send("sleep") { put("value", 0) } })
                }
            }
            // Poner el PC en pantalla completa (portada grande y letra), útil con el PC conectado a la tele
            Spacer(Modifier.height(4.dp))
            androidx.compose.material3.TextButton(onClick = { send("ui") { put("value", "nowplaying"); put("tab", 0) } }) {
                Icon(Icons.Default.Computer, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Ver en grande en el PC (con la letra)", color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
            }
            // A continuación en el PC (toca una para saltar a ella)
            val upNext = state?.optJSONArray("upNext")
            if (upNext != null && upNext.length() > 0) {
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.03f)))).padding(vertical = 6.dp)
                ) {
                    Text("A continuación en el PC", color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    for (i in 0 until upNext.length()) {
                        val n = upNext.optJSONObject(i) ?: continue
                        Row(
                            Modifier.fillMaxWidth().clickable { send("jump") { put("value", i + 1) } }.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))) {
                                AsyncImage(n.optString("th"), null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).graphicsLayer { scaleX = 1.34f; scaleY = 1.34f })
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(n.optString("t"), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(n.optString("a"), color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Barra fina como las del reproductor (bolita blanca, sin cortes). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RemoteSlider(value: Float, active: Color, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val colors = SliderDefaults.colors(
        thumbColor = Color.White, activeTrackColor = active, inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent
    )
    Slider(
        value = value, onValueChange = onChange, onValueChangeFinished = onDone, colors = colors,
        modifier = Modifier.fillMaxWidth(),
        thumb = { Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White)) },
        track = { st ->
            SliderDefaults.Track(sliderState = st, colors = colors, drawStopIndicator = null, drawTick = { _, _ -> }, thumbTrackGapSize = 0.dp, modifier = Modifier.height(4.dp))
        }
    )
}
