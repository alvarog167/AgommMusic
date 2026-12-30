package com.example.mussicbrave.ui.player

import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.Canvas
import com.example.mussicbrave.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.example.mussicbrave.PcLink
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.LyricsSound
import com.example.mussicbrave.LyricsTranslator
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.SleepTimer
import com.example.mussicbrave.playback.VideoFinder
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.ShareCard
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.components.ArtistNames
import com.example.mussicbrave.ui.components.CoverBackdrop
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.LikeButton
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.ShuffleGlyph
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.theme.AppFont
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pasa lo que suena al PC vinculado (misma canción y segundo) y pausa el móvil. */
fun handOffToPc(ctx: android.content.Context, controller: PlayerController, scope: kotlinx.coroutines.CoroutineScope, onDone: () -> Unit = {}) {
    scope.launch {
        // Lo que suena y lo que viene, en el orden en que iba a sonar (también con el aleatorio)
        val queue = listOfNotNull(controller.currentSong) + controller.upcoming()
        val pos = controller.currentPositionMs
        val ok = PcLink.playOnPc(ctx, queue, 0, controller.source.ifBlank { tr("Desde el móvil") }, pos)
        if (ok) {
            controller.pause()
            android.widget.Toast.makeText(ctx, tr("Sonando en ") + PcLink.linkedName, android.widget.Toast.LENGTH_SHORT).show()
        } else {
            android.widget.Toast.makeText(ctx, tr("No llego al PC: ¿está AgommMusic abierta en el PC?"), android.widget.Toast.LENGTH_SHORT).show()
        }
        onDone()
    }
}

// Animaciones de apertura/cierre del reproductor completo
val NowPlayingEnter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(tween(200))
val NowPlayingExit = slideOutVertically(tween(300)) { it } + fadeOut(tween(250))

private val Soft = Color.White.copy(alpha = 0.62f)
private val Bright = Color.White.copy(alpha = 0.88f)

/**
 * La canción a pantalla completa: los colores de la portada de fondo, la portada (o el videoclip) en
 * grande y, al abrir la letra, la portada se recoge arriba y la letra llena la pantalla. Con el móvil
 * tumbado, la portada va a un lado y la letra al otro.
 */
@Composable
fun NowPlayingScreen(
    controller: PlayerController,
    library: LibraryState,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onPractice: () -> Unit,
    onGoToArtist: (artistName: String) -> Unit,
    onMore: (Song) -> Unit,
    onShare: (Song) -> Unit = {}
) {
    val song = controller.currentSong ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }
    // Modo vídeo: el videoclip en lugar de la portada (si al volver a abrirlo sigue sonando su audio, se ve)
    var video by rememberSaveable { mutableStateOf(controller.clip != null) }
    // La dirección del videoclip, pedida ya: al pulsar «Vídeo» sale al momento
    LaunchedEffect(song.id) { VideoFinder.init(context.applicationContext); VideoFinder.prepare(song.id) }
    val accent = rememberDominantColor(song.thumbnailUrl, Color.White)

    // Con la letra o el videoclip, la pantalla no se apaga y los controles se retiran solos
    val view = LocalView.current
    val watching = (lyricsOpen || video) && controller.isPlaying
    DisposableEffect(watching) { view.keepScreenOn = watching; onDispose { view.keepScreenOn = false } }
    var touches by remember { mutableIntStateOf(0) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(touches, watching) { awake = true; if (watching) { delay(4200); awake = false } }

    var dragY by remember { mutableFloatStateOf(0f) }
    BackHandler(lyricsOpen) { lyricsOpen = false }
    // «Enséñame la letra», dicho al asistente
    LaunchedEffect(controller.lyricsAsked) { if (controller.lyricsAsked) { controller.lyricsAsked = false; lyricsOpen = true } }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = dragY; val r = (dragY / 8f).coerceIn(0f, 36.dp.toPx()); shape = RoundedCornerShape(r); clip = r > 0f }
            .background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, null) {} // que no se pulse lo de debajo
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(PointerEventPass.Initial); touches++ } } }
            // Hacia abajo se cierra (primero la letra); hacia arriba sale la letra
            .pointerInput(Unit) {
                var speed = VelocityTracker(); var all = 0f
                detectVerticalDragGestures(
                    onDragStart = { speed = VelocityTracker(); all = 0f },
                    onDragEnd = {
                        val v = speed.calculateVelocity().y; val far = 120.dp.toPx()
                        when {
                            lyricsOpen -> if (all > far / 2 || v > 1500f) lyricsOpen = false
                            dragY > far || (v > 1800f && dragY > 0f) -> onClose()
                            all < -far / 2 || v < -1500f -> lyricsOpen = true
                        }
                        scope.launch { if (dragY <= far && v <= 1800f) animate(dragY, 0f, animationSpec = spring(dampingRatio = 0.8f)) { x, _ -> dragY = x } }
                    },
                    onDragCancel = { scope.launch { animate(dragY, 0f) { x, _ -> dragY = x } } },
                    onVerticalDrag = { change, by ->
                        change.consume(); speed.addPosition(change.uptimeMillis, change.position); all += by
                        if (!lyricsOpen) dragY = (dragY + by).coerceAtLeast(0f)
                    }
                )
            }
    ) {
        val wide = maxWidth > maxHeight * 1.1f && maxWidth > 560.dp // un tercio de la pantalla de pie no es estar tumbado
        val lyrics by rememberLyrics(song, controller, seen = lyricsOpen || wide)
        // La portada en movimiento llenando la pantalla (Ajustes → Portada en movimiento)
        val screen = controller.coverMode == CoverMode.SCREEN && !wide && !video && !com.example.mussicbrave.Podcasts.isEpisode(song.id)
        if (screen) ScreenCover(controller, song, lyricsOpen, maxWidth, maxHeight)
        else CoverBackdrop(song.thumbnailUrl, rememberTicker(controller.isPlaying, 10), Modifier.fillMaxSize())
        val controls by animateFloatAsState(if (awake) 1f else 0f, tween(if (awake) 180 else 700), label = "controls")
        val p = Pieces(controller, library, song, accent, onOpenQueue, onOpenSleepTimer, onPractice, onGoToArtist, onMore, onShare)
        val setVideo = { on: Boolean -> video = on; if (!on) controller.useSongs(current = true) }
        if (wide) Wide(p, lyrics, video, controls, maxWidth, maxHeight, setVideo, onClose)
        else Tall(p, lyrics, video, screen, lyricsOpen, if (lyricsOpen) controls else 1f, { lyricsOpen = !lyricsOpen }, setVideo, onClose)
    }
}

