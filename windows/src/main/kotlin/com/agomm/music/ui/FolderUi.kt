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

/** Lo que se puede hacer con una playlist sin abrirla: fijarla, tenerla siempre descargada y elegir su carpeta. */
@Composable
internal fun FolderMenu(open: Boolean, playlistId: Long, /** Desde fuera de la playlist: también lo que dentro son botones. */ full: Boolean = false, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var telling by remember { mutableStateOf(false) }
    val uid = LibraryStore.cloudId(playlistId) ?: return
    val at = Folders.placed()[uid]
    fun move(f: Folders.Folder?) {
        Folders.put(uid, f?.id)
        val name = LibraryStore.playlist(playlistId)?.name.orEmpty()
        Nav.toast(if (f != null) tr("«{0}» está en {1}", name, f.name) else tr("«{0}» ya no está en ninguna carpeta", name))
    }
    DropdownMenu(open, onDismiss, containerColor = MenuColor, border = MenuEdge) {
        val list = LibraryStore.playlist(playlistId)
        if (full && list != null) {
            if (list.songs.isNotEmpty()) {
                MenuLine(Ico.PlayArrow, tr("Reproducir")) { onDismiss(); com.agomm.music.Player.play(list.songs, source = list.name) }
                MenuLine(Ico.Shuffle, tr("Reproducir en aleatorio")) { onDismiss(); com.agomm.music.Player.play(list.songs, com.agomm.music.Shuffle.start(list.songs), source = list.name, shuffled = true) }
                MenuLine(Ico.QueueMusic, tr("Añadir a la cola")) { onDismiss(); com.agomm.music.Player.addToQueue(list.songs); Nav.toast(tr("A la cola: {0}", com.agomm.music.songsLabel(list.songs.size))) }
            }
            MenuLine(Ico.Edit, tr("Cambiar nombre")) { onDismiss(); renaming = true }
            MenuLine(Ico.Delete, tr("Borrar playlist"), Color(0xFFE35A5A)) { onDismiss(); deleting = true }
            androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = 0.08f))
        }
        MenuLine(Ico.Edit, tr("Descripción")) { onDismiss(); telling = true }
        val pinned = com.agomm.music.Pins.has(uid)
        MenuLine(Ico.PushPin, if (pinned) tr("Dejar de fijarla arriba") else tr("Fijar arriba"), if (pinned) Green else TextMain) { onDismiss(); com.agomm.music.Pins.set(uid, !pinned) }
        list?.let { QuizLine(it.name, it.songs, onDismiss) }
        KeepLine(uid, LibraryStore.playlist(playlistId)?.songs.orEmpty(), onDismiss)
        if (com.agomm.music.Faces.of(uid) != null) MenuLine(Ico.Image, tr("Volver a la portada de siempre")) { onDismiss(); com.agomm.music.Faces.set(uid, null) }
        com.agomm.music.Origins.of(uid)?.takeIf { LibraryStore.shareInfo(playlistId) == null }?.let { from ->
            MenuLine(Ico.Autorenew, tr("Traer lo nuevo de su enlace")) { onDismiss(); Nav.importLink = from; Nav.showImport = true }
        }
        if (list != null) MenuLine(Ico.ContentCopy, tr("Hacer una copia")) {
            onDismiss(); val name = tr("{0} (copia)", list.name); val id = LibraryStore.createPlaylist(name); LibraryStore.addManyToPlaylist(id, list.songs)
            Nav.offer(tr("Hecha: «{0}»", name), tr("Abrir")) { Nav.go(Screen.PlaylistView(id)) }
        }
        MenuLine(Ico.SaveAlt, tr("Guardar en un archivo")) { onDismiss(); LibraryStore.playlist(playlistId)?.let { saveList(it.name, it.songs) } }
        androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Color.White.copy(alpha = 0.08f))
        Text(tr("Mover a una carpeta"), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        Folders.all.forEach { f -> MenuLine(Ico.Folder, f.name, if (f.id == at) Green else TextMain) { onDismiss(); move(f) } }
        MenuLine(Ico.CreateNewFolder, tr("Nueva carpeta")) { onDismiss(); creating = true }
        if (at != null) MenuLine(Ico.RemoveCircleOutline, tr("Sacar de la carpeta")) { onDismiss(); move(null) }
    }
    if (telling) AboutListDialog(uid) { telling = false }
    if (creating) NameDialog(tr("Nueva carpeta"), "", { creating = false }) { creating = false; move(Folders.create(it)) }
    if (renaming) NameDialog(tr("Cambiar nombre"), LibraryStore.playlist(playlistId)?.name.orEmpty(), { renaming = false }) { renaming = false; LibraryStore.renamePlaylist(playlistId, it) }
    if (deleting) DeleteListDialog(playlistId, LibraryStore.playlist(playlistId)?.name.orEmpty()) { deleting = false }
}

