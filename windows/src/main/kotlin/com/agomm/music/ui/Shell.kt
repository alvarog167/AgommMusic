package com.agomm.music.ui

import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragIndicator
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.LibraryStore
import com.agomm.music.LinkServer
import com.agomm.music.Lyrics
import com.agomm.music.LyricsRepository
import com.agomm.music.Player
import com.agomm.music.formatTime
import com.agomm.music.songsLabel

/** Toda la ventana: barra lateral + contenido + (letra / cola) y abajo el reproductor. */
@Composable
fun App() = Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 2.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            val sideWidth by androidx.compose.animation.core.animateDpAsState(
                if (Nav.sidebarCollapsed) 84.dp else 300.dp, androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            )
            Sidebar(Modifier.width(sideWidth).fillMaxHeight())
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).fillMaxHeight().panel()) {
                AnimatedContent(
                    Nav.screen,
                    transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(220)) { 24 }) togetherWith fadeOut(tween(120)) }
                ) { s ->
                    when (s) {
                        Screen.Home -> HomeScreen()
                        Screen.Search -> SearchScreen()
                        Screen.Liked -> CollectionScreen("Tus me gusta", LibraryStore.liked, liked = true, playlistId = null)
                        Screen.Link -> LinkScreen()
                        Screen.Settings -> SettingsScreen()
                        Screen.Downloads -> CollectionScreen("Descargas", com.agomm.music.Downloads.songs, liked = false, playlistId = null, downloads = true)
                        Screen.History -> CollectionScreen("Escuchado recientemente", LibraryStore.history, liked = false, playlistId = null)
                        Screen.Stats -> StatsScreen()
                        Screen.Year -> YearScreen()
                        is Screen.ArtistView -> ArtistScreen(s.channelId, s.name)
                        is Screen.AlbumView -> AlbumScreen(s.browseId, s.title, s.cover, s.artist)
                        is Screen.ArtistSongs -> ArtistSongsScreen(s.channelId, s.name)
                        is Screen.CuratedView -> {
                            val c = com.agomm.music.Recommender.get(s.key)
                            if (c == null) Text("Esta lista se está preparando…", color = TextSub, modifier = Modifier.padding(32.dp))
                            else CollectionScreen(c.title, c.songs, liked = false, playlistId = null, curated = c)
                        }
                        is Screen.SharedView -> SharedPlaylistScreen(s.id, s.key)
                        is Screen.PlaylistView -> {
                            LaunchedEffect(s.id) { if (LibraryStore.shareInfo(s.id) != null) com.agomm.music.AccountSync.refreshShared() }
                            val p = LibraryStore.playlist(s.id)
                            if (p == null) Text("Esta playlist ya no existe", color = TextSub, modifier = Modifier.padding(32.dp))
                            else CollectionScreen(p.name, p.songs, liked = false, playlistId = p.id)
                        }
                    }
                }
            }
            AnimatedVisibility(
                Nav.side != SidePanel.None,
                enter = expandHorizontally(tween(220)) + fadeIn(),
                exit = shrinkHorizontally(tween(200)) + fadeOut()
            ) {
                Row {
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.width(360.dp).fillMaxHeight().panel()) {
                        if (Nav.side == SidePanel.Lyrics) LyricsPanel() else QueuePanel()
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PlayerBar()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            Nav.toast != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.padding(bottom = 120.dp)
        ) {
            Text(
                Nav.toast.orEmpty(), color = Color.Black, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Green).padding(horizontal = 22.dp, vertical = 12.dp)
            )
        }
    }
    AddToPlaylistDialog()
    if (Nav.showImport) ImportDialog { Nav.showImport = false }
    if (Nav.showSpotifyAccount) SpotifyAccountSheet(
        importedNames = com.agomm.music.LibraryStore.playlists.map { it.name }.toSet(),
        onDismiss = { Nav.showSpotifyAccount = false },
        onImported = { title, songs ->
            val id = com.agomm.music.LibraryStore.createPlaylist(title)
            com.agomm.music.LibraryStore.addManyToPlaylist(id, songs)
        },
        onLiked = { songs -> com.agomm.music.LibraryStore.likeAll(songs) },
        onFinished = { lists, songs, failed ->
            Nav.showSpotifyAccount = false
            Nav.toast(
                if (lists == 0) "No se ha podido importar nada de Spotify"
                else "Importadas $lists listas (${songsLabel(songs)})" + if (failed > 0) " · $failed han fallado" else ""
            )
        }
    )
    if (Nav.showEqualizer) EqualizerDialog { Nav.showEqualizer = false }
    if (Nav.showShortcuts) ShortcutsDialog { Nav.showShortcuts = false }
    if (Nav.showSwitcher) QuickSwitcher { Nav.showSwitcher = false; Nav.switcherQuery = "" }
    WhatsNewDialog()
    // Letra de la canción que suena y de la siguiente, preparadas aunque no esté abierta la letra
    androidx.compose.runtime.LaunchedEffect(Player.current?.id) {
        Player.current?.let { LyricsRepository.prefetch(it) }
        Player.queue.getOrNull(Player.index + 1)?.let { LyricsRepository.prefetch(it) }
        if (Nav.videoMode) Player.queue.getOrNull(Player.index + 1)?.let { com.agomm.music.VideoStreams.prefetch(it.id) }
    }
    // Con el reproductor abierto, la dirección del videoclip ya pedida: al pulsar «Vídeo» sale al momento
    androidx.compose.runtime.LaunchedEffect(Player.current?.id, Nav.nowPlaying) {
        if (Nav.nowPlaying) Player.current?.let { com.agomm.music.VideoStreams.find(it.id) }
    }
    UpdateDialog()
    // Reproduciendo a pantalla completa: sube desde abajo como en el móvil
    AnimatedVisibility(
        Nav.nowPlaying && Player.current != null,
        enter = slideInVertically(tween(380)) { it } + fadeIn(tween(250)),
        exit = slideOutVertically(tween(320)) { it } + fadeOut(tween(250))
    ) { NowPlayingScreen { Nav.nowPlaying = false } }
}

