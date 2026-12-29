package com.agomm.music.ui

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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agomm.music.LyricLine
import com.agomm.music.LyricWord
import com.agomm.music.Lyrics
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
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
/** Un giro que no se ve (grados): con el texto recto del todo, las letras saltan de píxel en píxel al moverse. */
private const val TILT = 0.03f

/**
 * La letra al compás de la canción: cada palabra se enciende y sube justo cuando se canta (las notas
 * largas brillan), y las frases se deslizan con inercia, una detrás de otra. Se puede mover a mano y
 * vuelve sola. Todo va con [clock], a ritmo constante. De [bottom] a [end] (de 0 a 1) se pierde por abajo.
 */
@Composable
fun LyricsView(lyrics: Lyrics, clock: LyricsClock, look: LyricsLook, modifier: Modifier = Modifier, bottom: () -> Float = { 0.78f }, end: () -> Float = { bottom() + 0.22f }, /** Lo de arriba que no se ve: donde hay botones. */ hidden: Float = 0f, onHold: ((Int) -> Unit)? = null, onSeek: (Long) -> Unit) {
    val lines = lyrics.synced
    val list = rememberLazyListState()
    val motion = remember(clock) { Motion(clock.at(System.nanoTime())) }
    val measurer = rememberTextMeasurer(0)
    val sheets = remember(lyrics, look, measurer) { lines.map { SheetHolder(it, look, measurer) } }
    // Moviéndola a mano: todo nítido y sin tirar de ella durante unos segundos
    var touches by remember { mutableIntStateOf(0) }
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(touches) { if (touches > 0) { browsing = true; delay(3500); browsing = false } }
    val current by remember(lyrics, motion) { derivedStateOf { lyrics.currentIndex(motion.ms + EARLY_MS) } }
    LaunchedEffect(clock.playing) { motion.wake() }
    LaunchedEffect(motion, sheets) {
        while (true) {
            if (clock.playing || motion.moving) clock.frame { t ->
                val calm = !motion.moving
                motion.step(t, clock.at(t), list)
                // En los ratos quietos se prepara lo que viene, para no hacerlo mientras se mueve
                if (calm) for (i in current + 1..minOf(current + 14, sheets.lastIndex)) if (sheets[i].prepare(sheets[current.coerceAtLeast(0)])) break
            } else { motion.rest(); clock.calm(); motion.ms = clock.at(System.nanoTime()) }
        }
    }

    BoxWithConstraints(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.type == PointerEventType.Scroll || e.type == PointerEventType.Move && e.changes.any { it.pressed && (it.position - it.previousPosition).getDistance() > 1f }) { motion.drift.stop(); touches++ }
                }
            }
        }
    ) {
        val top = maxHeight * look.anchor
        LaunchedEffect(current, browsing, lines.size, top, motion) { if (!browsing) motion.follow(list, current.coerceAtLeast(0)) }
        LazyColumn(
            Modifier.fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(hidden to Color.Transparent, hidden + 0.14f to Color.Black, bottom() to Color.Black, end().coerceIn(bottom(), 1f) to Color.Transparent), blendMode = BlendMode.DstIn)
                },
            list, PaddingValues(top = top, bottom = maxHeight * (1 - look.anchor))
        ) {
            itemsIndexed(lines) { i, line ->
                val next = lines.getOrNull(i + 1)?.timeMs ?: Long.MAX_VALUE
                // Se queda encendida hasta que entra la siguiente, o hasta que acaba si se cantan a la vez
                val until = if (line.endMs - 300 > next) line.endMs else next
                val lit by remember(lyrics, motion) { derivedStateOf { motion.ms.let { it + EARLY_MS >= line.timeMs && it + EARLY_MS < until } } }
                SungLine(line, next, lit, if (browsing) 0 else abs(i - current), i > current, motion, look, sheets[i], { motion.drift.lag(i - current) }, onHold?.let { { it(i) } }) { onSeek(line.timeMs) }
            }
        }
    }
}

