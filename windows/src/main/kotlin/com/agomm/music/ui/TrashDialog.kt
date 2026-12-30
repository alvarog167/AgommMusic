package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.LibraryStore
import com.agomm.music.Trash
import com.agomm.music.songsLabel
import com.agomm.music.tr

/** «Eliminadas hace poco»: cada una con sus días y cómo recuperarla. */
@Composable
fun TrashDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { TrashView(onDismiss) }

@Composable
internal fun TrashView(onDismiss: () -> Unit) {
    val all = Trash.all
    LaunchedEffect(all.isEmpty()) { if (all.isEmpty()) onDismiss() }
    Column(Modifier.width(540.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(vertical = 26.dp)) {
        Text(tr("Eliminadas hace poco"), color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 26.dp))
        Text(tr("Se guardan {0} días en este aparato", Trash.DAYS), color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(start = 26.dp, end = 26.dp, bottom = 12.dp))
        Box(Modifier.heightIn(max = 520.dp)) {
            ScrollColumn(Modifier.fillMaxWidth()) {
                items(all, key = { "${it.at}/${it.name}" }) { t ->
                    Row(Modifier.fillMaxWidth().padding(start = 26.dp, end = 18.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlaylistCover(t.songs, Modifier.size(48.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(t.name, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(songsLabel(t.songs.size) + " · " + Trash.left(t).let { if (it == 1) tr("queda 1 día") else tr("quedan {0} días", it) }, color = TextSub, fontSize = 13.sp, maxLines = 1)
                        }
                        TextButton({
                            LibraryStore.addManyToPlaylist(LibraryStore.createPlaylist(t.name), t.songs); Trash.remove(t)
                            Nav.toast(tr("«{0}» vuelve a estar en tu biblioteca", t.name))
                        }) { Text(tr("Recuperar"), color = Green, fontWeight = FontWeight.Bold) }
                        HoverIcon(Ico.Close, tr("Eliminar del todo"), size = 16.dp) { val undo = Trash.remove(t); Nav.toast(tr("Eliminada del todo"), undo) }
                    }
                }
            }
        }
    }
}
