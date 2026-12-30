package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.Casting
import com.agomm.music.Cuts
import com.agomm.music.Jam
import com.agomm.music.Lang
import com.agomm.music.LyricLine
import com.agomm.music.Moments
import com.agomm.music.Player
import com.agomm.music.Podcasts
import com.agomm.music.Practice
import com.agomm.music.Song
import com.agomm.music.formatTime
import com.agomm.music.tr

internal fun practiceSpeed(v: Float) = com.agomm.music.speedLabel(v)

/** «Recortada: suena de 0:20 a 3:10». */
internal fun cutLabel(c: Cuts.Cut, total: Long) = tr("Recortada: suena de {0} a {1}", formatTime(c.from), if (c.to > 0) formatTime(c.to) else formatTime(total))
internal fun uncut(song: Song) = Nav.toast(tr("Vuelve a sonar entera"), Cuts.remove(song.id))

/** En un Jam o en la tele manda otro: ahí no se puede. */
internal fun canPractice() = Player.current != null && !Podcasts.isEpisode(Player.current?.id) && !Jam.active && !Casting.active

/** Guarda por dónde va la canción. */
internal fun keepMoment(song: Song, ms: Long) {
    if (com.agomm.music.LocalMusic.isOne(song.id)) return localToast()
    val m = Moments.add(song, ms)
    if (m == null) Nav.toast(tr("Ese momento ya lo tenías")) else Nav.toast(tr("Momento guardado. Está en Tu biblioteca"), { Moments.remove(m) })
}

/** Practicar la que suena. Con [always] sale siempre; si no, solo mientras se practica. */
@Composable
fun PracticeButton(tint: Color = TextSub, always: Boolean = true) {
    val s = Practice.state.collectAsState().value?.takeIf { it.songId == Player.current?.id }
    if (!canPractice() || s == null && !always) return
    if (s != null && s.speed != 1f) Text(
        practiceSpeed(s.speed), color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = tr("Practicar")) { Nav.practice = true }.padding(horizontal = 9.dp, vertical = 7.dp)
    ) else HoverIcon(if (s != null) Ico.RepeatOne else Ico.Speed, tr("Practicar: velocidad, repetir y recortar"), tint = tint, size = 20.dp, active = s != null) { Nav.practice = true }
}

/** Practicar la canción que suena: su velocidad y el trozo que se repite. */
@Composable
fun PracticeDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { PracticeView(onDismiss) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PracticeView(onDismiss: () -> Unit) {
    val song = Player.current ?: return onDismiss()
    val state = Practice.state.collectAsState().value?.takeIf { it.songId == song.id }
    val total = Player.durationMs.coerceAtLeast(1)
    val cut = Cuts.of(song.id)
    val lyrics by rememberLyrics(song)
    val lines = remember(lyrics) { lyrics?.synced.orEmpty().filter { it.text.any(Char::isLetter) } }
    Column(Modifier.width(560.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(26.dp)) {
        Text(tr("Practicar"), color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("${song.title} · ${song.artist}", color = TextSub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

        Text(tr("Velocidad"), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp))
        Text(tr("Más lenta o más rápida, con el mismo tono"), color = TextSub, fontSize = 13.sp)
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            Practice.speeds.forEach { v -> Pill(practiceSpeed(v), v == (state?.speed ?: 1f), Modifier.weight(1f)) { Practice.speed(song.id, v) } }
        }

        Text(tr("Repetir un trozo"), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 26.dp))
        Text(if (state?.loops == true) tr("De {0} a {1}, sin parar", formatTime(state.from), formatTime(state.to)) else if (cut != null) cutLabel(cut, total) else tr("Mueve los dos extremos, o márcalos mientras suena"), color = if (state?.loops == true) Green else TextSub, fontSize = 13.sp)
        // Mientras se arrastra solo se mueve aquí: el reproductor se entera al soltar
        var range by remember(state?.from, state?.to, cut, total) { mutableStateOf(if (state?.loops == true) state.from.toFloat()..state.to.toFloat().coerceAtMost(total.toFloat()) else (cut?.from ?: 0L).toFloat()..(cut?.to?.takeIf { it in 1..total } ?: total).toFloat()) }
        RangeSlider(
            range, { range = it }, valueRange = 0f..total.toFloat(), modifier = Modifier.padding(top = 6.dp),
            onValueChangeFinished = {
                if (range.start <= 0f && range.endInclusive >= total - 500f) Practice.unloop(song.id)
                else Practice.loop(song.id, range.start.toLong().coerceAtMost(total - Practice.SHORTEST), range.endInclusive.toLong())
            },
            startThumb = { Dot() }, endThumb = { Dot() },
            track = { SliderDefaults.Track(it, Modifier.height(4.dp), drawStopIndicator = null, thumbTrackGapSize = 0.dp, trackInsideCornerSize = 0.dp, colors = SliderDefaults.colors(activeTrackColor = Green, inactiveTrackColor = Color.White.copy(alpha = 0.15f))) }
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(range.start.toLong()), color = TextSub, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(formatTime(range.endInclusive.toLong()), color = TextSub, fontSize = 12.sp)
        }
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Pill(tr("Empieza aquí"), false, Modifier.weight(1f)) {
                val at = Player.positionMs.coerceAtMost(total - Practice.SHORTEST)
                Practice.loop(song.id, at, state?.to?.takeIf { it > at + Practice.SHORTEST } ?: total)
            }
            Pill(tr("Acaba aquí"), false, Modifier.weight(1f)) {
                val at = Player.positionMs
                Practice.loop(song.id, state?.from?.takeIf { it < at - Practice.SHORTEST } ?: 0L, at)
            }
            if (state != null) Pill(tr("Dejarla como siempre"), false, Modifier.weight(1.4f)) { Practice.clear(); onDismiss() }
        }
        if (state?.loops == true && Cuts.fits(state.from, state.to, total)) Pill(tr("Recortarla: que suene siempre solo este trozo"), false, Modifier.padding(top = 8.dp).fillMaxWidth()) {
            val undo = Cuts.set(song.id, state.from, state.to, total); Practice.unloop(song.id); onDismiss()
            Nav.toast(cutLabel(Cuts.of(song.id)!!, total), undo)
        } else if (cut != null) Pill(tr("Quitar el recorte"), false, Modifier.padding(top = 8.dp).fillMaxWidth()) { uncut(song) }
        if (lines.size > 1) Verses(song.id, lines, state, total)
    }
}

