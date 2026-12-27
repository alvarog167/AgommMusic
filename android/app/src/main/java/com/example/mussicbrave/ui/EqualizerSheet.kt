package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.playback.AppEqualizer
import com.example.mussicbrave.ui.components.SpotifyChip
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Ecualizador de la app: interruptor, curva animada, preajustes y una barra por frecuencia. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(onDismiss: () -> Unit, onOpenSystemEqualizer: () -> Unit) {
    val context = LocalContext.current
    AppEqualizer.init(context)
    val s by AppEqualizer.state.collectAsState()

    SpotifySheet(onDismiss) { dismiss ->
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Ecualizador"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Text(if (s.enabled) tr(s.preset) else tr("Desactivado"), color = if (s.enabled) SpotifyGreen else SpotifyTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Switch(
                    checked = s.enabled,
                    onCheckedChange = { AppEqualizer.setEnabled(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SpotifyGreen),
                    modifier = Modifier.semantics { contentDescription = tr("Activar ecualizador") }
                )
            }

            // Uno para cada aparato
            val each by AppEqualizer.perDevice.collectAsState(); val output by AppEqualizer.output.collectAsState()
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))
                    .clickable { AppEqualizer.setPerDevice(!each) }.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Uno para cada aparato"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (each) tr("Este es el de: {0}", output.label) else tr("Tus cascos, el coche y el altavoz, cada uno con el suyo"), color = SpotifyTextSecondary, fontSize = 13.sp)
                }
                Switch(each, { AppEqualizer.setPerDevice(it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SpotifyGreen))
            }

            // Curva (se mueve con muelle al cambiar de preajuste)
            val animated = s.levels.mapIndexed { i, v ->
                animateFloatAsState(v, spring(dampingRatio = 0.7f, stiffness = 200f), label = "eq$i").value
            }
            EqCurve(animated, s.minDb, s.maxDb, s.enabled)

            // Preajustes
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppEqualizer.PRESETS.keys.forEach { name ->
                    SpotifyChip(tr(name), s.enabled && s.preset == name, { AppEqualizer.setPreset(name) })
                }
            }

            // Bandas
            Spacer(Modifier.height(8.dp))
            s.frequencies.forEachIndexed { i, hz ->
                val level = s.levels.getOrElse(i) { 0f }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(freqLabel(hz), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.widthIn(min = 58.dp))
                    val colors = SliderDefaults.colors(
                        thumbColor = Color.White, activeTrackColor = if (s.enabled) SpotifyGreen else SpotifyTextSecondary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                    )
                    Slider(
                        value = level,
                        onValueChange = { AppEqualizer.setBand(i, Math.round(it * 2) / 2f) },
                        valueRange = s.minDb..s.maxDb,
                        colors = colors,
                        modifier = Modifier.weight(1f).semantics { contentDescription = tr("Banda ") + freqLabel(hz) },
                        thumb = { Box(Modifier.size(18.dp).clip(CircleShape).background(Color.White)) },
                        track = { st ->
                            SliderDefaults.Track(sliderState = st, colors = colors, drawStopIndicator = null, thumbTrackGapSize = 0.dp, modifier = Modifier.height(5.dp))
                        }
                    )
                    Text(
                        (if (level > 0) "+" else "") + (if (level % 1f == 0f) level.toInt().toString() else level.toString()) + " dB",
                        color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.widthIn(min = 52.dp).padding(start = 8.dp)
                    )
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                TextButton(onClick = { AppEqualizer.setPreset("Plano") }) { Text(tr("Restablecer"), color = SpotifyTextSecondary) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { dismiss(onOpenSystemEqualizer) }) { Text(tr("Ecualizador del sistema"), color = SpotifyTextSecondary) }
            }
            Text(
                tr("Se aplica a toda la música de AgommMusic, también en el coche y con los auriculares."),
                color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)
            )
        }
    }
}

/** La curva del ecualizador con relleno degradado. */
@Composable
private fun EqCurve(levels: List<Float>, minDb: Float, maxDb: Float, enabled: Boolean) {
    val color = if (enabled) SpotifyGreen else SpotifyTextSecondary
    Canvas(
        Modifier
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.04f))
    ) {
        if (levels.isEmpty()) return@Canvas
        val pad = 16.dp.toPx()
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        fun y(db: Float) = pad + h * (1f - (db - minDb) / (maxDb - minDb))
        // Línea de 0 dB
        drawLine(Color.White.copy(alpha = 0.12f), Offset(pad, y(0f)), Offset(size.width - pad, y(0f)), strokeWidth = 1.dp.toPx())
        val pts = levels.mapIndexed { i, db -> Offset(pad + w * i / (levels.size - 1).coerceAtLeast(1), y(db)) }
        val line = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val p0 = pts[i - 1]; val p1 = pts[i]
                val mx = (p0.x + p1.x) / 2
                cubicTo(mx, p0.y, mx, p1.y, p1.x, p1.y)
            }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        pts.forEach { drawCircle(Color.White, radius = 4.dp.toPx(), center = it) }
    }
}

private fun freqLabel(hz: Int) = if (hz >= 1000) (if (hz % 1000 == 0) "${hz / 1000}" else String.format("%.1f", hz / 1000f)) + " kHz" else "$hz Hz"