/** La letra sin tiempos: solo el texto. */
fun LyricsLook.plainStyle() = style.copy(color = ink.copy(alpha = 0.88f), fontSize = style.fontSize * 0.72f, lineHeight = style.lineHeight * 0.78f)

// ====================================================================== El movimiento

/** Lo que se mueve en la letra. Avanza todo a la vez, una vez por dibujo. [ms]: lo que va sonando. */
private class Motion(start: Long) {
    var ms by mutableLongStateOf(start)
    val drift = Drift()
    private val glides = ArrayList<Glide>()
    private val bell = Channel<Unit>(Channel.CONFLATED)
    val moving get() = drift.moving || glides.isNotEmpty()

    fun step(t: Long, song: Long, list: LazyListState) {
        ms = song
        drift.step(list, t)
        glides.removeAll { it.step(t) }
    }

    fun wake() { bell.trySend(Unit) }
    /** Espera a que haya algo que mover; de vez en cuando mira si han movido la canción en pausa. */
    suspend fun rest() { withTimeoutOrNull(250) { bell.receive() } }

    suspend fun follow(list: LazyListState, index: Int) { drift.follow(list, index); wake() }
    fun go(glide: Glide, to: Float, ms: Int) { if (glide.go(to, ms)) { if (glide !in glides) glides += glide; wake() } }
}

/** Un valor que va suavemente a otro. */
private class Glide(start: Float) {
    var value by mutableFloatStateOf(start); private set
    private var from = start; private var to = start; private var at = -1L; private var nanos = 1f

    fun go(target: Float, ms: Int): Boolean {
        if (target == to) return false
        from = value; to = target; at = -1; nanos = ms * 1e6f
        return true
    }

    /** true si ya ha llegado. */
    fun step(t: Long): Boolean {
        if (at < 0) at = t
        val x = ((t - at) / nanos).coerceIn(0f, 1f)
        value = if (x >= 1f) to else from + (to - from) * x * x * (3 - 2 * x)
        return x >= 1f
    }
}

/**
 * Lleva la frase que suena a su sitio. Cada cambio es un empujón con inercia y se suman, así que
 * aunque lleguen seguidos no hay tirones; las de abajo salen un poco más tarde cada una.
 */
private class Drift {
    private class Push(val by: Float) { var at = -1L }

    private val pushes = ArrayList<Push>()
    private var time by mutableLongStateOf(0L)
    /** La lista se coloca en píxeles enteros: esto es lo que le falta para ir seguida. */
    private var rest by mutableFloatStateOf(0f)
    private var target = 0
    private var placed = false
    val moving get() = pushes.isNotEmpty()

    private fun part(p: Push, t: Long, late: Float = 0f): Float {
        val s = (t - p.at) / 1e9f - late
        return if (p.at < 0 || s <= 0) 0f else 1 - (1 + SPEED * s) * exp(-SPEED * s)
    }

    fun stop() { pushes.clear(); rest = 0f }

    /** Cuánto se aparta de la lista la frase que está [below] por debajo de la que suena. */
    fun lag(below: Int): Float {
        val t = time
        if (pushes.isEmpty() || below <= 0) return rest
        val late = below.coerceAtMost(9) * 0.032f
        return rest + pushes.sumOf { (it.by * (part(it, t) - part(it, t, late))).toDouble() }.toFloat()
    }

    private fun left(t: Long) = pushes.sumOf { (it.by * (1 - part(it, t))).toDouble() }.toFloat()
    private fun offset(list: LazyListState) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }?.offset

    suspend fun follow(list: LazyListState, index: Int) {
        target = index
        // La lista tiene su margen de arriba justo donde va la frase que suena: su sitio es el 0
        val at = offset(list)
        if (at == null || !placed) { stop(); list.scrollToItem(index); placed = true; return }
        val more = at - left(time)
        if (abs(more) > 1f) pushes += Push(more)
    }

    fun step(list: LazyListState, t: Long) {
        if (pushes.isEmpty()) return
        for (p in pushes) if (p.at < 0) p.at = t
        pushes.removeAll { t - it.at > 1_300_000_000L }
        val want = left(t)
        val move = (offset(list) ?: return stop()) - want
        if (abs(move) >= 0.5f) list.dispatchRawDelta(move.roundToInt().toFloat())
        rest = (want - (offset(list) ?: 0)).takeIf { abs(it) < 1.5f && pushes.isNotEmpty() } ?: 0f
        time = t
    }

    private companion object { const val SPEED = 9.5f }
}

