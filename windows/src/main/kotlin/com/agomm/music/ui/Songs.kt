package com.agomm.music.ui

import com.agomm.music.tr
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.agomm.music.songsLabel
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed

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
    playlistId: Long? = null,
    picked: Boolean = false,
    picking: Boolean = false,
    onPick: ((reach: Boolean) -> Unit)? = null
) {
    val isCurrent = Player.current?.id == song.id
    var menu by remember { mutableStateOf(false) }
    var lastClick by remember { mutableStateOf(0L) }
    var ctrl by remember { mutableStateOf(false) }
    var shift by remember { mutableStateOf(false) }
    HoverRow(
        modifier = Modifier.fillMaxWidth().onPointerEvent(PointerEventType.Press, androidx.compose.ui.input.pointer.PointerEventPass.Initial) {
            ctrl = it.keyboardModifiers.isCtrlPressed
            shift = it.keyboardModifiers.isShiftPressed
            if (it.buttons.isSecondaryPressed) menu = true
        },
        selected = picked,
        onClick = {
            if (onPick != null && (picking || ctrl || shift)) { onPick(shift); return@HoverRow }
            val now = System.currentTimeMillis()
            if (now - lastClick < 400) onPlay()
            lastClick = now
        }
    ) { hovered ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                if (picking) {
                    PickMark(picked)
                } else if (hovered) {
                    Icon(Ico.PlayArrow, tr("Reproducir"), tint = Color.White, modifier = Modifier.size(20.dp).clickable(onClick = onPlay))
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
                        Icon(Ico.DownloadForOffline, tr("Descargada"), tint = Green, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    ArtistLink(song.artist, of = song.id)
                }
            }
            val liked = LibraryStore.isLiked(song.id)
            if (liked || hovered) {
                LikeButton(liked, 18.dp) { toggleLike(song) }
            } else Spacer(Modifier.width(32.dp))
            Box {
                HoverIcon(Ico.MoreHoriz, tr("Más"), tint = if (hovered) TextSub else Color.Transparent, size = 20.dp) { menu = true }
                SongMenu(song, menu, playlistId, onPick?.let { p -> { p(false) } }) { menu = false }
            }
        }
    }
}

fun toggleLike(song: Song) {
    val now = LibraryStore.toggleLike(song)
    Nav.toast(if (now) tr("Añadida a Tus me gusta") else tr("Quitada de Tus me gusta"))
}

@Composable
fun SongMenu(song: Song, expanded: Boolean, playlistId: Long?, onPick: (() -> Unit)? = null, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismiss, containerColor = Elevated, shape = RoundedCornerShape(6.dp)) {
        MenuItem(Ico.SkipNext, tr("Reproducir a continuación")) { Player.playNext(song); Nav.toast(tr("Sonará a continuación")); onDismiss() }
        MenuItem(Ico.QueueMusic, tr("Añadir a la cola")) { Player.addToQueue(song); Nav.toast(tr("Añadida a la cola")); onDismiss() }
        if (com.agomm.music.Jam.room != null) MenuItem(Ico.Group, tr("Añadir al Jam")) { com.agomm.music.Jam.add(song); Nav.toast(tr("Añadida al Jam")); onDismiss() }
        MenuItem(Ico.Share, tr("Compartir")) { Nav.share = ToShare(song.title, listOf(song), song = song); onDismiss() }
        MenuItem(Ico.PlaylistAdd, tr("Añadir a playlist")) { Nav.addToPlaylist = listOf(song); onDismiss() }
        onPick?.let { MenuItem(Ico.CheckCircle, tr("Elegir varias")) { it(); onDismiss() } }
        val liked = LibraryStore.isLiked(song.id)
        MenuItem(if (liked) Ico.Favorite else Ico.FavoriteBorder, if (liked) tr("Quitar de Tus me gusta") else tr("Guardar en Tus me gusta")) {
            toggleLike(song); onDismiss()
        }
        MenuItem(Ico.Radio, tr("Ir a la radio de la canción")) { Player.startRadio(song); onDismiss() }
        // Un «Ir a …» por cada artista de la canción
        val artists = com.agomm.music.splitArtists(song.artist)
        if (com.agomm.music.Podcasts.isEpisode(song.id)) MenuItem(Ico.Mic, tr("Ir al pódcast")) { openArtist(song.artist, song.id); onDismiss() }
        else if (artists.size <= 1) MenuItem(Ico.Person, tr("Ir al artista")) { openArtist(com.agomm.music.primaryArtist(song.artist)); onDismiss() }
        else artists.forEach { name -> MenuItem(Ico.Person, tr("Ir a {0}", name)) { openArtist(name); onDismiss() } }
        if (com.agomm.music.Downloads.isDownloaded(song.id)) {
            MenuItem(Ico.FolderOpen, tr("Mostrar en la carpeta")) { com.agomm.music.Downloads.reveal(song.id); onDismiss() }
        }
        if (!com.agomm.music.Podcasts.isEpisode(song.id)) {
            MenuItem(Ico.Block, tr("No me interesa esta canción")) { com.agomm.music.Hidden.hide(song); Nav.toast(tr("Vale, no te recomendaremos esta canción")); onDismiss() }
            val main = com.agomm.music.primaryArtist(song.artist)
            MenuItem(Ico.PersonOff, tr("No me interesa {0}", main)) { if (com.agomm.music.Hidden.hideArtist(main)) Nav.toast(tr("Vale, no te recomendaremos a {0}", main)); onDismiss() }
        }
        if (playlistId != null) {
            MenuItem(Ico.RemoveCircleOutline, tr("Quitar de esta playlist")) {
                val undo = LibraryStore.removeFromPlaylist(playlistId, song.id)
                Nav.toast(tr("Quitada de la playlist"), undo)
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
    val clock = rememberTicker(true)
    val color = Green
    androidx.compose.foundation.Canvas(Modifier.size(14.dp)) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * 2) / 3
        listOf(420, 300, 520).forEachIndexed { i, ms ->
            val h = size.height * (0.625f - 0.375f * kotlin.math.cos(clock.value % (ms * 2) / ms.toFloat() * Math.PI.toFloat()))
            drawRect(color, androidx.compose.ui.geometry.Offset(i * (w + gap), size.height - h), androidx.compose.ui.geometry.Size(w, h))
        }
    }
}