/** Lo que comparten las dos formas de la pantalla. */
private class Pieces(
    val controller: PlayerController, val library: LibraryState, val song: Song, val accent: Color,
    val onOpenQueue: () -> Unit, val onOpenSleepTimer: () -> Unit, val onPractice: () -> Unit, val onGoToArtist: (String) -> Unit, val onMore: (Song) -> Unit, val onShare: (Song) -> Unit
)

// ---------------------------------------------------------------------- De pie

@Composable
private fun Tall(
    p: Pieces, lyrics: LyricsState, video: Boolean, screen: Boolean, lyricsOpen: Boolean, controls: Float, toggleLyrics: () -> Unit, setVideo: (Boolean) -> Unit, onClose: () -> Unit
) = BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
    val density = LocalDensity.current
    val all = maxHeight
    var bottom by remember { mutableStateOf(all * 0.36f) }
    val low = all < 520.dp; val tiny = all < 300.dp // media pantalla (la app con el mapa) o menos
    val topBar = if (tiny) 50.dp else 60.dp; val side = 26.dp; val small = 58.dp
    // Lo que ocupan el título y el artista: más si en el móvil se ha elegido letra grande
    fun lines(title: Float, artist: Float, least: Dp) = with(density) { (title * 1.2f).sp.toDp() + (artist * 1.35f).sp.toDp() }.coerceAtLeast(least)
    val titleHigh = if (tiny) lines(19f, 14.5f, 54.dp) else lines(25f, 17f, 62.dp); val titleLow = lines(17f, 14.5f, 52.dp)
    val w = maxWidth - side * 2; val h = (all - topBar - bottom).coerceAtLeast(58.dp)
    val t by animateFloatAsState(if (lyricsOpen) 1f else 0f, spring(dampingRatio = 0.88f, stiffness = 260f), label = "lyrics")

    // Si no cabe la portada encima del nombre, van uno al lado del otro
    val half = h - titleHigh - 26.dp < 96.dp
    val big = if (half) (h - if (tiny) 4.dp else 14.dp).coerceIn(50.dp, 132.dp) else minOf(w, h - titleHigh - 26.dp)
    // Un videoclip cuadrado se ve cuadrado; con la letra abierta, apaisado para dejarle sitio
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    val high by animateDpAsState(if (!video) big else if (half) minOf(h - 14.dp, w * 0.56f / ratio) else minOf(w / if (lyricsOpen) maxOf(ratio, 16f / 9f) else ratio, h - titleHigh - 26.dp), spring(dampingRatio = 0.9f, stiffness = 300f), label = "high")
    val across = if (video) (if (half) high * ratio else w) else big
    val coverY = topBar + lerp(((h - (if (half) 0.dp else titleHigh + 20.dp) - high) / 2).coerceAtLeast(0.dp), 4.dp, t)
    val coverX = side + if (video || half) 0.dp else lerp((w - big) / 2, 0.dp, t)
    val scale = if (video) 1f else 1f + (small / big - 1f) * t

    // La letra, de debajo de la portada recogida hasta el final de la pantalla
    val from = topBar + 4.dp + if (video) high + (if (half) 14.dp else titleHigh + 22.dp) else maxOf(small, titleLow + 3.dp) + 10.dp
    AnimatedVisibility(
        lyricsOpen, Modifier.fillMaxSize().padding(top = from),
        enter = fadeIn(tween(320, 90)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 260f)) { it / 5 }, exit = fadeOut(tween(160)) + slideOutVertically(tween(260)) { it / 6 }
    ) {
        val room = (all - from).value.coerceAtLeast(1f)
        // Mientras se ven los controles, la letra se apaga justo antes de llegar a ellos
        val end = { 1f - (bottom.value / room) * controls }
        LyricsPane(p.controller, p.song, lyrics, if (video) 25f else (w.value * 0.088f).coerceIn(28f, 40f), side, { (end() - 0.11f).coerceAtLeast(0.15f) }, end, controls = controls)
    }

    // Portada o videoclip
    if (video) VideoSurface(p.song, p.controller, Modifier.offset { IntOffset(coverX.roundToPx(), coverY.roundToPx()) }.size(across, high).shadow(26.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp))) { ratio = it }
    else Box(
        Modifier.graphicsLayer { transformOrigin = TransformOrigin(0f, 0f); scaleX = scale; scaleY = scale; translationX = coverX.toPx(); translationY = coverY.toPx() }.size(big)
            .then(if (lyricsOpen) Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = toggleLyrics).semantics { contentDescription = tr("Cerrar la letra") } else Modifier)
    ) { BigCover(p, lerp(26.dp, 17.dp / scale, t), lyricsOpen, if (screen) t else 1f) }

    // Título: debajo de la portada, o a su lado cuando está recogida
    val beside = if (video) 0f else t
    // Con la portada llenando la pantalla, justo encima de la barra de tiempo
    val over = half && screen
    val titleX = lerp(if (half && !over) across + 14.dp else 0.dp, small + 14.dp, beside)
    val titleY = lerp(if (over) all - bottom - titleHigh else if (half) coverY + (high - titleHigh) / 2 else coverY + high + 20.dp, topBar + 4.dp + 3.dp, beside)
    Row(
        Modifier.offset { IntOffset((side + titleX).roundToPx(), titleY.roundToPx()) }.width(w - titleX + 10.dp).height(if (beside > 0.5f) titleLow else titleHigh),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Title(p, if (tiny) 19f else 25f - 8f * beside, if (tiny) 14.5f else 17f - 2.5f * beside, Modifier.weight(1f))
        LikeButton(p.library.isLiked(p.song.id), { p.library.toggleLike(p.song) }, size = 27.dp, inactiveTint = Bright)
    }

    // Arriba: cerrar, canción o vídeo, y opciones
    TopBar(p, video, setVideo, onClose, Modifier.height(topBar).padding(horizontal = 14.dp).graphicsLayer { alpha = controls })

    // Abajo: la barra de tiempo, los mandos y lo demás
    Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { bottom = with(density) { it.height.toDp() } }.graphicsLayer { alpha = controls }) {
        if (controls > 0.02f) Column(Modifier.fillMaxWidth().padding(horizontal = side), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!low) ChapterLine(p.controller, p.song)
            if (com.example.mussicbrave.Stations.isOne(p.song.id)) OnAir(p) else PlaybackSeekBar(p.controller, p.accent)
            Spacer(Modifier.height(if (low) 0.dp else 6.dp))
            Transport(p, if (tiny) 54.dp else if (low) 62.dp else 74.dp, Modifier.fillMaxWidth())
            if (!tiny) { Spacer(Modifier.height(if (low) 8.dp else 12.dp)); Actions(p, lyricsOpen, toggleLyrics) }
            Spacer(Modifier.height(if (all > 700.dp) 18.dp else 8.dp))
        } else Spacer(Modifier.height(bottom))
    }
}

