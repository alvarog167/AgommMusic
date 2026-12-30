package com.agomm.music.ui

import com.agomm.music.LibraryStore
import com.agomm.music.PlayLog
import com.agomm.music.Player
import com.agomm.music.YearRecap
import com.agomm.music.YouTubeMusic
import com.agomm.music.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Period(val now: YearRecap, val before: Long, val fromPhone: Boolean, val years: List<YearRecap>)

/** «Tu resumen»: lo que has escuchado últimamente y tus años. */
@Composable
fun StatsScreen() {
    var period by remember { mutableStateOf(1) } // los mismos periodos que en el móvil
    val data by produceState<Period?>(null, PlayLog.version, period) {
        value = withContext(Dispatchers.IO) {
            val all = PlayLog.entries(0); val t = System.currentTimeMillis()
            val length = when (period) { 0 -> 7L; 1 -> 28L; 2 -> 182L; else -> 0L } * 24 * 3600_000
            val list = if (length == 0L) all else all.filter { it.at >= t - length }
            // Si en el PC aún hay poco, contamos también lo último escuchado en el móvil (unos 3 min por canción)
            val phone = period > 0 && list.size < 15 && PlayLog.phoneKnown() <= 0 && LibraryStore.history.isNotEmpty()
            val shown = if (phone) list + LibraryStore.history.map { PlayLog.Entry(it, 0L, 180_000L) } else list
            // Solo se compara si ya se escuchaba antes de ese periodo
            val before = if (length == 0L || all.none { it.at < t - 2 * length }) 0L else all.filter { it.at in (t - 2 * length) until (t - length) }.sumOf { it.listenedMs } / 60_000
            Period(YearRecap.of(0, shown), before, phone, YearRecap.years(all).map { YearRecap.compute(it, all) })
        }
    }
    val feats by produceState(emptyList<com.agomm.music.Feats.Feat>(), PlayLog.version) {
        value = withContext(Dispatchers.IO) { com.agomm.music.Feats.of(heard(), com.agomm.music.Taste::trackKey, { com.agomm.music.Taste.artistKey(it.artist) }) }
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    fun openArtist(name: String) { scope.launch { runCatching { YouTubeMusic.searchArtists(name) }.getOrNull()?.firstOrNull()?.let { Nav.go(Screen.ArtistView(it.channelId, it.name)) } } }
    // Los colores de tus canciones tiñen todo lo de arriba
    val colors by produceState(emptyList<Color>(), data) { val d = data ?: return@produceState; value = livelyColors(d.now.topSongs.map { it.first.thumbnailUrl }) }
    val first by animateColorAsState(colors.getOrElse(0) { Color.Transparent }, tween(600))
    val second by animateColorAsState(colors.getOrElse(1) { Color.Transparent }, tween(600))
    WithScrollbar(scroll, Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().smoothVerticalScroll(scroll).drawBehind {
            val area = Size(size.width, 620.dp.toPx())
            drawIntoCanvas { c ->
                c.saveLayer(Rect(Offset.Zero, area), Paint())
                drawRect(Brush.linearGradient(listOf(first, second), Offset.Zero, Offset(area.width, area.height)), size = area)
                drawRect(Brush.verticalGradient(0.1f to Color.Black, 1f to Color.Transparent, startY = 0f, endY = area.height), size = area, blendMode = BlendMode.DstIn)
                c.restore()
            }
        }.padding(horizontal = 32.dp, vertical = 28.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Tu resumen"), color = TextMain, fontSize = 34.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                Row(Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.28f)).padding(4.dp)) {
                    listOf(tr("7 días"), tr("4 semanas"), tr("6 meses"), tr("Siempre")).forEachIndexed { i, label ->
                        Text(label, color = if (period == i) Color.Black else TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (period == i) Color.White else Color.Transparent).clickable { period = i }.padding(horizontal = 18.dp, vertical = 8.dp))
                    }
                }
            }
            val d = data ?: return@Column
            Minutes(d, period)
            Row(Modifier.padding(top = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                d.years.take(3).forEachIndexed { i, y -> YearCard(y, (colors + colors).drop(2 + i).take(2), Modifier.weight(1f)) }
            }
            if (d.now.isEmpty) { Text(tr("Todavía no hay escuchas. Pon música y vuelve en un rato."), color = TextSub, modifier = Modifier.padding(vertical = 32.dp)); return@Column }
            Title(tr("Tus artistas"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                d.now.topArtists.forEachIndexed { i, (name, min, cover) ->
                    val side = if (i == 0) 184.dp else 128.dp
                    Column(Modifier.weight(if (i == 0) 1.35f else 1f).clip(RoundedCornerShape(16.dp)).clickable { openArtist(name) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Thumb(cover, Modifier.size(side), side / 2)
                        Text(name, color = TextMain, fontSize = if (i == 0) 20.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
                        Text(nice(min) + " min", color = TextSub, fontSize = 14.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                val songs = d.now.topSongs.map { it.first }
                Column(Modifier.weight(1.5f)) {
                    Title(tr("Tus canciones"))
                    songs.forEachIndexed { i, s -> SongRow(s, i + 1, onPlay = { Player.play(songs, i, source = tr("Tu resumen")) }) }
                    if (d.now.playlist.size > 4) PillButton(tr("Guardar las {0} primeras como playlist", d.now.playlist.size), filled = false, modifier = Modifier.padding(top = 12.dp)) {
                        val name = tr("Mis más escuchadas · {0}", listOf(tr("7 días"), tr("4 semanas"), tr("6 meses"), tr("siempre"))[period])
                        val id = LibraryStore.createPlaylist(name)
                        LibraryStore.addManyToPlaylist(id, d.now.playlist)
                        Nav.go(Screen.PlaylistView(id)); Nav.toast(tr("Playlist \"{0}\" creada", name))
                    }
                }
                if (!d.fromPhone) Column(Modifier.weight(1f)) {
                    Title(tr("Cuándo escuchas"))
                    HourDial(d.now.hours, YearRecap.parts[d.now.moment], Green, Figtree, Modifier.padding(top = 10.dp).fillMaxWidth().aspectRatio(1f))
                    Text(tr("Eres {0}", momentNames[d.now.moment]), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
                }
            }
            if (feats.any { it.level > 0 }) {
                Title(tr("Tus logros"))
                BoxWithConstraints { FeatsView(feats, Green, (maxWidth / 210.dp).toInt().coerceIn(2, 5)) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 34.dp, bottom = 12.dp))

/** Los minutos, en grande, sobre los colores de tus canciones. */
@Composable
private fun Minutes(d: Period, period: Int) = Box(Modifier.padding(top = 30.dp).fillMaxWidth()) {
    val r = d.now
    val n by animateFloatAsState(r.minutes.toFloat(), tween(1100, easing = FastOutSlowInEasing))
    // Si no caben al lado (con un panel abierto), los otros números van debajo
    FlowRow(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 16.dp), Arrangement.SpaceBetween, Arrangement.spacedBy(18.dp), Alignment.Bottom) {
        Column(Modifier.widthIn(max = 480.dp)) {
            Text(if (d.fromPhone) tr("Lo que has escuchado últimamente en el PC y en el móvil") else listOf(tr("Los últimos 7 días"), tr("Las últimas 4 semanas"), tr("Los últimos 6 meses"), tr("Desde siempre"))[period], color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(nice(n.toLong()), color = Color.White, fontSize = 104.sp, lineHeight = 112.sp, letterSpacing = (-3).sp, fontWeight = FontWeight.Black, modifier = Modifier.alignByBaseline())
                Text(tr("minutos"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, softWrap = false, modifier = Modifier.padding(start = 14.dp).alignByBaseline())
            }
            if (d.before >= 30) {
                val change = ((r.minutes - d.before) * 100 / d.before).toInt()
                Text(if (change == 0) tr("Lo mismo que en el periodo anterior") else if (change > 0) tr("Un {0} % más que en el periodo anterior", change) else tr("Un {0} % menos que en el periodo anterior", -change), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp)
            }
        }
        Facts(r)
    }
}

/** Un año: su número sobre dos de los colores de tus canciones. */
@Composable
private fun YearCard(r: YearRecap, colors: List<Color>, modifier: Modifier) = Box(modifier.height(148.dp).bounceClick(0.98f, 1.01f) { Nav.year = r.year; Nav.go(Screen.Year) }.clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(if (colors.size < 2) listOf(Panel, Panel) else colors))) {
    Row(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${r.year}", color = Color.White, fontSize = 64.sp, lineHeight = 66.sp, letterSpacing = (-2.5).sp, fontWeight = FontWeight.Black)
            Text(if (r.isEmpty) tr("Pon música y aquí irá creciendo") else tr("{0} minutos de música", nice(r.minutes)), color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Icon(Ico.PlayArrow, tr("Ver tu {0}", r.year), tint = Color.Black, modifier = Modifier.size(28.dp)) }
    }
}