// ====================================================================== Barra lateral

@Composable
private fun Sidebar(modifier: Modifier) {
    var creating by remember { mutableStateOf(false) }
    val c = Nav.sidebarCollapsed
    var finding by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    val f = if (finding && !c) find.trim().lowercase() else ""
    Column(modifier) {
        Column(Modifier.weight(1f).fillMaxWidth().panel()) {
            Row(Modifier.padding(start = if (c) 18.dp else 12.dp, end = 10.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Tocar el icono pliega o despliega la barra (como en Spotify)
                HoverIcon(Icons.AutoMirrored.Filled.QueueMusic, if (c) "Desplegar biblioteca" else "Plegar biblioteca", size = 22.dp) { Nav.toggleSidebar() }
                if (!c) {
                Spacer(Modifier.width(4.dp))
                Text("Tu biblioteca", color = TextMain, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                HoverIcon(Icons.Default.Search, "Buscar en tu biblioteca", size = 19.dp, active = finding) { finding = !finding; find = "" }
                Box {
                    var addMenu by remember { mutableStateOf(false) }
                    HoverIcon(Icons.Default.Add, "Crear o importar", size = 20.dp) { addMenu = true }
                    androidx.compose.material3.DropdownMenu(addMenu, { addMenu = false }, containerColor = Elevated) {
                        androidx.compose.material3.DropdownMenuItem({ Text("Nueva playlist", color = TextMain) }, onClick = { addMenu = false; creating = true })
                        androidx.compose.material3.DropdownMenuItem({ Text("Importar de Spotify / YouTube", color = TextMain) }, onClick = { addMenu = false; Nav.showImport = true })
                    }
                }
                }
            }
            if (!c) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Playlists", "Artistas").forEachIndexed { i, label ->
                    val sel = Nav.libraryFilter == i
                    val bgc by animateColorAsState(if (sel) Color.White else Color.White.copy(alpha = 0.08f), tween(200))
                    Text(label, color = if (sel) Color.Black else TextMain, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(bgc).clickable { Nav.libraryFilter = i }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
            AnimatedVisibility(finding && !c) {
                val focus = remember { androidx.compose.ui.focus.FocusRequester() }
                androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Nav.textFocused = false } }
                androidx.compose.foundation.text.BasicTextField(
                    find, { find = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = TextMain, fontSize = 14.sp, fontFamily = Figtree),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Green),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus).onFocusChanged { Nav.textFocused = it.isFocused },
                    decorationBox = { inner ->
                        Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.09f)).padding(horizontal = 14.dp, vertical = 9.dp)) {
                            if (find.isEmpty()) Text("Buscar en tu biblioteca", color = TextSub, fontSize = 14.sp)
                            inner()
                        }
                    }
                )
            }
            ScrollColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (f.isEmpty()) item {
                    LibraryItem("Tus me gusta", "Playlist · " + songsLabel(LibraryStore.liked.size), Nav.screen == Screen.Liked, compact = c, cover = { PlaylistCover(emptyList(), Modifier.fillMaxSize(), liked = true) }) {
                        Nav.go(Screen.Liked)
                    }
                }
                if (Nav.libraryFilter == 1) {
                    if (com.agomm.music.Followed.artists.isEmpty()) item {
                        Text("Sigue artistas desde su página y aparecerán aquí.", color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    }
                    items(com.agomm.music.Followed.artists.filter { f.isEmpty() || it.name.lowercase().contains(f) }, key = { "f" + it.channelId }) { a ->
                        LibraryItem(a.name, "Artista", Nav.screen == Screen.ArtistView(a.channelId, a.name), compact = c, round = true, cover = { Thumb(a.thumbnailUrl, Modifier.fillMaxSize(), 30.dp) }) {
                            Nav.go(Screen.ArtistView(a.channelId, a.name))
                        }
                    }
                } else {
                if (f.isEmpty()) item {
                    LibraryItem("Descargas", "Sin conexión · " + songsLabel(com.agomm.music.Downloads.songs.size), Nav.screen == Screen.Downloads, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF148A08), Color(0xFF1ED760)))), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.DownloadForOffline, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.Downloads) }
                }
                if (f.isEmpty()) item {
                    LibraryItem("Escuchado recientemente", "Historial", Nav.screen == Screen.History, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1E3264), Color(0xFF477D95)))), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.History, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.History) }
                }
                // Busca en el nombre y también en las canciones de dentro
                val shownLists = LibraryStore.playlists.filter { p ->
                    f.isEmpty() || p.name.lowercase().contains(f) || p.songs.any { it.title.lowercase().contains(f) || it.artist.lowercase().contains(f) }
                }
                if (shownLists.isEmpty() && f.isNotEmpty()) item { Text("Nada con «$find»", color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
                items(shownLists, key = { it.id }) { p ->
                    val playing = Player.queueSource == p.name && Player.isPlaying
                    LibraryItem(p.name, "Playlist · " + songsLabel(p.songs.size), Nav.screen == Screen.PlaylistView(p.id), compact = c, cover = { PlaylistCover(p.songs, Modifier.fillMaxSize()) }, playing = playing) {
                        Nav.go(Screen.PlaylistView(p.id))
                    }
                }
                }
            }
            com.agomm.music.Updater.ready?.let { v ->
                HoverRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), selected = true, onClick = { com.agomm.music.Updater.restart() }) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SystemUpdateAlt, "Actualizar", tint = Green)
                        if (!c) {
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("AgommMusic $v está lista", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("Pulsa para reiniciar y actualizar", color = TextSub, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            DeviceChip(c)
        }
    }
    if (creating) {
        NameDialog("Nueva playlist", "", onDismiss = { creating = false }) {
            val id = LibraryStore.createPlaylist(it)
            creating = false
            Nav.go(Screen.PlaylistView(id))
        }
    }
}

