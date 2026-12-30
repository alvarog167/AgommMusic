package com.example.mussicbrave.ui.components

import com.example.mussicbrave.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.example.mussicbrave.playback.OfflineDownloads
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.theme.LikedGradientEnd
import com.example.mussicbrave.ui.theme.LikedGradientStart
import com.example.mussicbrave.ui.theme.SpotifyElevated
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyHighlight
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import com.example.mussicbrave.ui.theme.SpotifyTextSubdued
import kotlinx.coroutines.delay

// ---------- Modificadores de animación ----------

/** Efecto "rebote" al pulsar, como los botones y tarjetas de Spotify. */
fun Modifier.bounceClick(
    scaleDown: Float = 0.96f,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "bounce"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.clickable(interactionSource = interaction, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick) // TalkBack lo anuncia como botón
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.bounceCombinedClick(
    scaleDown: Float = 0.97f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "bounce"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.combinedClickable(
        interactionSource = interaction,
        indication = null,
        onLongClick = onLongClick,
        onClick = onClick
    )
}

private object EnterTracker {
    val seen = HashSet<String>()
}

/** Aparición escalonada (fade + desplazamiento) que solo se reproduce la primera vez que se ve el elemento. */
fun Modifier.enterAnimation(key: String, index: Int = 0): Modifier = composed {
    val alreadySeen = remember(key) { key in EnterTracker.seen }
    val progress = remember(key) { Animatable(if (alreadySeen) 1f else 0f) }
    LaunchedEffect(key) {
        if (!alreadySeen) {
            EnterTracker.seen += key
            delay(index.coerceAtMost(10) * 45L)
            progress.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 32.dp.toPx()
    }
}

fun Modifier.shimmer(): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "shimmerX"
    )
    background(
        Brush.linearGradient(
            colors = listOf(SpotifyElevated, Color(0xFF3A3A3A), SpotifyElevated),
            start = Offset(x * 600f, 0f),
            end = Offset(x * 600f + 600f, 200f)
        )
    )
}

// ---------- Portadas ----------

internal fun isLetterboxed(url: String) =
    url.contains("ytimg.com") && (url.contains("hqdefault") || url.contains("sddefault"))

fun hiResThumbnail(url: String) = url.replace("hqdefault", "sddefault")

/**
 * Portada cuadrada. Las miniaturas de YouTube vienen con franjas negras (4:3 con vídeo 16:9),
 * así que hacemos zoom para que parezcan carátulas de álbum.
 */
@Composable
fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
    fallbackUrl: String? = null
) {
    Box(modifier.clip(shape).background(SpotifyHighlight), contentAlignment = Alignment.Center) {
        if (url == null) {
            Icon(Ico.MusicNote, contentDescription = null, tint = SpotifyTextSubdued)
        } else {
            val zoom = if (isLetterboxed(url)) 1.34f else 1f
            // Muchos archivos del móvil no llevan portada: debajo, una nota
            if (url.startsWith("content:")) Icon(Ico.MusicNote, contentDescription = null, tint = SpotifyTextSubdued, modifier = Modifier.fillMaxSize(0.42f))
            // La grande no existe para todas: sin otra que poner, la de siempre
            val fallbackPainter = (fallbackUrl ?: url.takeIf { "sddefault" in it }?.replace("sddefault", "hqdefault"))?.let { rememberAsyncImagePainter(it) }
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                    }
            )
        }
    }
}