// ---------------------------------------------------------------------- Tumbado

@Composable
private fun Wide(p: Pieces, lyrics: LyricsState, video: Boolean, controls: Float, wide: Dp, high: Dp, setVideo: (Boolean) -> Unit, onClose: () -> Unit) =
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxSize().padding(start = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            val media = if (video) minOf(wide * 0.52f, (high - 150.dp) * 16 / 9).coerceAtLeast(wide * 0.42f) else wide * 0.38f
            Column(Modifier.width(media).padding(top = 34.dp)) {
                val roomy = high > 600.dp // una tablet: caben también los botones de abajo
                val side = minOf(media, high - (if (roomy) 330.dp else 240.dp) - if (com.example.mussicbrave.Stations.isOne(p.song.id)) 28.dp else if (!com.example.mussicbrave.Podcasts.isEpisode(p.song.id) && rememberChapters(p.controller, p.song).isNotEmpty()) 44.dp else 0.dp).coerceAtLeast(84.dp)
                if (video) VideoSurface(p.song, p.controller, Modifier.size(media, media * 9 / 16).shadow(26.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)))
                else Box(Modifier.size(side)) { BigCover(p, 20.dp, false) }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title(p, 19f, 14.5f, Modifier.weight(1f))
                    LikeButton(p.library.isLiked(p.song.id), { p.library.toggleLike(p.song) }, size = 24.dp, inactiveTint = Bright)
                }
                if (!video) {
                    if (!com.example.mussicbrave.Podcasts.isEpisode(p.song.id)) ChapterLine(p.controller, p.song) // la lista entera ya está al lado
                    if (com.example.mussicbrave.Stations.isOne(p.song.id)) OnAir(p) else PlaybackSeekBar(p.controller, p.accent)
                    Transport(p, 54.dp, Modifier.fillMaxWidth())
                    if (roomy) { Spacer(Modifier.height(14.dp)); Actions(p, false, null) }
                }
            }
            // La radio no tiene letra: en su sitio, lo que ha ido sonando
            if (com.example.mussicbrave.Stations.isOne(p.song.id)) androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().padding(start = 20.dp, end = 12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 56.dp, bottom = 24.dp)) {
                val aired = com.example.mussicbrave.Stations.aired
                if (aired.isNotEmpty()) item { Text(tr("Lo que ha sonado"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                items(aired.size, { "a" + aired[it].at }) { i -> com.example.mussicbrave.ui.screens.AiredRow(aired[i], p.onMore) }
            }
            else if (com.example.mussicbrave.Podcasts.isEpisode(p.song.id) && rememberChapters(p.controller, p.song).isNotEmpty()) rememberChapters(p.controller, p.song).let { all ->
                ChapterList(p.controller, all, chapterAt(p.controller, all), Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 52.dp))
            }
            else LyricsPane(p.controller, p.song, lyrics, (high.value * 0.075f).coerceIn(24f, 40f), 28.dp, { 0.78f }, { 1f }, controls = controls,
                // Que sus botones no tapen los de arriba: a su lado si caben y, si no, debajo
                aside = if (wide > 900.dp) 46.dp else 0.dp, below = if (wide > 900.dp) 0.dp else 48.dp, lift = if (video) 76.dp else 12.dp)
        }
        TopBar(p, video, setVideo, onClose, Modifier.height(48.dp).padding(horizontal = 14.dp).graphicsLayer { alpha = controls })
        if (video && controls > 0.02f) Transport(p, 54.dp, Modifier.align(Alignment.BottomEnd).width(300.dp).padding(end = 18.dp, bottom = 10.dp).graphicsLayer { alpha = controls })
    }

