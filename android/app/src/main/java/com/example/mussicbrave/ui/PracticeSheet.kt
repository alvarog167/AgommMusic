package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Cuts
import com.example.mussicbrave.LyricLine
import com.example.mussicbrave.Moments
import com.example.mussicbrave.Practice
import com.example.mussicbrave.formatTime
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.player.LyricsState
import com.example.mussicbrave.ui.player.rememberLyrics
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** «0,8×». */
internal fun practiceSpeed(v: Float) = com.example.mussicbrave.speedLabel(v)

private fun time(ms: Long) = formatTime(ms / 1000f)

/** «Recortada: suena de 0:20 a 3:10». */
private fun cutLabel(c: Cuts.Cut, total: Long) = tr("Recortada: suena de {0} a {1}", time(c.from), time(if (c.to > 0) c.to else total))

/** Practicar la canción que suena: su velocidad y el trozo que se repite. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeSheet(controller: PlayerController, say: (String, (() -> Unit)?) -> Unit, /** null: en este móvil no se puede. */ onTone: ((com.example.mussicbrave.Song, LongRange) -> Unit)?, onDismiss: () -> Unit) {
    val song = controller.currentSong ?: return onDismiss()
    val state = Practice.state.collectAsState().value?.takeIf { it.songId == song.id }
    val total = (controller.duration * 1000).toLong().coerceAtLeast(1L)
    val cut = Cuts.of(song.id)
    val lyrics by rememberLyrics(song, controller, seen = false)
    val lines = remember(lyrics) { (lyrics as? LyricsState.Loaded)?.lyrics?.synced.orEmpty().filter { it.text.any(Char::isLetter) } }
    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
            Text(tr("Practicar"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("${song.title} · ${song.artist}", color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

            Text(tr("Velocidad"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp))
            Text(tr("Más lenta o más rápida, con el mismo tono"), color = SpotifyTextSecondary, fontSize = 13.sp)
            Row(Modifier.padding(top = 10.dp).fillMaxWidth().horizontalScroll(rememberScrollState(if ((state?.speed ?: 1f) < 0.8f) 0 else Int.MAX_VALUE)), Arrangement.spacedBy(8.dp)) {
                Practice.speeds.forEach { v -> Pill(practiceSpeed(v), v == (state?.speed ?: 1f)) { Practice.speed(song.id, v) } }
            }

            // Al enviarla a otro aparato el sonido ya no pasa por aquí
            if (!com.example.mussicbrave.playback.Casting.active) {
                Text(tr("Cántala tú"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp))
                Text(tr("Baja la voz de quien canta. Con unas canciones se nota más que con otras"), color = SpotifyTextSecondary, fontSize = 13.sp)
                Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                    Pill(tr("Con voz"), state?.quiet != true) { Practice.quiet(song.id, false) }
                    Pill(tr("Voz baja"), state?.quiet == true) { Practice.quiet(song.id, true) }
                }
                val tone = state?.tone ?: 0
                Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Pill(tr("Más grave"), false, Modifier.weight(1f)) { Practice.tone(song.id, tone - 1) }
                    Text(if (tone == 0) tr("Su tono") else if (tone > 0) "+$tone" else "−${-tone}", color = if (tone == 0) SpotifyTextSecondary else SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 64.dp))
                    Pill(tr("Más aguda"), false, Modifier.weight(1f)) { Practice.tone(song.id, tone + 1) }
                }
            }

            Text(tr("Repetir un trozo"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp))
            Text(if (state?.loops == true) tr("De {0} a {1}, sin parar", time(state.from), time(state.to)) else if (cut != null) cutLabel(cut, total) else tr("Mueve los dos extremos, o márcalos mientras suena"), color = if (state?.loops == true) SpotifyGreen else SpotifyTextSecondary, fontSize = 13.sp)
            // Mientras se arrastra solo se mueve aquí: el reproductor se entera al soltar
            var range by remember(state?.from, state?.to, cut, total) { mutableStateOf(if (state?.loops == true) state.from.toFloat()..state.to.toFloat().coerceAtMost(total.toFloat()) else (cut?.from ?: 0L).toFloat()..(cut?.to?.takeIf { it in 1..total } ?: total).toFloat()) }
            RangeSlider(
                range, { range = it }, valueRange = 0f..total.toFloat(), modifier = Modifier.padding(top = 6.dp),
                onValueChangeFinished = {
                    if (range.start <= 0f && range.endInclusive >= total - 500f) Practice.unloop(song.id)
                    else Practice.loop(song.id, range.start.toLong().coerceAtMost(total - Practice.SHORTEST), range.endInclusive.toLong())
                },
                startThumb = { Dot() }, endThumb = { Dot() },
                track = { SliderDefaults.Track(it, Modifier.height(4.dp), drawStopIndicator = null, thumbTrackGapSize = 0.dp, trackInsideCornerSize = 0.dp, colors = SliderDefaults.colors(activeTrackColor = SpotifyGreen, inactiveTrackColor = Color.White.copy(alpha = 0.15f))) }
            )
            Row(Modifier.fillMaxWidth()) {
                Text(time(range.start.toLong()), color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(time(range.endInclusive.toLong()), color = SpotifyTextSecondary, fontSize = 12.sp)
            }
            Row(Modifier.padding(top = 12.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Pill(tr("Empieza aquí"), false, Modifier.weight(1f)) {
                    val at = controller.currentPositionMs.coerceAtMost(total - Practice.SHORTEST)
                    Practice.loop(song.id, at, state?.to?.takeIf { it > at + Practice.SHORTEST } ?: total)
                }
                Pill(tr("Acaba aquí"), false, Modifier.weight(1f)) {
                    val at = controller.currentPositionMs
                    Practice.loop(song.id, state?.from?.takeIf { it < at - Practice.SHORTEST } ?: 0L, at)
                }
            }
            if (state?.loops == true && Cuts.fits(state.from, state.to, total)) Pill(tr("Recortarla: que suene siempre solo este trozo"), false, Modifier.padding(top = 8.dp).fillMaxWidth()) {
                val undo = Cuts.set(song.id, state.from, state.to, total); Practice.unloop(song.id)
                dismiss { Cuts.of(song.id)?.let { say(cutLabel(it, total), undo) } }
            } else if (cut != null) Pill(tr("Quitar el recorte"), false, Modifier.padding(top = 8.dp).fillMaxWidth()) { say(tr("Vuelve a sonar entera"), Cuts.remove(song.id)) }
            if (onTone != null && state?.loops == true && state.to - state.from in com.example.mussicbrave.playback.Ringtone.SHORTEST..90_000)
                Pill(tr("Poner este trozo de tono de llamada"), false, Modifier.padding(top = 8.dp).fillMaxWidth()) { dismiss { onTone(song, state.from..state.to) } }
            if (lines.size > 1) Verses(song.id, lines, state, total, controller)
            if (state != null) Text(
                tr("Dejarla como siempre"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(50)).clickable(role = Role.Button) { dismiss { Practice.clear() } }.padding(vertical = 12.dp)
            )
        }
    }
}

