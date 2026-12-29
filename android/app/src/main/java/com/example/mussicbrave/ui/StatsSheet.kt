package com.example.mussicbrave.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.PlayEvent
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.theme.AppFont
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DAY = 24 * 60 * 60 * 1000L

/** Lo de ahora y los minutos del periodo anterior (0 si aún no se escuchaba entonces). */
private class Period(val now: TasteEngine.YearRecap, val before: Int)

/** «Tu resumen»: lo que has escuchado últimamente y tus años. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun StatsSheet(
    db: PlaylistDatabaseHelper,
    onPlay: (songs: List<Song>, index: Int, source: String) -> Unit,
    /** Guardar las más escuchadas del periodo como playlist. */
    onSave: (name: String, songs: List<Song>) -> Unit,
    onDismiss: () -> Unit
) {
    var period by remember { mutableIntStateOf(0) } // 0 = 4 semanas, 1 = 6 meses, 2 = todo
    val all by produceState<List<PlayEvent>?>(null) { value = withContext(Dispatchers.IO) { db.getPlayEvents(0L, 100_000).filter { !it.skipped } } }
    val years by produceState(emptyList<TasteEngine.YearRecap>(), all) {
        val l = all ?: return@produceState
        value = withContext(Dispatchers.Default) { TasteEngine.years(l).map { TasteEngine.yearRecap(it, l) } }
    }
    val data by produceState<Period?>(null, all, period) {
        val l = all ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val t = System.currentTimeMillis(); val length = when (period) { 0 -> 28L; 1 -> 182L; else -> 0L } * DAY
            val before = if (length == 0L || l.none { it.timestamp < t - 2 * length }) 0L else l.filter { it.timestamp in (t - 2 * length) until (t - length) }.sumOf { it.listenedMs } / 60_000
            Period(TasteEngine.recapOf(0, if (length == 0L) l else l.filter { it.timestamp >= t - length }), before.toInt())
        }
    }
    var year by remember { mutableStateOf<TasteEngine.YearRecap?>(null) }
    year?.let { y -> YearStory(y, all.orEmpty(), onPlay = { songs, i, src -> year = null; onPlay(songs, i, src) }, onDismiss = { year = null }) }

    SpotifySheet(onDismiss) { dismiss ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(tr("Tu resumen"), color = Color.White, fontWeight = FontWeight.Black, fontSize = 30.sp)
            Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).padding(4.dp)) {
                listOf(tr("4 semanas"), tr("6 meses"), tr("Siempre")).forEachIndexed { i, label ->
                    Text(label, color = if (period == i) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (period == i) Color.White else Color.Transparent).clickable { period = i }.padding(vertical = 9.dp))
                }
            }
            val d = data
            if (d == null || years.isEmpty()) { Spacer(Modifier.height(420.dp)); return@Column }
            Minutes(d, period)
            years.firstOrNull()?.let { y -> YearCard(y, Modifier.padding(top = 12.dp).fillMaxWidth(), true) { year = y } }
            if (years.size > 1) Row(Modifier.padding(top = 12.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                years.drop(1).forEach { y -> YearCard(y, Modifier.width(168.dp), false) { year = y } }
            }
            val s = d.now.stats
            if (d.now.isEmpty) {
                Text(tr("Escucha algo de música y aquí verás tus artistas y canciones favoritas."), color = SpotifyTextSecondary, modifier = Modifier.padding(vertical = 24.dp))
                return@Column
            }
            Title(tr("Tus artistas"))
            s.topArtists.firstOrNull()?.let { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(hiResThumbnail(a.song.thumbnailUrl), Modifier.size(128.dp), CircleShape, fallbackUrl = a.song.thumbnailUrl)
                    Column(Modifier.padding(start = 18.dp)) {
                        Text(a.name, color = Color.White, fontSize = 26.sp, lineHeight = 29.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(tr("{0} min · {1} escuchas", nice(a.minutes), nice(a.plays)), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Row(Modifier.padding(top = 18.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                s.topArtists.drop(1).forEach { a ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Artwork(a.song.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(1f), CircleShape)
                        Text(a.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        Text(nice(a.minutes) + " min", color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1)
                    }
                }
                repeat(5 - s.topArtists.size.coerceIn(1, 5)) { Spacer(Modifier.weight(1f)) }
            }
            Title(tr("Tus canciones"))
            val songs = s.topSongs.map { it.song }
            s.topSongs.forEachIndexed { i, st ->
                Row(Modifier.fillMaxWidth().bounceClick(0.98f) { dismiss { onPlay(songs, i, tr("Tu resumen")) } }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = SpotifyTextSecondary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.width(28.dp))
                    Artwork(st.song.thumbnailUrl, Modifier.size(50.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(st.song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${st.song.artist} · ${nice(st.plays)} ${if (st.plays == 1) tr("vez") else tr("veces")}", color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (d.now.playlist.size > 4) Row(
                Modifier.padding(top = 10.dp).bounceClick(0.95f) { dismiss { onSave(tr("Mis más escuchadas · {0}", listOf(tr("4 semanas"), tr("6 meses"), tr("siempre"))[period]), d.now.playlist) } }
                    .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.PlaylistAdd, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(tr("Guardar las {0} primeras como playlist", d.now.playlist.size), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
            }
            Title(tr("Cuándo escuchas"))
            HourDial(d.now.hours.map { it.toLong() }, TasteEngine.dayParts[d.now.moment], SpotifyGreen, AppFont, Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).size(270.dp))
            Text(tr("Eres {0}", momentNames[d.now.moment]), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp))
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 12.dp))

/** Los minutos, en grande, sobre los colores de tu canción más escuchada. */
@Composable
private fun Minutes(d: Period, period: Int) = Box(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f))) {
    val s = d.now.stats
    if (!d.now.isEmpty) Box(Modifier.matchParentSize()) { YearGlow(s.topSongs.firstOrNull()?.song?.thumbnailUrl) }
    val n by animateFloatAsState(s.minutes.toFloat(), tween(1100, easing = FastOutSlowInEasing), label = "minutes")
    Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
        Text(listOf(tr("Las últimas 4 semanas"), tr("Los últimos 6 meses"), tr("Desde siempre"))[period], color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        val size = if (s.minutes < 100_000) 68 else 54
        Row {
            Text(nice(n.toInt()), color = Color.White, fontSize = size.sp, lineHeight = (size + 6).sp, letterSpacing = (-2).sp, fontWeight = FontWeight.Black, maxLines = 1, modifier = Modifier.alignByBaseline())
            Text(tr("minutos"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 10.dp).alignByBaseline())
        }
        if (d.before >= 30) {
            val change = ((s.minutes - d.before) * 100L / d.before).toInt()
            Text(if (change == 0) tr("Lo mismo que en el periodo anterior") else if (change > 0) tr("Un {0} % más que en el periodo anterior", change) else tr("Un {0} % menos que en el periodo anterior", -change), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        }
        Facts(d.now, Modifier.padding(top = 18.dp))
    }
}

/** Un año: su número sobre los colores de su canción. */
@Composable
private fun YearCard(r: TasteEngine.YearRecap, modifier: Modifier, big: Boolean, onClick: () -> Unit) =
    Box(modifier.height(if (big) 124.dp else 96.dp).bounceClick(0.98f, onClick).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f))) {
        if (!r.isEmpty) YearGlow(r.stats.topSongs.firstOrNull()?.song?.thumbnailUrl)
        Row(Modifier.fillMaxSize().padding(horizontal = if (big) 22.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${r.year}", color = Color.White, fontSize = if (big) 54.sp else 34.sp, lineHeight = if (big) 56.sp else 36.sp, letterSpacing = if (big) (-2).sp else (-1).sp, fontWeight = FontWeight.Black)
                Text(if (r.isEmpty) tr("Pon música y aquí irá creciendo") else if (big) tr("{0} minutos de música", nice(r.stats.minutes)) else nice(r.stats.minutes) + " min", color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            if (big) Icon(Ico.PlayArrow, tr("Ver tu {0}", r.year), tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