/** El logotipo de una emisora: entero (muchos son apaisados) y, si no tiene o no se puede cargar, el icono de la radio. */
@Composable
fun StationLogo(url: String, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(10.dp)) {
    var ready by androidx.compose.runtime.remember(url) { androidx.compose.runtime.mutableStateOf(false) }
    Box(modifier.clip(shape).background(if (ready) Color.White else Color(0xFF17404F)), contentAlignment = Alignment.Center) {
        if (!ready) Icon(Ico.Radio, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.fillMaxSize(0.42f))
        if (url.isNotEmpty()) AsyncImage(url, null, contentScale = ContentScale.Fit, onSuccess = { ready = true }, modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun GradientCover(
    colors: List<Color>,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
    iconSize: Dp = 24.dp
) {
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun LikedCover(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), iconSize: Dp = 24.dp) {
    GradientCover(listOf(LikedGradientStart, LikedGradientEnd), Ico.Favorite, modifier, shape, iconSize)
}

/** Mosaico 2x2 con las portadas de una playlist (o una sola si hay menos de 4). */
@Composable
fun MosaicCover(urls: List<String>, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp)) {
    when {
        urls.size >= 4 -> Column(modifier.clip(shape)) {
            Row(Modifier.weight(1f)) {
                Artwork(urls[0], Modifier.weight(1f).fillMaxSize(), RoundedCornerShape(0.dp))
                Artwork(urls[1], Modifier.weight(1f).fillMaxSize(), RoundedCornerShape(0.dp))
            }
            Row(Modifier.weight(1f)) {
                Artwork(urls[2], Modifier.weight(1f).fillMaxSize(), RoundedCornerShape(0.dp))
                Artwork(urls[3], Modifier.weight(1f).fillMaxSize(), RoundedCornerShape(0.dp))
            }
        }
        urls.isNotEmpty() -> Artwork(urls.first(), modifier, shape)
        else -> Artwork(null, modifier, shape)
    }
}

// ---------- Botones animados ----------

@Composable
fun LikeButton(
    liked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    inactiveTint: Color = SpotifyTextSecondary
) {
    val scale = remember { Animatable(1f) }
    val burst = remember { Animatable(1f) } // 0 → 1: partículas que salen del corazón
    val firstRun = remember { booleanArrayOf(true) }
    LaunchedEffect(liked) {
        if (firstRun[0]) {
            firstRun[0] = false
            return@LaunchedEffect
        }
        if (liked) {
            launch {
                burst.snapTo(0f)
                burst.animateTo(1f, tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            }
        }
        scale.animateTo(if (liked) 1.4f else 0.7f, tween(110))
        scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f))
    }
    val tint by animateColorAsState(if (liked) SpotifyGreen else inactiveTint, label = "likeTint")
    val haptics = LocalHapticFeedback.current
    IconButton(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onToggle()
        },
        modifier = modifier.drawBehind {
            val p = burst.value
            if (p >= 1f) return@drawBehind
            // Anillo de 8 puntitos verdes que se alejan y se desvanecen (como al dar "me gusta" en Spotify)
            val base = this.size.minDimension / 2f
            val radius = base * (0.35f + 0.75f * p)
            val dot = base * 0.09f * (1f - p * 0.6f)
            for (i in 0 until 8) {
                val angle = Math.toRadians(i * 45.0 + 22.5)
                drawCircle(
                    color = if (i % 2 == 0) SpotifyGreen else Color.White,
                    radius = dot,
                    center = center + androidx.compose.ui.geometry.Offset(
                        (kotlin.math.cos(angle) * radius).toFloat(),
                        (kotlin.math.sin(angle) * radius).toFloat()
                    ),
                    alpha = (1f - p).coerceIn(0f, 1f)
                )
            }
        }
    ) {
        Icon(
            if (liked) Ico.Favorite else Ico.FavoriteBorder,
            contentDescription = if (liked) tr("Quitar de Me gusta") else tr("Me gusta"),
            tint = tint,
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
        )
    }
}

