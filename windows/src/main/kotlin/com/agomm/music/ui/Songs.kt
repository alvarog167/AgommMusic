package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.Song

/**
 * Fila de canción estilo Spotify de escritorio: número (o ▶ al pasar el ratón), portada, título,
 * artista, corazón y menú. Doble clic o ▶ reproduce; clic derecho abre el menú.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SongRow(
    song: Song,
    number: Int,
    onPlay: () -> Unit,
    playlistId: Long? = null
) {
    val isCurrent = Player.current?.id == song.id
    var menu by remember { mutableStateOf(false) }
    var lastClick by remember { mutableStateOf(0L) }
    HoverRow(
        modifier = Modifier.fillMaxWidth().onPointerEvent(PointerEventType.Press) {
            if (it.buttons.isSecondaryPressed) menu = true
        },
        onClick = {
            val now = System.currentTimeMillis()
            if (now - lastClick < 400) onPlay()
            lastClick = now
        }
    ) { hovered ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                if (hovered) {
                    Icon(Icons.Default.PlayArrow, "Reproducir", tint = Color.White, modifier = Modifier.size(20.dp).clickable(onClick = onPlay))
                } else if (isCurrent && Player.isPlaying) {
                    Equalizer()
                } else {
                    Text(number.toString(), color = if (isCurrent) Green else TextSub, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Thumb(song.thumbnailUrl, Modifier.size(42.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, color = if (isCurrent) Green else TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (com.agomm.music.Downloads.isDownloaded(song.id)) {
                        Icon(Icons.Default.DownloadForOffline, "Descargada", tint = Green, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    ArtistLink(song.artist)
                }
            }
            val liked = LibraryStore.isLiked(song.id)
            if (liked || hovered) {
                LikeButton(liked, 18.dp) { toggleLike(song) }
            } else Spacer(Modifier.width(32.dp))
            Box {
                HoverIcon(Icons.Default.MoreHoriz, "Más", tint = if (hovered) TextSub else Color.Transparent, size = 20.dp) { menu = true }
                SongMenu(song, menu, playlistId) { menu = false }
            }
        }
    }
}

fun toggleLike(song: Song) {
    val now = LibraryStore.toggleLike(song)
    Nav.toast(if (now) "Añadida a Tus me gusta" else "Quitada de Tus me gusta")
}

@Composable
fun SongMenu(song: Song, expanded: Boolean, playlistId: Long?, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismiss, containerColor = Elevated, shape = RoundedCornerShape(6.dp)) {
        MenuItem(Icons.Default.SkipNext, "Reproducir a continuación") { Player.playNext(song); Nav.toast("Sonará a continuación"); onDismiss() }
        MenuItem(Icons.AutoMirrored.Filled.QueueMusic, "Añadir a la cola") { Player.addToQueue(song); Nav.toast("Añadida a la cola"); onDismiss() }
        MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Añadir a playlist") { Nav.addToPlaylist = song; onDismiss() }
        val liked = LibraryStore.isLiked(song.id)
        MenuItem(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (liked) "Quitar de Tus me gusta" else "Guardar en Tus me gusta") {
            toggleLike(song); onDismiss()
        }
        MenuItem(Icons.Default.Radio, "Ir a la radio de la canción") { Player.startRadio(song); onDismiss() }
        // Un «Ir a …» por cada artista de la canción
        val artists = com.agomm.music.splitArtists(song.artist)
        if (artists.size <= 1) MenuItem(Icons.Default.Person, "Ir al artista") { openArtist(com.agomm.music.primaryArtist(song.artist)); onDismiss() }
        else artists.forEach { name -> MenuItem(Icons.Default.Person, "Ir a $name") { openArtist(name); onDismiss() } }
        if (com.agomm.music.Downloads.isDownloaded(song.id)) {
            MenuItem(Icons.Default.FolderOpen, "Mostrar en la carpeta") { com.agomm.music.Downloads.reveal(song.id); onDismiss() }
        }
        if (playlistId != null) {
            MenuItem(Icons.Default.RemoveCircleOutline, "Quitar de esta playlist") {
                LibraryStore.removeFromPlaylist(playlistId, song.id)
                Nav.toast("Quitada de la playlist")
                onDismiss()
            }
        }
    }
}

@Composable
private fun MenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = TextMain, fontSize = 14.sp) },
        leadingIcon = { Icon(icon, null, tint = TextSub, modifier = Modifier.size(18.dp)) },
        onClick = onClick
    )
}

/** Barritas animadas de "sonando ahora". */
@Composable
fun Equalizer() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition()
    Row(Modifier.size(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        listOf(420, 300, 520).forEach { ms ->
            val h by t.animateFloat(
                0.25f, 1f,
                androidx.compose.animation.core.infiniteRepeatable(
                    androidx.compose.animation.core.tween<Float>(ms), androidx.compose.animation.core.RepeatMode.Reverse
                )
            )
            Box(Modifier.weight(1f).fillMaxWidth().fillMaxHeight(h).background(Green))
        }
    }
}