/** Que lo que se añada a esa lista se descargue solo. */
@Composable
internal fun KeepLine(list: String, songs: List<com.agomm.music.Song>, onDismiss: () -> Unit) {
    val kept = list in com.agomm.music.KeepNew.on
    MenuLine(Ico.DownloadForOffline, if (kept) tr("Dejar de descargar lo que se añada") else tr("Tenerla siempre descargada"), if (kept) Green else TextMain) {
        onDismiss(); com.agomm.music.Downloads.keep(list, songs, !kept)
        Nav.toast(if (kept) tr("Lo que se añada ya no se descarga solo") else tr("Lo que se añada se descargará solo"))
    }
}

/** Lo mismo para «Tus me gusta». */
@Composable
internal fun LikedMenu(open: Boolean, onDismiss: () -> Unit) = DropdownMenu(open, onDismiss, containerColor = MenuColor, border = MenuEdge) { QuizLine(tr("Tus me gusta"), LibraryStore.liked, onDismiss); KeepLine(com.agomm.music.KeepNew.LIKED, LibraryStore.liked, onDismiss) }

/** «Adivina la canción» solo con las de esa lista, si hay bastantes. */
@Composable
private fun QuizLine(name: String, songs: List<com.agomm.music.Song>, onDismiss: () -> Unit) {
    if (remember(songs) { com.agomm.music.Quiz.enough(songs) }) MenuLine(Ico.Quiz, tr("Jugar a adivinar sus canciones")) { onDismiss(); Nav.quizFrom = com.agomm.music.Quiz.From(name, songs); Nav.quiz = true }
    if (songs.isNotEmpty()) MenuLine(Ico.Insights, tr("En números")) { onDismiss(); Nav.numbers = name to songs.toList() }
}

@Composable
internal fun MenuLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color = TextMain, onClick: () -> Unit) =
    DropdownMenuItem({ Text(text, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick, leadingIcon = { Icon(icon, null, tint = if (color == TextMain) TextSub else color, modifier = Modifier.size(20.dp)) })

/** Lo que se puede hacer con una carpeta. */
@Composable
internal fun FolderOptions(folder: Folders.Folder, open: Boolean, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var filling by remember { mutableStateOf(false) }
    DropdownMenu(open, onDismiss, containerColor = MenuColor, border = MenuEdge) {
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
        onDismissRequest = onClose, containerColor = MenuColor,
        title = { Text(tr("Playlists de «{0}»", folder.name), color = TextMain, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (LibraryStore.playlists.isEmpty()) Text(tr("Aún no tienes playlists"), color = TextSub)
                LibraryStore.playlists.forEach { p ->
                    val uid = LibraryStore.cloudId(p.id); val at = placed[uid]; val on = at == folder.id
                    HoverRow(Modifier.fillMaxWidth(), onClick = { uid?.let { Folders.put(it, if (on) null else folder.id) } }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) { PlaylistCover(p.face, Modifier.fillMaxSize()) }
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

/** Pregunta dónde y guarda la playlist en un CSV. */
private fun saveList(name: String, songs: List<com.agomm.music.Song>) = javax.swing.SwingUtilities.invokeLater {
    val docs = java.io.File(System.getProperty("user.home"), "Documents").takeIf { it.isDirectory } ?: java.io.File(System.getProperty("user.home"))
    val chooser = javax.swing.JFileChooser(docs).apply { dialogTitle = tr("Guardar en un archivo"); selectedFile = java.io.File(docs, com.agomm.music.ListFile.name(name)) }
    if (chooser.showSaveDialog(null) != javax.swing.JFileChooser.APPROVE_OPTION) return@invokeLater
    val file = chooser.selectedFile.let { if (it.name.endsWith(".csv", true)) it else java.io.File(it.path + ".csv") }
    if (file.exists() && javax.swing.JOptionPane.showConfirmDialog(null, tr("Ya hay un archivo con ese nombre. ¿Lo cambio por este?"), file.name, javax.swing.JOptionPane.YES_NO_OPTION) != javax.swing.JOptionPane.YES_OPTION) return@invokeLater
    Nav.toast(if (runCatching { file.writeText(com.agomm.music.ListFile.csv(songs)) }.isSuccess) tr("Guardada en {0}", file.name) else tr("No se ha podido guardar el archivo"))
}
