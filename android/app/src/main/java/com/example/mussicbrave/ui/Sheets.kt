@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.mussicbrave.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.SheetValue
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.runtime.collectAsState
import com.example.mussicbrave.Until
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.material3.IconButton
import com.example.mussicbrave.playback.SleepTimer
import com.example.mussicbrave.songsLabel
import androidx.compose.material3.BottomSheetDefaults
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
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
    /** Con muchas opciones seguidas: en pantallas bajas, apaisadas o con letra grande no caben todas. */
    scrolls: Boolean = false,
    /** Con su propio fondo, que llega hasta arriba del todo. También pone él la rayita para cerrarla ([SheetHandle]). */
    bare: Boolean = false,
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
        contentWindowInsets = { if (bare) androidx.compose.foundation.layout.WindowInsets(0) else BottomSheetDefaults.windowInsets },
        dragHandle = if (bare) null else { { BottomSheetDefaults.DragHandle(color = Color(0xFF5A5A5A)) } }
    ) {
        // Con color hasta arriba, la hora y la batería en blanco, como en el resto de la app
        val view = androidx.compose.ui.platform.LocalView.current
        if (bare) LaunchedEffect(view) { (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = false } }
        Box {
            if (bare) Column { content(dismiss) } else Column((if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier).navigationBarsPadding().padding(bottom = 12.dp)) {
                content(dismiss)
            }
            // Los avisos que salen con la hoja puesta: los de la app quedarían detrás
            ToastState.now?.let { toast ->
                val before = remember { toast.id }
                val here = toast.message != null && toast.id != before && sheetState.targetValue != SheetValue.Hidden
                DisposableEffect(here) { if (here) toast.inSheet++; onDispose { if (here) toast.inSheet-- } }
                androidx.compose.animation.AnimatedVisibility(
                    here, enter = fadeIn(), exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp)
                ) { ToastCard(toast) }
            }
        }
    }
}

/** Un aviso, con su botón si lo lleva. */
@Composable
internal fun ToastCard(toast: ToastState) {
    Row(
        Modifier
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .shadow(8.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            toast.message.orEmpty(), color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 16.dp, vertical = 12.dp)
        )
        toast.undo?.let { undo ->
            Text(
                toast.undoLabel, color = Color(0xFF6A3BA8), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1,
                modifier = Modifier.clickable { undo(); toast.dismiss() }.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SheetHandle(modifier: Modifier = Modifier) = BottomSheetDefaults.DragHandle(modifier, color = Color.White.copy(alpha = 0.5f))

@Composable
internal fun SheetAction(icon: ImageVector, label: String, tint: Color = SpotifyTextSecondary, onClick: () -> Unit) {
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
fun AddToPlaylistSheet(
    song: Song,
    playlists: List<Playlist>,
    covers: Map<Long, List<String>>,
    onDismiss: () -> Unit,
    onSelect: (Playlist) -> Unit,
    onNewPlaylist: () -> Unit,
    /** En las que ya está: se marcan. */
    inside: Set<Long> = emptySet(),
    /** El círculo de cada una: la mete o la saca sin cerrar, para ponerla en varias de una vez. */
    onMark: (Playlist, Boolean) -> Unit = { _, _ -> }
) {
    SpotifySheet(onDismiss) { dismiss ->
        Text(
            tr("Añadir a playlist"),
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
                Text(tr("Nueva playlist"), color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        ListFinder(playlists.size, text) { text = it }
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            items(playlists.filter { com.example.mussicbrave.SongList.matches(text, it.name) }, key = { it.id }) { playlist ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { dismiss { onSelect(playlist) } }
                        .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MosaicCover(covers[playlist.id].orEmpty(), Modifier.size(52.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, color = Color.White, fontWeight = FontWeight.Medium)
                        Text("${songsLabel(playlist.songsCount)}", color = SpotifyTextSecondary, fontSize = 13.sp)
                    }
                    val here = playlist.id in inside
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).toggleable(here, role = androidx.compose.ui.semantics.Role.Checkbox) { onMark(playlist, it) }
                            .semantics { contentDescription = tr("En {0}", playlist.name) }, Alignment.Center
                    ) {
                        if (here) Icon(Ico.CheckCircle, null, tint = SpotifyGreen, modifier = Modifier.size(24.dp))
                        else Box(Modifier.size(21.dp).border(1.6.dp, Color.White.copy(alpha = 0.45f), CircleShape))
                    }
                }
            }
        }
        if (playlists.isEmpty()) {
            Text(
                tr("Aún no tienes playlists. Crea una para añadir \"{0}\".", song.title),
                color = SpotifyTextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            )
        }
    }
}

/** Con muchas playlists, escribir un trozo del nombre es más rápido que bajar. Con pocas no sale. */
@Composable
private fun ListFinder(lists: Int, text: String, onText: (String) -> Unit) {
    if (lists <= 8) return
    Row(
        Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.10f)).padding(start = 14.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(19.dp))
        androidx.compose.foundation.text.BasicTextField(
            text, onText, Modifier.weight(1f).padding(horizontal = 10.dp), singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(SpotifyGreen),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) Text(tr("Buscar en tus listas"), color = SpotifyTextSecondary, fontSize = 15.sp, maxLines = 1); inner() } }
        )
        if (text.isNotEmpty()) androidx.compose.material3.IconButton(onClick = { onText("") }) { Icon(Ico.Close, tr("Borrar"), tint = SpotifyTextSecondary, modifier = Modifier.size(18.dp)) }
    }
}

