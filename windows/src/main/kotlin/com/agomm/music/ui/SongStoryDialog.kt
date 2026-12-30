package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.agomm.music.Lang
import com.agomm.music.LibraryStore
import com.agomm.music.PlayLog
import com.agomm.music.Song
import com.agomm.music.SongStory
import com.agomm.music.Taste
import com.agomm.music.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.YearMonth

/** Lo escuchado en el PC y en el móvil. */
internal fun heard(since: Long = 0L): List<SongStory.Play> = PlayLog.entries(since).filter { it.at > 0 }.map { SongStory.Play(it.song, it.at, it.listenedMs) }

private class Loaded(val story: SongStory.Story?)

/** Tu historia con una canción: cuántas veces, desde cuándo, tu mes con ella y en qué playlists la tienes. */
@Composable
fun SongStoryDialog(song: Song, onDismiss: () -> Unit) = Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
    val data by produceState<Loaded?>(null, song.id) { value = withContext(Dispatchers.IO) { Loaded(SongStory.of(song, heard(), Taste::trackKey)) } }
    SongStoryView(song, data != null, data?.story, LibraryStore.playlists.filter { p -> p.songs.any { it.id == song.id } }.map { it.name })
}

/** Quién canta, escribe y produce una canción. */
@Composable
fun CreditsDialog(song: Song, onDismiss: () -> Unit) = Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
    val data by produceState<Pair<com.agomm.music.Credits.Sheet, String?>?>(null, song.id) {
        val d = com.agomm.music.YouTubeMusic.credits(song)
        value = (d ?: com.agomm.music.Credits.Sheet(emptyList(), "")) to if (d == null) com.agomm.music.YtRest.why() ?: tr("Ahora mismo no se puede buscar. Prueba en un rato") else null
    }
    CreditsBox(song, data)
}

@Composable
internal fun CreditsBox(song: Song, data: Pair<com.agomm.music.Credits.Sheet, String?>?) =
    Column(Modifier.width(420.dp).heightIn(max = 620.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(song.thumbnailUrl, Modifier.size(68.dp), 10.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(tr("Quién la hizo"), color = TextSub, fontSize = 13.sp)
                Text(song.title, color = TextMain, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (data == null) Spacer(Modifier.height(210.dp)) else CreditsView(data.first, data.second)
    }

@Composable
internal fun SongStoryView(song: Song, ready: Boolean, s: SongStory.Story?, lists: List<String>) =
    Column(Modifier.width(440.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(song.thumbnailUrl, Modifier.size(68.dp), 10.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(tr("Tu historia con"), color = TextSub, fontSize = 13.sp)
                Text(song.title, color = TextMain, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        NoteField(song.id, Figtree, Green, Modifier.padding(top = 16.dp).typing())
        if (!ready) { Spacer(Modifier.height(320.dp)); return@Column }
        if (s == null) Text(tr("Aún no la has escuchado entera. Ponla y vuestra historia empezará aquí."), color = TextSub, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 26.dp))
        else {
            Row(Modifier.padding(top = 16.dp)) {
                Text(number(s.plays), color = TextMain, fontSize = 68.sp, lineHeight = 72.sp, letterSpacing = (-2).sp, fontWeight = FontWeight.Black, maxLines = 1, modifier = Modifier.alignByBaseline())
                Text(if (s.plays == 1) tr("vez") else tr("veces"), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp).alignByBaseline())
            }
            Text(if (s.place == 1) tr("Es la canción que más escuchas") else tr("Tu nº {0} de siempre", number(s.place)), color = Green, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (s.months.any { it.second > 0 }) Months(s.months, Modifier.padding(top = 20.dp))
            Spacer(Modifier.height(14.dp))
            Fact(tr("La primera vez"), SongStory.date(s.first), SongStory.ago(s.first))
            if (s.plays > 1) Fact(tr("La última vez"), SongStory.date(s.last), SongStory.ago(s.last))
            s.best?.let { Fact(tr("Vuestro mejor mes"), SongStory.month(it), tr("{0} veces", number(s.bestPlays))) }
            if (s.minutes > 0) Fact(tr("Tiempo juntos"), if (s.minutes < 120) tr("{0} minutos", s.minutes) else tr("{0} horas", s.minutes / 60), "")
        }
        if (lists.isNotEmpty()) Fact(tr("La tienes en"), lists.joinToString(", "), "")
    }

/** «Esta lista en números». */
@Composable
fun ListNumbersDialog(name: String, songs: List<Song>, onDismiss: () -> Unit) = Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
    val data by produceState<com.agomm.music.ListNumbers.Data?>(null, songs) { value = withContext(Dispatchers.IO) { com.agomm.music.ListNumbers.of(songs, heard(), Taste::trackKey) } }
    ListNumbersBox(name, songs, data, onDismiss)
}

@Composable
internal fun ListNumbersBox(name: String, songs: List<Song>, data: com.agomm.music.ListNumbers.Data?, onDismiss: () -> Unit) =
    Column(Modifier.width(460.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(26.dp)) {
        if (data == null) Spacer(Modifier.height(380.dp))
        else ListNumbersView(name, songs, data, Green, { url, m -> Thumb(url, m, 6.dp) }) { list, from -> onDismiss(); com.agomm.music.Player.play(list, source = from) }
    }

private fun number(n: Int) = "%,d".format(Lang.locale, n)

/** Las veces de cada mes, en barras quietas. */
@Composable
private fun Months(months: List<Pair<YearMonth, Int>>, modifier: Modifier) {
    val top = months.maxOf { it.second }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp), Alignment.Bottom) {
        months.forEach { (m, n) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (n == top) Text("$n", color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(if (n == 0) 4.dp else (10 + 70 * n / top).dp).clip(RoundedCornerShape(5.dp)).background(if (n == 0) Color.White.copy(alpha = 0.1f) else if (n == top) Green else Green.copy(alpha = 0.45f)))
                Text(SongStory.initial(m), color = TextSub, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun Fact(name: String, value: String, more: String) =
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(end = 16.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(value, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (more.isNotEmpty()) Text(more, color = TextSub, fontSize = 13.sp)
        }
    }
