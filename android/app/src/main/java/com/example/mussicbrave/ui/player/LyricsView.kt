package com.example.mussicbrave.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.mussicbrave.LyricLine
import com.example.mussicbrave.LyricWord
import com.example.mussicbrave.Lyrics
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** Cómo se ve la letra. */
class LyricsLook(
    val style: TextStyle,
    /** Entre frase y frase. */
    val gap: Dp,
    /** A qué altura queda la frase que suena (0 arriba, 1 abajo). */
    val anchor: Float = 0.38f,
    /** Cuánto se desenfocan las que no suenan (0 = nada). */
    val blur: Dp = 1.3.dp,
    /** Cuánto se ven las que no suenan. */
    val dim: Float = 0.34f,
    /** Margen a los lados: dentro de la letra, para que ni el brillo ni el desenfoque se corten. */
    val side: Dp = 0.dp,
    val ink: Color = Color.White
)

/** La frase entra en su sitio un poco antes de cantarse. */
private const val EARLY_MS = 280L
/** Lo que tarda en verse un dibujo desde que se pide. */
private const val SCREEN_MS = 35L

/**
 * La letra al compás de la canción: cada palabra se enciende y sube justo cuando se canta (las notas
 * largas brillan), y las frases se deslizan con inercia, una detrás de otra. Se puede mover a mano y
 * vuelve sola. [position]: el milisegundo que suena; se lee al dibujar. [bottom]: a qué altura (de 0
 * a 1) empieza a perderse por abajo.
 */
@Composable
fun LyricsView(lyrics: Lyrics, position: () -> Long, look: LyricsLook, modifier: Modifier = Modifier, bottom: () -> Float = { 0.78f }, end: () -> Float = { bottom() + 0.22f }, onHold: ((Int) -> Unit)? = null, onSeek: (Long) -> Unit) {
    val lines = lyrics.synced
    val list = rememberLazyListState()
    val drift = remember { Drift() }
    val measurer = rememberTextMeasurer(0)
    // Moviéndola a mano: todo nítido y sin tirar de ella durante unos segundos
    var touches by remember { mutableIntStateOf(0) }
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(touches) { if (touches > 0) { browsing = true; delay(3500); browsing = false } }
    val current by remember(lyrics, position) { derivedStateOf { lyrics.currentIndex(position() + EARLY_MS) } }

    BoxWithConstraints(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.type == PointerEventType.Scroll || e.type == PointerEventType.Move && e.changes.any { it.pressed && (it.position - it.previousPosition).getDistance() > 1f }) { drift.stop(); touches++ }
                }
            }
        }
    ) {
        val top = maxHeight * look.anchor
        LaunchedEffect(current, browsing, lines.size, top) {
            if (browsing) return@LaunchedEffect
            drift.follow(list, current.coerceAtLeast(0))
        }
        LazyColumn(
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black, bottom() to Color.Black, end().coerceIn(bottom(), 1f) to Color.Transparent), blendMode = BlendMode.DstIn)
                },
            list, PaddingValues(top = top, bottom = maxHeight * (1 - look.anchor))
        ) {
            itemsIndexed(lines) { i, line ->
                val next = lines.getOrNull(i + 1)?.timeMs ?: Long.MAX_VALUE
                // Se queda encendida hasta que entra la siguiente, o hasta que acaba si se cantan a la vez
                val until = if (line.endMs - 300 > next) line.endMs else next
                val lit by remember(lyrics, position) { derivedStateOf { position().let { it + EARLY_MS >= line.timeMs && it + EARLY_MS < until } } }
                SungLine(line, next, lit, if (browsing) 0 else abs(i - current), i > current, position, look, measurer, { drift.lag(i - current) }, onHold?.let { { it(i) } }) { onSeek(line.timeMs) }
            }
        }
    }
}

/** La letra sin tiempos: solo el texto. */
fun LyricsLook.plainStyle() = style.copy(color = ink.copy(alpha = 0.88f), fontSize = style.fontSize * 0.72f, lineHeight = style.lineHeight * 0.78f)

// ====================================================================== El movimiento

/**
 * Lleva la frase que suena a su sitio. Cada cambio es un empujón con inercia y se suman, así que
 * aunque lleguen seguidos no hay tirones; las de abajo salen un poco más tarde cada una.
 */
private class Drift {
    private class Push(val by: Float) { var at = -1L }

    private val pushes = ArrayList<Push>()
    private var time by mutableLongStateOf(0L)
    private var placed = false

