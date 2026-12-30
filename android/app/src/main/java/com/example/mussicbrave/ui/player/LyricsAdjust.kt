package com.example.mussicbrave.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.Song
import com.example.mussicbrave.tr
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * «Ajustar la letra»: antes o después, otra versión, o como estaba. ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la
 * cabecera): cambia los dos.
 */

/** Lo grande que se ve la letra, en todas las canciones. */
object LyricsSize {
    private val steps = listOf(0.7f, 0.85f, 1f, 1.2f, 1.4f, 1.7f)
    /** Lo guarda cada app a su manera. */
    private var keep: (Float) -> Unit = {}
    var scale by mutableFloatStateOf(1f); private set

    fun start(saved: Float, keep: (Float) -> Unit) { scale = steps.minBy { abs(it - saved) }; this.keep = keep }
    fun step(by: Int) { scale = steps[(steps.indexOf(scale) + by).coerceIn(steps.indices)]; keep(scale) }
}

/** [synced]: la que se ve lleva tiempos. [seconds]: lo que dura la canción. */
@Composable
fun LyricsAdjust(song: Song, synced: Boolean, seconds: () -> Float, accent: Color, say: (String) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var moved by remember(song.id) { mutableLongStateOf(0L) }
    var all by remember(song.id) { mutableStateOf<List<Lyrics>?>(null) }
    var which by remember(song.id) { mutableIntStateOf(0) }
    var busy by remember(song.id) { mutableStateOf(false) }
    fun move(ms: Long) { moved += ms; scope.launch { LyricsRepository.nudge(song.id, ms) } }
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xF21C1C1C)).padding(10.dp), Arrangement.spacedBy(8.dp)) {
        if (synced) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(tr("Antes"), Modifier.weight(1f)) { move(-STEP) }
            Text(if (moved == 0L) tr("A su hora") else (if (moved > 0) "+" else "−") + String.format(Lang.locale, "%.2f", abs(moved) / 1000f) + " s", color = if (moved == 0L) Color.White.copy(alpha = 0.7f) else accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
            Chip(tr("Después"), Modifier.weight(1f)) { move(STEP) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Chip(if (busy) tr("Buscando…") else if ((all?.size ?: 0) > 1) tr("Otra letra ({0} de {1})", which + 1, all!!.size) else tr("Otra letra"), Modifier.weight(1f)) {
                if (!busy) scope.launch {
                    busy = true
                    val list = all ?: LyricsRepository.others(song, seconds()).also { all = it }
                    if (list.size < 2) say(tr("No hay otra letra de esta canción"))
                    else { which = (which + 1) % list.size; moved = 0; LyricsRepository.use(song.id, list[which]) }
                    busy = false
                }
            }
            Chip(tr("Como estaba"), Modifier.weight(1f)) { moved = 0; which = 0; scope.launch { LyricsRepository.reset(song.id) } }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Chip(tr("Más pequeña"), Modifier.weight(1f)) { LyricsSize.step(-1) }
            Text("${(LyricsSize.scale * 100).roundToInt()} %", color = if (LyricsSize.scale == 1f) Color.White.copy(alpha = 0.7f) else accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 58.dp))
            Chip(tr("Más grande"), Modifier.weight(1f)) { LyricsSize.step(1) }
        }
    }
}
private const val STEP = 250L

@Composable
private fun Chip(text: String, modifier: Modifier, onClick: () -> Unit) =
    Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 9.dp))
