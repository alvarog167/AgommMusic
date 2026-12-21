@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.mussicbrave.ui

import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DragHandle
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.example.mussicbrave.playback.SleepTimer
import com.example.mussicbrave.songsLabel
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.Song
import com.example.mussicbrave.SpotifyImporter
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.EqualizerIcon
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifySheet
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpotifySheet(
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable (dismiss: (then: () -> Unit) -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    val dismiss: (() -> Unit) -> Unit = { then ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SpotifySheet,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF5A5A5A)) }
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            content(dismiss)
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, tint: Color = SpotifyTextSecondary, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, color = Color.White, fontSize = 16.sp)
    }
}

@Composable
private fun SheetSongHeader(song: Song) {
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(song.thumbnailUrl, Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.1f))
}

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
    onAddToQueue: () -> Unit = {},
    onNotInterested: () -> Unit = {},
    onHideArtist: () -> Unit = {},
    onUseAsAlarm: () -> Unit = {},
    onPlayOnPc: (() -> Unit)? = null
) {
    SpotifySheet(onDismiss) { dismiss ->
        SheetSongHeader(song)
        SheetAction(
            if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if (isLiked) "Quitar de Tus me gusta" else "Añadir a Tus me gusta",
            if (isLiked) SpotifyGreen else SpotifyTextSecondary
        ) { dismiss(onToggleLike) }
        SheetAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Añadir a playlist") { dismiss(onAddToPlaylist) }
        SheetAction(Icons.AutoMirrored.Filled.QueueMusic, "Reproducir a continuación") { dismiss(onPlayNext) }
        SheetAction(Icons.AutoMirrored.Filled.PlaylistPlay, "Añadir a la cola") { dismiss(onAddToQueue) }
        SheetAction(Icons.Default.Radio, "Ir a la radio de la canción") { dismiss(onStartRadio) }
        onPlayOnPc?.let { SheetAction(Icons.Default.Computer, "Escuchar en el PC", SpotifyGreen) { dismiss(it) } }
        // Un «Ir a …» por cada artista de la canción
        val artists = com.example.mussicbrave.splitArtists(song.artist)
        if (artists.size <= 1) SheetAction(Icons.Default.Person, "Ir al artista") { dismiss { onGoToArtist(com.example.mussicbrave.primaryArtist(song.artist)) } }
        else artists.forEach { name -> SheetAction(Icons.Default.Person, "Ir a $name") { dismiss { onGoToArtist(name) } } }
        SheetAction(
            if (isDownloaded) com.example.mussicbrave.ui.components.AppIcons.Downloaded else com.example.mussicbrave.ui.components.AppIcons.Download,
            if (isDownloaded) "Quitar descarga" else "Descargar",
            if (isDownloaded) SpotifyGreen else SpotifyTextSecondary
        ) { dismiss(onToggleDownload) }
        SheetAction(Icons.Default.Share, "Compartir") { dismiss(onShare) }
        SheetAction(Icons.Default.Alarm, "Despertarme con esta canción") { dismiss(onUseAsAlarm) }
        if (from is MusicCollection.UserPlaylist && onRemoveFromPlaylist != null) {
            SheetAction(Icons.Default.RemoveCircleOutline, "Quitar de esta playlist") { dismiss(onRemoveFromPlaylist) }
        }
        // Como en Spotify: deja de recomendarte esto en mixes, radios y autoplay
        SheetAction(Icons.Default.Block, "No me interesa esta canción") { dismiss(onNotInterested) }
        SheetAction(Icons.Default.PersonOff, "No me interesa ${com.example.mussicbrave.primaryArtist(song.artist)}") { dismiss(onHideArtist) }
    }
}