/** Los versos de la letra: tocando el primero y el último se repite ese trozo. */
@Composable
private fun Verses(songId: String, lines: List<LyricLine>, state: Practice.State?, total: Long, controller: PlayerController) {
    val starts = remember(lines) { lines.map { it.timeMs } }
    val on = Practice.verses(state, starts)
    val list = rememberLazyListState(((on?.first ?: lines.indexOfLast { it.timeMs <= controller.currentPositionMs }) - 1).coerceAtLeast(0))
    Text(tr("O toca el primer verso y el último"), color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
    LazyColumn(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f)), list, PaddingValues(vertical = 6.dp)) {
        itemsIndexed(lines) { i, l ->
            Text(
                l.text, color = if (on != null && i in on) SpotifyGreen else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { Practice.verse(songId, starts, lines.map { it.endMs }, total, i) }.semantics { selected = on != null && i in on }.padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
    }
}

@Composable
private fun Dot() = Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(15.dp).background(Color.White, CircleShape)) }

@Composable
private fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Text(text, color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(if (on) SpotifyGreen else Color.White.copy(alpha = 0.1f)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp))

/** Tus momentos guardados: cada uno suena desde su segundo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MomentsSheet(onPlay: (Moments.Moment) -> Unit, onShare: (Moments.Moment) -> Unit, say: (String, (() -> Unit)?) -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    val all = Moments.all()
    LaunchedEffect(all.isEmpty()) { if (all.isEmpty()) dismiss {} }
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp)) {
                Text(tr("Tus momentos"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(tr("Toca uno y la canción suena desde ahí"), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
        items(all, key = { it.id }) { m ->
            Row(Modifier.animateItem().fillMaxWidth().bounceClick(0.98f) { dismiss { onPlay(m) } }.padding(start = 20.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(m.song.thumbnailUrl, Modifier.size(50.dp), RoundedCornerShape(6.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(m.song.title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(m.song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(time(m.ms), color = SpotifyGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (!com.example.mussicbrave.SoundCloud.isOne(m.song.id)) IconButton({ dismiss { onShare(m) } }) { Icon(Ico.Share, tr("Compartir desde {0}", time(m.ms)), tint = SpotifyTextSecondary, modifier = Modifier.size(18.dp)) }
                IconButton({ val undo = Moments.remove(m); say(tr("Momento quitado"), undo) }) { Icon(Ico.Close, tr("Quitar"), tint = SpotifyTextSecondary, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}
