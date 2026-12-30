package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.formatTime
import kotlinx.coroutines.delay

/**
 * La canción a pantalla completa: la portada (o el videoclip) a un lado, la letra al otro y los
 * colores de la portada de fondo. Los controles se retiran solos al dejar quieto el ratón.
 */
@Composable
fun NowPlayingScreen(onClose: () -> Unit) {
    val song = Player.current ?: run { onClose(); return }
    var moves by remember { mutableIntStateOf(0) }
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(moves, Player.isPlaying) { awake = true; if (Player.isPlaying) { delay(3200); awake = false } }
    val controls by animateFloatAsState(if (awake) 1f else 0f, tween(if (awake) 180 else 700))

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, null) {} // que no se pulse lo de debajo
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.type != PointerEventType.Exit) moves++ } } }
    ) {
        val fm = com.agomm.music.Stations.isOne(song.id)
        val video = Nav.videoMode && !fm
        // La portada, lo más grande que deje sitio a los controles y a la letra
        val cover = minOf(maxWidth * 0.37f, maxHeight - 250.dp).coerceAtLeast(220.dp)
        val media by animateDpAsState(if (video) minOf(maxWidth * 0.52f, (maxHeight - 250.dp) * 1.9f) else cover, spring(dampingRatio = 0.9f, stiffness = 260f))
        val side = maxWidth * 0.055f
        Row(Modifier.fillMaxSize().padding(start = side), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(media).padding(top = 28.dp)) {
                AnimatedContent(video, transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(160)) }) { v ->
                    if (v) VideoSurface(song, Modifier.fillMaxWidth()) else BigCover(song, cover)
                }
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.01).em, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        ArtistLink(song.artist, Color.White.copy(alpha = 0.62f), 17.sp, song.id) { Nav.nowPlaying = false }
                    }
                    LikeButton(LibraryStore.isLiked(song.id), 25.dp, Color.White.copy(alpha = 0.8f)) { toggleLike(song) }
                }
                Column(Modifier.alpha(controls)) {
                    Spacer(Modifier.height(16.dp))
                    ChaptersButton(Color.White, wide = true)
                    var preview by remember { mutableStateOf<Float?>(null) }
                    val dur = Player.durationMs
                    if (fm) OnAir(Modifier.fillMaxWidth()) else WaveSeekBar(if (dur > 0) Player.positionMs.toFloat() / dur else 0f, dur, Player.isPlaying, Modifier.fillMaxWidth(), Player.isLoading && Player.isPlaying, 26.dp, onPreview = { preview = it }) { if (dur > 0) Player.seek((it * dur).toLong()) }
                    if (!fm) Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                        Text(formatTime(preview?.let { (it * dur).toLong() } ?: Player.positionMs), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                        Text(formatTime(dur), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                        val episode = com.agomm.music.Podcasts.isEpisode(song.id)
                        if (fm) Unit else if (episode) JumpButton(-15) else ShuffleButton(Player.shuffle, 22.dp, Color.White.copy(alpha = 0.8f), Player.smartShuffle) { Player.cycleShuffle() }
                        ControlIcon(Ico.SkipPrevious, tr("Anterior"), 30.dp) { Player.previous() }
                        PlayCircleButton(Player.isPlaying, 60.dp, Player.isLoading && Player.isPlaying) { Player.toggle() }
                        ControlIcon(Ico.SkipNext, tr("Siguiente"), 30.dp) { Player.next() }
                        if (fm) Unit else if (episode) JumpButton(30) else RepeatButton(Player.repeat, 22.dp, Color.White.copy(alpha = 0.8f)) { Player.cycleRepeat() }
                        SpeedButton(Color.White.copy(alpha = 0.8f))
                        PracticeButton(Color.White.copy(alpha = 0.8f))
                        SleepTimerButton(Color.White.copy(alpha = 0.8f))
                    }
                }
            }
            Spacer(Modifier.width((side * 1.05f - 24.dp).coerceAtLeast(8.dp)))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (fm) Column(Modifier.fillMaxSize().padding(top = 84.dp, end = 32.dp)) {
                    Text(tr("Lo que ha sonado"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 8.dp, bottom = 12.dp))
                    Aired(9)
                } else AnimatedContent(Nav.nowPlayingTab, transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) }) { t ->
                    when (t) {
                        0 -> BigLyrics(song, if (video) 0.82f else 1f)
                        1 -> Box(Modifier.fillMaxSize().padding(top = 64.dp, end = 24.dp, bottom = 24.dp)) { UpNext() }
                        else -> Box(Modifier.fillMaxSize().padding(top = 64.dp, end = 32.dp, bottom = 32.dp).clip(RoundedCornerShape(28.dp)).background(Color.Black.copy(alpha = 0.16f))) { ArtistPanel(song) }
                    }
                }
            }
        }
        // Arriba: cerrar, canción o vídeo, y qué se ve a la derecha
        Box(Modifier.fillMaxWidth().padding(12.dp).alpha(controls)) {
            HoverIcon(Ico.KeyboardArrowDown, tr("Cerrar"), tint = Color.White, size = 26.dp, modifier = Modifier.align(Alignment.CenterStart)) { onClose() }
            if (!fm && !com.agomm.music.LocalMusic.isOne(song.id)) Choice(listOf(tr("Canción"), tr("Vídeo")), if (video) 1 else 0, Modifier.align(Alignment.Center)) { Nav.videoMode = it == 1; if (it == 0) Player.useSong() }
            if (!fm) Row(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (Nav.nowPlayingTab == 0) SoundIcon(bigLyrics, Color.White)
                if (Nav.nowPlayingTab == 0 && com.agomm.music.LyricsTranslator.offered) HoverIcon(Ico.Translate, if (com.agomm.music.LyricsTranslator.on) tr("Quitar la traducción") else tr("Traducir la letra"), tint = if (com.agomm.music.LyricsTranslator.on) Color.White else Color.White.copy(alpha = 0.55f), size = 20.dp) { com.agomm.music.LyricsTranslator.turn(!com.agomm.music.LyricsTranslator.on) }
                Choice(listOf(if (com.agomm.music.Podcasts.isEpisode(song.id) && rememberChapters(song).isNotEmpty()) tr("Capítulos") else tr("Letra"), tr("A continuación"), tr("Artista")), Nav.nowPlayingTab) { Nav.nowPlayingTab = it }
            }
        }
    }
}