// ---------------------------------------------------------------------- Piezas

@Composable
private fun TopBar(p: Pieces, video: Boolean, setVideo: (Boolean) -> Unit, onClose: () -> Unit, modifier: Modifier) = Box(modifier.fillMaxWidth()) {
    GlassIcon(Ico.KeyboardArrowDown, tr("Cerrar"), Modifier.align(Alignment.CenterStart), 25.dp, onClick = onClose)
    if (com.example.mussicbrave.Stations.isOne(p.song.id)) Text(tr("Radio en directo"), color = Bright, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
    else if (com.example.mussicbrave.LocalMusic.isOne(p.song.id)) Text(tr("Música de este móvil"), color = Bright, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center))
    else Choice(listOf(tr("Canción"), tr("Vídeo")), if (video) 1 else 0, Modifier.align(Alignment.Center)) { setVideo(it == 1) }
    GlassIcon(Ico.MoreHoriz, tr("Opciones"), Modifier.align(Alignment.CenterEnd)) { p.onMore(p.song) }
}

/** Icono suelto; encendido, dentro de su marca redonda. */
@Composable
private fun GlassIcon(icon: ImageVector, description: String, modifier: Modifier = Modifier, size: Dp = 23.dp, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val back by animateColorAsState(if (active) Color.White else Color.Transparent, tween(200), label = "back")
    val ink by animateColorAsState(if (active) Color.Black else Color.White.copy(alpha = if (enabled) 0.88f else 0.30f), tween(200), label = "ink")
    Box(modifier.size(46.dp).bounceClick(0.84f) { if (enabled) onClick() }.clip(RoundedCornerShape(17.dp)).background(back), Alignment.Center) {
        Icon(icon, description, tint = ink, modifier = Modifier.size(size))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Title(p: Pieces, size: Float, artist: Float, modifier: Modifier) = AnimatedContent(
    p.song, modifier, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(160)) }, label = "title"
) { s ->
    Column {
        Text(s.title, color = Color.White, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.02).em, maxLines = 1, modifier = Modifier.basicMarquee())
        if (com.example.mussicbrave.Stations.isOne(s.id)) Text(s.artist, color = Soft, fontSize = artist.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        else ArtistNames(s.artist, color = Soft, fontSize = artist.sp, onArtist = p.onGoToArtist)
    }
}