@Composable
private fun LibraryItem(title: String, subtitle: String, selected: Boolean, compact: Boolean = false, round: Boolean = false, cover: @Composable () -> Unit, playing: Boolean = false, onClick: () -> Unit) {
    HoverRow(Modifier.fillMaxWidth(), selected = selected, onClick = onClick) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp).clip(if (round) CircleShape else RoundedCornerShape(12.dp))) { cover() }
            if (compact) return@Row
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = if (playing) Green else TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = TextSub, fontSize = 13.sp, maxLines = 1)
            }
            if (playing) Equalizer()
        }
    }
}

/** Abajo de la biblioteca: estado del móvil vinculado. */
@Composable
private fun DeviceChip(compact: Boolean = false) {
    val now by produceState(System.currentTimeMillis()) { while (true) { kotlinx.coroutines.delay(5000); value = System.currentTimeMillis() } }
    val online = LinkServer.lastSync > 0 && now - LinkServer.lastSync < 75_000
    HoverRow(Modifier.fillMaxWidth().padding(8.dp), onClick = { Nav.go(Screen.Link) }) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Icon(Icons.Default.PhoneAndroid, null, tint = if (LinkServer.isLinked) Green else TextSub)
                if (online) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Green))
            }
            if (compact) return@Row
            Spacer(Modifier.width(12.dp))
            Column {
                Text(if (LinkServer.isLinked) LinkServer.deviceName!! else "Vincular móvil", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (!LinkServer.isLinked) "Mando del PC y «Escuchar en el PC»"
                    else if (online) "Conectado" else if (LinkServer.lastSync > 0) "Hace " + ago(now - LinkServer.lastSync) else "Abre AgommMusic en el móvil",
                    color = TextSub, fontSize = 12.sp
                )
            }
        }
    }
}

