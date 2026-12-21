package com.agomm.music.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.agomm.music.Lyrics
import com.agomm.music.Player

/**
 * La letra de [song]: se busca en cuanto cambia la canción, esperando como mucho 2 s a saber su
 * duración (para elegir la versión correcta), y a la vez se prepara la de la siguiente de la cola.
 */
@Composable
fun rememberLyrics(song: com.agomm.music.Song?): androidx.compose.runtime.State<Lyrics?> =
    androidx.compose.runtime.produceState<Lyrics?>(null, song?.id) {
        value = null
        if (song == null) return@produceState
        Player.queue.getOrNull(Player.index + 1)?.let { com.agomm.music.LyricsRepository.prefetch(it) }
        val durationMs = kotlinx.coroutines.withTimeoutOrNull(2_000) {
            androidx.compose.runtime.snapshotFlow { if (!Player.isLoading && Player.current?.id == song.id) Player.durationMs else 0L }
                .first { it > 0 }
        } ?: 0L
        value = com.agomm.music.LyricsRepository.lyricsFor(song, durationMs / 1000f)
    }

/** Se adelanta un poco el reloj (como Better Lyrics) para que la palabra se encienda justo al cantarse. */
private const val KARAOKE_LEAD_MS = 115L

/**
 * Posición de la canción que avanza en cada fotograma: el reproductor solo la actualiza a ratos,
 * así que entre una lectura y otra se suma el tiempo que ha pasado (como mucho 1 s).
 */
@Composable
fun rememberSmoothPositionMs(): Long {
    var base by remember { mutableLongStateOf(Player.positionMs) }
    var baseAt by remember { mutableLongStateOf(System.nanoTime()) }
    var now by remember { mutableLongStateOf(System.nanoTime()) }
    val reported = Player.positionMs
    if (reported != base) {
        base = reported
        baseAt = System.nanoTime()
    }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { now = System.nanoTime() }
    }
    if (!Player.isPlaying) return base
    val elapsed = ((now - baseAt) / 1_000_000).coerceIn(0, 1_000)
    return base + elapsed
}

/**
 * Cuánto se ha cantado de la línea [index] (0..1). Las letras solo traen el tiempo de cada línea,
 * así que el tiempo se reparte entre sus letras: cada palabra dura según lo larga que sea.
 * La línea no ocupa todo el hueco hasta la siguiente si hay un silencio largo.
 */
fun lineProgress(lyrics: Lyrics, index: Int, positionMs: Long): Float {
    val line = lyrics.synced.getOrNull(index) ?: return 0f
    val chars = line.text.count { !it.isWhitespace() }
    if (chars == 0) return 0f
    val estimated = chars * 75L + 500L
    val gap = lyrics.synced.getOrNull(index + 1)?.let { it.timeMs - line.timeMs }
    val duration = (if (gap != null && gap > 0) minOf((gap * 0.92f).toLong(), estimated) else estimated).coerceAtLeast(400L)
    val elapsed = positionMs + KARAOKE_LEAD_MS - line.timeMs
    return (elapsed.toFloat() / duration).coerceIn(0f, 1f)
}

/**
 * Texto que se ilumina de izquierda a derecha según [progress], letra a letra y con borde suave,
 * como un karaoke. Encima del texto apagado ([dimColor]) se pinta el encendido, con un brillo leve.
 */
@Composable
fun KaraokeText(
    text: String,
    progress: Float,
    dimColor: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    litColor: Color = Color.White,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        color = dimColor,
        fontWeight = fontWeight,
        fontSize = fontSize,
        lineHeight = lineHeight,
        textAlign = textAlign,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val result = layout ?: return@drawWithContent
            if (progress <= 0f) return@drawWithContent
            val letters = text.indices.filter { !text[it].isWhitespace() }
            if (letters.isEmpty()) return@drawWithContent
            val litLetters = progress * letters.size
            val edge = 32.dp.toPx()
            val glow = Shadow(litColor.copy(alpha = if (progress < 1f) 0.55f else 0.25f), Offset.Zero, 20f)
            for (lineIndex in 0 until result.lineCount) {
                val start = result.getLineStart(lineIndex)
                val end = result.getLineEnd(lineIndex, visibleEnd = true)
                if (end <= start) continue
                val top = result.getLineTop(lineIndex)
                val bottom = result.getLineBottom(lineIndex)
                val lineLeft = result.getLineLeft(lineIndex)
                val lineRight = result.getLineRight(lineIndex)
                val before = letters.count { it < start }
                val inLine = letters.filter { it in start until end }
                if (inLine.isEmpty()) continue
                val litHere = litLetters - before
                val x = when {
                    litHere <= 0f -> continue
                    litHere >= inLine.size -> lineRight
                    else -> {
                        val whole = litHere.toInt()
                        val box = result.getBoundingBox(inLine[whole])
                        box.left + (box.right - box.left) * (litHere - whole)
                    }
                }
                clipRect(lineLeft - edge, top, x, bottom) {
                    drawText(result, color = litColor, shadow = glow)
                }
                if (x < lineRight) {
                    clipRect(x, top, x + edge, bottom) {
                        drawText(result, brush = Brush.horizontalGradient(listOf(litColor, litColor.copy(alpha = 0f)), startX = x, endX = x + edge))
                    }
                }
            }
        }
    )
}