/** La portada llenando la pantalla, con lo de arriba y lo de abajo oscurecido para que se lea bien. */
@Composable
private fun ScreenCover(controller: PlayerController, song: Song, lyricsOpen: Boolean, wide: Dp, high: Dp) = Box(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
    AnimatedContent(song, transitionSpec = { fadeIn(tween(450)) togetherWith fadeOut(tween(450)) }, label = "screen") { s ->
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            LivingCover(s, controller, live = s.id == song.id, RectangleShape, Modifier.requiredSize(maxOf(wide, high)), DpSize(wide, high))
        }
    }
    val dark by animateFloatAsState(if (lyricsOpen) 0.68f else if (high < 560.dp) 0.42f else 0f, tween(350), label = "dark") // en media pantalla el nombre cae sobre lo más claro
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.62f), 0.10f to Color.Black.copy(alpha = 0.50f), 0.24f to Color.Transparent, 0.42f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.62f), 0.76f to Color.Black.copy(alpha = 0.80f), 1f to Color.Black.copy(alpha = 0.88f)))
        if (dark > 0f) drawRect(Color.Black, alpha = dark)
    }
}

/**
 * La portada: se desliza a los lados para cambiar de canción y con dos toques da «me gusta». [seen]: 0 cuando ya se
 * ve llenando la pantalla ([ScreenCover]) y aquí solo quedan los gestos.
 */
@Composable
private fun BigCover(p: Pieces, corner: Dp, quiet: Boolean, seen: Float = 1f) {
    val controller = p.controller; val song = p.song
    val rest by animateFloatAsState(if (controller.isPlaying || quiet) 1f else 0.9f, spring(dampingRatio = 0.65f, stiffness = 200f), label = "rest")
    var hearts by remember { mutableIntStateOf(0) }
    val heart = remember { Animatable(0f) }
    LaunchedEffect(hearts) {
        if (hearts > 0) {
            heart.snapTo(0.3f)
            heart.animateTo(1.15f, spring(dampingRatio = 0.45f, stiffness = 500f))
            delay(350)
            heart.animateTo(0f, tween(220))
        }
    }
    Box(
        Modifier.fillMaxSize().then(
            if (quiet) Modifier else Modifier
                .swipeToSkip({ controller.next() }, { controller.previous() })
                .pointerInput(song.id) { detectTapGestures(onDoubleTap = { if (!p.library.isLiked(song.id)) p.library.toggleLike(song); hearts++ }) }
                .semantics { contentDescription = tr("Portada. Toca dos veces para añadir a Me gusta") }
        ),
        Alignment.Center
    ) {
        AnimatedContent(
            song,
            transitionSpec = {
                val dir = controller.direction
                (slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 300f)) { it * dir } + fadeIn(tween(300))) togetherWith (slideOutHorizontally(tween(340)) { -it * dir } + fadeOut(tween(220)))
            },
            label = "cover"
        ) { s ->
            val shape = RoundedCornerShape(corner)
            if (com.example.mussicbrave.Stations.isOne(s.id)) com.example.mussicbrave.ui.components.StationLogo(s.thumbnailUrl, Modifier.fillMaxSize().graphicsLayer { scaleX = rest; scaleY = rest }, shape)
            else if (seen > 0f) LivingCover(s, controller, live = !quiet && seen == 1f && s.id == song.id, shape, Modifier.fillMaxSize().graphicsLayer { scaleX = rest; scaleY = rest; alpha = seen })
            else Spacer(Modifier.fillMaxSize())
        }
        if (heart.value > 0f) Icon(
            Ico.Favorite, null, tint = Color.White,
            modifier = Modifier.size(110.dp).graphicsLayer { scaleX = heart.value; scaleY = heart.value; alpha = heart.value.coerceIn(0f, 1f) }
        )
    }
}

