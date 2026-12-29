package com.agomm.music.ui

import com.agomm.music.tr
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateFloat
import com.agomm.music.formatTime
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Los mismos botones del reproductor que en el móvil: rebote al pulsar, play redondo blanco que
// cambia con un pequeño zoom, aleatorio con el mismo dibujo y el puntito verde cuando está activo.

/** Rebote al pulsar (como en el móvil) y un pelín más grande al pasar el ratón. */
fun Modifier.bounceClick(scaleDown: Float = 0.9f, hoverScale: Float = 1.06f, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        if (pressed) scaleDown else if (hovered) hoverScale else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
        .hoverable(interaction)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

/** Play / pausa: círculo blanco con el icono negro que cambia con zoom. */
@Composable
fun PlayCircleButton(playing: Boolean, size: Dp, loading: Boolean = false, container: Color = Color.White, content: Color = Color.Black, onClick: () -> Unit) {
    Box(
        Modifier.size(size).bounceClick(0.88f, 1.06f, onClick).clip(CircleShape).background(container),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(color = content, strokeWidth = 2.dp, modifier = Modifier.size(size * 0.5f))
        } else {
            AnimatedContent(
                playing,
                transitionSpec = { (scaleIn(initialScale = 0.5f) + fadeIn(tween(150))) togetherWith (scaleOut(targetScale = 0.5f) + fadeOut(tween(100))) }
            ) { p ->
                Icon(if (p) Ico.Pause else Ico.PlayArrow, if (p) tr("Pausar") else tr("Reproducir"), tint = content, modifier = Modifier.size(size * 0.55f))
            }
        }
    }
}

/** Anterior / siguiente: icono blanco con rebote. */
@Composable
fun ControlIcon(icon: ImageVector, description: String, size: Dp, tint: Color = TextMain, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val color by animateColorAsState(if (hovered) Color.White else tint.copy(alpha = 0.85f), tween(120))
    Box(Modifier.size(size + 12.dp).hoverable(src).bounceClick(0.8f, 1.08f, onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = color, modifier = Modifier.size(size))
    }
}

