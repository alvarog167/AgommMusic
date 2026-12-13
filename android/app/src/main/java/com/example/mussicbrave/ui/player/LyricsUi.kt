package com.example.mussicbrave.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.bounceClick

/** Estado de carga de la letra. */
sealed class LyricsState {
    data object Loading : LyricsState()
    data object NotFound : LyricsState()
    data class Loaded(val lyrics: Lyrics) : LyricsState()
}

/** Tarjeta de letra dentro del reproductor: muestra la línea actual y la siguiente. */
@Composable
fun LyricsPreviewCard(
    state: LyricsState,
    controller: PlayerController,
    accent: Color,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background = lerp(accent, Color.Black, 0.35f)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .bounceClick(0.98f, onOpen)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("Letra", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        when (state) {
            LyricsState.Loading -> Text("Buscando la letra…", color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
            LyricsState.NotFound -> Text("No hay letra disponible para esta canción", color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
            is LyricsState.Loaded -> {
                val lyrics = state.lyrics
                if (lyrics.isSynced) {
                    val positionMs = (rememberPlaybackPosition(controller) * 1000).toLong()
                    val index = lyrics.currentIndex(positionMs)
                    val current = lyrics.synced.getOrNull(index)?.text?.ifBlank { "♪" } ?: "♪"
                    val next = lyrics.synced.getOrNull(index + 1)?.text.orEmpty()
                    Text(current, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (next.isNotBlank()) {
                        Text(next, color = Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(
                        lyrics.plain.lineSequence().filter { it.isNotBlank() }.take(2).joinToString("\n"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Letra a pantalla completa. Si está sincronizada avanza sola; tocar una línea salta a ese momento. */
@Composable
fun LyricsFullScreen(
    song: Song,
    lyrics: Lyrics,
    controller: PlayerController,
    accent: Color,
    onClose: () -> Unit
) {
    val background = lerp(accent, Color.Black, 0.3f)
    Box(
        Modifier
            .fillMaxSize()
            .background(background)
            .clickable(enabled = false) {} // evita que los toques pasen al reproductor
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.KeyboardArrowDown, "Cerrar letra", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.size(48.dp))
            }

            if (lyrics.isSynced) {
                Text(
                    "Mantén pulsada una línea para compartirla",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                SyncedLyricsList(lyrics, controller, Modifier.weight(1f), song)
            } else {
                Text(
                    lyrics.plain,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    lineHeight = 32.sp,
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                )
            }
        }
    }
}

@Composable
private fun SyncedLyricsList(lyrics: Lyrics, controller: PlayerController, modifier: Modifier, song: Song) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val positionMs = (rememberPlaybackPosition(controller) * 1000).toLong()
    val current = lyrics.currentIndex(positionMs)
    val listState = rememberLazyListState()
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp

    // Mantenemos la línea actual en el tercio superior de la pantalla
    LaunchedEffect(current) {
        if (current >= 0) listState.animateScrollToItem((current - 2).coerceAtLeast(0))
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = screenHeight / 2),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        itemsIndexed(lyrics.synced) { index, line ->
            val isCurrent = index == current
            val isPast = index < current
            val color by animateColorAsState(
                when {
                    isCurrent -> Color.White
                    isPast -> Color.White.copy(alpha = 0.55f)
                    else -> Color.Black.copy(alpha = 0.45f)
                },
                tween(300),
                label = "lyricColor"
            )
            val scale by animateFloatAsState(if (isCurrent) 1.04f else 1f, tween(300), label = "lyricScale")
            Text(
                line.text.ifBlank { "♪" },
                color = color,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 26.sp,
                lineHeight = 34.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }
                    .combinedClickable(
                        onClick = { controller.seek(line.timeMs / 1000f) },
                        onLongClick = {
                            // Esa línea y la siguiente (como hace Spotify)
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            val picked = lyrics.synced.drop(index).map { it.text }.filter { it.isNotBlank() }.take(2)
                            if (picked.isNotEmpty()) scope.launch { com.example.mussicbrave.ui.ShareCard.shareLyrics(context, song, picked) }
                        }
                    )
            )
        }
    }
}
