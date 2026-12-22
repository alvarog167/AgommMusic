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

// ---------------------------------------------------------------------------------------------
// Mini reproductor
// ---------------------------------------------------------------------------------------------

/** Pasa lo que suena al PC vinculado (misma canción y segundo) y pausa el móvil. */
fun handOffToPc(ctx: android.content.Context, controller: PlayerController, scope: kotlinx.coroutines.CoroutineScope, onDone: () -> Unit = {}) {
    scope.launch {
        val queue = controller.queue
        val idx = controller.currentIndex
        val pos = controller.currentPositionMs
        val ok = com.example.mussicbrave.PcLink.playOnPc(ctx, queue.drop(idx), 0, controller.source.ifBlank { "Desde el móvil" }, pos)
        if (ok) {
            controller.pause()
            android.widget.Toast.makeText(ctx, "Sonando en " + com.example.mussicbrave.PcLink.linkedName, android.widget.Toast.LENGTH_SHORT).show()
        } else {
            android.widget.Toast.makeText(ctx, "No llego al PC: ¿está AgommMusic abierta en el PC?", android.widget.Toast.LENGTH_SHORT).show()
        }
        onDone()
    }
}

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

// ---------------------------------------------------------------------------------------------
// Reproductor a pantalla completa
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen(
    controller: PlayerController,
    library: LibraryState,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onGoToArtist: (artistName: String) -> Unit,
    onMore: (Song) -> Unit,
    onShare: (Song) -> Unit = {}
) {
    val song = controller.currentSong ?: return
    val dominant = rememberDominantColor(song.thumbnailUrl)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThreshold = with(density) { 140.dp.toPx() }
    val scrollState = rememberScrollState()
    var dragY by remember { mutableFloatStateOf(0f) }
    var showLyrics by remember { mutableStateOf(false) }
    // Modo vídeo: el videoclip en lugar de la portada (el audio no se corta)
    // (si al volver a abrirlo sigue sonando el audio del videoclip, se ve el videoclip)
    var videoMode by rememberSaveable { mutableStateOf(controller.clip != null) }
    // La dirección del videoclip, pedida ya: al pulsar «Ver videoclip» sale al momento
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(song.id) {
        com.example.mussicbrave.playback.VideoFinder.init(appContext)
        com.example.mussicbrave.playback.VideoFinder.prepare(song.id)
    }

    // Fondo "vivo": dos manchas de luz del color de la portada que se mueven despacio
    // y laten más cuando suena la música
    val ambient = rememberInfiniteTransition(label = "ambient")
    val drift by ambient.animateFloat(
        0f, 1f, infiniteRepeatable(tween(16_000, easing = LinearEasing)), label = "drift"
    )
    val breathe by ambient.animateFloat(
        0.92f, 1.08f, infiniteRepeatable(tween(2_400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe"
    )
    val glowStrength by animateFloatAsState(if (controller.isPlaying) 1f else 0.45f, tween(900), label = "glow")
    val animatedDominant by animateColorAsState(dominant, tween(900), label = "dominant")

    // Doble toque en la portada = me gusta (con un corazón que aparece de golpe)
    var heartBurst by remember { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(0f) }
    LaunchedEffect(heartBurst) {
        if (heartBurst > 0) {
            heartScale.snapTo(0.3f)
            heartScale.animateTo(1.15f, spring(dampingRatio = 0.45f, stiffness = 500f))
            kotlinx.coroutines.delay(350)
            heartScale.animateTo(0f, tween(220))
        }
    }

    val artScale by animateFloatAsState(
        targetValue = if (controller.isPlaying) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f),
        label = "artScale"
    )

    // Letra: esperamos como mucho 2 s a conocer la duración real (para elegir la versión mejor
    // sincronizada) y a la vez se prepara la de la siguiente canción, para que salga al instante
    val lyricsState by produceState<LyricsState>(LyricsState.Loading, song.id, controller.clip) {
        value = LyricsState.Loading
        controller.queue.getOrNull(controller.currentIndex + 1)?.let { LyricsRepository.prefetch(it) }
        val clip = controller.clip
        if (clip == null) withTimeoutOrNull(2_000) { snapshotFlow { controller.duration }.first { it > 0f } }
        val seconds = if (clip == null) controller.duration else com.example.mussicbrave.playback.VideoFinder.known(song.id)?.songSeconds?.toFloat() ?: 0f
        // Los tiempos son los de la canción: con el audio del videoclip no cuadran, así que sale sin ellos
        val lyrics = LyricsRepository.lyricsFor(song, seconds)?.let { l ->
            if (clip != null && l.isSynced) com.example.mussicbrave.Lyrics(emptyList(), l.plain.ifBlank { l.synced.joinToString("\n") { it.text } }) else l
        }
        value = lyrics?.let { LyricsState.Loaded(it) } ?: LyricsState.NotFound
    }
    LaunchedEffect(song.id) { showLyrics = false }

    // Bajar para cerrar cuando el contenido está arriba del todo; si no, se hace scroll normal
    val dismissConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (dragY > 0f && available.y < 0f) {
                    val newY = (dragY + available.y).coerceAtLeast(0f)
                    val consumed = newY - dragY
                    dragY = newY
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    dragY += available.y
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragY <= 0f) return Velocity.Zero
                if (dragY > dismissThreshold || available.y > 2500f) {
                    onClose()
                } else {
                    animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.75f)) { value, _ -> dragY = value }
                }
                return available
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragY }
            .background(Color(0xFF0E0E0E))
    ) {
        // Altura de la "página" principal: dejamos asomar la tarjeta de letra por abajo
        val pageHeight = maxHeight - 64.dp

        Column(
            Modifier
                .fillMaxSize()
                .nestedScroll(dismissConnection)
                .verticalScroll(scrollState)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(pageHeight)
                    .drawBehind {
                        drawRect(
                            Brush.verticalGradient(
                                0f to animatedDominant,
                                0.6f to lerp(animatedDominant, Color.Black, 0.55f),
                                1f to Color(0xFF0E0E0E)
                            )
                        )
                        val angle = drift * 2f * PI.toFloat()
                        val w = size.width
                        val h = size.height
                        val light = lerp(animatedDominant, Color.White, 0.35f)
                        val deep = lerp(animatedDominant, Color(0xFF6A00FF), 0.25f)
                        drawCircle(
                            Brush.radialGradient(
                                listOf(light.copy(alpha = 0.5f * glowStrength), Color.Transparent),
                                center = Offset(w * (0.5f + 0.32f * cos(angle)), h * (0.28f + 0.1f * sin(angle))),
                                radius = w * 0.75f * breathe
                            ),
                            radius = w * 0.75f * breathe,
                            center = Offset(w * (0.5f + 0.32f * cos(angle)), h * (0.28f + 0.1f * sin(angle)))
                        )
                        drawCircle(
                            Brush.radialGradient(
                                listOf(deep.copy(alpha = 0.42f * glowStrength), Color.Transparent),
                                center = Offset(w * (0.5f - 0.35f * cos(angle * 0.7f)), h * (0.5f - 0.12f * sin(angle * 0.7f))),
                                radius = w * 0.7f * (2f - breathe)
                            ),
                            radius = w * 0.7f * (2f - breathe),
                            center = Offset(w * (0.5f - 0.35f * cos(angle * 0.7f)), h * (0.5f - 0.12f * sin(angle * 0.7f)))
                        )
                    }
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp)
            ) {
                // Barra superior
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.KeyboardArrowDown, "Cerrar", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "REPRODUCIENDO DESDE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 12.sp
                        )
                        Text(
                            controller.source.ifBlank { "Tu música" },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                    IconButton(onClick = { videoMode = !videoMode; if (!videoMode) controller.useSongs(current = true) }) {
                        Icon(
                            if (videoMode) Icons.Default.Image else Icons.Default.OndemandVideo,
                            if (videoMode) "Ver portada" else "Ver videoclip",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { onMore(song) }) {
                        Icon(Icons.Default.MoreHoriz, "Opciones", tint = Color.White)
                    }
                }

                Spacer(Modifier.weight(1f))

                // Portada (se puede deslizar a los lados para cambiar de canción)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .artworkSwipe(onNext = { controller.next() }, onPrevious = { controller.previous() })
                        .pointerInput(song.id) {
                            detectTapGestures(onDoubleTap = {
                                if (!library.isLiked(song.id)) library.toggleLike(song)
                                heartBurst++
                            })
                        }
                        .semantics { contentDescription = "Portada. Toca dos veces para añadir a Me gusta" },
                    contentAlignment = Alignment.Center
                ) {
                    if (videoMode) VideoSurface(
                        song, controller,
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                    ) else AnimatedContent(
                        targetState = song,
                        transitionSpec = {
                            val dir = controller.direction
                            (slideInHorizontally(tween(380)) { it * dir } + fadeIn(tween(300))) togetherWith
                                (slideOutHorizontally(tween(380)) { -it * dir } + fadeOut(tween(250)))
                        },
                        label = "artwork"
                    ) { s ->
                        Artwork(
                            url = hiResThumbnail(s.thumbnailUrl),
                            fallbackUrl = s.thumbnailUrl,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = artScale
                                    scaleY = artScale
                                }
                                // Sombra teñida del color de la portada: la carátula "brilla" sobre el fondo
                                .shadow(28.dp, RoundedCornerShape(8.dp), ambientColor = dominant, spotColor = dominant)
                        )
                    }
                    if (heartScale.value > 0f) {
                        Icon(
                            Icons.Default.Favorite, null,
                            tint = Color.White,
                            modifier = Modifier
                                .size(110.dp)
                                .graphicsLayer {
                                    scaleX = heartScale.value
                                    scaleY = heartScale.value
                                    alpha = heartScale.value.coerceIn(0f, 1f)
                                }
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                // Título + me gusta
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(
                        targetState = song,
                        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                        modifier = Modifier.weight(1f),
                        label = "title"
                    ) { s ->
                        Column {
                            Text(
                                s.title,
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee()
                            )
                            // Cada artista es un enlace a su perfil
                            com.example.mussicbrave.ui.components.ArtistNames(
                                s.artist,
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 16.sp,
                                onArtist = onGoToArtist
                            )
                        }
                    }
                    LikeButton(
                        liked = library.isLiked(song.id),
                        onToggle = { library.toggleLike(song) },
                        size = 28.dp,
                        inactiveTint = Color.White
                    )
                }

                Spacer(Modifier.height(14.dp))

                PlaybackSeekBar(controller, dominant)

                Spacer(Modifier.height(8.dp))

                // Controles
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Aleatorio → aleatorio inteligente (✨) → apagado, como en Spotify
                    Box(
                        Modifier
                            .size(48.dp)
                            .bounceClick(0.8f) { controller.cycleShuffle() }
                            .semantics {
                                contentDescription = "Aleatorio"
                                stateDescription = when {
                                    controller.smartShuffle -> "Aleatorio inteligente"
                                    controller.shuffle -> "Activado"
                                    else -> "Desactivado"
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        com.example.mussicbrave.ui.components.ShuffleGlyph(
                            active = controller.shuffle,
                            smart = controller.smartShuffle,
                            inactiveTint = Color.White.copy(alpha = 0.8f),
                            size = 26.dp,
                            showDot = true
                        )
                    }
                    ControlIcon(Icons.Default.SkipPrevious, "Anterior", 42.dp) { controller.previous() }
                    PlayCircleButton(
                        isPlaying = controller.isPlaying,
                        onClick = { controller.togglePlayPause() },
                        size = 68.dp,
                        containerColor = Color.White,
                        contentColor = Color.Black
                    )
                    ControlIcon(Icons.Default.SkipNext, "Siguiente", 42.dp) { controller.next() }
                    ToggleIcon(
                        if (controller.repeat) com.example.mussicbrave.ui.components.AppIcons.RepeatOne else com.example.mussicbrave.ui.components.AppIcons.Repeat,
                        "Repetir",
                        controller.repeat
                    ) { controller.repeat = !controller.repeat }
                }

                Spacer(Modifier.height(10.dp))

                // Fila inferior: estado de carga, temporizador, letra y cola
                val sleepState by SleepTimer.state.collectAsState()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedVisibility(
                        visible = !(controller.isBuffering && controller.isPlaying),
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        IconButton(onClick = { onShare(song) }) {
                            Icon(Icons.Default.Share, "Compartir", tint = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    AnimatedVisibility(
                        visible = controller.isBuffering && controller.isPlaying,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Cargando…", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // Pasar lo que suena al PC (como "Conectar a un dispositivo" de Spotify)
                    if (com.example.mussicbrave.PcLink.linkedName != null) {
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        var sending by remember { mutableStateOf(false) }
                        IconButton(onClick = {
                            if (sending) return@IconButton
                            sending = true
                            handOffToPc(ctx, controller, scope) { sending = false }
                        }) {
                            if (sending) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            else Icon(androidx.compose.material.icons.Icons.Default.Computer, "Escuchar en el PC", tint = Color.White.copy(alpha = 0.85f))
                        }
                    }
                    SleepTimerButton(sleepState, onOpenSleepTimer)
                    IconButton(
                        onClick = { if (lyricsState is LyricsState.Loaded) showLyrics = true },
                        enabled = lyricsState is LyricsState.Loaded
                    ) {
                        Icon(
                            Icons.Default.Lyrics, "Letra",
                            tint = if (lyricsState is LyricsState.Loaded) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.3f)
                        )
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, "Cola", tint = Color.White.copy(alpha = 0.85f))
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // ---------------- Debajo: letra, a continuación y artista ----------------
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LyricsPreviewCard(
                    state = lyricsState,
                    controller = controller,
                    accent = dominant,
                    onOpen = { if (lyricsState is LyricsState.Loaded) showLyrics = true }
                )
                UpNextCard(controller, onOpenQueue)
                ArtistCard(song, dominant) { onGoToArtist(com.example.mussicbrave.primaryArtist(song.artist)) }
                Spacer(Modifier.navigationBarsPadding().height(24.dp))
            }
        }

        // Letra a pantalla completa
        AnimatedVisibility(
            visible = showLyrics && lyricsState is LyricsState.Loaded,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            (lyricsState as? LyricsState.Loaded)?.let { loaded ->
                BackHandler { showLyrics = false }
                LyricsFullScreen(song, loaded.lyrics, controller, dominant) { showLyrics = false }
            }
        }
    }
}

/** Deslizar la portada a izquierda/derecha cambia de canción (como en Spotify). */
private fun Modifier.artworkSwipe(onNext: () -> Unit, onPrevious: () -> Unit): Modifier = composed {
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    this
        .graphicsLayer { translationX = offsetX.value * 0.6f }
        .pointerInput(Unit) {
            val threshold = size.width * 0.22f
            detectHorizontalDragGestures(
                onDragEnd = {
                    scope.launch {
                        when {
                            offsetX.value < -threshold -> onNext()
                            offsetX.value > threshold -> onPrevious()
                        }
                        offsetX.animateTo(0f, spring(dampingRatio = 0.8f))
                    }
                },
                onDragCancel = { scope.launch { offsetX.animateTo(0f) } },
                onHorizontalDrag = { change, delta ->
                    change.consume()
                    scope.launch { offsetX.snapTo(offsetX.value + delta) }
                }
            )
        }
}

@Composable
private fun SleepTimerButton(state: SleepTimer.State, onClick: () -> Unit) {
    val active = state !is SleepTimer.State.Off
    // Minutos restantes, refrescado cada pocos segundos
    val label by produceState<String?>(null, state) {
        while (true) {
            value = when (state) {
                is SleepTimer.State.At -> {
                    val minutes = ((state.endsAtMs - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)
                    "$minutes min"
                }
                SleepTimer.State.EndOfSong -> "Fin"
                SleepTimer.State.Off -> null
            }
            delay(5_000)
        }
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .bounceClick(0.9f, onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Bedtime, "Temporizador",
            tint = if (active) SpotifyGreen else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(22.dp)
        )
        AnimatedVisibility(visible = label != null) {
            Text(
                label.orEmpty(),
                color = SpotifyGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun UpNextCard(controller: PlayerController, onOpenQueue: () -> Unit) {
    val upcoming = controller.queue.drop(controller.currentIndex + 1).take(3)
    if (upcoming.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF242424))
            .padding(vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("A continuación", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(
                "Abrir cola",
                color = Color.White.copy(alpha = 0.7f),
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .clickable(onClick = onOpenQueue)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        upcoming.forEachIndexed { offset, next ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { controller.jumpTo(controller.currentIndex + 1 + offset) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(next.thumbnailUrl, Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(next.title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(next.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ArtistCard(song: Song, accent: Color, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF242424))
            .bounceClick(0.98f, onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            Artwork(song.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, lerp(accent, Color.Black, 0.6f))))
            )
            Text(
                "Sobre el artista",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                modifier = Modifier.padding(16.dp)
            )
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(primaryArtist(song.artist), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Ver perfil, discografía y populares", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
            Text(
                "Ver artista",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun ControlIcon(icon: ImageVector, description: String, size: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size + 12.dp)
            .bounceClick(0.8f, onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(size))
    }
}

@Composable
private fun ToggleIcon(icon: ImageVector, description: String, active: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(if (active) SpotifyGreen else Color.White.copy(alpha = 0.8f), label = "toggleTint")
    val dotSize by animateDpAsState(if (active) 4.dp else 0.dp, label = "toggleDot")
    Column(
        Modifier
            .size(48.dp)
            .bounceClick(0.8f, onClick)
            .semantics { stateDescription = if (active) "Activado" else "Desactivado" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(SpotifyGreen)
        )
    }
}

@Composable
private fun PlaybackSeekBar(controller: PlayerController, accent: Color = Color.White) {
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

// Animaciones de apertura/cierre del reproductor completo
val NowPlayingEnter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(200))
val NowPlayingExit = slideOutVertically(tween(300)) { it } + fadeOut(tween(250))
