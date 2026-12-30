package com.example.mussicbrave.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Song
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Qué se puede hacer con una canción que es un archivo de este móvil. [onFind]: la misma, pero la de internet. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun LocalSheet(song: Song, onNext: () -> Unit, onQueue: () -> Unit, onFind: () -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss, scrolls = true) { dismiss ->
    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(song.thumbnailUrl, Modifier.size(60.dp), RoundedCornerShape(12.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(song.title, color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(8.dp))
    SheetAction(Ico.PlaylistPlay, tr("Reproducir a continuación")) { dismiss(onNext) }
    SheetAction(Ico.QueueMusic, tr("Añadir a la cola")) { dismiss(onQueue) }
    SheetAction(Ico.Search, tr("Buscarla en internet")) { dismiss(onFind) }
    Text(
        tr("Es un archivo de este móvil. Para guardarla en Me gusta o en una playlist, y tenerla en tus otros aparatos, búscala en internet."),
        color = SpotifyTextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
    )
}
