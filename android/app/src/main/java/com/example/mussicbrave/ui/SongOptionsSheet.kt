package com.example.mussicbrave.ui

import com.example.mussicbrave.playback.best
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Song
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.splitArtists
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.AppIcons
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Un botón grande: lo que pone, el nombre entero para el lector de pantalla y lo que hace. */
internal class Big(val icon: ImageVector, val text: String, val name: String, val tint: Color = Color.White, val onClick: () -> Unit)

/** Las opciones de una canción: lo de siempre en cuatro botones, lo demás en filas y lo que casi no se usa en «Más opciones». */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(
    song: Song,
    from: MusicCollection?,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onGoToArtist: (artistName: String) -> Unit,
    onStartRadio: () -> Unit,
    onShare: () -> Unit,
    isDownloaded: Boolean,
    onToggleDownload: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?,
    /** Su portada, para la playlist que se está viendo. */
    onUseCover: (() -> Unit)? = null,
    onAddToQueue: () -> Unit,
    onNotInterested: () -> Unit,
    onHideArtist: (artistName: String) -> Unit,
    onUseAsAlarm: () -> Unit,
    onShareFrom: (Long) -> Unit = {},
    /** null: en este móvil no se puede. */
    onTone: (() -> Unit)? = null,
    onPlayOnPc: (() -> Unit)? = null,
    onPickSeveral: (() -> Unit)? = null,
    /** Mandarla a un amigo (null si aún no tienes). */
    onSend: (() -> Unit)? = null,
    onStory: (() -> Unit)? = null,
    onVersions: (() -> Unit)? = null,
    onAlbum: (() -> Unit)? = null,
    onCredits: (() -> Unit)? = null,
    /** De un episodio: de qué va. */
    onAbout: (() -> Unit)? = null,
    /** La que suena: por dónde va, para guardar ese momento, y practicarla. */
    nowAt: Long? = null,
    onKeepMoment: (Long) -> Unit = {},
    onPlayMoment: (com.example.mussicbrave.Moments.Moment) -> Unit = {},
    onPractice: (() -> Unit)? = null,
    onRest: () -> Unit = {},
    onUncut: () -> Unit = {},
    onWhole: () -> Unit = {}
) {
    SpotifySheet(onDismiss) { dismiss ->
        var more by remember { mutableStateOf(false) }
        var whichArtist by remember { mutableStateOf(false) }
        var whichHidden by remember { mutableStateOf(false) }
        var whichMoment by remember { mutableStateOf(false) }
        val at = remember { nowAt } // el momento es el de abrir el menú
        val moments = com.example.mussicbrave.Moments.of(song.id)
        val scroll = rememberScrollState()
        // Lo que se despliega abajo se tiene que ver sin buscarlo
        LaunchedEffect(more, whichHidden) { if (more) kotlinx.coroutines.withTimeoutOrNull(700) { snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) } } }
        val artists = splitArtists(song.artist).ifEmpty { listOf(primaryArtist(song.artist)) }

        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.thumbnailUrl, Modifier.size(54.dp), RoundedCornerShape(8.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    com.example.mussicbrave.Notes.of(song.id)?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)) }
                }
                IconButton(onClick = onToggleLike) {
                    Icon(if (isLiked) Ico.Favorite else Ico.FavoriteBorder, if (isLiked) tr("Quitar de Tus me gusta") else tr("Añadir a Tus me gusta"), tint = if (isLiked) SpotifyGreen else Color.White, modifier = Modifier.size(27.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            BigButtons(listOf(
                Big(Ico.PlaylistPlay, tr("Siguiente"), tr("Reproducir a continuación")) { dismiss(onPlayNext) },
                Big(Ico.QueueMusic, tr("Cola"), tr("Añadir a la cola")) { dismiss(onAddToQueue) },
                Big(Ico.PlaylistAdd, "Playlist", tr("Añadir a playlist")) { dismiss(onAddToPlaylist) },
                if (isDownloaded) tr("Quitar descarga").let { Big(AppIcons.Downloaded, it, it, SpotifyGreen) { dismiss(onToggleDownload) } }
                else tr("Descargar").let { Big(AppIcons.Download, it, it) { dismiss(onToggleDownload) } }
            ))
            Spacer(Modifier.height(12.dp))
            Card {
                if (onRemoveFromPlaylist != null && from is MusicCollection.UserPlaylist) Line(Ico.RemoveCircleOutline, tr("Quitar de esta playlist")) { dismiss(onRemoveFromPlaylist) }
                if (onUseCover != null) Line(Ico.Image, tr("Usar como portada de la playlist")) { dismiss(onUseCover) }
                if (com.example.mussicbrave.Jam.room != null) Line(Ico.Group, tr("Añadir al Jam"), SpotifyGreen) { dismiss { com.example.mussicbrave.Jam.add(song) } }
                if (artists.size == 1) Line(Ico.Person, tr("Ir al artista")) { dismiss { onGoToArtist(artists[0]) } }
                else {
                    Line(Ico.Person, tr("Ir al artista"), open = whichArtist) { whichArtist = !whichArtist }
                    AnimatedVisibility(whichArtist) { Column { artists.forEach { name -> Sub(name) { dismiss { onGoToArtist(name) } } } } }
                }
                onAlbum?.let { Line(Ico.Album, tr("Ir al disco")) { dismiss(it) } }
                Line(Ico.Radio, tr("Radio de la canción")) { dismiss(onStartRadio) }
                onVersions?.let { Line(Ico.LibraryMusic, tr("Otras versiones")) { dismiss(it) } }
                onPlayOnPc?.let { Line(Ico.SendToPc, tr("Escuchar en el PC"), SpotifyGreen) { dismiss(it) } }
                onSend?.let { Line(Ico.GroupAdd, tr("Mandar a un amigo")) { dismiss(it) } }
                Line(Ico.Share, tr("Compartir")) { dismiss(onShare) }
                at?.let { Line(Ico.Bookmark, tr("Guardar este momento · {0}", com.example.mussicbrave.formatTime(it / 1000f))) { dismiss { onKeepMoment(it) } } }
                if (moments.isNotEmpty()) {
                    Line(Ico.Bookmark, tr("Tus momentos en esta canción"), SpotifyGreen, open = whichMoment) { whichMoment = !whichMoment }
                    AnimatedVisibility(whichMoment) { Column { moments.forEach { m -> Sub(com.example.mussicbrave.formatTime(m.ms / 1000f)) { dismiss { onPlayMoment(m) } } } } }
                }
                onPractice?.let { Line(Ico.Speed, tr("Practicar: velocidad, repetir y recortar")) { dismiss(it) } }
                if (com.example.mussicbrave.playback.PlaybackService.live?.currentMediaItem?.let { it.mediaId == song.id && it.best } == true) Line(Ico.Chorus, tr("Que suenen enteras, no solo los estribillos")) { dismiss(onWhole) }
                if (com.example.mussicbrave.Cuts.of(song.id) != null) Line(Ico.Cut, tr("Quitar el recorte")) { dismiss(onUncut) }
                onStory?.let { Line(Ico.Insights, tr("Tu historia y tu nota")) { dismiss(it) } }
                onAbout?.let { Line(Ico.List, tr("De qué va")) { dismiss(it) } }
                onCredits?.let { Line(Ico.Edit, tr("Quién la hizo")) { dismiss(it) } }
            }
            Spacer(Modifier.height(10.dp))
            Card {
                Line(Ico.MoreHoriz, tr("Más opciones"), open = more) { more = !more }
                AnimatedVisibility(more) {
                    Column {
                        onPickSeveral?.let { Line(Ico.CheckCircle, tr("Elegir varias")) { dismiss(it) } }
                        at?.takeIf { it >= 5_000 && !com.example.mussicbrave.SoundCloud.isOne(song.id) }?.let { ms -> Line(Ico.Link, tr("Compartir desde {0}", com.example.mussicbrave.formatTime(ms / 1000f))) { dismiss { onShareFrom(ms) } } }
                        Line(Ico.Alarm, tr("Despertarme con esta canción")) { dismiss(onUseAsAlarm) }
                        onTone?.let { Line(Ico.PhoneAndroid, tr("Su estribillo, de tono de llamada")) { dismiss(it) } }
                        Line(Ico.Block, tr("No me interesa…"), open = whichHidden) { whichHidden = !whichHidden }
                        AnimatedVisibility(whichHidden) {
                            Column {
                                Sub(tr("Esta canción")) { dismiss(onNotInterested) }
                                if (!com.example.mussicbrave.Podcasts.isEpisode(song.id)) Sub(tr("Esta canción, durante un mes")) { dismiss(onRest) }
                                artists.forEach { name -> Sub(name) { dismiss { onHideArtist(name) } } }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun BigButtons(all: List<Big>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    // Con la letra grande del sistema, la palabra más larga tiene que caber entera: si no, se encoge un poco
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { ((maxWidth - 24.dp) / all.size - 10.dp).toPx() }
    val words = all.flatMap { it.text.split(' ') }
    val base = androidx.compose.material3.LocalTextStyle.current
    // Se mide cada tamaño: Android agranda más las letras pequeñas que las grandes y con una regla de tres no salía
    val size = (26 downTo 16).firstOrNull { half -> words.all { measurer.measure(it, base.copy(fontSize = (half / 2f).sp)).size.width <= room } }.let { ((it ?: 16) / 2f).sp }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        all.forEach { b ->
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(com.example.mussicbrave.ui.theme.SheetCard).clickable(onClick = b.onClick)
                    .clearAndSetSemantics { contentDescription = b.name; role = Role.Button; onClick { b.onClick(); true } }
                    .padding(horizontal = 5.dp, vertical = 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Icon(b.icon, null, tint = b.tint, modifier = Modifier.size(24.dp))
                Spacer(Modifier.height(7.dp))
                Text(b.text, color = Color.White, fontSize = size, lineHeight = size * 1.2f, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(com.example.mussicbrave.ui.theme.SheetCard), content = content)

/** [open]: si despliega algo debajo, si está abierto. */
@Composable
internal fun Line(icon: ImageVector, text: String, tint: Color = SpotifyTextSecondary, open: Boolean? = null, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, color = Color.White, fontSize = 15.5.sp, modifier = Modifier.weight(1f))
        if (open != null) {
            val turn by animateFloatAsState(if (open) 180f else 0f, label = "flecha")
            Icon(Ico.ExpandMore, if (open) tr("Cerrar") else tr("Abrir"), tint = SpotifyTextSecondary, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = turn })
        }
    }

@Composable
internal fun Sub(text: String, onClick: () -> Unit) =
    Text(text, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(start = 54.dp, end = 16.dp, top = 12.dp, bottom = 12.dp))
