package com.example.mussicbrave.ui

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.example.mussicbrave.ui.components.livelyColors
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
    /** Ir a la página de un artista. La canción es una de las suyas. */
    onArtist: (name: String, song: Song) -> Unit,
    /** El periodo con el que se abre. */
    start: Int = 1,
    onDismiss: () -> Unit
) {
    var period by remember { mutableIntStateOf(start) } // 0 = 7 días, 1 = 4 semanas, 2 = 6 meses, 3 = todo
    val all by produceState<List<PlayEvent>?>(null) { value = withContext(Dispatchers.IO) { db.getPlayEvents(0L, 100_000).filter { !it.skipped } } }
    val years by produceState(emptyList<TasteEngine.YearRecap>(), all) {
        val l = all ?: return@produceState
        value = withContext(Dispatchers.Default) { TasteEngine.years(l).map { TasteEngine.yearRecap(it, l) } }
    }
    val data by produceState<Period?>(null, all, period) {
        val l = all ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val t = System.currentTimeMillis(); val length = when (period) { 0 -> 7L; 1 -> 28L; 2 -> 182L; else -> 0L } * DAY
            val before = if (length == 0L || l.none { it.timestamp < t - 2 * length }) 0L else l.filter { it.timestamp in (t - 2 * length) until (t - length) }.sumOf { it.listenedMs } / 60_000
            Period(TasteEngine.recapOf(0, if (length == 0L) l else l.filter { it.timestamp >= t - length }), before.toInt())
        }
    }
    val feats by produceState(emptyList<com.example.mussicbrave.Feats.Feat>(), all) {
        val l = all ?: return@produceState
        value = withContext(Dispatchers.Default) { com.example.mussicbrave.Feats.of(l.map { com.example.mussicbrave.SongStory.Play(it.song, it.timestamp, it.listenedMs) }, com.example.mussicbrave.recommend.Taste::trackKey, { com.example.mussicbrave.recommend.Taste.artistKey(it.artist) }) }
    }
    var year by remember { mutableStateOf<TasteEngine.YearRecap?>(null) }
    year?.let { y -> YearStory(y, all.orEmpty(), onPlay = { songs, i, src -> year = null; onPlay(songs, i, src) }, onDismiss = { year = null }) }

    SpotifySheet(onDismiss, bare = true) { dismiss ->
      Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        val context = LocalContext.current
        val colors by produceState(emptyList<Color>(), data) { val d = data ?: return@produceState; value = livelyColors(context, d.now.stats.topSongs.map { it.song.thumbnailUrl }) }
        val first by animateColorAsState(colors.getOrElse(0) { Color.Transparent }, tween(600), label = "color1")
        val second by animateColorAsState(colors.getOrElse(1) { Color.Transparent }, tween(600), label = "color2")
        Box(Modifier.fillMaxWidth().height(540.dp).background(Brush.linearGradient(listOf(first, second))).background(Brush.verticalGradient(0.15f to Color.Transparent, 1f to Color(0xFF0E0E0E))))
        SheetHandle(Modifier.align(Alignment.TopCenter).statusBarsPadding())
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).statusBarsPadding().padding(top = 44.dp).navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(tr("Tu resumen"), color = Color.White, fontWeight = FontWeight.Black, fontSize = 30.sp)
            Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.28f)).padding(4.dp)) {
                listOf(tr("7 días"), tr("4 semanas"), tr("6 meses"), tr("Siempre")).forEachIndexed { i, label ->
                    Text(label, color = if (period == i) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (period == i) Color.White else Color.Transparent).clickable { period = i }.padding(vertical = 9.dp))
                }
            }
            val d = data
            if (d == null || years.isEmpty()) { Spacer(Modifier.height(420.dp)); return@Column }
            Minutes(d, period)
            years.firstOrNull()?.let { y -> YearCard(y, colors.drop(2), Modifier.padding(top = 12.dp).fillMaxWidth(), true) { year = y } }
            if (years.size > 1) Row(Modifier.padding(top = 12.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                years.drop(1).forEachIndexed { i, y -> YearCard(y, (colors + colors).drop(1 + i % 4).take(2), Modifier.width(168.dp), false) { year = y } }
            }
            val s = d.now.stats
            if (d.now.isEmpty) {
                Text(tr("Escucha algo de música y aquí verás tus artistas y canciones favoritas."), color = SpotifyTextSecondary, modifier = Modifier.padding(vertical = 24.dp))
                return@Column
            }
            Title(tr("Tus artistas"))
            s.topArtists.firstOrNull()?.let { a ->
                Row(Modifier.fillMaxWidth().bounceClick(0.97f) { dismiss { onArtist(a.name, a.song) } }, verticalAlignment = Alignment.CenterVertically) {
                    Artwork(hiResThumbnail(a.song.thumbnailUrl), Modifier.size(128.dp), CircleShape, fallbackUrl = a.song.thumbnailUrl)
                    Column(Modifier.padding(start = 18.dp)) {
                        Text(a.name, color = Color.White, fontSize = 26.sp, lineHeight = 29.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(tr("{0} min · {1} escuchas", nice(a.minutes), nice(a.plays)), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Row(Modifier.padding(top = 18.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                s.topArtists.drop(1).forEach { a ->
                    Column(Modifier.weight(1f).bounceClick(0.94f) { dismiss { onArtist(a.name, a.song) } }, horizontalAlignment = Alignment.CenterHorizontally) {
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
                Modifier.padding(top = 10.dp).bounceClick(0.95f) { dismiss { onSave(tr("Mis más escuchadas · {0}", listOf(tr("7 días"), tr("4 semanas"), tr("6 meses"), tr("siempre"))[period]), d.now.playlist) } }
                    .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.PlaylistAdd, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Text(tr("Guardar las {0} primeras como playlist", d.now.playlist.size), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
            }
            Title(tr("Cuándo escuchas"))
            HourDial(d.now.hours.map { it.toLong() }, TasteEngine.dayParts[d.now.moment], SpotifyGreen, AppFont, Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally).size(270.dp))
            Text(tr("Eres {0}", momentNames[d.now.moment]), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp))
            if (feats.any { it.level > 0 }) {
                Title(tr("Tus logros"))
                FeatsView(feats, SpotifyGreen, if (bigScreen()) 4 else 2, Modifier.padding(bottom = 24.dp))
            }
        }
      }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 12.dp))

/** Los minutos, en grande, sobre los colores de tus canciones, que tiñen todo lo de arriba. */
@Composable
private fun Minutes(d: Period, period: Int) = Box(Modifier.padding(top = 26.dp).fillMaxWidth()) {
    val s = d.now.stats
    val n by animateFloatAsState(s.minutes.toFloat(), tween(1100, easing = FastOutSlowInEasing), label = "minutes")
    Column(Modifier.padding(horizontal = 4.dp).padding(bottom = 14.dp)) {
        Text(listOf(tr("Los últimos 7 días"), tr("Las últimas 4 semanas"), tr("Los últimos 6 meses"), tr("Desde siempre"))[period], color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        val size = if (s.minutes < 100_000) 84 else 64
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

/** Un año: su número sobre dos de los colores de tus canciones. */
@Composable
private fun YearCard(r: TasteEngine.YearRecap, colors: List<Color>, modifier: Modifier, big: Boolean, onClick: () -> Unit) =
    Box(modifier.height(if (big) 124.dp else 96.dp).bounceClick(0.98f, onClick).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(if (colors.size < 2) listOf(Color(0xFF1C1C1C), Color(0xFF1C1C1C)) else colors.take(2)))) {
        Row(Modifier.fillMaxSize().padding(horizontal = if (big) 22.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${r.year}", color = Color.White, fontSize = if (big) 54.sp else 34.sp, lineHeight = if (big) 56.sp else 36.sp, letterSpacing = if (big) (-2).sp else (-1).sp, fontWeight = FontWeight.Black)
                Text(if (r.isEmpty) tr("Pon música y aquí irá creciendo") else if (big) tr("{0} minutos de música", nice(r.stats.minutes)) else nice(r.stats.minutes) + " min", color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            if (big) Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Icon(Ico.PlayArrow, tr("Ver tu {0}", r.year), tint = Color.Black, modifier = Modifier.size(26.dp)) }
        }
    }