    private fun part(p: Push, t: Long, late: Float = 0f): Float {
        val s = (t - p.at) / 1e9f - late
        return if (p.at < 0 || s <= 0) 0f else 1 - (1 + SPEED * s) * exp(-SPEED * s)
    }

    fun stop() = pushes.clear()

    /** Cuánto va retrasada la frase que está [below] por debajo de la que suena. */
    fun lag(below: Int): Float {
        val t = time
        if (pushes.isEmpty() || below <= 0) return 0f
        val late = below.coerceAtMost(9) * 0.032f
        return pushes.sumOf { (it.by * (part(it, t) - part(it, t, late))).toDouble() }.toFloat()
    }

    suspend fun follow(list: LazyListState, index: Int) {
        // La lista tiene su margen de arriba justo donde va la frase que suena: su sitio es el 0
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (item == null || !placed) { stop(); list.scrollToItem(index); placed = true; return }
        val left = item.offset - pushes.sumOf { (it.by * (1 - part(it, time))).toDouble() }.toFloat()
        if (abs(left) > 1f) pushes += Push(left)
        while (pushes.isNotEmpty()) androidx.compose.runtime.withFrameNanos { now ->
            var move = 0f
            for (p in pushes) { if (p.at < 0) p.at = now; move += p.by * (part(p, now) - part(p, time)) }
            pushes.removeAll { now - it.at > 1_500_000_000L }
            time = now
            list.dispatchRawDelta(move)
        }
    }

    private companion object { const val SPEED = 9.5f }
}

// ====================================================================== Una frase

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SungLine(
    line: LyricLine, nextMs: Long, lit: Boolean, distance: Int, ahead: Boolean, position: () -> Long, look: LyricsLook, measurer: TextMeasurer,
    lag: () -> Float, onHold: (() -> Unit)?, onClick: () -> Unit
) {
    val on = animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 260 else 520))
    val away = animateFloatAsState(if (lit) 0f else distance.coerceAtMost(4).toFloat() * (if (ahead) 1f else 1.4f), tween(450))
    val gone = animateFloatAsState(if (lit || ahead || distance == 0) 0f else 1f, tween(450))
    val sheet = remember(line, look) { SheetHolder(line, look, measurer) }
    Layout(
        {},
        Modifier
            .graphicsLayer {
                translationY = lag()
                // Lo ya cantado se retira más que lo que viene
                alpha = 1f - 0.45f * gone.value
                val s = 0.965f + 0.035f * on.value
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(if (line.duet) 1f else 0f, 0.5f)
                val r = away.value * look.blur.toPx()
                renderEffect = if (r > 0.6f) BlurEffect(r, r, TileMode.Decal) else null
            }
            .combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = onHold, onClick = onClick)
            .padding(horizontal = look.side, vertical = look.gap / 2)
            .semantics { text = AnnotatedString(line.text) }
            .drawBehind { sheet.now?.draw(this, on, position, nextMs) }
    ) { _, limits ->
        val s = sheet.at(limits.maxWidth)
        layout(limits.maxWidth, s.height) {}
    }
}

private class SheetHolder(private val line: LyricLine, private val look: LyricsLook, private val measurer: TextMeasurer) {
    var now: Sheet? by mutableStateOf(null)
    fun at(width: Int): Sheet = now?.takeIf { it.width == width } ?: Sheet(line, look, measurer, width).also { now = it }
}

/** Una frase ya medida: entera, para cuando no suena, y palabra a palabra, para cuando se canta. */
private class Sheet(private val line: LyricLine, private val look: LyricsLook, measurer: TextMeasurer, val width: Int) {
    private class Piece(val word: LyricWord, val text: TextLayoutResult, val x: Float, val y: Float) {
        /** Notas largas: brillan y crecen un poco. */
        val held = word.endMs - word.timeMs >= 900 && word.text.trim().length in 1..14
    }
    private class Block(val whole: TextLayoutResult, val pieces: List<Piece>, val y: Float)

    private val blocks: List<Block>
    val height: Int

