package com.example.mussicbrave.ui.player

import com.example.mussicbrave.tr
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.formatTime
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.runtime.derivedStateOf

/**
 * Barra de reproducción animada:
 *  - lo escuchado es una onda que se mueve mientras suena (y se aplana al pausar),
 *    con degradado del color de la portada al blanco;
 *  - al arrastrar, el punto crece con rebote, vibra un poco y una burbuja muestra el minuto;
 *  - mientras carga, un brillo recorre la parte pendiente.
 */
@Composable
fun PlaybackSeekBar(controller: PlayerController, accent: Color = Color.White) {
    val second = remember(controller) { mutableIntStateOf(0) }
    val at = rememberProgress(controller, 30, second)
    val duration = controller.duration
    val playing = controller.isPlaying
    val buffering = controller.isBuffering
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()

    val amplitude = animateDpAsState(if (playing && !dragging) 3.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 120f), label = "amp")
    val thumbRadius by animateDpAsState(if (dragging) 10.dp else 6.dp, spring(dampingRatio = 0.45f, stiffness = 500f), label = "thumb")
    val bubble by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "bubble")
    val moving by remember { derivedStateOf { amplitude.value > 0.1.dp } }
    val clock = rememberTicker(playing || buffering || moving, 30)
    val start = lerp(accent, Color.White, 0.35f)
    // Lo que pone a la izquierda: cambia una vez por segundo
    val told by remember(controller) { derivedStateOf { formatTime(if (dragging) dragFraction * controller.duration else second.intValue.toFloat()) } }

    Column(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .semantics { contentDescription = tr("Posición de la canción: {0} de {1}", told, formatTime(duration)) }
                .pointerInput(controller) {
                    detectTapGestures { offset ->
                        controller.seek((offset.x / size.width).coerceIn(0f, 1f) * controller.duration)
                    }
                }
                .pointerInput(controller) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        },
                        onDragEnd = {
                            at.floatValue = dragFraction
                            second.intValue = (dragFraction * controller.duration).toInt()
                            dragging = false
                            controller.seek(dragFraction * controller.duration)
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
            val x = size.width * if (dragging) dragFraction else at.floatValue
            val amp = amplitude.value.toPx()
            val phase = clock.value % 1_300 / 1_300f * 2f * PI.toFloat()

            // Parte pendiente (y brillo mientras carga)
            drawLine(Color.White.copy(alpha = 0.22f), Offset(x, cy), Offset(size.width, cy), stroke, cap = StrokeCap.Round)
            if (buffering) {
                val sx = size.width * (-0.3f + 1.6f * FastOutSlowInEasing.transform(clock.value % 1_200 / 1_200f))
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
                told,
                color = if (dragging) SpotifyGreen else Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                fontWeight = if (dragging) FontWeight.Bold else FontWeight.Normal
            )
            Text(if (duration > 0f) formatTime(duration) else "-:--", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}