private fun Modifier.swipeToSkip(onNext: () -> Unit, onPrevious: () -> Unit): Modifier = composed {
    val x = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    graphicsLayer { translationX = x.value * 0.6f; rotationZ = x.value / size.width.coerceAtLeast(1f) * 4f }
        .pointerInput(Unit) {
            val far = size.width * 0.22f
            detectHorizontalDragGestures(
                onDragEnd = {
                    scope.launch {
                        if (x.value < -far) onNext() else if (x.value > far) onPrevious()
                        x.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 300f))
                    }
                },
                onDragCancel = { scope.launch { x.animateTo(0f) } },
                onHorizontalDrag = { change, by -> change.consume(); scope.launch { x.snapTo(x.value + by) } }
            )
        }
}

@Composable
private fun Transport(p: Pieces, size: Dp, modifier: Modifier) = Row(modifier, Arrangement.SpaceBetween, Alignment.CenterVertically) {
    val c = p.controller
    // En un episodio, en lugar de aleatorio y repetir: atrás 15 s y adelante 30 s
    val episode = com.example.mussicbrave.Podcasts.isEpisode(p.song.id)
    // Aleatorio → aleatorio inteligente → apagado
    val fm = com.example.mussicbrave.Stations.isOne(p.song.id) // de la radio no hay nada que barajar ni que repetir
    if (fm) Spacer(Modifier.size(48.dp))
    else if (episode) Jump("−15", tr("Atrás 15 segundos")) { c.seek((c.estimatedPosition() - 15f).coerceAtLeast(0f)) }
    else Box(
        Modifier.size(48.dp).bounceClick(0.8f) { c.cycleShuffle() }.semantics {
            contentDescription = tr("Aleatorio")
            stateDescription = if (c.smartShuffle) tr("Aleatorio inteligente") else if (c.shuffle) tr("Activado") else tr("Desactivado")
        },
        Alignment.Center
    ) { ShuffleGlyph(c.shuffle, c.smartShuffle, Bright, 24.dp) }
    Skip(Ico.SkipPrevious, tr("Anterior"), size) { c.previous() }
    PlayCircleButton(c.isPlaying, { c.togglePlayPause() }, size = size, containerColor = Color.White, contentColor = Color.Black)
    Skip(Ico.SkipNext, tr("Siguiente"), size) { c.next() }
    val on by animateColorAsState(if (c.repeat != Player.REPEAT_MODE_OFF) SpotifyGreen else Bright, label = "repeat")
    if (fm) Spacer(Modifier.size(48.dp))
    else if (episode) Jump("+30", tr("Adelante 30 segundos")) { c.seek((c.estimatedPosition() + 30f).coerceAtMost((c.duration - 1f).coerceAtLeast(0f))) }
    else Box(Modifier.size(48.dp).bounceClick(0.8f) { c.cycleRepeat() }.semantics {
        stateDescription = when (c.repeat) { Player.REPEAT_MODE_ONE -> tr("Solo esta canción"); Player.REPEAT_MODE_ALL -> tr("Toda la cola"); else -> tr("Desactivado") }
    }, Alignment.Center) {
        Icon(if (c.repeat == Player.REPEAT_MODE_ONE) Ico.RepeatOne else Ico.Repeat, tr("Repetir"), tint = on, modifier = Modifier.size(24.dp))
    }
}

