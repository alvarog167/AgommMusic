package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.Chapters
import com.agomm.music.Song
import com.agomm.music.tr

/** De qué va un episodio, con las palabras de quien lo hace. */
@Composable
fun EpisodeAboutDialog(song: Song, onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
    var ready by remember { mutableStateOf(false) }
    val text by produceState<String?>(null, song.id) { value = Chapters.about(song.id); ready = true }
    Column(Modifier.width(560.dp).heightIn(max = 640.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(song.thumbnailUrl, Modifier.size(68.dp), 10.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(song.title, color = TextMain, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(18.dp))
        if (!ready) Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = Green) }
        else SelectionContainer(Modifier.weight(1f, fill = false).smoothVerticalScroll()) { Text(text?.ifEmpty { tr("Este episodio no trae descripción") } ?: tr("Sin conexión. Prueba otra vez."), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 21.sp) }
    }
}