@Composable
fun PlayCircleButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    containerColor: Color = SpotifyGreen,
    contentColor: Color = Color.Black
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier
            .size(size)
            .bounceClick(0.9f) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (scaleIn(initialScale = 0.5f) + fadeIn(tween(150))) togetherWith
                    (scaleOut(targetScale = 0.5f) + fadeOut(tween(100)))
            },
            label = "playIcon"
        ) { playing ->
            Icon(
                if (playing) Ico.Pause else Ico.PlayArrow,
                contentDescription = if (playing) tr("Pausar") else tr("Reproducir"),
                tint = contentColor,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

/** Barras de ecualizador animadas que indican la canción que está sonando. */
@Composable
fun EqualizerIcon(playing: Boolean, modifier: Modifier = Modifier, color: Color = SpotifyGreen) {
    val clock = com.example.mussicbrave.ui.player.rememberTicker(playing, 15)
    Canvas(modifier.size(14.dp)) {
        val barWidth = size.width / 5f
        // Cada una sube y baja a su aire
        fun swing(ms: Int, from: Float, to: Float): Float { val x = clock.value % (2 * ms) / ms.toFloat(); return from + (to - from) * if (x < 1) x else 2 - x }
        for (i in 0..2) {
            val h = if (!playing) 0.3f else when (i) { 0 -> swing(420, 0.25f, 1f); 1 -> swing(330, 0.9f, 0.2f); else -> swing(540, 0.45f, 1f) }
            drawRect(
                color = color,
                topLeft = Offset(i * 2 * barWidth, size.height * (1f - h)),
                size = Size(barWidth, size.height * h)
            )
        }
    }
}

// ---------- Elementos de lista ----------

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 23.sp,
        fontWeight = FontWeight.ExtraBold,
        color = Color.White,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 12.dp)
    )
}