/** Que lo que se añada a una lista se descargue solo. */
@Composable
internal fun KeepLine(kept: Boolean, onKeep: (Boolean) -> Unit) =
    Line(Ico.DownloadForOffline, if (kept) tr("Dejar de descargar lo que se añada") else tr("Tenerla siempre descargada"), if (kept) SpotifyGreen else SpotifyTextSecondary) { onKeep(!kept) }

/** Lo pone o lo quita, y lo cuenta. Al ponerlo se descarga lo que falte de la lista. */
internal fun keepList(list: String, songs: List<Song>, on: Boolean, say: (String) -> Unit) {
    val keep = com.example.mussicbrave.KeepNew
    if (!on) { keep.stop(list); say(tr("Lo que se añada ya no se descarga solo")); return }
    keep.start(list, songs.map { it.id })
    com.example.mussicbrave.playback.OfflineDownloads.enqueue(songs.filter { !com.example.mussicbrave.playback.OfflineDownloads.isDownloaded(it.id) })
    say(tr("Lo que se añada se descargará solo, con Wi-Fi"))
}

/** «Tus me gusta»: no se puede cambiar de nombre ni borrar, pero sí tenerla siempre descargada. */
@Composable
fun LikedOptionsSheet(kept: Boolean, onKeep: (Boolean) -> Unit, onBest: () -> Unit, onQuiz: (() -> Unit)?, onNumbers: () -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) { Card { Line(Ico.Chorus, tr("Escuchar solo los estribillos")) { dismiss(onBest) }; onQuiz?.let { Line(Ico.Quiz, tr("Jugar a adivinar sus canciones")) { dismiss(it) } }; Line(Ico.Insights, tr("En números")) { dismiss(onNumbers) }; KeepLine(kept) { on -> dismiss { onKeep(on) } } } }
}