@Composable
private fun BigCover(song: Song, size: Dp) {
    val scale by animateFloatAsState(if (Player.isPlaying) 1f else 0.94f, spring(dampingRatio = 0.7f, stiffness = 180f))
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.size(size).scale(scale).shadow(44.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)) {
        Crossfade(song.thumbnailUrl, animationSpec = tween(500, easing = FastOutSlowInEasing)) { url -> if (com.agomm.music.Stations.isOne(song.id)) StationLogo(url, Modifier.fillMaxSize(), 20.dp) else LivingCover(song, url, live = url == song.thumbnailUrl && !com.agomm.music.Podcasts.isEpisode(song.id)) }
    }
}

/** Selector de varias opciones en una cápsula; la marca se desliza de una a otra. */
@Composable
fun Choice(options: List<String>, selected: Int, modifier: Modifier = Modifier, small: Boolean = false, onChoose: (Int) -> Unit) {
    val high = if (small) 28.dp else 32.dp
    val spots = remember(options.size) { androidx.compose.runtime.mutableStateMapOf<Int, Pair<Dp, Dp>>() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val at = spots[selected]
    val x by animateDpAsState(at?.first ?: 0.dp, spring(dampingRatio = 0.8f, stiffness = 420f))
    val w by animateDpAsState(at?.second ?: 0.dp, spring(dampingRatio = 0.8f, stiffness = 420f))
    Box(modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.10f)).padding(4.dp)) {
        if (at != null) Box(Modifier.offset(x = x).width(w.coerceAtLeast(0.dp)).height(high).clip(RoundedCornerShape(50)).background(Color.White))
        Row {
            options.forEachIndexed { i, label ->
                val ink by animateColorAsState(if (i == selected) Color.Black else Color.White.copy(alpha = 0.85f), tween(180))
                Box(
                    Modifier.height(high).clip(RoundedCornerShape(50)).clickable(remember { MutableInteractionSource() }, null) { onChoose(i) }
                        .onGloballyPositioned { c -> with(density) { spots[i] = c.positionInParent().x.toDp() to c.size.width.toDp() } }.padding(horizontal = if (small) 13.dp else 16.dp),
                    contentAlignment = Alignment.Center
                ) { Text(label, color = ink, fontWeight = FontWeight.Bold, fontSize = if (small) 12.sp else 13.sp, maxLines = 1, softWrap = false) }
            }
        }
    }
}

/** La letra que se ve en grande: para su botón de arriba. */
private var bigLyrics by mutableStateOf<com.agomm.music.Lyrics?>(null)

@Composable
private fun BigLyrics(song: Song, scale: Float) {
    if (com.agomm.music.Podcasts.isEpisode(song.id)) rememberChapters(song).let { if (it.isNotEmpty()) return ChapterList(it) }
    val lyrics by rememberLyrics(song)
    LaunchedEffect(lyrics) { bigLyrics = lyrics }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val size = (maxWidth.value * 0.062f).coerceIn(25f, 46f) * scale * LyricsSize.scale
        val look = remember(size) {
            LyricsLook(TextStyle(fontFamily = Figtree, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.012).em), gap = (size * 0.85f).dp, side = 24.dp)
        }
        val l = lyrics
        when {
            l == null -> Text(tr("Buscando la letra…"), color = Color.White.copy(alpha = 0.45f), style = look.style.copy(fontSize = (size * 0.7f).sp), modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp))
            !l.isSynced -> Column(Modifier.fillMaxSize().smoothVerticalScroll().padding(start = 24.dp, top = 90.dp, end = 48.dp, bottom = 90.dp)) { Text(l.plain, style = look.plainStyle()) }
            else -> LyricsView(l, remember { LyricsClock() }, look, Modifier.fillMaxSize(), hidden = 0.1f, onHold = { shareLyric(song, l, it) }) { Player.seek(it) }
        }
    }
}
