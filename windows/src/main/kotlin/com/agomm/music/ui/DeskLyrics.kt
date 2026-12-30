package com.agomm.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.agomm.music.LyricLine
import com.agomm.music.Lyrics
import com.agomm.music.Player
import com.agomm.music.tr
import kotlinx.coroutines.delay
import java.util.prefs.Preferences

/** «Letra en el escritorio»: el verso que suena, flotando encima de cualquier programa. */
object DeskLyrics {
    private val prefs = Preferences.userRoot().node("agommmusic")
    private val sizes = listOf(22, 27, 33, 40, 48)
    var on by mutableStateOf(prefs.getBoolean("desk_lyrics", false))
        private set
    private var size by mutableStateOf(prefs.getInt("desk_lyrics_size", 2).coerceIn(sizes.indices))
    val fontSize: Int get() = sizes[size]
    val height: Int get() = fontSize * 4 + 34
    const val WIDTH = 940

    fun turn(v: Boolean) { on = v; prefs.putBoolean("desk_lyrics", v) }
    fun canGrow(by: Int) = size + by in sizes.indices
    fun grow(by: Int) { size = (size + by).coerceIn(sizes.indices); prefs.putInt("desk_lyrics_size", size) }

    /** Dónde se dejó. null: donde siempre, o estaba en una pantalla que ya no está. */
    fun place(screens: List<java.awt.Rectangle>): java.awt.Point? {
        val x = prefs.getInt("desk_lyrics_x", Int.MIN_VALUE); val y = prefs.getInt("desk_lyrics_y", Int.MIN_VALUE)
        if (x == Int.MIN_VALUE || y == Int.MIN_VALUE) return null
        // Que se pueda volver a coger: su centro, dentro de alguna
        return java.awt.Point(x, y).takeIf { screens.any { s -> s.contains(x + WIDTH / 2, y + height / 2) } }
    }
    fun moved(x: Int, y: Int) { prefs.putInt("desk_lyrics_x", x); prefs.putInt("desk_lyrics_y", y) }

    /** Lo que se ve en el milisegundo [ms]: el verso y cuántas de sus palabras van ya. -1: todavía no ha empezado a cantar. */
    fun at(l: Lyrics, ms: Long): Pair<Int, Int> {
        val i = l.synced.indexOfLast { it.timeMs <= ms }
        if (i < 0) return -1 to 0
        val words = l.synced[i].words
        return i to if (l.byWord && words.isNotEmpty()) words.count { it.timeMs <= ms } else Int.MAX_VALUE
    }
}

@Composable
fun DeskLyricsView(onClose: () -> Unit) {
    val song = Player.current
    val lyrics by rememberLyrics(song)
    val l = lyrics?.takeIf { it.isSynced }
    var at by remember(l) { mutableStateOf(-1 to 0) }
    // Solo se repinta al cambiar de palabra
    val clock = remember { com.agomm.music.SongClock() }
    LaunchedEffect(l, Player.isPlaying) { while (l != null) { at = DeskLyrics.at(l, (clock.now(System.nanoTime()) * 1000).toLong()); delay(if (Player.isPlaying) 40 else 300) } }
    val hover = remember { MutableInteractionSource() }; val hovered by hover.collectIsHoveredAsState()
    val shade by animateFloatAsState(if (hovered) 0.62f else 0f, tween(180)); val shown by animateFloatAsState(if (Player.isPlaying || hovered) 1f else 0.45f, tween(400))
    Box(Modifier.fillMaxSize().hoverable(hover).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = shade)), contentAlignment = Alignment.Center) {
        AnimatedContent(l?.synced?.getOrNull(at.first) to song, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = shown }) { (line, s) ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val size = DeskLyrics.fontSize
                if (line == null) Outlined(AnnotatedString(s?.let { it.title + " · " + it.artist } ?: tr("Pon una canción")), size * 0.7f)
                else {
                    val done = if (line === l?.synced?.getOrNull(at.first)) at.second else Int.MAX_VALUE
                    Outlined(remember(line, done) { sung(line, done) }, size.toFloat(), 2)
                    if (line.alt.isNotBlank()) Outlined(AnnotatedString(line.alt), size * 0.6f)
                }
            }
        }
        if (hovered) Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            HoverIcon(Ico.Remove, tr("Letra más pequeña"), size = 18.dp) { DeskLyrics.grow(-1) }
            HoverIcon(Ico.Add, tr("Letra más grande"), size = 18.dp) { DeskLyrics.grow(1) }
            HoverIcon(if (Player.isPlaying) Ico.Pause else Ico.PlayArrow, tr("Reproducir / Pausa"), size = 18.dp) { Player.toggle() }
            HoverIcon(Ico.SkipNext, tr("Siguiente"), size = 18.dp) { Player.next() }
            HoverIcon(Ico.Close, tr("Cerrar"), size = 18.dp, onClick = onClose)
        }
    }
}

/** Lo ya cantado, blanco; lo que falta, más apagado. */
private fun sung(line: LyricLine, done: Int): AnnotatedString {
    if (done >= line.words.size) return AnnotatedString(line.text)
    val head = line.words.take(done).joinToString("") { it.text }.trimEnd()
    val cut = if (line.text.startsWith(head)) head.length else line.words.take(done).sumOf { it.text.trim().length + 1 }.coerceAtMost(line.text.length)
    return buildAnnotatedString {
        append(line.text.substring(0, cut))
        withStyle(SpanStyle(color = Color(0xFFB9BDC4))) { append(line.text.substring(cut)) }
    }
}

/** Texto blanco con borde oscuro: se lee sobre cualquier fondo. */
@Composable
private fun Outlined(text: AnnotatedString, size: Float, lines: Int = 1) {
    val style = TextStyle(fontFamily = Figtree, fontSize = size.sp, lineHeight = (size * 1.18f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.01).em, textAlign = TextAlign.Center)
    Box(contentAlignment = Alignment.Center) {
        Text(AnnotatedString(text.text), maxLines = lines, overflow = TextOverflow.Ellipsis, style = style.copy(color = Color.Black.copy(alpha = 0.75f), drawStyle = Stroke(size * 0.16f, join = StrokeJoin.Round), shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 10f)))
        Text(text, maxLines = lines, overflow = TextOverflow.Ellipsis, style = style.copy(color = Color.White))
    }
}
