package com.example.mussicbrave.ui.player

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.Song
import com.example.mussicbrave.formatTime
import com.example.mussicbrave.playback.SleepTimer
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.LikeButton
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun PlaybackSeekBar(controller: PlayerController, accent: Color = Color.White) {
    SeekBar(
        position = rememberPlaybackPosition(controller),
        duration = controller.duration,
        onSeek = { controller.seek(it) },
        playing = controller.isPlaying,
        buffering = controller.isBuffering,
        accent = accent
    )
}

/**
 * Barra de reproducción animada:
 *  - lo escuchado es una onda que se mueve mientras suena (y se aplana al pausar),
 *    con degradado del color de la portada al blanco;
 *  - al arrastrar, el punto crece con rebote, vibra un poco y una burbuja muestra el minuto;
 *  - mientras carga, un brillo recorre la parte pendiente.
 */
@Composable
fun SeekBar(
    position: Float,
    duration: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    buffering: Boolean = false,
    accent: Color = Color.White
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val currentDuration by rememberUpdatedState(duration)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()

    // Avance suave entre actualizaciones de posición (sin saltos)
    val target = when {
        dragging -> dragFraction
        duration > 0f -> (position / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val smooth by animateFloatAsState(target, if (dragging) snap() else tween(450, easing = LinearEasing), label = "seekSmooth")
    val fraction = if (dragging) dragFraction else smooth

    val waves = rememberInfiniteTransition(label = "seekWave")
    val phase by waves.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(1_300, easing = LinearEasing)), label = "phase")
    val shimmer by waves.animateFloat(-0.3f, 1.3f, infiniteRepeatable(tween(1_200, easing = FastOutSlowInEasing)), label = "shimmer")
    val amplitude by animateDpAsState(if (playing && !dragging) 3.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 120f), label = "amp")
    val thumbRadius by animateDpAsState(if (dragging) 10.dp else 6.dp, spring(dampingRatio = 0.45f, stiffness = 500f), label = "thumb")
    val bubble by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "bubble")
    val start = lerp(accent, Color.White, 0.35f)

    Column(modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .semantics { contentDescription = "Posición de la canción: " + formatTime(position) + " de " + formatTime(duration) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        currentOnSeek(f * currentDuration)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        },
                        onDragEnd = {
                            dragging = false
                            currentOnSeek(dragFraction * currentDuration)
                        },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    )
                }
        ) {
            val cy = size.height / 2f
            val stroke = 4.dp.toPx()
            val x = size.width * fraction
            val amp = amplitude.toPx()

            // Parte pendiente (y brillo mientras carga)
            drawLine(Color.White.copy(alpha = 0.22f), Offset(x, cy), Offset(size.width, cy), stroke, cap = StrokeCap.Round)
            if (buffering) {
                val sx = size.width * shimmer
                val from = maxOf(x, sx - 120f)
                val to = minOf(size.width, sx + 120f)
                if (to > from) {
                    drawLine(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                            startX = sx - 120f, endX = sx + 120f
                        ),
                        Offset(from, cy), Offset(to, cy), stroke, cap = StrokeCap.Round
                    )
                }
            }

            // Parte escuchada: onda animada con degradado
            if (x > 0f) {
                val brush = Brush.horizontalGradient(listOf(start, Color.White), startX = 0f, endX = x.coerceAtLeast(1f))
                if (amp < 0.3f) {
                    drawLine(brush, Offset(0f, cy), Offset(x, cy), stroke, cap = StrokeCap.Round)
                } else {
                    val wavelength = 30.dp.toPx()
                    val path = Path()
                    var px = 0f
                    path.moveTo(0f, cy + amp * sin(-phase))
                    while (px < x) {
                        px = minOf(px + 3f, x)
                        // La onda se aplana al llegar al punto para que no corte de golpe
                        val fade = ((x - px) / (wavelength * 0.6f)).coerceIn(0f, 1f)
                        path.lineTo(px, cy + amp * fade * sin(px / wavelength * 2f * PI.toFloat() - phase))
                    }
                    drawPath(path, brush, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }

            // Punto, con un halo que late mientras suena
            if (playing && !dragging) {
                drawCircle(Color.White.copy(alpha = 0.18f), radius = thumbRadius.toPx() * (1.6f + 0.3f * sin(phase)), center = Offset(x, cy))
            }
            drawCircle(if (dragging) SpotifyGreen else Color.White, radius = thumbRadius.toPx(), center = Offset(x, cy))

            // Burbuja con el minuto al arrastrar
            if (bubble > 0.01f) {
                val label = textMeasurer.measure(
                    formatTime(dragFraction * duration),
                    androidx.compose.ui.text.TextStyle(color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                )
                val w = label.size.width + 20.dp.toPx()
                val h = label.size.height + 8.dp.toPx()
                val bx = (x - w / 2f).coerceIn(0f, size.width - w)
                val by = cy - thumbRadius.toPx() - 10.dp.toPx() - h
                scale(bubble, pivot = Offset(x, cy)) {
                    drawRoundRect(SpotifyGreen, Offset(bx, by), Size(w, h), CornerRadius(h / 2f))
                    drawText(label, topLeft = Offset(bx + 10.dp.toPx(), by + 4.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatTime(if (dragging) dragFraction * duration else position),
                color = if (dragging) SpotifyGreen else Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                fontWeight = if (dragging) FontWeight.Bold else FontWeight.Normal
            )
            Text(if (duration > 0f) formatTime(duration) else "-:--", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}
