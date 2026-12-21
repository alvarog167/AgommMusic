package com.agomm.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URLEncoder
import java.util.prefs.Preferences

/** Minirreproductor: ventanita siempre encima con portada, canción y controles. */
@Composable
fun MiniPlayer(onExpand: () -> Unit) {
    val song = Player.current
    val color = animatedCoverColor(song?.thumbnailUrl)
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(color, Color(0xFF121212))))) {
        Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(song?.thumbnailUrl, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(200)) }) { url ->
                Thumb(url, Modifier.size(84.dp), 8.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(song?.title ?: "Nada sonando", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song?.artist.orEmpty(), color = TextMain.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val dur = Player.durationMs
                WaveSeekBar(
                    if (dur > 0) Player.positionMs.toFloat() / dur else 0f, dur, Player.isPlaying, Modifier.fillMaxWidth(),
                    loading = Player.isLoading && Player.isPlaying, height = 16.dp
                ) { if (dur > 0) Player.seek((it * dur).toLong()) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ControlIcon(Icons.Default.SkipPrevious, "Anterior", 22.dp) { Player.previous() }
                    PlayCircleButton(Player.isPlaying, 34.dp) { Player.toggle() }
                    ControlIcon(Icons.Default.SkipNext, "Siguiente", 22.dp) { Player.next() }
                    Spacer(Modifier.weight(1f))
                    HoverIcon(Icons.Default.OpenInNew, "Volver a la ventana grande", tint = TextMain, size = 18.dp) { onExpand() }
                }
            }
        }
    }
}

/** Sugerencias de búsqueda (las de YouTube) y búsquedas recientes. */
object SearchHelp {
    private val prefs = Preferences.userRoot().node("agommmusic")
    var recent by mutableStateOf(prefs.get("recent_searches", "").split("\n").filter { it.isNotBlank() })
        private set

    fun remember(q: String) {
        val t = q.trim()
        if (t.length < 2) return
        recent = (listOf(t) + recent.filter { !it.equals(t, true) }).take(10)
        prefs.put("recent_searches", recent.joinToString("\n"))
    }

    fun forget(q: String) {
        recent = recent.filter { it != q }
        prefs.put("recent_searches", recent.joinToString("\n"))
    }

    suspend fun suggestions(q: String): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=es&q=" + URLEncoder.encode(q, "UTF-8")
            val body = com.agomm.music.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body!!.string() }
            val list = JSONArray(body).optJSONArray(1) ?: return@runCatching emptyList()
            (0 until list.length()).mapNotNull { list.optString(it).takeIf { s -> s.isNotBlank() } }.take(7)
        }.getOrDefault(emptyList())
    }
}


/** Minimizar y cerrar dentro del propio reproductor flotante (sin la barra de Windows). */
@Composable
fun MiniWindowButtons(onMinimize: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MiniWindowButton(androidx.compose.material.icons.Icons.Default.Remove, "Minimizar", Color.White.copy(alpha = 0.14f), onMinimize)
        MiniWindowButton(androidx.compose.material.icons.Icons.Default.Close, "Cerrar", Color(0xFFE5484D), onClose)
    }
}

@Composable
private fun MiniWindowButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, hoverColor: Color, onClick: () -> Unit) {
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bg by androidx.compose.animation.animateColorAsState(if (hovered) hoverColor else Color.Transparent, tween(150))
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(bg)
            .hoverable(source).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = Color.White.copy(alpha = if (hovered) 1f else 0.7f), modifier = Modifier.size(16.dp))
    }
}
