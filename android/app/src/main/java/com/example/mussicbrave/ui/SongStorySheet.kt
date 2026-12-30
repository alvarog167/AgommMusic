package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Song
import com.example.mussicbrave.SongStory
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.recommend.Taste
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.YearMonth

/** Lo escuchado, sin lo que pasaste de largo. */
internal fun PlaylistDatabaseHelper.heard(since: Long = 0L, limit: Int = 100_000): List<SongStory.Play> =
    getPlayEvents(since, limit).filter { !it.skipped }.map { SongStory.Play(it.song, it.timestamp, it.listenedMs) }

private class Loaded(val story: SongStory.Story?, val lists: List<String>)

/** Quién canta, escribe y produce una canción. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CreditsSheet(song: Song, onDismiss: () -> Unit) = SpotifySheet(onDismiss) {
    val data by produceState<Pair<com.example.mussicbrave.Credits.Sheet, String?>?>(null, song.id) {
        val d = com.example.mussicbrave.recommend.YouTubeMusic.credits(song)
        value = (d ?: com.example.mussicbrave.Credits.Sheet(emptyList(), "")) to if (d == null) com.example.mussicbrave.YtRest.why() ?: tr("Ahora mismo no se puede buscar. Prueba en un rato") else null
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(song.thumbnailUrl, Modifier.size(64.dp), RoundedCornerShape(10.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(tr("Quién la hizo"), color = SpotifyTextSecondary, fontSize = 13.sp)
                Text(song.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val d = data ?: return@Column Spacer(Modifier.height(210.dp))
        CreditsView(d.first, d.second)
    }
}

/** Tu historia con una canción: cuántas veces, desde cuándo, tu mes con ella y en qué playlists la tienes. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SongStorySheet(song: Song, library: LibraryState, onDismiss: () -> Unit) = SpotifySheet(onDismiss) {
    val data by produceState<Loaded?>(null, song.id) {
        value = withContext(Dispatchers.IO) {
            val inside = library.db.playlistsWith(song.id)
            Loaded(SongStory.of(song, library.db.heard(), Taste::trackKey), library.playlists.filter { it.id in inside }.map { it.name })
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(song.thumbnailUrl, Modifier.size(64.dp), RoundedCornerShape(10.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(tr("Tu historia con"), color = SpotifyTextSecondary, fontSize = 13.sp)
                Text(song.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        NoteField(song.id, com.example.mussicbrave.ui.theme.AppFont, SpotifyGreen, Modifier.padding(top = 16.dp))
        val d = data ?: return@Column Spacer(Modifier.height(330.dp))
        val s = d.story
        if (s == null) Text(tr("Aún no la has escuchado entera. Ponla y vuestra historia empezará aquí."), color = SpotifyTextSecondary, fontSize = 15.sp, modifier = Modifier.padding(vertical = 26.dp))
        else {
            Row(Modifier.padding(top = 18.dp)) {
                Text(nice(s.plays), color = Color.White, fontSize = 68.sp, lineHeight = 72.sp, letterSpacing = (-2).sp, fontWeight = FontWeight.Black, maxLines = 1, modifier = Modifier.alignByBaseline())
                Text(if (s.plays == 1) tr("vez") else tr("veces"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp).alignByBaseline())
            }
            Text(if (s.place == 1) tr("Es la canción que más escuchas") else tr("Tu nº {0} de siempre", nice(s.place)), color = SpotifyGreen, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (s.months.any { it.second > 0 }) Months(s.months, Modifier.padding(top = 22.dp))
            Spacer(Modifier.height(18.dp))
            Card {
                Fact(tr("La primera vez"), SongStory.date(s.first), SongStory.ago(s.first))
                if (s.plays > 1) Fact(tr("La última vez"), SongStory.date(s.last), SongStory.ago(s.last))
                s.best?.let { Fact(tr("Vuestro mejor mes"), SongStory.month(it), tr("{0} veces", nice(s.bestPlays))) }
                if (s.minutes > 0) Fact(tr("Tiempo juntos"), if (s.minutes < 120) tr("{0} minutos", s.minutes) else tr("{0} horas", s.minutes / 60), "")
            }
        }
        if (d.lists.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Card { Fact(tr("La tienes en"), d.lists.joinToString(", "), "") }
        }
    }
}

/** «Esta lista en números». */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ListNumbersSheet(name: String, songs: List<Song>, library: LibraryState, onPlay: (List<Song>, String) -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss) {
    val data by produceState<com.example.mussicbrave.ListNumbers.Data?>(null, songs) { value = withContext(Dispatchers.IO) { com.example.mussicbrave.ListNumbers.of(songs, library.db.heard(), Taste::trackKey) } }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
        val d = data ?: return@Column Spacer(Modifier.height(380.dp))
        ListNumbersView(name, songs, d, SpotifyGreen, { url, m -> Artwork(url, m, RoundedCornerShape(6.dp)) }, onPlay)
    }
}

/** Las veces de cada mes, en barras quietas. */
@Composable
private fun Months(months: List<Pair<YearMonth, Int>>, modifier: Modifier) {
    val top = months.maxOf { it.second }
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = months.filter { it.second > 0 }.joinToString { (m, n) -> "${SongStory.month(m)}: $n" } }, Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        months.forEach { (m, n) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (n == top) Text("$n", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(if (n == 0) 4.dp else (10 + 70 * n / top).dp).clip(RoundedCornerShape(5.dp)).background(if (n == 0) Color.White.copy(alpha = 0.1f) else if (n == top) SpotifyGreen else SpotifyGreen.copy(alpha = 0.45f)))
                Text(SongStory.initial(m), color = SpotifyTextSecondary, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun Fact(name: String, value: String, more: String) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 16.dp))
        // Con la letra grande, quien se parte en dos líneas es el nombre y no el dato
        Column(Modifier.widthIn(max = 200.dp), horizontalAlignment = Alignment.End) {
            Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
            if (more.isNotEmpty()) Text(more, color = SpotifyTextSecondary, fontSize = 13.sp, textAlign = TextAlign.End)
        }
    }
