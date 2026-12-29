@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Folders
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.listsLabel
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Lo que se está haciendo con las carpetas: qué hoja o qué aviso está abierto. */
class FolderFlow {
    var options by mutableStateOf<Folders.Folder?>(null)
    var filling by mutableStateOf<Folders.Folder?>(null)
    var renaming by mutableStateOf<Folders.Folder?>(null)
    var moving by mutableStateOf<Playlist?>(null)
    var creating by mutableStateOf(false)
        private set
    internal var into: Playlist? = null

    /** Carpeta nueva; si se pide desde una playlist, ya con ella dentro. */
    fun create(p: Playlist? = null) { into = p; creating = true }
    internal fun created() { creating = false; into = null }
}

@Composable
fun FolderCover(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), iconSize: Dp = 24.dp) =
    Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.09f)), Alignment.Center) { Icon(Ico.Folder, null, tint = SpotifyGreen, modifier = Modifier.size(iconSize)) }

@Composable
fun FolderFlowUi(flow: FolderFlow, library: LibraryState, toast: ToastState, open: (Folders.Folder) -> Unit) {
    fun move(p: Playlist, f: Folders.Folder?) {
        library.uids[p.id]?.let { Folders.put(it, f?.id) }
        toast.show(if (f != null) tr("«{0}» está en {1}", p.name, f.name) else tr("«{0}» ya no está en ninguna carpeta", p.name))
    }
    flow.moving?.let { p -> MoveToFolderSheet(p, library.uids[p.id]?.let { Folders.placed()[it] }, { flow.moving = null }, { flow.create(p) }) { move(p, it) } }
    flow.filling?.let { f -> FolderListsSheet(f, library) { flow.filling = null } }
    flow.options?.let { f ->
        FolderOptionsSheet(f, library.playlists.count { Folders.placed()[library.uids[it.id]] == f.id }, { flow.options = null }, { flow.filling = f }, { flow.renaming = f }) {
            toast.show(tr("Carpeta quitada. Sus playlists siguen en tu biblioteca"), Folders.remove(f.id))
        }
    }
    flow.renaming?.let { f ->
        CreatePlaylistDialog({ flow.renaming = null }, { Folders.rename(f.id, it); flow.renaming = null }, tr("Cambiar nombre"), f.name, tr("Guardar"))
    }
    if (flow.creating) CreatePlaylistDialog({ flow.created() }, { name ->
        val f = Folders.create(name)
        flow.into?.let { move(it, f) } ?: open(f)
        flow.created()
    }, tr("Ponle nombre a la carpeta"), tr("Mi carpeta"), tr("Crear"))
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))

@Composable
private fun Line(cover: @Composable () -> Unit, title: String, subtitle: String?, onClick: () -> Unit, end: @Composable () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        cover()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }

/** Elegir en qué carpeta va una playlist. */
@Composable
private fun MoveToFolderSheet(playlist: Playlist, inside: String?, onDismiss: () -> Unit, onNew: () -> Unit, onMove: (Folders.Folder?) -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    val placed = Folders.placed()
    Title(tr("¿En qué carpeta va «{0}»?", playlist.name))
    LazyColumn(Modifier.heightIn(max = 460.dp)) {
        items(Folders.all, key = { it.id }) { f ->
            Line({ FolderCover(Modifier.size(48.dp)) }, f.name, listsLabel(placed.values.count { it == f.id }), { dismiss { onMove(f) } }) {
                if (f.id == inside) Icon(Ico.Check, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
            }
        }
        item { SheetAction(Ico.CreateNewFolder, tr("Nueva carpeta")) { dismiss(onNew) } }
        if (inside != null) item { SheetAction(Ico.RemoveCircleOutline, tr("Sacar de la carpeta")) { dismiss { onMove(null) } } }
    }
}

/** Qué playlists van en una carpeta: se tocan y ya está. */
@Composable
private fun FolderListsSheet(folder: Folders.Folder, library: LibraryState, onDismiss: () -> Unit) = SpotifySheet(onDismiss) { _ ->
    val placed = Folders.placed(); val names = Folders.all.associate { it.id to it.name }
    Title(tr("Playlists de «{0}»", folder.name))
    if (library.playlists.isEmpty()) Text(tr("Aún no tienes playlists"), color = SpotifyTextSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    LazyColumn(Modifier.heightIn(max = 460.dp)) {
        items(library.playlists, key = { it.id }) { p ->
            val uid = library.uids[p.id]; val at = placed[uid]; val on = at == folder.id
            Line(
                { MosaicCover(library.covers[p.id].orEmpty(), Modifier.size(48.dp)) }, p.name,
                if (at != null && !on) tr("Ahora en {0}", names[at].orEmpty()) else songsLabel(p.songsCount),
                { uid?.let { Folders.put(it, if (on) null else folder.id) } }
            ) { Icon(Ico.CheckCircle, if (on) tr("Dentro") else null, tint = if (on) SpotifyGreen else Color.White.copy(alpha = 0.25f), modifier = Modifier.size(24.dp)) }
        }
    }
}

@Composable
private fun FolderOptionsSheet(folder: Folders.Folder, count: Int, onDismiss: () -> Unit, onFill: () -> Unit, onRename: () -> Unit, onRemove: () -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            FolderCover(Modifier.size(54.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(folder.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Carpeta · {0}", listsLabel(count)), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Card {
            Line(Ico.PlaylistAdd, tr("Elegir sus playlists")) { dismiss(onFill) }
            Line(Ico.Edit, tr("Cambiar nombre")) { dismiss(onRename) }
        }
        Spacer(Modifier.height(10.dp))
        Card { Line(Ico.Delete, tr("Quitar la carpeta (sus playlists se quedan)"), Color(0xFFE35A5A)) { dismiss(onRemove) } }
    }
}
