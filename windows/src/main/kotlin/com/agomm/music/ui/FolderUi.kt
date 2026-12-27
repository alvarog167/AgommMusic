package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Folders
import com.agomm.music.LibraryStore
import com.agomm.music.songsLabel
import com.agomm.music.tr

@Composable
internal fun FolderCover(open: Boolean = false) =
    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = if (open) 0.15f else 0.09f)), Alignment.Center) { Icon(Ico.Folder, null, tint = Green, modifier = Modifier.size(25.dp)) }

/** Elegir en qué carpeta va una playlist. */
@Composable
internal fun FolderMenu(open: Boolean, playlistId: Long, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    val uid = LibraryStore.cloudId(playlistId) ?: return
    val at = Folders.placed()[uid]
    fun move(f: Folders.Folder?) {
        Folders.put(uid, f?.id)
        val name = LibraryStore.playlist(playlistId)?.name.orEmpty()
        Nav.toast(if (f != null) tr("«{0}» está en {1}", name, f.name) else tr("«{0}» ya no está en ninguna carpeta", name))
    }
    DropdownMenu(open, onDismiss, containerColor = Elevated) {
        Text(tr("Mover a una carpeta"), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        Folders.all.forEach { f -> MenuLine(Ico.Folder, f.name, if (f.id == at) Green else TextMain) { onDismiss(); move(f) } }
        MenuLine(Ico.CreateNewFolder, tr("Nueva carpeta")) { onDismiss(); creating = true }
        if (at != null) MenuLine(Ico.RemoveCircleOutline, tr("Sacar de la carpeta")) { onDismiss(); move(null) }
    }
    if (creating) NameDialog(tr("Nueva carpeta"), "", { creating = false }) { creating = false; move(Folders.create(it)) }
}

@Composable
private fun MenuLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color = TextMain, onClick: () -> Unit) =
    DropdownMenuItem({ Text(text, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick, leadingIcon = { Icon(icon, null, tint = if (color == TextMain) TextSub else color, modifier = Modifier.size(20.dp)) })

/** Lo que se puede hacer con una carpeta. */
@Composable
internal fun FolderOptions(folder: Folders.Folder, open: Boolean, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var filling by remember { mutableStateOf(false) }
    DropdownMenu(open, onDismiss, containerColor = Elevated) {
        MenuLine(Ico.PlaylistAdd, tr("Elegir sus playlists")) { onDismiss(); filling = true }
        MenuLine(Ico.Edit, tr("Cambiar nombre")) { onDismiss(); renaming = true }
        MenuLine(Ico.Delete, tr("Quitar la carpeta")) { onDismiss(); Nav.toast(tr("Carpeta quitada. Sus playlists siguen en tu biblioteca"), Folders.remove(folder.id)) }
    }
    if (renaming) NameDialog(tr("Cambiar nombre"), folder.name, { renaming = false }) { renaming = false; Folders.rename(folder.id, it) }
    if (filling) FolderListsDialog(folder) { filling = false }
}

/** Qué playlists van en una carpeta: se pulsan y ya está. */
@Composable
internal fun FolderListsDialog(folder: Folders.Folder, onClose: () -> Unit) {
    val placed = Folders.placed(); val names = Folders.all.associate { it.id to it.name }
    AlertDialog(
        onDismissRequest = onClose, containerColor = Elevated,
        title = { Text(tr("Playlists de «{0}»", folder.name), color = TextMain, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (LibraryStore.playlists.isEmpty()) Text(tr("Aún no tienes playlists"), color = TextSub)
                LibraryStore.playlists.forEach { p ->
                    val uid = LibraryStore.cloudId(p.id); val at = placed[uid]; val on = at == folder.id
                    HoverRow(Modifier.fillMaxWidth(), onClick = { uid?.let { Folders.put(it, if (on) null else folder.id) } }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) { PlaylistCover(p.songs, Modifier.fillMaxSize()) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (at != null && !on) tr("Ahora en {0}", names[at].orEmpty()) else songsLabel(p.songs.size), color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Ico.CheckCircle, if (on) tr("Dentro") else null, tint = if (on) Green else Color.White.copy(alpha = 0.25f), modifier = Modifier.padding(horizontal = 6.dp).size(22.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Hecho"), color = Green, fontWeight = FontWeight.Bold) } }
    )
}
