package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.SpotifyChip
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.enterAnimation
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

private const val DAY = 24 * 60 * 60 * 1000L

/** "Tu resumen" (como el Wrapped de Spotify): minutos escuchados, artistas y canciones top. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun StatsSheet(
    db: PlaylistDatabaseHelper,
    onPlay: (songs: List<Song>, index: Int, source: String) -> Unit,
    onDismiss: () -> Unit
) {
    var period by remember { mutableIntStateOf(0) } // 0 = 4 semanas, 1 = 6 meses, 2 = todo
    val stats by produceState<TasteEngine.Stats?>(null, period) {
        val since = when (period) {
            0 -> System.currentTimeMillis() - 28 * DAY
            1 -> System.currentTimeMillis() - 182 * DAY
            else -> 0L
        }
        value = TasteEngine.stats(db, since)
    }
    val periodName = when (period) {
        0 -> tr("las últimas 4 semanas")
        1 -> tr("los últimos 6 meses")
        else -> tr("siempre")
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var year by remember { mutableStateOf<TasteEngine.YearRecap?>(null) }
    year?.let { y ->
        YearStory(y, onPlay = { songs, i, src -> year = null; onPlay(songs, i, src) }, onDismiss = { year = null })
    }

    SpotifySheet(onDismiss) { dismiss ->
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                tr("Tu resumen"),
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = 28.sp,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpotifyChip(tr("4 semanas"), period == 0, { period = 0 })
                SpotifyChip(tr("6 meses"), period == 1, { period = 1 })
                SpotifyChip(tr("Siempre"), period == 2, { period = 2 })
            }
            YearBanner(Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
                scope.launch { year = TasteEngine.yearRecap(db, recapYear()) }
            }

            AnimatedContent(
                targetState = stats,
                transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                label = "stats"
            ) { s ->
                if (s == null) {
                    Box(Modifier.fillMaxWidth().height(320.dp))
                    return@AnimatedContent
                }
                Column {
                    // Tarjeta grande con los minutos (cuenta hacia arriba al abrir)
                    MinutesCard(s.minutes, s.plays, s.distinctSongs, s.distinctArtists, periodName)

                    if (s.topArtists.isEmpty()) {
                        Text(
                            tr("Escucha algo de música y aquí verás tus artistas y canciones favoritas."),
                            color = SpotifyTextSecondary,
                            modifier = Modifier.padding(20.dp)
                        )
                        return@Column
                    }

                    Header(tr("Tus artistas top"))
                    s.topArtists.forEachIndexed { i, a ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .enterAnimation("stat-a-${a.name}-$period", i),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${i + 1}", color = if (i == 0) SpotifyGreen else Color.White, fontWeight = FontWeight.Black,
                                fontSize = 20.sp, modifier = Modifier.width(30.dp))
                            Artwork(a.song.thumbnailUrl, Modifier.size(52.dp), CircleShape)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tr("{0} min · {1} escuchas", a.minutes, a.plays), color = SpotifyTextSecondary, fontSize = 13.sp)
                            }
                        }
                    }

                    Header(tr("Tus canciones top"))
                    val songs = s.topSongs.map { it.song }
                    s.topSongs.forEachIndexed { i, st ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .bounceClick(0.98f) { dismiss { onPlay(songs, i, tr("Tu resumen")) } }
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .enterAnimation("stat-s-${st.song.id}-$period", i),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${i + 1}", color = if (i == 0) SpotifyGreen else Color.White, fontWeight = FontWeight.Black,
                                fontSize = 18.sp, modifier = Modifier.width(30.dp))
                            Artwork(st.song.thumbnailUrl, Modifier.size(48.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(st.song.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${st.song.artist} · ${st.plays} ${if (st.plays == 1) tr("vez") else tr("veces")}",
                                    color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        color = Color.White,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun MinutesCard(minutes: Int, plays: Int, songs: Int, artists: Int, periodName: String) {
    // Contador animado: de 0 hasta los minutos reales
    val counter = remember { Animatable(0f) }
    LaunchedEffect(minutes) {
        counter.snapTo(0f)
        counter.animateTo(minutes.toFloat(), tween(1400, easing = FastOutSlowInEasing))
    }
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF1ED760), Color(0xFF0B7A3B), Color(0xFF1E3264))))
            .padding(20.dp)
    ) {
        Text(tr("Has escuchado"), color = Color.Black.copy(alpha = 0.75f), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "%,d".format(counter.value.toInt()).replace(',', '.'),
            color = Color.Black,
            fontWeight = FontWeight.Black,
            fontSize = 56.sp,
            lineHeight = 58.sp
        )
        Text(tr("minutos de música en {0}", periodName), color = Color.Black.copy(alpha = 0.8f), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            MiniStat("$plays", tr("escuchas"))
            MiniStat("$songs", tr("canciones"))
            MiniStat("$artists", tr("artistas"))
        }
    }
}

@Composable
private fun MiniStat(value: String, label: String) {
    Column {
        Text(value, color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp)
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