/** Elegir playlist (o crear una nueva) para añadir una canción. */
@Composable
fun AddToPlaylistDialog() {
    val song = Nav.addToPlaylist ?: return
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { Nav.addToPlaylist = null },
        containerColor = Elevated,
        title = { Text("Añadir a playlist", color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                if (creating) {
                    OutlinedTextField(
                        name, { name = it }, singleLine = true, placeholder = { Text("Nombre de la playlist") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                            focusedBorderColor = Green, cursorColor = Green
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    HoverRow(Modifier.fillMaxWidth(), onClick = { creating = true }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Add, null, tint = TextMain)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text("Nueva playlist", color = TextMain, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    LazyColumn {
                        items(LibraryStore.playlists, key = { it.id }) { p ->
                            HoverRow(Modifier.fillMaxWidth(), onClick = {
                                val added = LibraryStore.addToPlaylist(p.id, song)
                                Nav.toast(if (added) "Añadida a " + p.name else "Ya estaba en " + p.name)
                                Nav.addToPlaylist = null
                            }) {
                                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    PlaylistCover(p.songs, Modifier.size(44.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(p.name, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(com.agomm.music.songsLabel(p.songs.size), color = TextSub, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) TextButton(onClick = {
                if (name.isNotBlank()) {
                    val id = LibraryStore.createPlaylist(name.trim())
                    LibraryStore.addToPlaylist(id, song)
                    Nav.toast("Creada «" + name.trim() + "»")
                    Nav.addToPlaylist = null
                }
            }) { Text("Crear", color = Green, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { Nav.addToPlaylist = null }) { Text("Cancelar", color = TextMain) } }
    )
}


private val artistScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

/**
 * Nombres de los artistas, cada uno lleva a su página (como en Spotify): se subraya el que está
 * bajo el ratón. "Duki, Myke Towers" son dos enlaces. [onOpen]: algo más al abrir uno (p. ej. cerrar
 * la pantalla completa).
 */
@Composable
fun ArtistLink(
    artist: String,
    color: Color = TextSub,
    size: androidx.compose.ui.unit.TextUnit = 13.sp,
    onOpen: (() -> Unit)? = null
) {
    val names = remember(artist) { com.agomm.music.splitArtists(artist) }
    val text = androidx.compose.ui.text.buildAnnotatedString {
        names.forEachIndexed { i, name ->
            if (i > 0) append(", ")
            pushLink(
                androidx.compose.ui.text.LinkAnnotation.Clickable(
                    tag = name,
                    styles = androidx.compose.ui.text.TextLinkStyles(
                        hoveredStyle = androidx.compose.ui.text.SpanStyle(color = TextMain, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                    ),
                    linkInteractionListener = { openArtist(name); onOpen?.invoke() }
                )
            )
            append(name)
            pop()
        }
    }
    Text(text, color = color, fontSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand))
}

fun openArtist(name: String) {
    artistScope.launch {
        val a = com.agomm.music.YouTubeMusic.searchArtists(name).firstOrNull()
        if (a != null) Nav.go(Screen.ArtistView(a.channelId, a.name)) else Nav.toast("No se ha encontrado a $name")
    }
}