// ====================================================================== Una frase

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SungLine(
    line: LyricLine, nextMs: Long, lit: Boolean, distance: Int, ahead: Boolean, motion: Motion, look: LyricsLook, sheet: SheetHolder,
    lag: () -> Float, onHold: (() -> Unit)?, onClick: () -> Unit
) {
    val away = if (lit) 0f else distance.coerceAtMost(4).toFloat() * (if (ahead) 1f else 1.4f)
    val gone = if (lit || ahead || distance == 0) 0f else 1f
    val on = remember { Glide(if (lit) 1f else 0f) }; val far = remember { Glide(away) }; val past = remember { Glide(gone) }
    SideEffect { motion.go(on, if (lit) 1f else 0f, if (lit) 260 else 520); motion.go(far, away, 450); motion.go(past, gone, 450) }
    Layout(
        {},
        Modifier
            .graphicsLayer {
                translationY = lag()
                // Lo ya cantado se retira más que lo que viene
                alpha = 1f - 0.45f * past.value
                val s = 0.965f + 0.035f * on.value
                scaleX = s; scaleY = s; rotationZ = TILT
                transformOrigin = TransformOrigin(if (line.duet) 1f else 0f, 0.5f)
                val r = far.value * look.blur.toPx()
                renderEffect = if (r > 0.6f) BlurEffect(r, r, TileMode.Decal) else null
            }
            .onSecondary(onHold)
            .combinedClickable(remember { MutableInteractionSource() }, null, onLongClick = onHold, onClick = onClick)
            .padding(horizontal = look.side, vertical = look.gap / 2)
            .semantics { text = AnnotatedString(line.text) }
            .drawBehind { sheet.now?.draw(this, on.value, motion, nextMs) }
    ) { _, limits ->
        val s = sheet.at(limits.maxWidth)
        layout(limits.maxWidth, s.height) {}
    }
}

private class SheetHolder(private val line: LyricLine, private val look: LyricsLook, private val measurer: TextMeasurer) {
    var now: Sheet? by mutableStateOf(null)
    fun at(width: Int): Sheet = now?.takeIf { it.width == width } ?: Sheet(line, look, measurer, width).also { now = it }
    /** La mide ya, tan ancha como [like]. false si no hacía falta. */
    fun prepare(like: SheetHolder): Boolean = like.now?.width?.takeIf { it != now?.width }?.let { at(it) } != null
}

/** Una frase ya medida: entera, para cuando no suena, y palabra a palabra, para cuando se canta. */
private class Sheet(private val line: LyricLine, private val look: LyricsLook, measurer: TextMeasurer, val width: Int) {
    private class Piece(val word: LyricWord, val text: TextLayoutResult, val x: Float, val y: Float) {
        /** Notas largas: brillan y crecen un poco. */
        val held = word.endMs - word.timeMs >= 900 && word.text.trim().length in 1..14
        val right = x + text.size.width
        /** Por dónde va la luz al empezar la palabra y al acabarla, y cuándo la acaba. */
        var from = x; var to = x; var until = word.endMs
    }

    /** Las palabras de un renglón: la luz lo recorre seguida, sin pararse entre palabra y palabra. */
    private class Row(val pieces: List<Piece>) {
        val soft = pieces[0].text.size.height * 0.55f
        private val straight = pieces.zipWithNext().all { (a, b) -> b.x > a.x }

        init {
            pieces.forEachIndexed { i, p ->
                val next = pieces.getOrNull(i + 1)?.takeIf { straight && it.word.timeMs - p.word.endMs < 150 }
                p.until = maxOf(next?.word?.timeMs ?: p.word.endMs, p.word.timeMs + 60)
                p.from = if (straight && i > 0) maxOf(pieces[i - 1].to, p.x) else p.x
                p.to = maxOf(p.from, if (next != null) next.x + soft / 2 else p.right + soft)
            }
        }

