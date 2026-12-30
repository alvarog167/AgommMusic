package com.example.mussicbrave.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.StationLogo
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Qué se puede hacer con una emisora: guardarla, despertarte con ella o tenerla a un toque en la pantalla de inicio. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun StationSheet(station: Song, isMine: Boolean, onToggle: () -> Unit, onAlarm: () -> Unit, onPin: (() -> Unit)?, onForget: (() -> Unit)?, onDismiss: () -> Unit) = SpotifySheet(onDismiss, scrolls = true) { dismiss ->
    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        StationLogo(station.thumbnailUrl, Modifier.size(60.dp), RoundedCornerShape(12.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(station.title, color = Color.White, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(station.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(8.dp))
    SheetAction(if (isMine) Ico.Favorite else Ico.FavoriteBorder, if (isMine) tr("Quitar de tus emisoras") else tr("Guardar la emisora"), if (isMine) SpotifyGreen else SpotifyTextSecondary) { dismiss(onToggle) }
    SheetAction(Ico.Alarm, tr("Despertarme con ella")) { dismiss(onAlarm) }
    onPin?.let { SheetAction(Ico.PhoneAndroid, tr("Poner en la pantalla de inicio")) { dismiss(it) } }
    onForget?.let { SheetAction(Ico.History, tr("Quitar de las que has oído")) { dismiss(it) } }
    Spacer(Modifier.height(16.dp))
}