/** Aleatorio como en el móvil: verde cuando está activo, con el puntito debajo y destello ✨ si es el inteligente. */
@Composable
fun ShuffleButton(active: Boolean, size: Dp, inactive: Color = TextSub, smart: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val tint by animateColorAsState(if (active) Green else if (hovered) Color.White else inactive)
    val dot by animateDpAsState(if (active) 4.dp else 0.dp)
    // El destello aparece con un pequeño giro y rebote
    val sparkle by animateFloatAsState(if (smart) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 300f))
    Column(
        Modifier.size(size + 16.dp).hoverable(src).bounceClick(0.8f, 1.08f, onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Box {
            Icon(Ico.Shuffle, if (smart) tr("Aleatorio inteligente") else tr("Aleatorio"), tint = tint, modifier = Modifier.size(size))
            if (sparkle > 0.01f) {
                Icon(
                    Ico.AutoAwesome, null, tint = Green,
                    modifier = Modifier.size(size * 0.5f).align(Alignment.TopEnd).graphicsLayer {
                        translationX = size.toPx() * 0.25f
                        translationY = -size.toPx() * 0.2f
                        scaleX = sparkle; scaleY = sparkle
                        rotationZ = (1f - sparkle) * -180f
                    }
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Box(Modifier.size(dot).clip(CircleShape).background(Green))
    }
}

/** Repetir, a juego con el aleatorio: verde con su puntito cuando repite la cola, y con un «1» si es solo esta. */
@Composable
fun RepeatButton(mode: com.agomm.music.Player.Repeat, size: Dp, inactive: Color = TextSub, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val on = mode != com.agomm.music.Player.Repeat.OFF
    val tint by animateColorAsState(if (on) Green else if (hovered) Color.White else inactive)
    val dot by animateDpAsState(if (on) 4.dp else 0.dp)
    Column(
        Modifier.size(size + 16.dp).hoverable(src).bounceClick(0.8f, 1.08f, onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        val one = mode == com.agomm.music.Player.Repeat.ONE
        Icon(if (one) Ico.RepeatOne else Ico.Repeat, if (one) tr("Repetir esta canción") else if (on) tr("Repetir la cola") else tr("Repetir"), tint = tint, modifier = Modifier.size(size))
        Spacer(Modifier.height(3.dp))
        Box(Modifier.size(dot).clip(CircleShape).background(Green))
    }
}

/**
 * Me gusta como en el móvil: el corazón da un saltito, se pone verde y suelta un anillo de puntitos
 * (al quitarlo se encoge un momento).
 */
@Composable
fun LikeButton(liked: Boolean, size: Dp, inactive: Color = TextSub, onToggle: () -> Unit) {
    val scale = remember { androidx.compose.animation.core.Animatable(1f) }
    val burst = remember { androidx.compose.animation.core.Animatable(1f) }
    val firstRun = remember { booleanArrayOf(true) }
    androidx.compose.runtime.LaunchedEffect(liked) {
        if (firstRun[0]) { firstRun[0] = false; return@LaunchedEffect }
        if (liked) launch {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(520, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
        scale.animateTo(if (liked) 1.4f else 0.7f, tween(110))
        scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 500f))
    }
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val tint by animateColorAsState(if (liked) Green else if (hovered) Color.White else inactive)
    Box(
        Modifier.size(size + 12.dp).hoverable(src)
            .clickable(interactionSource = src, indication = null, onClick = onToggle)
            .drawBehind {
                val p = burst.value
                if (p >= 1f) return@drawBehind
                // Anillo de 8 puntitos verdes y blancos que se alejan y se desvanecen
                val base = this.size.minDimension / 2f
                val radius = base * (0.35f + 0.75f * p)
                val r = base * 0.09f * (1f - p * 0.6f)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0 + 22.5)
                    drawCircle(
                        if (i % 2 == 0) Green else Color.White, r,
                        center + androidx.compose.ui.geometry.Offset((kotlin.math.cos(a) * radius).toFloat(), (kotlin.math.sin(a) * radius).toFloat()),
                        alpha = (1f - p).coerceIn(0f, 1f)
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (liked) Ico.Favorite else Ico.FavoriteBorder,
            if (liked) tr("Quitar de Me gusta") else tr("Me gusta"), tint = tint,
            modifier = Modifier.size(size).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        )
    }
}

/**
 * Barra de progreso como la del móvil: lo escuchado es una onda que se mueve mientras suena (y se
 * aplana en pausa), el punto late, al pasar el ratón se ve el punto y al arrastrar crece y sale
 * una burbuja con el minuto. Mientras carga, un brillo recorre lo que falta.
 */
@Composable
fun WaveSeekBar(
    fraction: Float,
    durationMs: Long,
    playing: Boolean,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    height: Dp = 22.dp,
    onPreview: (Float?) -> Unit = {},
    onSeek: (Float) -> Unit
) {
    var dragging by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var dragFraction by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val currentSeek by androidx.compose.runtime.rememberUpdatedState(onSeek)
    val currentPreview by androidx.compose.runtime.rememberUpdatedState(onPreview)
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()

    // Todo lo que se mueve va con un reloj de 24 pasos por segundo: igual de suave a la vista y casi sin gastar
    val ticker = rememberTicker(playing || loading, 24)
    val song = remember { com.agomm.music.SongClock() }
    val place by androidx.compose.runtime.rememberUpdatedState(fraction)
    val amplitude by animateDpAsState(if (playing && !dragging) 2.5.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 120f))
    val thumb by animateDpAsState(if (dragging) 8.dp else if (hovered) 6.dp else if (playing) 4.dp else 0.dp, spring(dampingRatio = 0.45f, stiffness = 500f))
    val bubble by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f))
    val accent = Green

    androidx.compose.foundation.Canvas(
        modifier.height(height).hoverable(src).pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(Unit) {
                detectTapGestures { o -> currentSeek((o.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; dragFraction = (o.x / size.width).coerceIn(0f, 1f); currentPreview(dragFraction) },
                    onDragEnd = { dragging = false; currentPreview(null); currentSeek(dragFraction) },
                    onDragCancel = { dragging = false; currentPreview(null) },
                    onHorizontalDrag = { change, _ -> change.consume(); dragFraction = (change.position.x / size.width).coerceIn(0f, 1f); currentPreview(dragFraction) }
                )
            }
    ) {
        val ms = ticker.value
        val phase = ms % 1_300 / 1_300f * 2f * Math.PI.toFloat()
        val shimmer = -0.3f + 1.6f * (ms % 1_200 / 1_200f)
        val f = (if (dragging) dragFraction else if (playing && !loading && durationMs > 0) (song.now() * 1000 / durationMs).toFloat() else place).coerceIn(0f, 1f)
        val cy = size.height / 2f
        val stroke = 4.dp.toPx()
        val x = size.width * f
        val amp = amplitude.toPx()
        drawLine(Color.White.copy(alpha = 0.22f), androidx.compose.ui.geometry.Offset(x, cy), androidx.compose.ui.geometry.Offset(size.width, cy), stroke, cap = StrokeCap.Round)
        if (loading) {
            val sx = size.width * shimmer
            val from = maxOf(x, sx - 120f)
            val to = minOf(size.width, sx + 120f)
            if (to > from) drawLine(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), startX = sx - 120f, endX = sx + 120f),
                androidx.compose.ui.geometry.Offset(from, cy), androidx.compose.ui.geometry.Offset(to, cy), stroke, cap = StrokeCap.Round
            )
        }
        if (x > 0f) {
            val brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(if (hovered || dragging) accent else androidx.compose.ui.graphics.lerp(accent, Color.White, 0.55f), Color.White), startX = 0f, endX = x.coerceAtLeast(1f)
            )
            if (amp < 0.3f) {
                drawLine(brush, androidx.compose.ui.geometry.Offset(0f, cy), androidx.compose.ui.geometry.Offset(x, cy), stroke, cap = StrokeCap.Round)
            } else {
                val wavelength = 28.dp.toPx()
                val path = androidx.compose.ui.graphics.Path()
                var px = 0f
                path.moveTo(0f, cy + amp * kotlin.math.sin(-phase))
                while (px < x) {
                    px = minOf(px + 3f, x)
                    val fade = ((x - px) / (wavelength * 0.6f)).coerceIn(0f, 1f)
                    path.lineTo(px, cy + amp * fade * kotlin.math.sin(px / wavelength * 2f * Math.PI.toFloat() - phase))
                }
                drawPath(path, brush, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (playing && !dragging && thumb > 0.5.dp) {
            drawCircle(Color.White.copy(alpha = 0.18f), radius = thumb.toPx() * (1.6f + 0.3f * kotlin.math.sin(phase)), center = androidx.compose.ui.geometry.Offset(x, cy))
        }
        if (thumb > 0.5.dp) drawCircle(if (dragging) accent else Color.White, radius = thumb.toPx(), center = androidx.compose.ui.geometry.Offset(x, cy))
        if (bubble > 0.01f && durationMs > 0) {
            val label = textMeasurer.measure(
                formatTime((dragFraction * durationMs).toLong()),
                androidx.compose.ui.text.TextStyle(color = Color.Black, fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            )
            val w = label.size.width + 16.dp.toPx()
            val h = label.size.height + 6.dp.toPx()
            val bx = (x - w / 2f).coerceIn(0f, size.width - w)
            val by = cy - thumb.toPx() - 6.dp.toPx() - h
            drawRoundRect(accent.copy(alpha = bubble), androidx.compose.ui.geometry.Offset(bx, by), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2f))
            drawText(label, topLeft = androidx.compose.ui.geometry.Offset(bx + 8.dp.toPx(), by + 3.dp.toPx()), alpha = bubble)
        }
    }
}

/** El título grande de una lista o un artista: [top] sp, o menos si con la ventana pequeña se partiría una palabra o no cabría. */
@Composable
internal fun BigTitle(text: String, top: Int, lines: Int) = androidx.compose.foundation.layout.BoxWithConstraints {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val base = androidx.compose.material3.LocalTextStyle.current.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Black)
    val room = constraints.maxWidth
    val size = remember(text, top, room) {
        (top downTo 28 step 4).firstOrNull { sp ->
            val style = base.copy(fontSize = sp.sp, lineHeight = (sp * 1.12f).sp)
            text.split(' ').all { measurer.measure(it, style, softWrap = false).size.width <= room } &&
                !measurer.measure(text, style, maxLines = lines, constraints = androidx.compose.ui.unit.Constraints(maxWidth = room)).hasVisualOverflow
        } ?: 28
    }
    androidx.compose.material3.Text(text, color = TextMain, fontSize = size.sp, lineHeight = (size * 1.12f).sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Black, maxLines = lines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}
