package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import com.agomm.music.Chapter
import com.agomm.music.Chapters
import com.agomm.music.Song
import com.agomm.music.Player
import com.agomm.music.formatTime
import com.agomm.music.tr

/** Las partes de lo que suena; vacío, si no tiene. */
@Composable
internal fun rememberChapters(song: Song): List<Chapter> {
    val length = Player.durationMs; val worth = Player.current?.id == song.id && Chapters.worth(song.id, length)
    var all by remember(song.id) { mutableStateOf(Chapters.ready(song.id)) }
    LaunchedEffect(song.id, worth) { if (worth && all.isEmpty()) all = Chapters.of(song.id, length) }
    return all
}

/** En pantalla completa, en el sitio de la letra, que un pódcast no tiene. */
@Composable
internal fun ChapterList(all: List<Chapter>) {
    val at by remember(all) { derivedStateOf { Chapters.index(all, Player.positionMs).coerceAtLeast(0) } }
    val state = rememberLazyListState((at - 2).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize().padding(top = 76.dp, end = 32.dp).smoothWheel(state), state, PaddingValues(bottom = 60.dp)) {
        item { Text(tr("Capítulos"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 16.dp, bottom = 10.dp)) }
        itemsIndexed(all) { i, c ->
            val on = i == at
            HoverRow(Modifier.fillMaxWidth(), onClick = { Player.seek(c.at); if (!Player.isPlaying) Player.toggle() }) { Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(c.at), color = Color.White.copy(alpha = if (on) 0.9f else 0.5f), fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(start = 16.dp, top = 11.dp, bottom = 11.dp).width(66.dp))
                Text(c.title, color = Color.White.copy(alpha = if (on) 1f else 0.7f), fontSize = 17.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 16.dp))
            } }
        }
    }
}

/** Las partes del episodio o la sesión que suena; si no tiene, no sale. [wide]: con el nombre de la parte por la que se va. */
@Composable
fun ChaptersButton(tint: Color = TextSub, wide: Boolean = false) {
    val song = Player.current ?: return
    val all = rememberChapters(song); if (all.isEmpty()) return
    val at by remember(all) { derivedStateOf { Chapters.index(all, Player.positionMs).coerceAtLeast(0) } }
    var open by remember { mutableStateOf(false) }
    Box {
        if (wide) Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp).height(36.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f)).pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClickLabel = tr("Ver los capítulos")) { open = true }.padding(horizontal = 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically
        ) {
            Icon(Ico.List, null, tint = tint.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
            Text(all[at].title, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("${at + 1}/${all.size}", color = tint.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
        } else HoverIcon(Ico.List, tr("Capítulos"), tint = tint, size = 19.dp, active = open) { open = true }
        DropdownMenu(open, { open = false }, Modifier.width(400.dp).heightIn(max = 460.dp), containerColor = MenuColor, border = MenuEdge) {
            Text(tr("Capítulos"), color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            all.forEachIndexed { i, c ->
                val on = i == at
                DropdownMenuItem({
                    Row(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Text(formatTime(c.at), color = if (on) Green else TextSub, fontSize = 12.sp, maxLines = 1, modifier = Modifier.widthIn(min = 48.dp))
                        Text(c.title, color = if (on) Green else TextMain, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }, onClick = { Player.seek(c.at); if (!Player.isPlaying) Player.toggle(); open = false })
            }
        }
    }
}
