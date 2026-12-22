package com.example.mussicbrave.ui.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.core.snap
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Computer
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.composed
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Velocity
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.playback.SleepTimer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.SystemClock
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Song
import com.example.mussicbrave.formatTime
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.LikeButton
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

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
                ) { url -> Artwork(url, Modifier.size(46.dp), RoundedCornerShape(8.dp)) }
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
                        song.artist,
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
                        androidx.compose.material.icons.Icons.Default.Computer, "Escuchar en el PC",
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
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playing) "Pausar" else "Reproducir",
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
    val position = rememberPlaybackPosition(controller)
    val fraction = if (controller.duration > 0f) (position / controller.duration).coerceIn(0f, 1f) else 0f
    Box(
        modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .drawWithContent {
                drawContent()
                drawRect(Color.White, size = Size(size.width * fraction, size.height))
            }
    )
}

/** Posición de reproducción que se actualiza en cada fotograma para que la barra avance sin tirones. */
@Composable
fun rememberPlaybackPosition(controller: PlayerController): Float {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(controller) {
        while (true) {
            if (controller.isPlaying) {
                withFrameMillis { now = SystemClock.elapsedRealtime() }
            } else {
                // En pausa basta con refrescar de vez en cuando (p. ej. tras mover la barra)
                delay(250)
                now = SystemClock.elapsedRealtime()
            }
        }
    }
    // Leemos "now" para que se vuelva a calcular en cada fotograma
    return now.let { controller.estimatedPosition() }
}