@Composable
fun SongRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = song.artist,
    number: Int? = null,
    /** Eligiendo varias: si esta está elegida (null = no se está eligiendo). */
    picked: Boolean? = null,
    /** Deslizar hacia la izquierda la quita (solo en tus playlists). */
    onRemove: (() -> Unit)? = null
) {
    val titleColor by animateColorAsState(if (isCurrent) SpotifyGreen else Color.White, label = "rowTitle")
    // Como en Spotify: deslizar la canción hacia la derecha la añade a la cola
    val addToQueue = LocalAddToQueue.current.takeIf { picked == null }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.toPx() }
    var armed by remember { mutableStateOf(false) }
    val remove by androidx.compose.runtime.rememberUpdatedState(onRemove.takeIf { picked == null })
    // Desde el borde derecho, deslizar es el gesto de «atrás» de Android
    val edge = with(androidx.compose.ui.platform.LocalDensity.current) { maxOf(WindowInsets.systemGestures.getRight(this, androidx.compose.ui.unit.LayoutDirection.Ltr), 20.dp.roundToPx()) }
    Box(modifier.fillMaxWidth()) {
        if (offset.value < -1f) {
            val red = Color(0xFFD64545)
            Box(
                Modifier.matchParentSize().background(if (armed) red else red.copy(alpha = 0.55f)).padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    Ico.Delete, tr("Quitar de esta playlist"), tint = Color.White,
                    modifier = Modifier.graphicsLayer {
                        val p = (-offset.value / threshold).coerceIn(0f, 1f)
                        scaleX = 0.6f + 0.4f * p
                        scaleY = 0.6f + 0.4f * p
                    }
                )
            }
        }
        if (offset.value > 1f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(if (armed) SpotifyGreen else SpotifyGreen.copy(alpha = 0.55f))
                    .padding(start = 24.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    Ico.PlaylistAdd, tr("Añadir a la cola"), tint = Color.Black,
                    modifier = Modifier.graphicsLayer {
                        val p = (offset.value / threshold).coerceIn(0f, 1f)
                        scaleX = 0.6f + 0.4f * p
                        scaleY = 0.6f + 0.4f * p
                    }
                )
            }
        }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = offset.value }
            .background(if (offset.value > 1f || offset.value < -1f) Color(0xFF121212) else Color.Transparent)
            .then(
                if (addToQueue == null) Modifier else Modifier.pointerInput(song.id) {
                    var fromEdge = false
                    detectHorizontalDragGestures(
                        onDragStart = { fromEdge = it.x > size.width - edge },
                        onDragEnd = {
                            if (offset.value >= threshold) {
                                addToQueue(song)
                            }
                            val go = remove.takeIf { offset.value <= -threshold }
                            armed = false
                            if (go != null) {
                                scope.launch {
                                    offset.animateTo(-size.width.toFloat(), androidx.compose.animation.core.tween(160))
                                    go()
                                    kotlinx.coroutines.delay(500)
                                    offset.snapTo(0f)
                                }
                                return@detectHorizontalDragGestures
                            }
                            scope.launch { offset.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.7f)) }
                        },
                        onDragCancel = {
                            armed = false
                            scope.launch { offset.animateTo(0f) }
                        }
                    ) { change, dragAmount ->
                        val next = (offset.value + dragAmount * if (kotlin.math.abs(offset.value) > threshold) 0.35f else 1f).coerceAtLeast(if (remove == null || fromEdge) 0f else -size.width.toFloat())
                        if (next != 0f) change.consume()
                        val nowArmed = kotlin.math.abs(next) >= threshold
                        if (nowArmed && !armed) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        armed = nowArmed
                        scope.launch { offset.snapTo(next) }
                    }
                }
            )
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .bounceCombinedClick(0.98f, onLongClick = if (picked == null) onMore else onClick, onClick = onClick)
            .background(if (picked == true) Color.White.copy(alpha = 0.1f) else Color.Transparent)
            .padding(start = 8.dp, end = 0.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Como en el PC: número (o barritas si suena), portada pequeña redondeada, título y artista
        if (number != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                if (picked != null) PickMark(picked)
                else if (isCurrent) EqualizerIcon(isPlaying)
                else Text(number.toString(), color = SpotifyTextSecondary, fontSize = 14.sp)
            }
            Spacer(Modifier.width(10.dp))
        }
        Artwork(song.thumbnailUrl, Modifier.size(46.dp), RoundedCornerShape(6.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent && number == null) {
                    EqualizerIcon(isPlaying)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = song.title,
                    color = titleColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(1.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.id in LocalDownloadedIds.current) {
                    Icon(AppIcons.Downloaded, tr("Descargada"), tint = SpotifyGreen, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = subtitle,
                    color = SpotifyTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        // El corazón a la derecha (solo si te gusta), como en el PC
        if (isLiked) {
            Icon(Ico.Favorite, tr("Te gusta"), tint = SpotifyGreen, modifier = Modifier.padding(horizontal = 4.dp).size(18.dp))
        }
        if (picked != null) Spacer(Modifier.size(48.dp))
        else IconButton(onClick = onMore) {
            Icon(Ico.MoreHoriz, contentDescription = tr("Más opciones"), tint = SpotifyTextSecondary)
        }
    }
    }
}

/** Acción "añadir a la cola" para el gesto de deslizar de [SongRow] (la da la app; null = sin gesto). */
val LocalAddToQueue = androidx.compose.runtime.staticCompositionLocalOf<((Song) -> Unit)?> { null }

@Composable
fun SongRowSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(4.dp)).shimmer())
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(180.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).shimmer())
            Box(Modifier.width(110.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).shimmer())
        }
    }
}

@Composable
fun UserAvatar(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(Color(0xFFF573A0)),
        contentAlignment = Alignment.Center
    ) {
        // Tu inicial; sin @usuario elegido, la de la app
        Text(com.example.mussicbrave.Names.user.ifEmpty { null }?.let(com.example.mussicbrave.Friends::letter) ?: "A", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.45f).sp)
    }
}

@Composable
fun SpotifyChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val bg by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = 0.08f), tween(250), label = "chipBg")
    val fg by animateColorAsState(if (selected) Color.Black else Color.White, tween(250), label = "chipFg")
    Box(
        modifier
            .bounceClick(0.92f, onClick)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
            Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        }
    }
}

/** IDs de las canciones descargadas, disponibles en toda la interfaz. */
val LocalDownloadedIds = staticCompositionLocalOf<Set<String>> { emptySet() }