        /** Hasta dónde llega la luz en la palabra [i]. */
        fun edge(i: Int, now: Long): Float {
            val k = pieces.indexOfLast { it.word.timeMs <= now }
            if (k < 0) return pieces[i].x
            if (!straight && i != k) return if (i < k) pieces[i].right + soft else pieces[i].x
            val p = pieces[k]
            return p.from + (p.to - p.from) * ((now - p.word.timeMs).toFloat() / (p.until - p.word.timeMs)).coerceIn(0f, 1f)
        }
    }
    /** [ink]: la traducción se ve algo menos que lo que se canta. */
    private class Block(val whole: TextLayoutResult, val rows: List<Row>, val y: Float, val ink: Float = 1f)

    private val blocks: List<Block>
    val height: Int

    init {
        val base = look.style.copy(textAlign = if (line.duet) TextAlign.End else TextAlign.Start, textMotion = TextMotion.Animated)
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
                row to Piece(w, piece, whole.getHorizontalPosition(at, true), whole.getLineBaseline(row) - piece.firstBaseline)
            }
            out += Block(whole, pieces.groupBy({ it.first }, { it.second }).values.map { Row(it) }, y)
            y += whole.size.height
        }
        if (line.alt.isNotEmpty() && out.isNotEmpty()) {
            val small = measurer.measure(line.alt, base.copy(fontSize = base.fontSize * 0.6f, lineHeight = base.lineHeight * 0.66f, fontWeight = FontWeight.SemiBold), constraints = limits)
            y += small.size.height / small.lineCount * 0.22f
            out += Block(small, emptyList(), y, 0.72f)
            y += small.size.height
        }
        blocks = out
        height = if (out.isEmpty()) (measurer.measure("♪", base).size.height * 0.8f).toInt() else y.toInt()
    }

    fun draw(scope: DrawScope, on: Float, motion: Motion, nextMs: Long) = with(scope) {
        if (blocks.isEmpty()) { if (on > 0.01f) dots(on, motion.ms, nextMs); return@with }
        val dim = look.ink.copy(alpha = look.dim)
        val now = if (on > 0.01f) motion.ms + SCREEN_MS else 0L
        for (b in blocks) {
            if (on <= 0.01f || b.rows.isEmpty()) {
                drawText(b.whole, look.ink.copy(alpha = (look.dim + (1 - look.dim) * on) * b.ink), Offset(0f, b.y))
                continue
            }
            for (r in b.rows) r.pieces.forEachIndexed { i, p -> piece(p, b.y, now, r.edge(i, now), r.soft, on, dim) }
        }
    }

    private fun DrawScope.piece(p: Piece, top: Float, now: Long, edge: Float, soft: Float, on: Float, dim: Color) {
        val w = p.text.size.width.toFloat(); val h = p.text.size.height.toFloat()
        val long = (p.word.endMs - p.word.timeMs).coerceAtLeast(60)
        val sung = (now - p.word.timeMs).toFloat() / long
        // Sube despacio, aunque la palabra sea corta
        val rise = ((now - p.word.timeMs) / long.coerceAtLeast(650).toFloat()).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }
        val at = Offset(p.x, top + p.y - rise * on * (h * 0.035f).roundToInt().coerceAtLeast(1))
        val full = look.ink.copy(alpha = look.dim + (1 - look.dim) * on)
        val glow = if (p.held && sung in 0f..1.25f) sin(PI.toFloat() * (sung / 1.25f)) * on else 0f
        fun paint() = when {
            edge <= p.x -> drawText(p.text, dim, at)
            edge - soft >= p.right && glow <= 0f -> drawText(p.text, full, at)
            else -> drawText(
                p.text, Brush.horizontalGradient(0f to full, 1f to dim, startX = edge - soft, endX = edge), at,
                shadow = if (glow > 0.03f) Shadow(look.ink.copy(alpha = 0.65f * glow), Offset.Zero, h * 0.28f * glow + 1f) else null
            )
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
