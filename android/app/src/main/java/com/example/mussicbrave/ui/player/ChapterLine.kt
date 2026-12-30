package com.example.mussicbrave.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Chapter
import com.example.mussicbrave.Chapters
import com.example.mussicbrave.Song
import com.example.mussicbrave.formatTime
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.SpotifySheet
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay

/** Las partes de lo que suena; vacío, si no tiene. */
@Composable
internal fun rememberChapters(controller: PlayerController, song: Song): List<Chapter> {
    val length = (controller.duration * 1000).toLong(); val worth = controller.currentSong?.id == song.id && Chapters.worth(song.id, length)
    var all by remember(song.id) { mutableStateOf(Chapters.ready(song.id)) }
    LaunchedEffect(song.id, worth) { if (worth && all.isEmpty()) all = Chapters.of(song.id, length) }
    return all
}

/** En qué parte del episodio se va. Tocarla enseña todas. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ChapterLine(controller: PlayerController, song: Song) {
    val all = rememberChapters(controller, song); if (all.isEmpty()) return
    val at = chapterAt(controller, all)
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).clickable(role = Role.Button, onClickLabel = tr("Ver los capítulos")) { open = true }.padding(horizontal = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically
    ) {
        Icon(Ico.List, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        Text(all[at].title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("${at + 1}/${all.size}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
    }
    if (open) SpotifySheet({ open = false }) { dismiss -> ChapterList(controller, all, at, Modifier.fillMaxWidth()) { dismiss {} } }
}

@Composable
internal fun chapterAt(controller: PlayerController, all: List<Chapter>): Int =
    produceState(remember(all) { Chapters.index(all, (controller.estimatedPosition() * 1000).toLong()).coerceAtLeast(0) }, all) { while (true) { value = Chapters.index(all, (controller.estimatedPosition() * 1000).toLong()).coerceAtLeast(0); delay(500) } }.value

@Composable
internal fun ChapterList(controller: PlayerController, all: List<Chapter>, at: Int, modifier: Modifier, onChosen: () -> Unit = {}) {
    Column(modifier) {
        Text(tr("Capítulos"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        val list = rememberLazyListState((at - 2).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxWidth(), list, PaddingValues(bottom = 20.dp)) {
            itemsIndexed(all) { i, c ->
                val on = i == at
                Row(
                    Modifier.fillMaxWidth().semantics { selected = on }.clickable(role = Role.Button) { controller.seek(c.at / 1000f); if (!controller.isPlaying) controller.togglePlayPause(); onChosen() }.padding(horizontal = 20.dp, vertical = 12.dp),
                    Arrangement.spacedBy(14.dp), Alignment.CenterVertically
                ) {
                    Text(formatTime(c.at / 1000f), color = if (on) SpotifyGreen else SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.widthIn(min = 50.dp))
                    Text(c.title, color = if (on) SpotifyGreen else Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