/** En el sitio de la barra de tiempo, con la radio: que es en directo y qué canción dice la emisora que suena. Tocarla la busca, para guardarla. */
@Composable
private fun OnAir(p: Pieces) {
    val now = com.example.mussicbrave.Stations.now; val context = LocalContext.current; val scope = rememberCoroutineScope()
    var busy by remember(now) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.08f)).then(
            if (now == null) Modifier else Modifier.clickable(enabled = !busy, onClickLabel = tr("Guardar esta canción")) {
                busy = true
                scope.launch {
                    val s = com.example.mussicbrave.Stations.track(now); busy = false
                    if (s != null) p.onMore(s) else android.widget.Toast.makeText(context, tr("No encuentro esa canción"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        ).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically
    ) {
        val wait = p.controller.isBuffering
        Text(if (wait) tr("Conectando…") else tr("EN DIRECTO"), color = if (p.controller.isPlaying && !wait) SpotifyGreen else Soft, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Text(now?.text ?: "", color = Color.White, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f).basicMarquee())
        if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        else if (now != null) Icon(Ico.LibraryAdd, tr("Guardar esta canción"), tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Jump(text: String, description: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).bounceClick(0.8f, onClick).semantics { contentDescription = description }, Alignment.Center) { Text(text, color = Bright, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }

@Composable
private fun Skip(icon: ImageVector, description: String, size: Dp, onClick: () -> Unit) =
    Box(Modifier.size(size * 0.82f).bounceClick(0.8f, onClick), Alignment.Center) { Icon(icon, description, tint = Color.White, modifier = Modifier.size(size * 0.48f)) }

/** Letra, PC, temporizador, compartir y la cola, con la que viene después. */
@Composable
private fun Actions(p: Pieces, lyricsOpen: Boolean, toggleLyrics: (() -> Unit)?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val timer by SleepTimer.state.collectAsState()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f)).padding(5.dp), Arrangement.SpaceBetween, Alignment.CenterVertically
    ) {
        val fm = com.example.mussicbrave.Stations.isOne(p.song.id)
        if (!fm && !com.example.mussicbrave.Podcasts.isEpisode(p.song.id)) toggleLyrics?.let { GlassIcon(Ico.Lyrics, tr("Letra"), active = lyricsOpen, onClick = it) } // al lado ya se ve
        var sending by remember { mutableStateOf(false) }
        var choosing by remember { mutableStateOf(false) }
        val casting by com.example.mussicbrave.playback.Casting.current.collectAsState()
        if (sending) Box(Modifier.size(46.dp), Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)) }
        else GlassIcon(Ico.Cast, tr("Escuchar en otro aparato"), active = casting != null) { choosing = true }
        if (choosing) com.example.mussicbrave.ui.DevicesSheet({ sending = true; handOffToPc(context, p.controller, scope) { sending = false } }) { choosing = false }
        if (!fm && com.example.mussicbrave.Podcasts.isEpisode(p.song.id)) SpeedButton(p.controller)
        PracticeButton(p.song, p.onPractice)
        SleepButton(timer, p.onOpenSleepTimer)
        if (!fm && !com.example.mussicbrave.LocalMusic.isOne(p.song.id)) GlassIcon(Ico.Share, tr("Compartir")) { p.onShare(p.song) }
        GlassIcon(Ico.QueueMusic, tr("Cola"), onClick = p.onOpenQueue)
    }
}