/**
 * Botón de descarga de una lista: contorno si no está descargada, anillo de progreso mientras se
 * descarga y círculo verde cuando todas las canciones están disponibles sin conexión.
 */
@Composable
fun DownloadButton(songs: List<Song>, onDownload: () -> Unit, onRemove: () -> Unit) {
    val downloaded = LocalDownloadedIds.current
    val progress by OfflineDownloads.progress.collectAsState()
    val ids = songs.map { it.id }
    val done = ids.isNotEmpty() && ids.all { it in downloaded }
    val pending = ids.filter { it in progress }
    val fraction = if (ids.isEmpty()) 0f else
        (ids.count { it in downloaded } + pending.sumOf { (progress[it] ?: 0f).toDouble() }.toFloat()) / ids.size

    Box(
        Modifier
            .size(48.dp)
            .bounceClick(0.85f) { if (done) onRemove() else if (pending.isEmpty()) onDownload() },
        contentAlignment = Alignment.Center
    ) {
        when {
            pending.isNotEmpty() -> {
                CircularProgressIndicator(
                    progress = { fraction },
                    color = SpotifyGreen,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(26.dp)
                )
                Icon(Ico.ArrowDownward, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
            done -> Icon(AppIcons.Downloaded, tr("Quitar descarga"), tint = SpotifyGreen, modifier = Modifier.size(28.dp))
            else -> Icon(AppIcons.Download, tr("Descargar"), tint = SpotifyTextSecondary, modifier = Modifier.size(28.dp))
        }
    }
}

/** Canciones descargadas (para la lista "Descargas"). */
val LocalDownloadedSongs = staticCompositionLocalOf<List<Song>> { emptyList() }

@Composable
fun DownloadsCover(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(6.dp), iconSize: Dp = 24.dp) {
    GradientCover(listOf(Color(0xFF148A08), Color(0xFF1ED760)), Ico.DownloadForOffline, modifier, shape, iconSize)
}

/** Icono de aleatorio: verde si está activo y con destello si es el aleatorio inteligente. */
@Composable
fun ShuffleGlyph(
    active: Boolean,
    smart: Boolean,
    inactiveTint: Color,
    size: Dp,
    showDot: Boolean = false
) {
    val tint by animateColorAsState(if (active) SpotifyGreen else inactiveTint, label = "shuffleTint")
    // El destello aparece con un pequeño giro y rebote
    val sparkle by animateFloatAsState(
        if (smart) 1f else 0f,
        spring(dampingRatio = 0.45f, stiffness = 300f),
        label = "sparkle"
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Icon(
                AppIcons.Shuffle,
                if (smart) tr("Aleatorio inteligente") else tr("Aleatorio"),
                tint = tint,
                modifier = Modifier.size(size)
            )
            if (sparkle > 0.01f) {
                Icon(
                    Ico.AutoAwesome, null, tint = SpotifyGreen,
                    modifier = Modifier
                        .size(size * 0.5f)
                        .align(Alignment.TopEnd)
                        .graphicsLayer {
                            translationX = size.toPx() * 0.25f
                            translationY = -size.toPx() * 0.2f
                            scaleX = sparkle
                            scaleY = sparkle
                            rotationZ = (1f - sparkle) * -180f
                        }
                )
            }
        }
        if (showDot) {
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .size(if (active) 4.dp else 0.dp)
                    .clip(CircleShape)
                    .background(SpotifyGreen)
            )
        }
    }
}

/**
 * Entrada en cascada para listas: cada fila aparece deslizándose hacia arriba un poco después de
 * la anterior. Solo la primera vez que se ve (al volver a ella con el scroll no se repite).
 */
fun Modifier.staggeredEnter(index: Int): Modifier = composed {
    var played by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(index >= 14) }
    val progress = remember { androidx.compose.animation.core.Animatable(if (played) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!played) {
            kotlinx.coroutines.delay(index * 35L)
            progress.animateTo(1f, androidx.compose.animation.core.tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            played = true
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}