    init {
        val base = look.style.copy(textAlign = if (line.duet) TextAlign.End else TextAlign.Start)
        val limits = Constraints(minWidth = width, maxWidth = width)
        val out = ArrayList<Block>(2)
        var y = 0f
        for ((words, style) in listOf(line.words to base, line.backing to base.copy(fontSize = base.fontSize * 0.62f, lineHeight = base.lineHeight * 0.66f))) {
            val first = out.isEmpty()
            if (words.isEmpty() && (!first || line.text.isBlank())) continue
            val raw = if (words.isEmpty()) line.text else words.joinToString("") { it.text }
            val text = raw.trim()
            val whole = measurer.measure(text, style, constraints = limits)
            var from = -(raw.length - raw.trimStart().length)
            val pieces = words.mapNotNull { w ->
                val lead = w.text.length - w.text.trimStart().length
                val at = from + lead
                from += w.text.length
                val shown = w.text.trim()
                if (shown.isEmpty() || at !in text.indices) return@mapNotNull null
                val row = whole.getLineForOffset(at)
                val piece = measurer.measure(shown, style, softWrap = false, maxLines = 1)
                Piece(w, piece, whole.getHorizontalPosition(at, true), whole.getLineBaseline(row) - piece.firstBaseline)
            }
            out += Block(whole, pieces, y)
            y += whole.size.height
        }
        blocks = out
        height = if (out.isEmpty()) (measurer.measure("♪", base).size.height * 0.8f).toInt() else y.toInt()
    }

    fun draw(scope: DrawScope, lit: State<Float>, position: () -> Long, nextMs: Long) = with(scope) {
        val on = lit.value
        if (blocks.isEmpty()) { if (on > 0.01f) dots(on, position(), nextMs); return@with }
        val dim = look.ink.copy(alpha = look.dim)
        val now = if (on > 0.01f) position() + SCREEN_MS else 0L
        for (b in blocks) {
            if (on <= 0.01f || b.pieces.isEmpty()) {
                drawText(b.whole, look.ink.copy(alpha = look.dim + (1 - look.dim) * on), Offset(0f, b.y))
                continue
            }
            for (p in b.pieces) piece(p, b.y, now, on, dim)
        }
    }

    private fun DrawScope.piece(p: Piece, top: Float, now: Long, on: Float, dim: Color) {
        val w = p.text.size.width.toFloat(); val h = p.text.size.height.toFloat()
        val long = (p.word.endMs - p.word.timeMs).coerceAtLeast(60)
        val sung = (now - p.word.timeMs).toFloat() / long
        // Sube despacio, aunque la palabra sea corta
        val rise = ((now - p.word.timeMs) / long.coerceAtLeast(650).toFloat()).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }
        val at = Offset(p.x, top + p.y - rise * on * h * 0.035f)
        val full = look.ink.copy(alpha = look.dim + (1 - look.dim) * on)
        val glow = if (p.held && sung in 0f..1.25f) sin(PI.toFloat() * (sung / 1.25f)) * on else 0f
        fun paint() = when {
            sung <= 0f -> drawText(p.text, dim, at)
            sung >= 1f && glow <= 0f -> drawText(p.text, full, at)
            else -> {
                val soft = h * 0.55f
                val edge = at.x + sung.coerceAtMost(1f) * (w + soft)
                drawText(
                    p.text, Brush.horizontalGradient(0f to full, 1f to dim, startX = edge - soft, endX = edge), at,
                    shadow = if (glow > 0.03f) Shadow(look.ink.copy(alpha = 0.65f * glow), Offset.Zero, h * 0.28f * glow + 1f) else null
                )
            }
        }
        if (glow > 0.01f) scale(1 + 0.045f * glow, Offset(at.x + w / 2, at.y + h * 0.75f)) { paint() } else paint()
    }

    /** Un rato sin voz: tres puntos que se van llenando. */
    private fun DrawScope.dots(on: Float, now: Long, nextMs: Long) {
        val total = (nextMs.coerceAtMost(line.timeMs + 60_000) - line.timeMs).coerceAtLeast(1)
        val done = ((now - line.timeMs).toFloat() / total).coerceIn(0f, 1f)
        val r = size.height * 0.17f
        // Respiran, y se recogen justo antes de que vuelva la voz
        val breath = 1 + 0.10f * sin(now / 1000f * PI.toFloat() * 0.9f)
        val leave = ((nextMs - now) / 350f).coerceIn(0f, 1f)
        val from = if (line.duet) size.width - r * 9 else 0f
        for (i in 0..2) {
            val fill = (done * 3 - i).coerceIn(0f, 1f)
            drawCircle(look.ink.copy(alpha = (0.25f + 0.75f * fill) * on * leave), r * breath * (0.6f + 0.4f * leave), Offset(from + r * 1.2f + i * r * 3.2f, size.height / 2))
        }
    }
}
