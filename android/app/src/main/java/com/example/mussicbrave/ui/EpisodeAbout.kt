package com.example.mussicbrave.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Chapters
import com.example.mussicbrave.Song
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** De qué va un episodio, con las palabras de quien lo hace. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeAboutSheet(song: Song, onDismiss: () -> Unit) = SpotifySheet(onDismiss) {
    var ready by remember { mutableStateOf(false) }
    val text by produceState<String?>(null, song.id) { value = Chapters.about(song.id); ready = true }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(song.thumbnailUrl, Modifier.size(64.dp), RoundedCornerShape(10.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(song.title, color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(18.dp))
        if (!ready) Box(Modifier.fillMaxWidth().height(180.dp), Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen) }
        else SelectionContainer { Text(text?.ifEmpty { tr("Este episodio no trae descripción") } ?: tr("Sin conexión. Prueba otra vez."), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 21.sp) }
    }
}
