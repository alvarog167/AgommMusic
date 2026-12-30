package com.example.mussicbrave.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Trash
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** «Eliminadas hace poco»: cada una con sus días y cómo recuperarla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashSheet(onBack: (Trash.Item) -> Unit, say: (String, (() -> Unit)?) -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    val all = Trash.all
    LaunchedEffect(all.isEmpty()) { if (all.isEmpty()) dismiss {} }
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp)) {
                Text(tr("Eliminadas hace poco"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(tr("Se guardan {0} días en este aparato", Trash.DAYS), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
        items(all, key = { "${it.at}/${it.name}" }) { t ->
            Row(Modifier.animateItem().fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                MosaicCover(t.songs.take(4).map { it.thumbnailUrl }, Modifier.size(50.dp).clip(RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                    Text(t.name, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(songsLabel(t.songs.size) + " · " + Trash.left(t).let { if (it == 1) tr("queda 1 día") else tr("quedan {0} días", it) }, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton({ onBack(t) }) { Text(tr("Recuperar"), color = SpotifyGreen, fontWeight = FontWeight.Bold) }
                IconButton({ val undo = Trash.remove(t); say(tr("Eliminada del todo"), undo) }) { Icon(Ico.Close, tr("Eliminar del todo"), tint = SpotifyTextSecondary, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}