/** Elegir playlist (o crear una nueva) para añadir una canción. */
@Composable
fun AddToPlaylistDialog() {
    val songs = Nav.addToPlaylist ?: return
    fun close() { Nav.addToPlaylist = null; Nav.pick.clear() }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { Nav.addToPlaylist = null },
        containerColor = Elevated,
        title = { Text(tr("Añadir a playlist"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                if (creating) {
                    OutlinedTextField(
                        name, { name = it }, singleLine = true, placeholder = { Text(tr("Nombre de la playlist")) },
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
                                Icon(Ico.Add, null, tint = TextMain)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(tr("Nueva playlist"), color = TextMain, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    LazyColumn {
                        items(LibraryStore.playlists, key = { it.id }) { p ->
                            HoverRow(Modifier.fillMaxWidth(), onClick = {
                                val added = LibraryStore.addManyToPlaylist(p.id, songs)
                                Nav.toast(
                                    if (songs.size == 1) (if (added > 0) tr("Añadida a ") else tr("Ya estaba en ")) + p.name
                                    else if (added == 0) tr("Ya estaban todas en «{0}»", p.name) else tr("Añadidas {0} a «{1}»", songsLabel(added), p.name)
                                )
                                close()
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
                    LibraryStore.addManyToPlaylist(id, songs)
                    Nav.toast(tr("Creada «") + name.trim() + "»")
                    close()
                }
            }) { Text(tr("Crear"), color = Green, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { Nav.addToPlaylist = null }) { Text(tr("Cancelar"), color = TextMain) } }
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
    /** La canción de la que son: si es un episodio, el enlace lleva a su pódcast. */
    of: String? = null,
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
                    linkInteractionListener = { openArtist(name, of); onOpen?.invoke() }
                )
            )
            append(name)
            pop()
        }
    }
    Text(text, color = color, fontSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand))
}

/** [of]: la canción que lo pide; la de un episodio lleva a su pódcast. */
fun openArtist(name: String, of: String? = null) {
    com.agomm.music.Podcasts.showOf(of)?.let { p -> Nav.go(if (p.isChannel) Screen.ArtistView(p.id, p.name) else Screen.Show(p)); return }
    artistScope.launch {
        val a = com.agomm.music.YouTubeMusic.artistNamed(name)
        if (a != null) Nav.go(Screen.ArtistView(a.first, a.second))
        else Nav.toast(if (com.agomm.music.YouTubeMusic.resting) tr("YouTube Music no responde ahora. Prueba en un minuto") else tr("No se ha encontrado a {0}", name))
    }
}