@Composable
fun AddToPlaylistSheet(
    song: Song,
    playlists: List<Playlist>,
    covers: Map<Long, List<String>>,
    onDismiss: () -> Unit,
    onSelect: (Playlist) -> Unit,
    onNewPlaylist: () -> Unit
) {
    SpotifySheet(onDismiss) { dismiss ->
        Text(
            "Añadir a playlist",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .bounceClick(0.93f) { dismiss(onNewPlaylist) }
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text("Nueva playlist", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            items(playlists, key = { it.id }) { playlist ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { dismiss { onSelect(playlist) } }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MosaicCover(covers[playlist.id].orEmpty(), Modifier.size(52.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(playlist.name, color = Color.White, fontWeight = FontWeight.Medium)
                        Text("${songsLabel(playlist.songsCount)}", color = SpotifyTextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
        if (playlists.isEmpty()) {
            Text(
                "Aún no tienes playlists. Crea una para añadir \"${song.title}\".",
                color = SpotifyTextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            )
        }
    }
}

@Composable
fun PlaylistOptionsSheet(
    playlist: Playlist,
    covers: List<String>,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit = {},
    onUseAsAlarm: () -> Unit = {},
    onUseInClock: () -> Unit = {},
    onPlayOnPc: (() -> Unit)? = null,
    onAddToOther: (() -> Unit)? = null,
    onAddFromOther: (() -> Unit)? = null
) {
    SpotifySheet(onDismiss) { dismiss ->
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            MosaicCover(covers, Modifier.size(52.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(playlist.name, color = Color.White, fontWeight = FontWeight.Bold)
                Text("${songsLabel(playlist.songsCount)}", color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.1f))
        SheetAction(Icons.Default.PlayArrow, "Reproducir") { dismiss(onPlay) }
        SheetAction(Icons.Default.Shuffle, "Reproducir en aleatorio") { dismiss(onShuffle) }
        onPlayOnPc?.let { SheetAction(Icons.Default.Computer, "Escuchar en el PC", SpotifyGreen) { dismiss(it) } }
        SheetAction(Icons.Default.Share, "Compartir playlist") { dismiss(onShare) }
        onAddFromOther?.let { SheetAction(Icons.Default.Add, "Añadir canciones de otra playlist") { dismiss(it) } }
        onAddToOther?.let { SheetAction(Icons.Default.Add, "Añadir a otra playlist") { dismiss(it) } }
        SheetAction(Icons.Default.Alarm, "Despertarme con esta playlist") { dismiss(onUseAsAlarm) }
        SheetAction(Icons.Default.Alarm, "Usar en el Reloj del móvil (cambia cada día)") { dismiss(onUseInClock) }
        SheetAction(Icons.Default.Edit, "Cambiar nombre") { dismiss(onRename) }
        SheetAction(Icons.Default.Delete, "Eliminar playlist", Color(0xFFE35A5A)) { dismiss(onDelete) }
    }
}

@Composable
fun QueueSheet(controller: PlayerController, onDismiss: () -> Unit) {
    SpotifySheet(onDismiss) { dismiss ->
        Text(
            "Cola",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        val current = controller.currentIndex
        // Copia local de lo que viene para poder arrastrar con fluidez; se resincroniza si la cola
        // cambia por fuera (pasa de canción, el autoplay añade más…), no por nuestros propios movimientos
        var upcomingKeyed by remember { mutableStateOf(controller.queue.drop(current + 1).mapIndexed { i, s -> "q$i-${s.id}" to s }) }
        LaunchedEffect(controller.queue.size, current) {
            upcomingKeyed = controller.queue.drop(current + 1).mapIndexed { i, s -> "q$i-${s.id}" to s }
        }
        val upcoming = upcomingKeyed.map { it.second }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val reorderState = sh.calvin.reorderable.rememberReorderableLazyListState(listState) { from, to ->
            val fromIndex = upcomingKeyed.indexOfFirst { it.first == from.key }
            val toIndex = upcomingKeyed.indexOfFirst { it.first == to.key }
            if (fromIndex >= 0 && toIndex >= 0) {
                upcomingKeyed = upcomingKeyed.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
                controller.moveInQueue(current + 1 + fromIndex, current + 1 + toIndex)
            }
        }
        LazyColumn(Modifier.heightIn(max = 520.dp), state = listState) {
            controller.currentSong?.let { song ->
                item(key = "now") {
                    QueueHeader("Sonando ahora")
                    QueueRow(song, isCurrent = true, isPlaying = controller.isPlaying, onClick = {}, onRemove = null)
                }
            }
            if (upcoming.isNotEmpty()) {
                item(key = "next-title") {
                    QueueHeader("A continuación de: ${controller.source.ifBlank { "tu música" }}")
                }
            }
            itemsIndexed(upcomingKeyed, key = { _, entry -> entry.first }) { offset, entry ->
                val song = entry.second
                val index = current + 1 + offset
                ReorderableItem(reorderState, key = entry.first) { dragging ->
                    QueueRow(
                        song = song,
                        isCurrent = false,
                        isPlaying = false,
                        onClick = { dismiss { controller.jumpTo(index) } },
                        onRemove = { controller.removeFromQueue(index) },
                        recommended = song.id in controller.smartIds,
                        modifier = Modifier.background(if (dragging) Color(0xFF3A3A3A) else Color.Transparent),
                        handle = {
                            Icon(
                                Icons.Default.DragHandle, "Mover",
                                tint = if (dragging) SpotifyGreen else SpotifyTextSecondary,
                                modifier = Modifier
                                    .size(44.dp)
                                    .padding(10.dp)
                                    .draggableHandle()
                            )
                        }
                    )
                }
            }
            if (upcoming.isEmpty()) {
                item(key = "autoplay") {
                    Text(
                        if (controller.autoplay) "Cuando acabe, seguirán sonando canciones parecidas" else "No hay más canciones en la cola",
                        color = SpotifyTextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueHeader(text: String) {
    Text(
        text,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun QueueRow(
    song: Song,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
    recommended: Boolean = false,
    handle: (@Composable () -> Unit)? = null
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(song.thumbnailUrl, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = if (isCurrent) SpotifyGreen else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Añadida por el aleatorio inteligente
                if (recommended) {
                    Icon(Icons.Default.AutoAwesome, "Recomendada", tint = SpotifyGreen, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1)
            }
        }
        if (isCurrent) {
            EqualizerIcon(isPlaying, Modifier.padding(end = 12.dp))
        }
        onRemove?.let {
            IconButton(onClick = it) {
                Icon(Icons.Default.RemoveCircleOutline, "Quitar de la cola", tint = SpotifyTextSecondary)
            }
        }
        handle?.invoke()
    }
}

/** Temporizador de apagado: pausa la música pasado un tiempo o al acabar la canción. */
@Composable
fun SleepTimerSheet(state: SleepTimer.State, onDismiss: () -> Unit) {
    SpotifySheet(onDismiss) { dismiss ->
        Text(
            "Temporizador",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Text(
            when (state) {
                is SleepTimer.State.At -> {
                    val minutes = ((state.endsAtMs - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)
                    "La música se parará en $minutes min"
                }
                SleepTimer.State.EndOfSong -> "La música se parará al acabar la canción"
                SleepTimer.State.Off -> "La música se parará sola pasado el tiempo que elijas"
            },
            color = SpotifyTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(8.dp))
        listOf(5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
            SheetAction(Icons.Default.Bedtime, if (minutes < 60) "$minutes minutos" else "${minutes / 60} h${if (minutes % 60 > 0) " ${minutes % 60} min" else ""}") {
                dismiss { SleepTimer.setMinutes(minutes) }
            }
        }
        SheetAction(Icons.Default.MusicNote, "Al acabar la canción") { dismiss { SleepTimer.setEndOfSong() } }
        if (state !is SleepTimer.State.Off) {
            SheetAction(Icons.Default.Close, "Desactivar temporizador", Color(0xFFE35A5A)) { dismiss { SleepTimer.cancel() } }
        }
    }
}

/** Ajustes de la app: apartados en tarjetas con iconos (como en Spotify) y desplazable. */
@Composable
fun SettingsSheet(
    controller: PlayerController,
    cacheBytes: Long,
    downloadBytes: Long,
    onClearCache: () -> Unit,
    onClearDownloads: () -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenAlarm: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onLinkPc: () -> Unit = {},
    onSyncPc: () -> Unit = {},
    onPcRemote: () -> Unit = {},
    onSpotifyAccount: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Confirmación antes de borrar (título, explicación, acción)
    var confirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var showLicenses by remember { mutableStateOf(false) }
    var showWidgets by remember { mutableStateOf(false) }
    SpotifySheet(onDismiss) { dismiss ->
      confirm?.let { (title, text, action) ->
          androidx.compose.material3.AlertDialog(
              onDismissRequest = { confirm = null },
              containerColor = Color(0xFF282828),
              title = { Text(title, color = Color.White, fontWeight = FontWeight.Bold) },
              text = { Text(text, color = SpotifyTextSecondary) },
              confirmButton = {
                  androidx.compose.material3.TextButton(onClick = { confirm = null; dismiss(action) }) {
                      Text(if (title.startsWith("¿Desvincular")) "Desvincular" else "Borrar", color = Color(0xFFE35A5A), fontWeight = FontWeight.Bold)
                  }
              },
              dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = null }) { Text("Cancelar", color = Color.White) } }
          )
      }
      if (showWidgets) {
          val pin: (Class<*>) -> Unit = { cls ->
              showWidgets = false
              val manager = android.appwidget.AppWidgetManager.getInstance(context)
              val provider = android.content.ComponentName(context, cls)
              if (android.os.Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
                  manager.requestPinAppWidget(provider, null, null)
              } else {
                  android.widget.Toast.makeText(context, "Mantén pulsada la pantalla de inicio → Widgets → AgommMusic", android.widget.Toast.LENGTH_LONG).show()
              }
          }
          androidx.compose.material3.AlertDialog(
              onDismissRequest = { showWidgets = false },
              containerColor = Color(0xFF282828),
              title = { Text("Añadir widget", color = Color.White, fontWeight = FontWeight.Bold) },
              text = {
                  Column {
                      SettingAction(androidx.compose.material.icons.Icons.Default.MusicNote, SpotifyGreen, "Reproductor", "Lo que suena, con portada y controles") {
                          pin(com.example.mussicbrave.playback.PlayerWidget::class.java)
                      }
                      SettingAction(androidx.compose.material.icons.Icons.Default.Alarm, Color(0xFFE8833A), "Próxima alarma", "La hora y qué sonará") {
                          pin(com.example.mussicbrave.playback.AlarmWidget::class.java)
                      }
                      SettingAction(androidx.compose.material.icons.Icons.Default.Favorite, Color(0xFF8E6CF0), "Accesos rápidos", "Me gusta, Descargas y Recientes a un toque") {
                          pin(com.example.mussicbrave.playback.QuickPlayWidget::class.java)
                      }
                  }
              },
              confirmButton = { androidx.compose.material3.TextButton(onClick = { showWidgets = false }) { Text("Cerrar", color = Color.White) } }
          )
      }
      Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
        Text(
            "Ajustes",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )

        SettingsSection("Para ti") {
            SettingAction(androidx.compose.material.icons.Icons.Default.Insights, Color(0xFF8E6CF0), "Tu resumen", "Tus minutos, artistas y canciones más escuchados") { dismiss(onOpenStats) }
            SettingAction(androidx.compose.material.icons.Icons.Default.Alarm, SpotifyGreen, "Alarmas", "Despierta con tu playlist favorita") { dismiss(onOpenAlarm) }
            SettingAction(androidx.compose.material.icons.Icons.Default.Widgets, Color(0xFF4A9BE8), "Añadir widget", "Reproductor, próxima alarma o accesos rápidos") {
                showWidgets = true
            }
        }

        SettingsSection("Apariencia") {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingIcon(androidx.compose.material.icons.Icons.Default.Palette, SpotifyGreen)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Color de la app", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(com.example.mussicbrave.ui.theme.Accent.name, color = SpotifyTextSecondary, fontSize = 13.sp)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                com.example.mussicbrave.ui.theme.Accent.options.forEach { (n, c) ->
                    val sel = com.example.mussicbrave.ui.theme.Accent.name == n
                    Box(
                        Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(c)
                            .border(if (sel) 3.dp else 0.dp, if (sel) Color.White else Color.Transparent, androidx.compose.foundation.shape.CircleShape)
                            .clickable { com.example.mussicbrave.ui.theme.Accent.choose(ctx, n) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (sel) Icon(androidx.compose.material.icons.Icons.Default.Check, n, tint = Color.Black, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        SettingsSection("Reproducción") {
            SettingSwitch(androidx.compose.material.icons.Icons.Default.VisibilityOff, Color(0xFF9E9E9E), "Sesión privada", "No se guarda en el historial ni cambia tus recomendaciones", controller.privateSession) {
                controller.updatePrivateSession(it)
            }
            SettingSwitch(androidx.compose.material.icons.Icons.Default.Autorenew, Color(0xFFE8833A), "Reproducción automática", "Al acabar la cola, sigue con canciones parecidas", controller.autoplay) {
                controller.autoplay = it
            }
            // Fundido entre canciones (el "Crossfade" de Spotify)
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingIcon(androidx.compose.material.icons.Icons.Default.Tune, Color(0xFF1ABC9C))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Fundido entre canciones", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Mezcla el final de una con el principio de la siguiente", color = SpotifyTextSecondary, fontSize = 12.sp)
                    }
                    Text(
                        if (controller.crossfadeSeconds == 0) "No" else "${controller.crossfadeSeconds} s",
                        color = if (controller.crossfadeSeconds == 0) SpotifyTextSecondary else SpotifyGreen,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp
                    )
                }
                ThinSlider(
                    value = controller.crossfadeSeconds.toFloat(),
                    onValueChange = { controller.updateCrossfade(Math.round(it)) },
                    valueRange = 0f..12f,
                    modifier = Modifier.padding(start = 48.dp)
                )
            }
        }

        SettingsSection("Sonido") {
            SettingSwitch(androidx.compose.material.icons.Icons.Default.GraphicEq, Color(0xFFE84A8A), "Igualar volumen", "Todas las canciones suenan a un volumen parecido", controller.levelVolume) {
                controller.updateLevelVolume(it)
            }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingIcon(androidx.compose.material.icons.Icons.Default.HighQuality, Color(0xFFF1C40F))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Calidad de audio", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            when (controller.audioQuality) {
                                0 -> "Baja · ahorra datos (unos 15 MB por hora)"
                                1 -> "Normal · unos 60 MB por hora"
                                else -> "Alta · el mejor sonido (unos 75 MB por hora)"
                            },
                            color = SpotifyTextSecondary, fontSize = 12.sp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.mussicbrave.ui.components.SpotifyChip("Baja", controller.audioQuality == 0, { controller.updateAudioQuality(0) })
                    com.example.mussicbrave.ui.components.SpotifyChip("Normal", controller.audioQuality == 1, { controller.updateAudioQuality(1) })
                    com.example.mussicbrave.ui.components.SpotifyChip("Alta", controller.audioQuality == 2, { controller.updateAudioQuality(2) })
                }
            }
            SettingAction(androidx.compose.material.icons.Icons.Default.Equalizer, Color(0xFF4A9BE8), "Ecualizador", "Graves, agudos y el sonido a tu gusto") { dismiss(onOpenEqualizer) }
        }

        // Spotify: vincular la cuenta e importar cuando quieras (la pantalla del principio sale solo una vez)
        SettingsSection("Spotify") {
            val spotifyLinked = remember { com.example.mussicbrave.SpotifyAccount.isSignedIn(context) }
            SettingAction(
                androidx.compose.material.icons.Icons.Default.MusicNote, SpotifyGreen,
                if (spotifyLinked) "Importar desde Spotify" else "Vincular tu cuenta de Spotify",
                if (spotifyLinked) "Elige qué listas y Me gusta traer de tu cuenta" else "Entra con tu cuenta e importa tus listas y tus Me gusta"
            ) { dismiss(onSpotifyAccount) }
            if (spotifyLinked) SettingAction(androidx.compose.material.icons.Icons.Default.LinkOff, Color(0xFFE35A5A), "Desvincular Spotify", "AgommMusic olvida tu cuenta de Spotify; lo ya importado se queda") {
                confirm = Triple("¿Desvincular Spotify?", "Lo que ya has importado se queda en tu biblioteca.", {
                    com.example.mussicbrave.SpotifyAccount.signOut(context)
                })
            }
        }

        SettingsSection("Ordenador") {
            val pcName = com.example.mussicbrave.PcLink.linkedName
            val linkScope = rememberCoroutineScope()
            var searching by remember { mutableStateOf(false) }
            var notFound by remember { mutableStateOf(false) }
            if (pcName == null) {
                if (com.example.mussicbrave.CloudAccount.email != null) {
                    SettingAction(
                        androidx.compose.material.icons.Icons.Default.Computer, Color(0xFF4A9BE8), "Vincular con el PC",
                        if (searching) "Buscando tu PC…" else if (notFound) "No encuentro tu PC: ábrelo con la misma cuenta y vuelve a tocar aquí" else "Se vincula solo: abre AgommMusic en el PC con tu misma cuenta · toca para buscarlo ya"
                    ) {
                        if (!searching) linkScope.launch {
                            searching = true
                            com.example.mussicbrave.PcLink.linkWithAccount(context, force = true)
                            notFound = com.example.mussicbrave.PcLink.linkedName == null
                            searching = false
                        }
                    }
                } else SettingAction(
                    androidx.compose.material.icons.Icons.Default.Computer, Color(0xFF4A9BE8), "Vincular con el PC",
                    "Entra con tu cuenta y se vincula solo con tu PC"
                ) { }
            } else {
                val last = com.example.mussicbrave.PcLink.lastSync
                SettingAction(
                    androidx.compose.material.icons.Icons.Default.Computer, SpotifyGreen, "Vinculado con " + pcName,
                    (if (com.example.mussicbrave.PcLink.online) (when {
                        com.example.mussicbrave.PcLink.viaRelay -> "🌍 Conectado por internet (buzón cifrado) · "
                        else -> "🟢 Conectado en casa · "
                    }) else "") +
                    (if (last == 0L) "Aún sin sincronizar" else "Última vez: " + java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale("es", "ES")).format(java.util.Date(last))) +
                        " · toca para sincronizar ya"
                ) { onSyncPc() }
                SettingAction(androidx.compose.material.icons.Icons.Default.SettingsRemote, SpotifyGreen, "Mando del PC", "Mira qué suena en el PC y contrólalo desde aquí") { dismiss(onPcRemote) }
                SettingAction(androidx.compose.material.icons.Icons.Default.LinkOff, Color(0xFFE35A5A), "Desvincular el PC", "El PC deja de recibir tus cambios") {
                    confirm = Triple("¿Desvincular " + pcName + "?", "Tu biblioteca no se toca. No se volverá a vincular solo hasta que pulses «Vincular con el PC».", {
                        com.example.mussicbrave.PcLink.unlink(context, manual = true)
                    })
                }
            }
        }

        val lastBackup = remember { com.example.mussicbrave.Backup.lastAutoBackup(context) }
        if (com.example.mussicbrave.CloudAccount.available) SettingsSection("Cuenta") {
            SettingAction(
                androidx.compose.material.icons.Icons.Default.AccountCircle, SpotifyGreen, "Tu cuenta",
                (com.example.mussicbrave.CloudAccount.email ?: "") + " · sincronizar ahora, copia y sesión"
            ) { dismiss { com.example.mussicbrave.CloudAccount.showSheet = true } }
        }
        SettingsSection("Copia de seguridad") {
            SettingAction(
                androidx.compose.material.icons.Icons.Default.Backup, SpotifyGreen, "Copia automática semanal",
                (if (lastBackup == 0L) "Aún no hay copia · toca para hacerla ya"
                else "Última: " + java.text.SimpleDateFormat("d MMM", java.util.Locale("es", "ES")).format(java.util.Date(lastBackup)) + " · en Descargas/AgommMusic · toca para actualizarla")
            ) { dismiss(onExportBackup) }
            SettingAction(androidx.compose.material.icons.Icons.Default.Restore, Color(0xFF4A9BE8), "Restaurar copia", "Recupera tu biblioteca desde un archivo de copia") { dismiss(onRestoreBackup) }
        }

        SettingsSection("Almacenamiento") {
            var wifiOnly by remember { mutableStateOf(com.example.mussicbrave.playback.OfflineDownloads.wifiOnly) }
            SettingSwitch(androidx.compose.material.icons.Icons.Default.Wifi, Color(0xFF4A9BE8), "Descargar solo con Wi-Fi", "Con datos móviles, las descargas esperan a que haya Wi-Fi", wifiOnly) {
                wifiOnly = it
                com.example.mussicbrave.playback.OfflineDownloads.wifiOnly = it
            }
            SettingAction(androidx.compose.material.icons.Icons.Default.FolderOpen, Color(0xFFE8A93A), "Abrir la carpeta de descargas", "Cada descarga es un archivo en Música/AgommMusic con su nombre") {
                if (!com.example.mussicbrave.playback.DownloadFiles.openFolder(context))
                    android.widget.Toast.makeText(context, "Están en Música/AgommMusic", android.widget.Toast.LENGTH_LONG).show()
            }
            // Tamaño máximo de la caché de lo escuchado
            var cacheMax by remember { mutableStateOf(com.example.mussicbrave.playback.AudioCache.maxBytes(context)) }
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingIcon(androidx.compose.material.icons.Icons.Default.Storage, Color(0xFF8E6CF0))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Tamaño máximo de la caché", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Al llegar al tope se borra lo que hace más que no escuchas", color = SpotifyTextSecondary, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.example.mussicbrave.playback.AudioCache.SIZE_OPTIONS.forEach { bytes ->
                        com.example.mussicbrave.ui.components.SpotifyChip(
                            if (bytes >= 1024L * 1024 * 1024) "1 GB" else (bytes / (1024 * 1024)).toString() + " MB",
                            cacheMax == bytes,
                            { cacheMax = bytes; com.example.mussicbrave.playback.AudioCache.setMaxBytes(context, bytes) }
                        )
                    }
                }
            }
            SettingAction(androidx.compose.material.icons.Icons.Default.DeleteSweep, Color(0xFF9E9E9E), "Borrar música en caché", "Ocupa ${formatBytes(cacheBytes)} · lo escuchado vuelve a sonar sin datos") { dismiss(onClearCache) }
            SettingAction(androidx.compose.material.icons.Icons.Default.DownloadForOffline, Color(0xFF9E9E9E), "Borrar descargas", "Ocupan ${formatBytes(downloadBytes)} · canciones sin conexión") {
                confirm = Triple("¿Borrar todas las descargas?", "Las canciones descargadas dejarán de estar disponibles sin conexión. Tus playlists no se tocan.", onClearDownloads)
            }
            SettingAction(androidx.compose.material.icons.Icons.Default.History, Color(0xFFE35A5A), "Borrar historial de escucha", "Se usa para «Recientes» y para tus recomendaciones") {
                confirm = Triple("¿Borrar el historial?", "Se vaciará «Escuchado recientemente». Tus playlists y me gusta no se tocan.", onClearHistory)
            }
        }

        SettingsSection("Acerca de") {
            val up = com.example.mussicbrave.Updater
            SettingAction(
                androidx.compose.material.icons.Icons.Default.SystemUpdate, SpotifyGreen,
                up.ready?.let { "Actualizar a la versión $it" } ?: "Buscar actualizaciones",
                if (up.ready != null) "Toca para instalarla" else up.status.ifBlank { "Versión " + com.example.mussicbrave.BuildConfig.VERSION_NAME + " · se descargan solas" }
            ) {
                if (up.ready == null) up.check(context)
                else if (up.needsPermission(context)) up.askPermission(context)
                else up.install(context, quiet = false)
            }
            SettingAction(androidx.compose.material.icons.Icons.Default.AutoAwesome, SpotifyGreen, "Novedades", "Lo nuevo de esta versión") {
                com.example.mussicbrave.ui.WhatsNew.reopen = true
                onDismiss()
            }
            SettingAction(androidx.compose.material.icons.Icons.Default.Policy, Color(0xFF9E9E9E), "Privacidad", "Qué datos se guardan y tus derechos") { Legal.open(context, Legal.PRIVACY) }
            SettingAction(androidx.compose.material.icons.Icons.Default.Gavel, Color(0xFF9E9E9E), "Condiciones de uso y aviso legal", "Las normas de la app") { Legal.open(context, Legal.TERMS) }
            SettingAction(androidx.compose.material.icons.Icons.Default.Code, Color(0xFF9E9E9E), "Licencias", "Código abierto (GPLv3) y librerías que usa") { showLicenses = true }
        }
        if (showLicenses) LicensesDialog { showLicenses = false }

        Text(
            "AgommMusic · software libre (GPLv3) · no está afiliada a YouTube, Google ni Spotify",
            color = SpotifyTextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
        )
      }
    }
}

/** Título de apartado + tarjeta redondeada con sus opciones. */
@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Text(
        title, color = SpotifyTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)
    )
    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(vertical = 4.dp)
    ) { content() }
}

@Composable
private fun SettingIcon(icon: ImageVector, tint: Color) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) }
}

/** Barra fina estilo Spotify (verde con bolita blanca), con saltos de 1 en 1 si el rango es pequeño. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThinSlider(value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier) {
    val colors = androidx.compose.material3.SliderDefaults.colors(
        thumbColor = Color.White, activeTrackColor = SpotifyGreen, inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent
    )
    androidx.compose.material3.Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        colors = colors,
        modifier = modifier,
        thumb = { Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White)) },
        track = { state ->
            androidx.compose.material3.SliderDefaults.Track(
                sliderState = state, colors = colors, drawStopIndicator = null, drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp, modifier = Modifier.height(5.dp)
            )
        }
    )
}

@Composable
private fun SettingSwitch(icon: ImageVector, tint: Color, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIcon(icon, tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = SpotifyTextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SpotifyGreen,
                uncheckedThumbColor = SpotifyTextSecondary,
                uncheckedTrackColor = Color(0xFF3A3A3A)
            )
        )
    }
}

@Composable
private fun SettingAction(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingIcon(icon, tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = SpotifyTextSecondary, fontSize = 12.sp)
        }
        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SpotifyTextSecondary)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "${bytes / (1024 * 1024)} MB"
    else -> "${bytes / 1024} KB"
}

/** Pantalla completa para nombrar una playlist, igual que en Spotify. */
@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    title: String = "Ponle nombre a tu playlist",
    initialName: String = "Mi playlist",
    confirmLabel: String = "Crear"
) {
    var name by remember { mutableStateOf(initialName) }
    val focus = remember { FocusRequester() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, spring(dampingRatio = 0.8f))
        focus.requestFocus()
    }
    val submit = { if (name.isNotBlank()) onCreate(name.trim()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF5A5A5A), Color(0xFF121212))))
                .graphicsLayer {
                    alpha = appear.value
                    val s = 0.92f + 0.08f * appear.value
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                Column {
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(SpotifyGreen),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.6f))
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier
                            .bounceClick(0.93f, onDismiss)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(horizontal = 26.dp, vertical = 12.dp)
                    ) {
                        Text("Cancelar", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        Modifier
                            .bounceClick(0.93f) { submit() }
                            .clip(RoundedCornerShape(50))
                            .background(SpotifyGreen)
                            .padding(horizontal = 32.dp, vertical = 12.dp)
                    ) {
                        Text(confirmLabel, color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun CreateMenuSheet(onDismiss: () -> Unit, onCreatePlaylist: () -> Unit, onImport: () -> Unit) {
    SpotifySheet(onDismiss) { dismiss ->
        CreateMenuItem(
            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
            title = "Playlist",
            subtitle = "Crea una playlist con canciones",
            onClick = { dismiss(onCreatePlaylist) }
        )
        CreateMenuItem(
            icon = Icons.Default.Link,
            title = "Importar playlist",
            subtitle = "Desde un enlace de YouTube o Spotify",
            onClick = { dismiss(onImport) }
        )
    }
}

@Composable
private fun CreateMenuItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(subtitle, color = SpotifyTextSecondary, fontSize = 13.sp)
        }
    }
}