/** Las opciones de una playlist, como las de una canción: lo de siempre en botones, lo demás en filas y lo que casi no se usa en «Más opciones». */
@Composable
fun PlaylistOptionsSheet(
    playlist: Playlist,
    covers: List<String>,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onBest: () -> Unit,
    /** Hay bastantes canciones para jugar con ellas. */
    onQuiz: (() -> Unit)? = null,
    onNumbers: () -> Unit = {},
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit = {},
    onUseAsAlarm: () -> Unit = {},
    onUseInClock: () -> Unit = {},
    /** Un icono con su portada en la pantalla de inicio del móvil. null: este móvil no deja. */
    onPinHome: (() -> Unit)? = null,
    onPlayOnPc: (() -> Unit)? = null,
    onAddToOther: (() -> Unit)? = null,
    onAddFromOther: (() -> Unit)? = null,
    onMove: () -> Unit = {},
    pinned: Boolean = false,
    onPin: (Boolean) -> Unit = {},
    /** Si se le ha elegido una portada: volver a la de sus canciones. */
    onPlainCover: (() -> Unit)? = null,
    /** Escribir de qué va. */
    onAbout: (() -> Unit)? = null,
    onSaveFile: () -> Unit = {},
    onCopy: () -> Unit = {},
    /** Si se importó de un enlace: volver a leerlo y añadir lo que haya de más. */
    onFetchNew: (() -> Unit)? = null,
    kept: Boolean = false,
    onKeep: (Boolean) -> Unit = {}
) {
    SpotifySheet(onDismiss) { dismiss ->
        var more by remember { mutableStateOf(false) }
        val scroll = rememberScrollState()
        LaunchedEffect(more) { if (more) kotlinx.coroutines.withTimeoutOrNull(700) { androidx.compose.runtime.snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) } } }
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                MosaicCover(covers, Modifier.size(54.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(songsLabel(playlist.songsCount), color = SpotifyTextSecondary, fontSize = 13.sp)
                }
                IconButton(onClick = { dismiss { onPin(!pinned) } }) {
                    Icon(Ico.PushPin, if (pinned) tr("Dejar de fijarla arriba") else tr("Fijar arriba"), tint = if (pinned) SpotifyGreen else Color.White, modifier = Modifier.size(25.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            BigButtons(listOf(
                tr("Reproducir").let { Big(Ico.PlayArrow, it, it) { dismiss(onPlay) } },
                Big(Ico.Shuffle, tr("Aleatorio"), tr("Reproducir en aleatorio")) { dismiss(onShuffle) },
                Big(Ico.Share, tr("Compartir"), tr("Compartir playlist")) { dismiss(onShare) },
                Big(Ico.Edit, tr("Nombre"), tr("Cambiar nombre")) { dismiss(onRename) }
            ))
            Spacer(Modifier.height(12.dp))
            Card {
                onPlayOnPc?.let { Line(Ico.SendToPc, tr("Escuchar en el PC"), SpotifyGreen) { dismiss(it) } }
                KeepLine(kept) { on -> dismiss { onKeep(on) } }
                onFetchNew?.let { Line(Ico.Autorenew, tr("Traer lo nuevo de su enlace")) { dismiss(it) } }
                onAddFromOther?.let { Line(Ico.Add, tr("Añadir canciones de otra playlist")) { dismiss(it) } }
                Line(Ico.Chorus, tr("Escuchar solo los estribillos")) { dismiss(onBest) }
                onQuiz?.let { Line(Ico.Quiz, tr("Jugar a adivinar sus canciones")) { dismiss(it) } }
                Line(Ico.Insights, tr("En números")) { dismiss(onNumbers) }
                onAbout?.let { Line(Ico.Edit, tr("Descripción")) { dismiss(it) } }
                onAddToOther?.let { Line(Ico.PlaylistAdd, tr("Añadir a otra playlist")) { dismiss(it) } }
                Line(Ico.Folder, tr("Mover a una carpeta")) { dismiss(onMove) }
            }
            Spacer(Modifier.height(10.dp))
            Card {
                Line(Ico.MoreHoriz, tr("Más opciones"), open = more) { more = !more }
                androidx.compose.animation.AnimatedVisibility(more) {
                    Column {
                        Line(Ico.Alarm, tr("Despertarme con esta playlist")) { dismiss(onUseAsAlarm) }
                        Line(Ico.Schedule, tr("Usar en el Reloj del móvil (cambia cada día)")) { dismiss(onUseInClock) }
                        onPinHome?.let { Line(Ico.PhoneAndroid, tr("Poner en la pantalla de inicio")) { dismiss(it) } }
                        onPlainCover?.let { Line(Ico.Image, tr("Volver a la portada de siempre")) { dismiss(it) } }
                        Line(Ico.ContentCopy, tr("Hacer una copia")) { dismiss(onCopy) }
                        Line(Ico.SaveAlt, tr("Guardar en un archivo")) { dismiss(onSaveFile) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Card { Line(Ico.Delete, tr("Eliminar playlist"), Color(0xFFE35A5A)) { dismiss(onDelete) } }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun QueueSheet(controller: PlayerController, onSave: (Pair<String, List<Song>>) -> Unit, onDismiss: () -> Unit) {
    SpotifySheet(onDismiss) { dismiss ->
        // Lo que viene, en el orden en que va a sonar (también en aleatorio). Es una copia para poder arrastrar
        // con fluidez: se vuelve a leer si la cola cambia, salvo mientras se arrastra
        fun load() = HashMap<String, Int>().let { seen -> controller.upcoming().map { s -> "${s.id}#${seen.merge(s.id, 1, Int::plus)}" to s } }
        var upcomingKeyed by remember { mutableStateOf(load()) }
        /** Tras «Vaciar», cómo dejarla como estaba. */
        var undo by remember { mutableStateOf<(() -> Unit)?>(null) }
        val upcoming = upcomingKeyed.map { it.second }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Cola"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            // Cuánta música queda y hasta qué hora
            val lengths by com.example.mussicbrave.Lengths.changed.collectAsState()
            LaunchedEffect(upcoming) { com.example.mussicbrave.Lengths.learn(upcoming.take(300)) }
            val left = remember(upcoming, lengths, controller.currentSong, controller.repeat) {
                if (upcoming.isEmpty()) null else if (controller.repeat != androidx.media3.common.Player.REPEAT_MODE_OFF) com.example.mussicbrave.Lengths.total(upcoming)?.let { com.example.mussicbrave.spanLabel(it) }
                else com.example.mussicbrave.Lengths.left(upcoming, ((controller.duration * 1000).toLong() - controller.currentPositionMs).coerceAtLeast(0))
            }
            left?.let { Text(it, color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp)) }
        }
        var find by remember { mutableStateOf("") }
        val hits = remember(upcomingKeyed, find) { if (find.isBlank()) null else com.example.mussicbrave.SongList.where(upcoming, find) }
        if (find.isNotEmpty() || upcoming.size >= com.example.mussicbrave.SongList.FIND_FROM)
            com.example.mussicbrave.ui.screens.SearchPill(find, { find = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), tr("Buscar en la cola"))
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        // Al buscar y al dejar de buscar, desde arriba
        LaunchedEffect(find.isBlank()) { listState.scrollToItem(0) }
        val reorderState = sh.calvin.reorderable.rememberReorderableLazyListState(listState) { from, to ->
            val fromIndex = upcomingKeyed.indexOfFirst { it.first == from.key }
            val toIndex = upcomingKeyed.indexOfFirst { it.first == to.key }
            if (fromIndex >= 0 && toIndex >= 0) {
                upcomingKeyed = upcomingKeyed.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
                controller.moveInQueue(fromIndex, toIndex)
            }
        }
        LaunchedEffect(controller.queue, controller.currentIndex, controller.shuffle, reorderState.isAnyItemDragging) {
            if (!reorderState.isAnyItemDragging) upcomingKeyed = load()
        }
        LazyColumn(Modifier.heightIn(max = 520.dp), state = listState) {
            // Buscando no se arrastra: cada una se puede poner la siguiente
            if (hits != null) {
                items(hits.size, key = { upcomingKeyed[hits[it].index].first }) { i ->
                    val (at, song) = hits[i]
                    QueueRow(
                        song, isCurrent = false, isPlaying = false, onClick = { dismiss { controller.jumpInQueue(at) } }, onRemove = { controller.removeFromQueue(at) },
                        modifier = Modifier.animateItem(), recommended = song.id in controller.smartIds,
                        handle = { IconButton({ upcomingKeyed = upcomingKeyed.toMutableList().apply { add(0, removeAt(at)) }; controller.moveInQueue(at, 0); find = "" }) { Icon(Ico.PlaylistPlay, tr("Que suene la siguiente"), tint = SpotifyTextSecondary) } }
                    )
                }
                if (hits.isEmpty()) item(key = "none") { Text(tr("Nada en la cola coincide con «{0}»", find.trim()), color = SpotifyTextSecondary, modifier = Modifier.padding(20.dp)) }
                return@LazyColumn
            }
            controller.currentSong?.let { song ->
                item(key = "now") {
                    QueueHeader(tr("Sonando ahora"))
                    QueueRow(song, isCurrent = true, isPlaying = controller.isPlaying, onClick = {}, onRemove = null)
                }
            }
            com.example.mussicbrave.playback.LastQueue.was?.let { w ->
                item(key = "before") { BeforeRow(w) { dismiss { controller.playBefore() } } }
            }
            if (upcoming.isNotEmpty()) {
                item(key = "next-title") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        QueueHeader(tr("A continuación de: {0}", controller.source.ifBlank { tr("tu música") }), Modifier.weight(1f))
                        IconButton(onClick = {
                            val all = (listOfNotNull(controller.currentSong) + upcoming).distinctBy { it.id }.filter { !com.example.mussicbrave.Podcasts.isEpisode(it.id) }
                            if (all.isNotEmpty()) dismiss { onSave(tr("Cola") to all) }
                        }) { Icon(Ico.LibraryAdd, tr("Guardar la cola en una playlist"), tint = SpotifyTextSecondary, modifier = Modifier.size(22.dp)) }
                        Text(
                            tr("Vaciar"), color = SpotifyTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(end = 12.dp).clip(RoundedCornerShape(50)).clickable { undo = controller.clearUpcoming() }.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            itemsIndexed(upcomingKeyed, key = { _, entry -> entry.first }) { offset, entry ->
                val song = entry.second
                ReorderableItem(reorderState, key = entry.first) { dragging ->
                    QueueRow(
                        song = song,
                        isCurrent = false,
                        isPlaying = false,
                        onClick = { dismiss { controller.jumpInQueue(offset) } },
                        onRemove = { controller.removeFromQueue(offset) },
                        recommended = song.id in controller.smartIds,
                        modifier = Modifier.background(if (dragging) Color(0xFF3A3A3A) else Color.Transparent),
                        handle = {
                            Icon(
                                Ico.DragHandle, tr("Mover"),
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
                undo?.let { back ->
                    item(key = "undo") {
                        Text(
                            tr("Deshacer"), color = SpotifyGreen, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(50)).clickable { back(); undo = null }.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                item(key = "autoplay") {
                    Text(
                        if (controller.autoplay) tr("Cuando acabe, seguirán sonando canciones parecidas") else tr("No hay más canciones en la cola"),
                        color = SpotifyTextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }
        }
    }
}

/** Lo que sonaba antes de poner esto: tocarlo vuelve a ello, por donde iba. */
@Composable
private fun BeforeRow(w: com.example.mussicbrave.playback.LastQueue.Was, onClick: () -> Unit) = Row(
    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Icon(Ico.History, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
    Column(Modifier.padding(start = 14.dp)) {
        Text(tr("Volver a «{0}»", w.name), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tr("Sigue con {0}, por {1}", w.song.title, com.example.mussicbrave.formatTime(w.ms / 1000f)), color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QueueHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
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
                    Icon(Ico.AutoAwesome, tr("Recomendada"), tint = SpotifyGreen, modifier = Modifier.size(13.dp))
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
                Icon(Ico.RemoveCircleOutline, tr("Quitar de la cola"), tint = SpotifyTextSecondary)
            }
        }
        handle?.invoke()
    }
}

/** Temporizador de apagado: pausa la música pasado un tiempo o al acabar la canción. */
@Composable
fun SleepTimerSheet(state: SleepTimer.State, live: Boolean = false, onChapter: (() -> Unit)? = null, onDismiss: () -> Unit) {
    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        Text(
            tr("Temporizador"),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Text(
            when (state) {
                is SleepTimer.State.At -> {
                    val minutes = ((state.endsAtMs - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)
                    tr("La música se parará en {0} min", minutes) + " (" + Until.label(state.endsAtMs) + ")"
                }
                SleepTimer.State.EndOfSong -> tr("La música se parará al acabar la canción")
                is SleepTimer.State.Chapter -> tr("Se parará al acabar este capítulo")
                is SleepTimer.State.Songs -> tr("La música se parará cuando acaben {0} canciones", state.left)
                SleepTimer.State.Off -> tr("La música se parará sola pasado el tiempo que elijas")
            },
            color = SpotifyTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        Spacer(Modifier.height(8.dp))
        (state as? SleepTimer.State.At)?.let { SheetAction(Ico.Add, tr("10 minutos más"), SpotifyGreen) { dismiss { SleepTimer.more(10) } } }
        listOf(5, 10, 15, 30, 45, 60, 90).forEach { minutes ->
            SheetAction(Ico.Bedtime, if (minutes < 60) tr("{0} minutos", minutes) else "${minutes / 60} h${if (minutes % 60 > 0) " ${minutes % 60} min" else ""}") {
                dismiss { SleepTimer.setMinutes(minutes) }
            }
        }
        onChapter?.let { f -> SheetAction(Ico.List, tr("Al acabar el capítulo")) { dismiss { f() } } }
        if (!live) SheetAction(Ico.MusicNote, tr("Al acabar la canción")) { // la radio no acaba nunca
             dismiss { SleepTimer.setEndOfSong() } }
        // Por la hora: las próximas medias horas
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Ico.Alarm, null, tint = SpotifyTextSecondary, modifier = Modifier.size(24.dp))
            Text(tr("Hasta las"), color = Color.White, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 8.dp))
            remember { Until.choices() }.forEach { at ->
                val on = (state as? SleepTimer.State.At)?.endsAtMs == at
                Text(
                    Until.label(at), color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.clip(CircleShape).background(if (on) SpotifyGreen else Color.White.copy(alpha = 0.1f)).clickable { dismiss { SleepTimer.setAt(at) } }.widthIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 11.dp)
                )
            }
        }
        // Por canciones, contando la que suena
        if (!live) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Ico.QueueMusic, null, tint = SpotifyTextSecondary, modifier = Modifier.size(24.dp))
            Text(tr("Canciones"), color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(start = 8.dp))
            listOf(2, 3, 5, 10).forEach { n ->
                val on = (state as? SleepTimer.State.Songs)?.left == n
                val name = tr("Parar cuando acaben {0} canciones", n)
                Text(
                    "$n", color = if (on) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(CircleShape).background(if (on) SpotifyGreen else Color.White.copy(alpha = 0.1f)).clickable { dismiss { SleepTimer.setSongs(n) } }
                        .semantics { contentDescription = name }.widthIn(min = 44.dp).padding(vertical = 11.dp)
                )
            }
        }
        if (state !is SleepTimer.State.Off) {
            SheetAction(Ico.Close, tr("Desactivar temporizador"), Color(0xFFE35A5A)) { dismiss { SleepTimer.cancel() } }
        }
    }
}

/** Pantalla completa para nombrar una playlist, igual que en Spotify. */
@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    title: String = tr("Ponle nombre a tu playlist"),
    initialName: String = tr("Mi playlist"),
    confirmLabel: String = tr("Crear")
) {
    // Sale marcado entero: al escribir se cambia por lo tuyo
    var field by remember { mutableStateOf(TextFieldValue(initialName, TextRange(0, initialName.length))) }
    val name = field.text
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
                        value = field,
                        onValueChange = { field = it },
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
                        Text(tr("Cancelar"), color = Color.White, fontWeight = FontWeight.Bold)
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
fun CreateMenuSheet(onDismiss: () -> Unit, onCreatePlaylist: () -> Unit, onCreateFolder: () -> Unit, onImport: () -> Unit, onCreateSmart: () -> Unit) {
    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        CreateMenuItem(
            icon = Ico.PlaylistAdd,
            title = "Playlist",
            subtitle = tr("Crea una playlist con canciones"),
            onClick = { dismiss(onCreatePlaylist) }
        )
        CreateMenuItem(
            icon = Ico.AutoAwesome,
            title = tr("Playlist inteligente"),
            subtitle = tr("Eliges las reglas y se llena sola"),
            onClick = { dismiss(onCreateSmart) }
        )
        CreateMenuItem(
            icon = Ico.CreateNewFolder,
            title = tr("Carpeta"),
            subtitle = tr("Para ordenar tus playlists"),
            onClick = { dismiss(onCreateFolder) }
        )
        CreateMenuItem(
            icon = Ico.Link,
            title = tr("Importar playlist"),
            subtitle = tr("Desde un enlace de YouTube, Spotify, Deezer o Apple Music"),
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
fun ImportPlaylistDialog(state: ImportState, onDismiss: () -> Unit, onImport: () -> Unit, onSpotifyAccount: () -> Unit = {}, onYtAccount: () -> Unit = {}) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // Archivo CSV de Exportify: se lee y se importa directamente
    val pickCsv = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull()
        if (text.isNullOrBlank()) { state.error = tr("No se ha podido leer el archivo"); return@rememberLauncherForActivityResult }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
        state.csv = text
        state.csvName = name
        state.link = name.ifBlank { tr("Archivo de Exportify") }
        state.error = null
        onImport()
    }
    val focus = remember { FocusRequester() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Si en el portapapeles hay un enlace de playlist, lo pegamos directamente
        if (state.link.isBlank()) {
            val clip = clipboard.getText()?.text.orEmpty()
            if (YouTubeRepository.extractPlaylistId(clip) != null || SpotifyImporter.isSpotifyLink(clip) || com.example.mussicbrave.LinkImport.isLink(clip)) {
                state.link = clip.replace(Regex("\\s+"), " ").trim()
            }
        }
        appear.animateTo(1f, spring(dampingRatio = 0.8f))
        if (state.link.isBlank()) focus.requestFocus()
    }

    // El fondo, del color de donde viene: rojo YouTube, verde Spotify, morado Deezer y rosa Apple Music
    val topColor by animateColorAsState(
        if (SpotifyImporter.isSpotifyLink(state.link)) Color(0xFF0E5C2F) else if (com.example.mussicbrave.LinkImport.isDeezer(state.link)) Color(0xFF4A1A7A)
        else if (com.example.mussicbrave.LinkImport.isApple(state.link)) Color(0xFF7A1A3C) else Color(0xFF7A1A1A),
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
                // De dónde se puede traer: se resalta el del enlace pegado
                val isSpotify = SpotifyImporter.isSpotifyLink(state.link)
                val isYouTube = !isSpotify && YouTubeRepository.extractPlaylistId(state.link) != null
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val isDeezer = com.example.mussicbrave.LinkImport.isDeezer(state.link); val isApple = com.example.mussicbrave.LinkImport.isApple(state.link)
                    val any = isYouTube || isSpotify || isDeezer || isApple
                    SourceBadge(Color(0xFFFF0033), Ico.PlayArrow, highlighted = isYouTube, dimmed = any && !isYouTube)
                    SourceBadge(SpotifyGreen, Ico.GraphicEq, highlighted = isSpotify, dimmed = any && !isSpotify)
                    SourceBadge(Color(0xFFA238FF), Ico.Favorite, highlighted = isDeezer, dimmed = any && !isDeezer)
                    SourceBadge(Color(0xFFFA2D48), Ico.MusicNote, highlighted = isApple, dimmed = any && !isApple)
                }
                Text(
                    tr("Importar playlist"),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    tr("Pega el enlace de una playlist pública de YouTube, Spotify, Deezer o Apple Music (Compartir → Copiar enlace). ") +
                        tr("También puedes compartirla directamente con AgommMusic."),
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
                    Icon(Ico.Link, null, tint = Color.Black)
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
                                    Text(tr("Enlace de la playlist"), color = Color(0xFF777777), fontSize = 15.sp)
                                }
                                inner()
                            }
                        }
                    )
                    Text(
                        tr("Pegar"),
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
                        Icon(Ico.GraphicEq, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Importar desde mi cuenta de Spotify"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                AnimatedVisibility(!state.isLoading) {
                    Row(
                        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f))
                            .clickable(onClick = onYtAccount).padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ico.LibraryMusic, null, tint = Color(0xFFFF6B62), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Importar desde YouTube Music"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }

                // Archivo de Exportify: sin límite y sin depender del enlace
                AnimatedVisibility(!state.isLoading) {
                    Text(
                        tr("¿Tienes un archivo .csv de AgommMusic o de Exportify? Impórtalo aquí"),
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
                                if (state.total > 0) tr("Importando tu playlist… {0} %", (animated * 100).toInt()) else tr("Leyendo la playlist…"),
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
                        Text(tr("Cancelar"), color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        Modifier
                            .bounceClick(0.93f) { if (!state.isLoading) onImport() }
                            .clip(RoundedCornerShape(50))
                            .background(if (state.isLoading) SpotifyGreen.copy(alpha = 0.5f) else SpotifyGreen)
                            .padding(horizontal = 32.dp, vertical = 12.dp)
                    ) {
                        Text(tr("Importar"), color = Color.Black, fontWeight = FontWeight.Bold)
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
        SheetAction(Ico.Add, tr("Crear playlist con estas canciones"), SpotifyGreen) { dismiss(onCreateNew) }
        if (playlists.isNotEmpty()) {
            Text(
                tr("Añadir a una playlist"),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp)
            )
            var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
            ListFinder(playlists.size, text) { text = it }
            LazyColumn(Modifier.heightIn(max = 340.dp)) {
                items(playlists.filter { com.example.mussicbrave.SongList.matches(text, it.name) }, key = { it.id }) { playlist ->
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
                        Icon(Ico.Add, null, tint = SpotifyTextSecondary)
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
        if (playlists.isEmpty()) Text(tr("No tienes otras playlists"), color = SpotifyTextSecondary, modifier = Modifier.padding(20.dp))
        var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        ListFinder(playlists.size, text) { text = it }
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(playlists.filter { com.example.mussicbrave.SongList.matches(text, it.name) }, key = { it.id }) { playlist ->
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
                    Icon(Ico.Add, null, tint = SpotifyTextSecondary)
                }
            }
        }
    }
}