/** Los versos de la letra: tocando el primero y el último se repite ese trozo. */
@Composable
private fun Verses(songId: String, lines: List<LyricLine>, state: Practice.State?, total: Long) {
    val starts = remember(lines) { lines.map { it.timeMs } }
    val on = Practice.verses(state, starts)
    val list = rememberLazyListState(((on?.first ?: lines.indexOfLast { it.timeMs <= Player.positionMs }) - 1).coerceAtLeast(0))
    Text(tr("O toca el primer verso y el último"), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
    Box(Modifier.height(230.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f))) { ScrollColumn(Modifier.fillMaxWidth(), list) {
        itemsIndexed(lines) { i, l ->
            Text(
                l.text, color = if (on != null && i in on) Green else TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().pointerHoverIcon(PointerIcon.Hand).clickable(role = Role.Button) { Practice.verse(songId, starts, lines.map { it.endMs }, total, i) }.semantics { selected = on != null && i in on }.padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
    } }
}

@Composable
private fun Dot() = Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(15.dp).background(Color.White, CircleShape)) }

@Composable
private fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Text(text, color = if (on) Color.Black else TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(if (on) Green else Color.White.copy(alpha = 0.1f)).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp))

/** Tus momentos guardados: cada uno suena desde su segundo. */
@Composable
fun MomentsDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { MomentsView(onDismiss) }

@Composable
internal fun MomentsView(onDismiss: () -> Unit) {
    val all = Moments.all()
    LaunchedEffect(all.isEmpty()) { if (all.isEmpty()) onDismiss() }
    Column(Modifier.width(520.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(vertical = 26.dp)) {
        Text(tr("Tus momentos"), color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 26.dp))
        Text(tr("Toca uno y la canción suena desde ahí"), color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(start = 26.dp, end = 26.dp, bottom = 12.dp))
        Box(Modifier.heightIn(max = 520.dp)) {
            ScrollColumn(Modifier.fillMaxWidth()) {
                items(all, key = { it.id }) { m ->
                    HoverRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp), onClick = { onDismiss(); playMoment(m) }) { hovered ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Thumb(m.song.thumbnailUrl, Modifier.size(44.dp))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(m.song.title, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(m.song.artist, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatTime(m.ms), color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            if (!com.agomm.music.SoundCloud.isOne(m.song.id)) HoverIcon(Ico.Link, tr("Copiar el enlace a ese momento"), tint = if (hovered) TextSub else TextSub.copy(alpha = 0.4f), size = 16.dp) {
                                com.agomm.music.SharedPlaylist.copyToClipboard("${m.song.title} · ${m.song.artist}\n${com.agomm.music.SongLink.of(m.song, m.ms)}")
                                Nav.toast(tr("Enlace copiado: pégalo en WhatsApp o donde quieras"))
                            }
                            HoverIcon(Ico.Close, tr("Quitar"), tint = if (hovered) TextSub else TextSub.copy(alpha = 0.4f), size = 16.dp) { val undo = Moments.remove(m); Nav.toast(tr("Momento quitado"), undo) }
                        }
                    }
                }
            }
        }
    }
}

internal fun playMoment(m: Moments.Moment) {
    if (Player.current?.id == m.song.id) { Player.seek(m.ms); if (!Player.isPlaying) Player.toggle() }
    else Player.play(listOf(m.song), source = tr("Tus momentos"), startMs = m.ms)
}