/** Pantalla para pegar el enlace de una playlist de YouTube e importarla. */
@Composable
fun ImportPlaylistDialog(state: ImportState, onDismiss: () -> Unit, onImport: () -> Unit, onSpotifyAccount: () -> Unit = {}) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // Archivo CSV de Exportify: se lee y se importa directamente
    val pickCsv = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull()
        if (text.isNullOrBlank()) { state.error = "No se ha podido leer el archivo"; return@rememberLauncherForActivityResult }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
        state.csv = text
        state.csvName = name
        state.link = name.ifBlank { "Archivo de Exportify" }
        state.error = null
        onImport()
    }
    val focus = remember { FocusRequester() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Si en el portapapeles hay un enlace de playlist, lo pegamos directamente
        if (state.link.isBlank()) {
            val clip = clipboard.getText()?.text.orEmpty()
            if (YouTubeRepository.extractPlaylistId(clip) != null || SpotifyImporter.isSpotifyLink(clip)) {
                state.link = clip.replace(Regex("\\s+"), " ").trim()
            }
        }
        appear.animateTo(1f, spring(dampingRatio = 0.8f))
        if (state.link.isBlank()) focus.requestFocus()
    }

    // Fondo rojo para YouTube y verde para Spotify, con transición suave
    val topColor by animateColorAsState(
        if (SpotifyImporter.isSpotifyLink(state.link)) Color(0xFF0E5C2F) else Color(0xFF7A1A1A),
        tween(500),
        label = "importBg"
    )

    Dialog(
        onDismissRequest = { if (!state.isLoading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(topColor, Color(0xFF121212))))
                .graphicsLayer {
                    alpha = appear.value
                    val s = 0.92f + 0.08f * appear.value
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // Logos de YouTube y Spotify: se resalta el del enlace pegado
                val isSpotify = SpotifyImporter.isSpotifyLink(state.link)
                val isYouTube = !isSpotify && YouTubeRepository.extractPlaylistId(state.link) != null
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SourceBadge(Color(0xFFFF0033), Icons.Default.PlayArrow, highlighted = isYouTube, dimmed = isSpotify)
                    SourceBadge(SpotifyGreen, Icons.Default.GraphicEq, highlighted = isSpotify, dimmed = isYouTube)
                }
                Text(
                    "Importar playlist",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Pega el enlace de una playlist pública de YouTube o de Spotify (Compartir → Copiar enlace). " +
                        "También puedes compartirla directamente con AgommMusic.",
                    color = SpotifyTextSecondary,
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp
                )

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Link, null, tint = Color.Black)
                    Spacer(Modifier.width(10.dp))
                    BasicTextField(
                        value = state.link,
                        onValueChange = {
                            state.csv = null
                            state.link = it.replace(Regex("[\\r\\n]+"), " ")
                            state.error = null
                        },
                        enabled = !state.isLoading,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.Black, fontSize = 15.sp),
                        cursorBrush = SolidColor(Color.Black),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onImport() }),
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 14.dp)
                            .focusRequester(focus),
                        decorationBox = { inner ->
                            Box {
                                if (state.link.isEmpty()) {
                                    Text("Enlace de YouTube o Spotify", color = Color(0xFF777777), fontSize = 15.sp)
                                }
                                inner()
                            }
                        }
                    )
                    Text(
                        "Pegar",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable(enabled = !state.isLoading) {
                                clipboard.getText()?.text?.let {
                                    state.csv = null
                                    state.link = it.replace(Regex("\\s+"), " ").trim()
                                    state.error = null
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    )
                }

                // Desde la cuenta de Spotify: Me gusta y listas privadas, eligiendo cuáles
                AnimatedVisibility(!state.isLoading) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(SpotifyGreen)
                            .clickable(onClick = onSpotifyAccount)
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.GraphicEq, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Importar desde mi cuenta de Spotify", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }

                // Archivo de Exportify: sin límite y sin depender del enlace
                AnimatedVisibility(!state.isLoading) {
                    Text(
                        "¿Tienes el archivo de Exportify (.csv)? Impórtalo aquí",
                        color = SpotifyGreen,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { pickCsv.launch(arrayOf("text/*", "application/csv", "application/octet-stream")) }.padding(8.dp)
                    )
                }

                // Playlists de Spotify de más de 100: cómo traerlas enteras
                AnimatedVisibility(isSpotify && !state.isLoading) {
                    Text(
                        SpotifyImporter.FULL_IMPORT_HINT,
                        color = Color.White.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp
                    )
                }

                AnimatedContent(
                    // Solo animamos el cambio de estado (cargando / error), no cada número del contador
                    targetState = state.isLoading to state.error,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "importStatus"
                ) { (loading, error) ->
                    val progress = state.progress
                    when {
                        loading -> Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Barra de progreso que avanza suave (sin saltos de número en número)
                            val fraction = if (state.total > 0) progress.toFloat() / state.total else 0f
                            val animated by animateFloatAsState(fraction, tween(400), label = "importProgress")
                            if (state.total > 0) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { animated },
                                    color = SpotifyGreen,
                                    trackColor = Color.White.copy(alpha = 0.15f),
                                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                                    gapSize = 0.dp,
                                    drawStopIndicator = {},
                                    modifier = Modifier.fillMaxWidth().height(8.dp)
                                )
                            } else {
                                androidx.compose.material3.LinearProgressIndicator(
                                    color = SpotifyGreen,
                                    trackColor = Color.White.copy(alpha = 0.15f),
                                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                                    modifier = Modifier.fillMaxWidth().height(8.dp)
                                )
                            }
                            Text(
                                if (state.total > 0) "Importando tu playlist… ${(animated * 100).toInt()} %" else "Leyendo la playlist…",
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 13.sp
                            )
                        }
                        error != null -> Text(error, color = Color(0xFFFF7A7A), textAlign = TextAlign.Center)
                        else -> Spacer(Modifier.height(22.dp))
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier
                            .bounceClick(0.93f) { if (!state.isLoading) onDismiss() }
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(horizontal = 26.dp, vertical = 12.dp)
                    ) {
                        Text("Cancelar", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        Modifier
                            .bounceClick(0.93f) { if (!state.isLoading) onImport() }
                            .clip(RoundedCornerShape(50))
                            .background(if (state.isLoading) SpotifyGreen.copy(alpha = 0.5f) else SpotifyGreen)
                            .padding(horizontal = 32.dp, vertical = 12.dp)
                    ) {
                        Text("Importar", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceBadge(color: Color, icon: ImageVector, highlighted: Boolean, dimmed: Boolean) {
    val scale by animateFloatAsState(if (highlighted) 1.15f else 1f, spring(dampingRatio = 0.5f), label = "badgeScale")
    val alpha by animateFloatAsState(if (dimmed) 0.35f else 1f, label = "badgeAlpha")
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .size(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = if (color == SpotifyGreen) Color.Black else Color.White, modifier = Modifier.size(38.dp))
    }
}

/** Guardar varias canciones de golpe: crear una playlist nueva con ellas o añadirlas a una existente. */
@Composable
fun SaveSongsSheet(
    title: String,
    songs: List<Song>,
    playlists: List<Playlist>,
    covers: Map<Long, List<String>>,
    onDismiss: () -> Unit,
    onCreateNew: () -> Unit,
    onAddTo: (Playlist) -> Unit
) {
    SpotifySheet(onDismiss) { dismiss ->
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            MosaicCover(songs.map { it.thumbnailUrl }.distinct().take(4), Modifier.size(52.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(songsLabel(songs.size), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.1f))
        SheetAction(Icons.Default.Add, "Crear playlist con estas canciones", SpotifyGreen) { dismiss(onCreateNew) }
        if (playlists.isNotEmpty()) {
            Text(
                "Añadir a una playlist",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp)
            )
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                items(playlists, key = { it.id }) { playlist ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { dismiss { onAddTo(playlist) } }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MosaicCover(covers[playlist.id].orEmpty(), Modifier.size(48.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(songsLabel(playlist.songsCount), color = SpotifyTextSecondary, fontSize = 13.sp)
                        }
                        Icon(Icons.Default.Add, null, tint = SpotifyTextSecondary)
                    }
                }
            }
        }
    }
}

/** Elegir una de tus playlists (p. ej. para meter todas sus canciones en otra). */
@Composable
fun PickPlaylistSheet(
    title: String,
    playlists: List<Playlist>,
    covers: Map<Long, List<String>>,
    onDismiss: () -> Unit,
    onPick: (Playlist) -> Unit
) {
    SpotifySheet(onDismiss) { dismiss ->
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        if (playlists.isEmpty()) Text("No tienes otras playlists", color = SpotifyTextSecondary, modifier = Modifier.padding(20.dp))
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(playlists, key = { it.id }) { playlist ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { dismiss { onPick(playlist) } }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MosaicCover(covers[playlist.id].orEmpty(), Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(songsLabel(playlist.songsCount), color = SpotifyTextSecondary, fontSize = 13.sp)
                    }
                    Icon(Icons.Default.Add, null, tint = SpotifyTextSecondary)
                }
            }
        }
    }
}