// ====================================================================== Reproductor

@Composable
private fun PlayerBar() {
    val song = Player.current
    val tint = animatedCoverColor(song?.thumbnailUrl, Panel)
    Row(
        Modifier.fillMaxWidth().height(92.dp).clip(PanelShape)
            .background(Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.lerp(Panel, tint, 0.42f), Panel, androidx.compose.ui.graphics.lerp(Panel, tint, 0.12f))))
            .border(1.dp, Color.White.copy(alpha = 0.07f), PanelShape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Izquierda: canción
        Row(Modifier.weight(0.3f), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(song, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }) { s ->
                if (s != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Thumb(s.thumbnailUrl, Modifier.size(62.dp).shadow(10.dp, RoundedCornerShape(8.dp)).pointerHoverIcon(PointerIcon.Hand).clickable { Nav.nowPlaying = true })
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.widthIn(max = 220.dp)) {
                            Text(s.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        val liked = LibraryStore.isLiked(s.id)
                        LikeButton(liked, 18.dp) { toggleLike(s) }
                    }
                } else Spacer(Modifier.height(56.dp))
            }
        }
        // Centro: controles + progreso
        Column(Modifier.weight(0.4f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ShuffleButton(Player.shuffle, 20.dp, smart = Player.smartShuffle) { Player.cycleShuffle() }
                ControlIcon(Icons.Default.SkipPrevious, "Anterior", 28.dp) { Player.previous() }
                PlayCircleButton(Player.isPlaying, 40.dp, loading = Player.isLoading && Player.isPlaying) { Player.toggle() }
                ControlIcon(Icons.Default.SkipNext, "Siguiente", 28.dp) { Player.next() }
                Spacer(Modifier.width(36.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                var preview by remember { mutableStateOf<Float?>(null) }
                val dur = Player.durationMs
                val pos = preview?.let { (it * dur).toLong() } ?: Player.positionMs
                Text(formatTime(pos), color = TextSub, fontSize = 11.sp, modifier = Modifier.width(40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Spacer(Modifier.width(8.dp))
                WaveSeekBar(
                    if (dur > 0) Player.positionMs.toFloat() / dur else 0f, dur, Player.isPlaying,
                    Modifier.weight(1f), loading = Player.isLoading && Player.isPlaying,
                    onPreview = { preview = it },
                    onSeek = { if (dur > 0) Player.seek((it * dur).toLong()) }
                )
                Spacer(Modifier.width(8.dp))
                Text(formatTime(dur), color = TextSub, fontSize = 11.sp, modifier = Modifier.width(40.dp))
            }
        }
        // Derecha: letra, cola, volumen
        Row(Modifier.weight(0.3f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (LinkServer.isLinked && Player.current != null) {
                HoverIcon(Icons.Default.PhoneAndroid, "Continuar en el móvil", size = 19.dp, active = LinkServer.pendingHandoff != null) {
                    if (LinkServer.handOffToPhone()) Nav.toast("Abre AgommMusic en el móvil y seguirá justo aquí")
                }
            }
            SleepTimerButton()
            HoverIcon(Icons.Default.GraphicEq, "Ecualizador", size = 20.dp, active = com.agomm.music.Equalizer.enabled) { Nav.showEqualizer = true }
            HoverIcon(Icons.Default.Lyrics, "Letra", size = 18.dp, active = Nav.side == SidePanel.Lyrics) { Nav.toggleSide(SidePanel.Lyrics) }
            HoverIcon(Icons.AutoMirrored.Filled.QueueMusic, "Cola", size = 20.dp, active = Nav.side == SidePanel.Queue) { Nav.toggleSide(SidePanel.Queue) }
            HoverIcon(
                if (Player.muted || Player.volume == 0f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                "Volumen", size = 20.dp
            ) { Player.toggleMute() }
            ThinSlider(if (Player.muted) 0f else Player.volume, Modifier.width(110.dp), onChange = { Player.changeVolume(it) }, onCommit = { Player.changeVolume(it) })
            HoverIcon(Icons.Default.PictureInPictureAlt, "Minirreproductor", size = 18.dp) { Nav.miniPlayer = true }
            HoverIcon(Icons.Default.OpenInFull, "Pantalla completa", size = 18.dp) { if (Player.current != null) Nav.nowPlaying = true }
        }
    }
}

@Composable
private fun PlayPauseButton() {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.08f else 1f, tween(120))
    Box(
        Modifier.scale(scale).size(38.dp).clip(CircleShape).background(Color.White)
            .hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable { Player.toggle() },
        contentAlignment = Alignment.Center
    ) {
        if (Player.isLoading && Player.isPlaying) {
            CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Icon(if (Player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Reproducir", tint = Color.Black, modifier = Modifier.size(24.dp))
        }
    }
}

// ====================================================================== Letra y cola

@Composable
private fun LyricsPanel() {
    val song = Player.current
    val lyrics by rememberLyrics(song)
    val color = animatedCoverColor(song?.thumbnailUrl, song?.let { colorFor(it.artist) } ?: Elevated)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.5f))))) {
        Text("Letra", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(20.dp))
        val l = lyrics
        if (song == null || l == null) {
            Text(if (song == null) "Pon una canción" else "Buscando la letra…", color = TextMain.copy(alpha = 0.7f), modifier = Modifier.padding(20.dp))
            return@Column
        }
        if (!l.isSynced) {
            val plainState = androidx.compose.foundation.lazy.rememberLazyListState()
            WithScrollbar(plainState, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.smoothWheel(plainState).padding(horizontal = 20.dp), state = plainState) {
                    item { Text(l.plain, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp) }
                }
            }
            return@Column
        }
        val position = rememberSmoothPositionMs()
        val current = rememberCurrentLine(l, position)
        val state = rememberLazyListState()
        LaunchedEffect(current) { if (current > 2) state.animateScrollToItem(current - 2) else state.animateScrollToItem(0) }
        WithScrollbar(state, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.smoothWheel(state).padding(horizontal = 20.dp), state = state) {
                itemsIndexed(l.synced) { i, line ->
                    val c by animateColorAsState(
                        when {
                            i == current -> Color.White.copy(alpha = 0.4f)
                            i < current -> Color.White.copy(alpha = 0.55f)
                            else -> Color.Black.copy(alpha = 0.55f)
                        }, tween(250)
                    )
                    KaraokeText(
                        line.text.ifBlank { "♪" },
                        progressAt = if (i == current) ({ lineProgress(l, i, position()) }) else null,
                        dimColor = c, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp,
                        modifier = Modifier.fillMaxWidth().clickable { Player.seek(line.timeMs) }.padding(vertical = 6.dp)
                    )
                }
                item { Spacer(Modifier.height(200.dp)) }
            }
        }
    }
}