/** La velocidad de los pódcasts: cada toque, la siguiente. */
@Composable
private fun SpeedButton(controller: PlayerController) {
    val all = com.example.mussicbrave.Podcasts.speeds; val now = com.example.mussicbrave.Podcasts.speed
    Box(
        Modifier.size(46.dp).bounceClick(0.85f) { controller.changeSpeed(all[(all.indexOf(now) + 1) % all.size]) }.semantics { contentDescription = tr("Velocidad") },
        Alignment.Center
    ) { Text(com.example.mussicbrave.speedLabel(now), color = if (now == 1f) Color.White else SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
}

/** Solo sale mientras se practica: a qué velocidad va, que se está repitiendo un trozo o que va sin la voz. */
@Composable
private fun PracticeButton(song: Song, onClick: () -> Unit) {
    val s = com.example.mussicbrave.Practice.state.collectAsState().value?.takeIf { it.songId == song.id } ?: return
    Box(Modifier.size(46.dp).bounceClick(0.85f, onClick).semantics { contentDescription = tr("Practicar") }, Alignment.Center) {
        if (s.speed != 1f) Text(com.example.mussicbrave.ui.practiceSpeed(s.speed), color = SpotifyGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        else Icon(if (s.loops) Ico.RepeatOne else Ico.Mic, null, tint = SpotifyGreen, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun SleepButton(state: SleepTimer.State, onClick: () -> Unit) {
    // Minutos que quedan, refrescados cada pocos segundos
    val label by produceState<String?>(null, state) {
        while (true) {
            value = when (state) {
                is SleepTimer.State.At -> "${((state.endsAtMs - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)} min"
                SleepTimer.State.EndOfSong, is SleepTimer.State.Chapter -> tr("Fin")
                is SleepTimer.State.Songs -> "${state.left} ♪"
                SleepTimer.State.Off -> null
            }
            delay(5_000)
        }
    }
    val l = label
    if (l == null) GlassIcon(Ico.Bedtime, tr("Temporizador"), onClick = onClick)
    else Row(Modifier.height(46.dp).bounceClick(0.9f, onClick).clip(RoundedCornerShape(17.dp)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 12.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Icon(Ico.Bedtime, tr("Temporizador"), tint = SpotifyGreen, modifier = Modifier.size(20.dp))
        Text(l, color = SpotifyGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** La letra: al compás si se conocen los tiempos. Tocar una frase salta a ella; mantenerla pulsada la comparte. */
@Composable
internal fun LyricsPane(controller: PlayerController, song: Song, state: LyricsState, normal: Float, side: Dp, bottom: () -> Float, end: () -> Float, share: Boolean = true, controls: Float = 1f, aside: Dp = 0.dp, below: Dp = 0.dp, lift: Dp = 0.dp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val size = normal * LyricsSize.scale
    val look = remember(size, side) {
        LyricsLook(TextStyle(fontFamily = AppFont, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.015).em), gap = (size * 0.8f).dp, anchor = 0.26f, side = side)
    }
    Box(Modifier.fillMaxSize()) {
        val found = (state as? LyricsState.Loaded)?.lyrics
        val on = LyricsTranslator.active && share
        var working by remember { mutableStateOf(false) }
        val readable = remember(found) { LyricsSound.offered(found) }; val sound = LyricsSound.on && readable
        fun said(l: Lyrics) = if (sound) LyricsSound.add(l) else l
        val l by produceState(found, found, on, sound) {
            value = found?.let(::said)
            if (found == null || !on) { working = false; return@produceState }
            working = true
            value = LyricsTranslator.add(song.id, found)?.let(::said) ?: said(found).also { android.widget.Toast.makeText(context, tr("No se ha podido traducir la letra"), android.widget.Toast.LENGTH_SHORT).show() }
            working = false
        }
        Lyric(l, state, look, size, side, bottom, end, controller, song, share)
        var adjusting by remember { mutableStateOf(false) }
        if (share && found != null && adjusting && controls > 0.02f) LyricsAdjust(song, found.isSynced, { controller.duration }, SpotifyGreen, { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() },
            // Tumbado va abajo: arriba taparía justo el verso que se está ajustando
            (if (lift > 0.dp) Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = lift) else Modifier.align(Alignment.TopCenter).padding(start = 12.dp, end = 12.dp, top = 54.dp)).widthIn(max = 440.dp).graphicsLayer { alpha = controls })
        if (share && found != null && controls > 0.02f) Row(Modifier.align(Alignment.TopEnd).padding(top = below, end = (side - 6.dp).coerceAtLeast(8.dp) + aside).graphicsLayer { alpha = controls }, Arrangement.spacedBy(8.dp)) {
            if (found.isSynced) {
                val floating = com.example.mussicbrave.ui.FloatLyrics.on; val turn = com.example.mussicbrave.ui.floatLyricsSwitch()
                GlassIcon(Ico.DeskLyrics, if (floating) tr("Quitar la letra flotante") else tr("Letra flotante"), active = floating) {
                    turn(!floating); if (com.example.mussicbrave.ui.FloatLyrics.on) android.widget.Toast.makeText(context, tr("Sal de la app y la letra va contigo"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            GlassIcon(Ico.Tune, tr("Ajustar la letra"), active = adjusting) { adjusting = !adjusting }
            if (readable) GlassIcon(Ico.Pronounce, if (sound) tr("Quitar la pronunciación") else tr("Cómo se pronuncia"), active = sound) { LyricsSound.turn(!sound) }
            if (!LyricsTranslator.offered) return@Row
            if (working) Box(Modifier.size(46.dp), Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)) }
            else GlassIcon(Ico.Translate, if (on) tr("Quitar la traducción") else tr("Traducir la letra"), active = on) { LyricsTranslator.turn(!on) }
        }
    }
}

@Composable
private fun Lyric(l: Lyrics?, state: LyricsState, look: LyricsLook, size: Float, side: Dp, bottom: () -> Float, end: () -> Float, controller: PlayerController, song: Song, share: Boolean) {
    val haptics = LocalHapticFeedback.current
    var picked by remember(song.id) { mutableStateOf(emptyList<String>()) }
    if (picked.isNotEmpty()) com.example.mussicbrave.ui.LyricShareSheet(song, picked) { picked = emptyList() }
    Box(Modifier.fillMaxSize()) {
        when {
            l == null -> Text(
                if (state == LyricsState.Loading) tr("Buscando la letra…") else tr("Esta canción no tiene letra"), color = Color.White.copy(alpha = 0.45f), style = look.style.copy(fontSize = (size * 0.72f).sp),
                modifier = Modifier.padding(horizontal = side, vertical = 60.dp)
            )
            !l.isSynced -> Column(
                Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
                    drawContent()
                    drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 0.05f to Color.Black, bottom() to Color.Black, end().coerceIn(bottom(), 1f) to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                }.verticalScroll(rememberScrollState()).padding(start = side, end = side, top = 24.dp, bottom = 320.dp)) { Text(l.plain, style = look.plainStyle()) }
            else -> LyricsView(
                l, remember(controller) { LyricsClock(controller) }, look, Modifier.fillMaxSize(), bottom, end,
                onHold = if (!share) null else { i ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    picked = l.synced.drop(i).map { it.text }.filter { it.isNotBlank() }.take(com.example.mussicbrave.ui.MOST_LINES)
                }
            ) { controller.seek(it / 1000f) }
        }
    }
}
