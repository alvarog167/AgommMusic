package com.example.mussicbrave.ui.player

import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.LikeButton
import com.example.mussicbrave.ui.components.rememberDominantColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.exp

val MiniPlayerHeight = 64.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    controller: PlayerController,
    library: LibraryState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val song = controller.currentSong ?: return
    val dominant = rememberDominantColor(song.thumbnailUrl)
    // Como la barra del PC: panel oscuro teñido del color de la portada, con borde fino
    val panel = Color(0xFF121212)
    val background = androidx.compose.ui.graphics.Brush.horizontalGradient(
        listOf(lerp(panel, dominant, 0.55f), lerp(panel, dominant, 0.2f), lerp(panel, dominant, 0.12f))
    )
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .height(MiniPlayerHeight)
            .shadow(10.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
            // Deslizar a izquierda/derecha para cambiar de canción, como en Spotify
            .pointerInput(Unit) {
                val threshold = size.width * 0.25f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            val value = offsetX.value
                            val width = size.width.toFloat()
                            when {
                                value < -threshold -> {
                                    offsetX.animateTo(-width, tween(160))
                                    controller.next()
                                    offsetX.snapTo(width * 0.5f)
                                    offsetX.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                                }
                                value > threshold -> {
                                    offsetX.animateTo(width, tween(160))
                                    controller.previous()
                                    offsetX.snapTo(-width * 0.5f)
                                    offsetX.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                                }
                                else -> offsetX.animateTo(0f, spring())
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, spring()) } },
                    onHorizontalDrag = { change, delta ->
                        change.consume()
                        scope.launch { offsetX.snapTo(offsetX.value + delta) }
                    }
                )
            }
            .clickable(onClick = onOpen)
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .graphicsLayer {
                        translationX = offsetX.value
                        alpha = 1f - (abs(offsetX.value) / (size.width.coerceAtLeast(1f))).coerceIn(0f, 0.8f)
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Al cambiar de canción la portada entra girando un poco (y la anterior se va)
                AnimatedContent(
                    targetState = song.thumbnailUrl,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.6f)) + fadeIn(tween(220))) togetherWith
                            (scaleOut(targetScale = 0.6f) + fadeOut(tween(150)))
                    },
                    label = "miniArt"
                ) { url -> if (com.example.mussicbrave.Stations.isOne(song.id)) com.example.mussicbrave.ui.components.StationLogo(url, Modifier.size(46.dp), RoundedCornerShape(8.dp)) else Artwork(url, Modifier.size(46.dp), RoundedCornerShape(8.dp)) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        song.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        com.example.mussicbrave.Stations.now?.text?.takeIf { com.example.mussicbrave.Stations.isOne(song.id) } ?: song.artist,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Como Spotify Connect: pasar la música al PC con un toque
            if (com.example.mussicbrave.PcLink.linkedName != null) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var sending by remember { mutableStateOf(false) }
                IconButton(onClick = { if (!sending) { sending = true; handOffToPc(ctx, controller, scope) { sending = false } } }) {
                    if (sending) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Icon(
                        Ico.SendToPc, tr("Escuchar en el PC"),
                        tint = if (com.example.mussicbrave.PcLink.online) Color(0xFF1ED760) else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            LikeButton(
                liked = library.isLiked(song.id),
                onToggle = { library.toggleLike(song) },
                inactiveTint = Color.White
            )
            IconButton(onClick = { controller.togglePlayPause() }) {
                AnimatedContent(
                    targetState = controller.isPlaying,
                    transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                    label = "miniPlay"
                ) { playing ->
                    Icon(
                        if (playing) Ico.Pause else Ico.PlayArrow,
                        contentDescription = if (playing) tr("Pausar") else tr("Reproducir"),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }

        // Barra de progreso fina en la parte inferior
        MiniProgressBar(controller, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun MiniProgressBar(controller: PlayerController, modifier: Modifier = Modifier) {
    val at = rememberProgress(controller, 5) // no llega a un punto cada vez
    Box(
        modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .drawWithContent {
                drawContent()
                drawRect(Color.White, size = Size(size.width * at.floatValue, size.height))
            }
    )
}

/**
 * Por dónde va la canción, de 0 a 1. Léelo al dibujar, no al componer. Avanza [fps] veces por segundo; si la mueven de
 * golpe, llega hasta allí deslizándose; y en pausa no gasta nada: solo vuelve a mirar si la mueven. En [second] deja el
 * segundo por el que va: al reproductor solo se le puede preguntar desde aquí.
 */
@Composable
fun rememberProgress(controller: PlayerController, fps: Int, second: MutableIntState? = null): MutableFloatState {
    fun real(): Float {
        val s = controller.estimatedPosition()
        second?.intValue = s.toInt()
        return if (controller.duration > 0f) (s / controller.duration).coerceIn(0f, 1f) else 0f
    }
    val at = remember(controller) { mutableFloatStateOf(real()) }
    // Más que esto es que la han movido
    val far = maxOf(0.004f, 3f / fps / controller.duration.coerceAtLeast(1f))
    LaunchedEffect(controller, controller.isPlaying, controller.jumps, controller.duration) {
        var last = withFrameNanos { it }
        while (true) {
            val gap = real() - at.floatValue
            if (abs(gap) < far) {
                at.floatValue += gap
                if (!controller.isPlaying) break
                last = nextFrame(fps, last)
            } else {
                val t = withFrameNanos { it }
                at.floatValue += gap * (1 - exp((last - t) / 1.2e8f)); last = t
            }
        }
        // Al parar, el reproductor aún tarda un poco en decir dónde se ha quedado
        delay(400)
        at.floatValue = real()
    }
    return at
}