@Composable
private fun QueuePanel() {
    val q = Player.queue
    val idx = Player.index
    val upcoming = q.drop(idx + 1).take(100)
    // Claves estables aunque una canción se repita en la cola
    val keys = run {
        val seen = HashMap<String, Int>()
        upcoming.map { s -> val n = seen.merge(s.id, 1, Int::plus)!!; s.id + "#" + n }
    }
    val listState = rememberLazyListState()
    val reorder = sh.calvin.reorderable.rememberReorderableLazyListState(listState) { from, to ->
        val fi = keys.indexOf(from.key as? String)
        val ti = keys.indexOf(to.key as? String)
        if (fi >= 0 && ti >= 0) Player.moveInQueue(idx + 1 + fi, idx + 1 + ti)
    }
    ScrollColumn(Modifier.fillMaxSize().padding(8.dp), state = listState) {
        item { Text("Cola", color = TextMain, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(12.dp)) }
        if (idx in q.indices) {
            item { Text("Sonando ahora", color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            item { QueueRow(q[idx], true) {} }
        }
        if (idx + 1 < q.size) {
            item {
                Text(
                    "A continuación" + if (Player.queueSource.isNotBlank()) " de " + Player.queueSource else "",
                    color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
            item {
                Text("Vaciar cola", color = TextSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(50)).clickable { Player.clearUpcoming() }.padding(horizontal = 10.dp, vertical = 4.dp))
            }
            itemsIndexed(upcoming, key = { i, _ -> keys[i] }) { i, s ->
                ReorderableItem(reorder, key = keys[i]) { dragging ->
                    val elev by androidx.compose.animation.core.animateDpAsState(if (dragging) 10.dp else 0.dp)
                    Row(
                        Modifier.shadow(elev, RoundedCornerShape(6.dp)).background(if (dragging) Elevated else Color.Transparent, RoundedCornerShape(6.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.DragIndicator, "Arrastrar", tint = TextSub.copy(alpha = 0.5f),
                            modifier = Modifier.size(18.dp).pointerHoverIcon(PointerIcon.Hand).draggableHandle())
                        Box(Modifier.weight(1f)) {
                            QueueRow(s, false, onRemove = { Player.removeFromQueue(idx + 1 + i) }) { Player.jumpTo(idx + 1 + i) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(s: com.agomm.music.Song, current: Boolean, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    HoverRow(Modifier.fillMaxWidth(), onClick = onClick) { hovered ->
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(s.thumbnailUrl, Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = if (current) Green else TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Añadida por el aleatorio inteligente
                    if (s.id in Player.smartIds) {
                        Icon(androidx.compose.material.icons.Icons.Default.AutoAwesome, "Recomendada", tint = Green, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    ArtistLink(s.artist, TextSub, 12.sp)
                }
            }
            if (onRemove != null && hovered) HoverIcon(Icons.Default.Close, "Quitar de la cola", size = 16.dp, onClick = onRemove)
        }
    }
}
