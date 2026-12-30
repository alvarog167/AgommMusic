package com.agomm.music.ui

import androidx.compose.runtime.collectAsState
import com.agomm.music.tr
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
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.onSizeChanged
import com.agomm.music.Folders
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
    val covered by animateFloatAsState(if (Nav.nowPlaying && Player.current != null) 1f else 0f, tween(300))
    Column(Modifier.fillMaxSize().drawWithContent { if (covered < 1f) drawContent() }.graphicsLayer { alpha = 1f - covered }.padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 2.dp)) {
        val density = androidx.compose.ui.platform.LocalDensity.current; var room by remember { mutableStateOf(2000.dp) }
        LaunchedEffect(room, Nav.side) { Nav.tight = Nav.side != SidePanel.None && room < 1130.dp }
        Row(Modifier.weight(1f).fillMaxWidth().onSizeChanged { room = with(density) { it.width.toDp() } }) {
            val sideWidth by androidx.compose.animation.core.animateDpAsState(
                if (Nav.slim) 84.dp else 300.dp, androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            )
            Sidebar(Modifier.width(sideWidth).fillMaxHeight())
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).fillMaxHeight().panel()) {
                AnimatedContent(
                    Nav.screen,
                    transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(220)) { 24 }) togetherWith fadeOut(tween(120)) }
                ) { s ->
                    androidx.compose.runtime.CompositionLocalProvider(LocalPlace provides s) { when (s) {
                        Screen.Home -> HomeScreen()
                        Screen.Search -> SearchScreen()
                        Screen.Liked -> CollectionScreen(tr("Tus me gusta"), LibraryStore.liked, liked = true, playlistId = null)
                        Screen.Link -> LinkScreen()
                        Screen.Settings -> SettingsScreen()
                        Screen.Downloads -> CollectionScreen(tr("Descargas"), com.agomm.music.Downloads.music, liked = false, playlistId = null, downloads = true)
                        Screen.History -> CollectionScreen(tr("Escuchado recientemente"), LibraryStore.history, liked = false, playlistId = null, history = true)
                        is Screen.SmartView -> SmartScreen(s.id)
                        Screen.Files -> LocalScreen()
                        Screen.Stats -> StatsScreen()
                        Screen.Year -> YearScreen()
                        Screen.Jam -> JamScreen()
                        Screen.Blend -> BlendScreen()
                        Screen.Friends -> FriendsScreen()
                        Screen.Podcasts -> PodcastsScreen()
                        Screen.Radio -> RadioScreen()
                        is Screen.Show -> ShowScreen(s.podcast)
                        is Screen.ArtistView -> ArtistScreen(s.channelId, s.name)
                        is Screen.AlbumView -> AlbumScreen(s.browseId, s.title, s.cover, s.artist)
                        is Screen.ArtistSongs -> ArtistSongsScreen(s.channelId, s.name)
                        is Screen.ArtistMine -> ArtistMineScreen(s.name)
                        is Screen.VersionsView -> VersionsScreen(s.found)
                        is Screen.GenreView -> GenreScreen(s.title, s.query, s.color)
                        is Screen.CuratedView -> {
                            val c = com.agomm.music.Recommender.get(s.key)
                            if (c == null) Text(tr("Esta lista se está preparando…"), color = TextSub, modifier = Modifier.padding(32.dp))
                            else CollectionScreen(c.title, c.songs, liked = false, playlistId = null, curated = c)
                        }
                        is Screen.SharedView -> SharedPlaylistScreen(s.id, s.key)
                        is Screen.PlaylistView -> {
                            LaunchedEffect(s.id) { if (LibraryStore.shareInfo(s.id) != null) com.agomm.music.AccountSync.refreshShared() }
                            val p = LibraryStore.playlist(s.id)
                            if (p == null) Text(tr("Esta playlist ya no existe"), color = TextSub, modifier = Modifier.padding(32.dp))
                            else CollectionScreen(p.name, p.songs, liked = false, playlistId = p.id)
                        }
                    } }
                }
            }
            AnimatedVisibility(
                Nav.side != SidePanel.None,
                enter = expandHorizontally(tween(220)) + fadeIn(),
                exit = shrinkHorizontally(tween(200)) + fadeOut()
            ) {
                Row {
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.width(if (room < 960.dp) 290.dp else 360.dp).fillMaxHeight().panel()) {
                        if (Nav.side == SidePanel.Lyrics) LyricsPanel() else QueuePanel()
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PlayerBar()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { VoicePanel(Modifier.padding(top = 6.dp)) }
    Toasts()
    DraggedSongs()
    AddToPlaylistDialog()
    Nav.share?.let { w -> ShareDialog(w) { Nav.share = null } }
    if (Nav.practice) PracticeDialog { Nav.practice = false }
    if (Nav.trash) TrashDialog { Nav.trash = false }
    if (Nav.quiz) QuizDialog { Nav.quiz = false; Nav.quizFrom = null }
    if (Nav.tasting) TastingDialog { Nav.tasting = false }
    if (Nav.spotifyHistory) SpotifyHistoryDialog { Nav.spotifyHistory = false }
    Nav.smart?.let { SmartDialog(it) { Nav.smart = null } }
    if (Nav.moments) MomentsDialog { Nav.moments = false }
    Nav.numbers?.let { (name, songs) -> ListNumbersDialog(name, songs) { Nav.numbers = null } }
    Nav.story?.let { s -> SongStoryDialog(s) { Nav.story = null } }
    Nav.about?.let { s -> EpisodeAboutDialog(s) { Nav.about = null } }
    Nav.credits?.let { s -> CreditsDialog(s) { Nav.credits = null } }
    Nav.lyric?.let { w -> LyricShareDialog(w) { Nav.lyric = null } }
    if (Nav.showImport) ImportDialog { Nav.showImport = false }
    if (Nav.showSpotifyAccount || Nav.showYtAccount) SpotifyAccountSheet(
        yt = Nav.showYtAccount,
        importedNames = com.agomm.music.LibraryStore.playlists.map { it.name }.toSet(),
        onDismiss = { Nav.showSpotifyAccount = false; Nav.showYtAccount = false },
        onImported = { title, songs ->
            val store = com.agomm.music.LibraryStore
            // Volver a importar la misma añade lo nuevo, sin otra copia (las compartidas con amigos no se tocan)
            val same = if (Nav.showYtAccount) store.playlists.firstOrNull { it.name == title && store.shareInfo(it.id) == null } else store.alreadyImported(title, songs)
            store.addManyToPlaylist(same?.id ?: store.createPlaylist(title), songs)
        },
        onLiked = { songs -> com.agomm.music.LibraryStore.likeAll(songs) },
        onFinished = { lists, songs, failed ->
            Nav.showSpotifyAccount = false; Nav.showYtAccount = false
            Nav.toast(
                if (lists == 0) tr("No se ha podido importar nada")
                else tr("Importadas {0} listas ({1})", lists, songsLabel(songs)) + if (failed > 0) tr(" · {0} han fallado", failed) else ""
            )
        }
    )
    if (Nav.showEqualizer) EqualizerDialog { Nav.showEqualizer = false }
    if (Nav.showShortcuts) ShortcutsDialog { Nav.showShortcuts = false }
    if (Nav.showSwitcher) QuickSwitcher { Nav.showSwitcher = false; Nav.switcherQuery = "" }
    WhatsNewDialog()
    NamesHost()
    FriendsHost()
    LessonHost()
    // Letra de la canción que suena y de la siguiente, preparadas aunque no esté abierta la letra
    // Lo nuevo de las listas que se quieren siempre descargadas
    LaunchedEffect(LibraryStore.playlists, LibraryStore.liked, com.agomm.music.KeepNew.on) { kotlinx.coroutines.delay(4_000); com.agomm.music.Downloads.keepNew() }
    androidx.compose.runtime.LaunchedEffect(Player.current?.id) {
        Player.current?.let { LyricsRepository.prefetch(it) }
        Player.queue.getOrNull(Player.index + 1)?.let { LyricsRepository.prefetch(it) }
        if (Nav.videoMode && !com.agomm.music.Stations.isOne(Player.current?.id)) Player.queue.getOrNull(Player.index + 1)?.let { com.agomm.music.VideoStreams.prefetch(it.id) }
    }
    // Con el reproductor abierto, la dirección del videoclip ya pedida: al pulsar «Vídeo» sale al momento
    androidx.compose.runtime.LaunchedEffect(Player.current?.id, Nav.nowPlaying) {
        if (Nav.nowPlaying) Player.current?.takeIf { !com.agomm.music.Stations.isOne(it.id) }?.let { com.agomm.music.VideoStreams.find(it.id) }
    }
    UpdateDialog()
    // Reproduciendo a pantalla completa: sube desde abajo como en el móvil
    AnimatedVisibility(
        Nav.nowPlaying && Player.current != null,
        enter = slideInVertically(tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 10 } + fadeIn(tween(320)),
        exit = slideOutVertically(tween(260)) { it / 12 } + fadeOut(tween(220))
    ) { NowPlayingScreen { Nav.nowPlaying = false } }
}

// ====================================================================== Barra lateral

@Composable
private fun Sidebar(modifier: Modifier) {
    var creating by remember { mutableStateOf(false) }
    var making by remember { mutableStateOf(false) }
    var filling by remember { mutableStateOf<Folders.Folder?>(null) }
    val c = Nav.slim
    var finding by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    val f = if (finding && !c) find.trim().lowercase() else ""
    Column(modifier) {
        Column(Modifier.weight(1f).fillMaxWidth().panel()) {
            Row(Modifier.padding(start = if (c) 18.dp else 12.dp, end = 10.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Tocar el icono pliega o despliega la barra (como en Spotify)
                HoverIcon(Ico.QueueMusic, if (c) tr("Desplegar biblioteca") else tr("Plegar biblioteca"), size = 22.dp) { Nav.toggleSidebar() }
                if (!c) {
                Spacer(Modifier.width(4.dp))
                Text(tr("Tu biblioteca"), color = TextMain, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false)
                HoverIcon(Ico.Search, tr("Buscar en tu biblioteca"), size = 19.dp, active = finding) { finding = !finding; find = "" }
                Box {
                    var addMenu by remember { mutableStateOf(false) }
                    HoverIcon(Ico.Add, tr("Crear o importar"), size = 20.dp) { addMenu = true }
                    androidx.compose.material3.DropdownMenu(addMenu, { addMenu = false }, containerColor = MenuColor, border = MenuEdge) {
                        androidx.compose.material3.DropdownMenuItem({ Text(tr("Nueva playlist"), color = TextMain) }, onClick = { addMenu = false; creating = true })
                        androidx.compose.material3.DropdownMenuItem({ Text(tr("Nueva carpeta"), color = TextMain) }, onClick = { addMenu = false; making = true })
                        androidx.compose.material3.DropdownMenuItem({ Text(tr("Nueva playlist inteligente"), color = TextMain) }, onClick = { addMenu = false; Nav.smart = com.agomm.music.Smart.new() })
                        androidx.compose.material3.DropdownMenuItem({ Text(tr("Importar de Spotify, YouTube, Deezer o Apple Music"), color = TextMain) }, onClick = { addMenu = false; Nav.showImport = true })
                    }
                }
                }
            }
            if (!c) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val some = com.agomm.music.Discs.all.any { !it.isList }
                if (!some && Nav.libraryFilter == 2) Nav.libraryFilter = 0
                listOfNotNull("Playlists", tr("Artistas"), tr("Álbumes").takeIf { some }).forEachIndexed { i, label ->
                    val sel = Nav.libraryFilter == i
                    val bgc by animateColorAsState(if (sel) Color.White else Color.White.copy(alpha = 0.08f), tween(200))
                    Text(label, color = if (sel) Color.Black else TextMain, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(bgc).clickable { Nav.libraryFilter = i }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
                if (Nav.libraryFilter == 0) {
                    Spacer(Modifier.weight(1f))
                    Box {
                        var choosing by remember { mutableStateOf(false) }
                        HoverIcon(Ico.SwapVert, tr("Orden: {0}", com.agomm.music.Settings.listOrder.label.lowercase()), size = 18.dp, active = com.agomm.music.Settings.listOrder != com.agomm.music.ListOrder.RECENT) { choosing = true }
                        androidx.compose.material3.DropdownMenu(choosing, { choosing = false }, containerColor = MenuColor, border = MenuEdge) {
                            com.agomm.music.ListOrder.entries.forEach { o ->
                                androidx.compose.material3.DropdownMenuItem({ Text(o.label, color = if (o == com.agomm.music.Settings.listOrder) Green else TextMain) }, onClick = { choosing = false; com.agomm.music.Settings.changeListOrder(o) })
                            }
                        }
                    }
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus).typing(),
                    decorationBox = { inner ->
                        Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.09f)).padding(horizontal = 14.dp, vertical = 9.dp)) {
                            if (find.isEmpty()) Text(tr("Buscar en tu biblioteca"), color = TextSub, fontSize = 14.sp)
                            inner()
                        }
                    }
                )
            }
            val listState = rememberLazyListState()
            // Al coger canciones salen las playlists, aunque estuvieras viendo los artistas
            val artists = Nav.libraryFilter == 1 && !SongDrag.active
            val albums = Nav.libraryFilter == 2 && !SongDrag.active
            ScrollColumn(Modifier.weight(1f).padding(horizontal = 8.dp).scrollWhileDragging(listState), state = listState) {
                if (f.isEmpty() && !albums) item {
                    Box(Modifier.dropSongs("liked", onDrop = ::likeDropped)) { LibraryItem(tr("Tus me gusta"), tr("Playlist · ") + songsLabel(LibraryStore.liked.size), Nav.screen == Screen.Liked, compact = c, cover = { PlaylistCover(emptyList(), Modifier.fillMaxSize(), liked = true) }) {
                        Nav.go(Screen.Liked)
                    } }
                }
                if (albums) {
                    val mine = com.agomm.music.Discs.all.filter { !it.isList && (f.isEmpty() || com.agomm.music.SongList.matches(f, it.name, it.artist)) }
                    discRows(mine, c)
                    if (mine.isEmpty()) item { Text(tr("Nada con «{0}»", find), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
                } else if (artists) {
                    if (com.agomm.music.Followed.artists.isEmpty()) item {
                        Text(tr("Sigue artistas desde su página y aparecerán aquí."), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    }
                    items(com.agomm.music.Followed.artists.filter { com.agomm.music.SongList.matches(f, it.name) }, key = { "f" + it.channelId }) { a ->
                        LibraryItem(a.name, tr("Artista"), Nav.screen == Screen.ArtistView(a.channelId, a.name), compact = c, round = true, cover = { Thumb(a.thumbnailUrl, Modifier.fillMaxSize(), 30.dp) }) {
                            Nav.go(Screen.ArtistView(a.channelId, a.name))
                        }
                    }
                } else {
                if (f.isEmpty()) item {
                    val fr = com.agomm.music.Friends; val live = fr.list.filter { it.live }; val n = fr.fresh
                    LibraryItem(tr("Amigos"), when {
                        n > 0 -> if (n == 1) tr("1 novedad") else tr("{0} novedades", n)
                        live.isNotEmpty() -> live.first().shown + " · " + live.first().song!!.title
                        else -> tr("Qué escuchan y qué os mandáis")
                    }, Nav.screen == Screen.Friends, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFF573A0), Color(0xFFC7A6FF)))), contentAlignment = Alignment.Center) {
                            if (n > 0) Text(if (n > 9) "9+" else "$n", color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Bold) else Icon(Ico.Person, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.Friends) }
                }
                if (f.isEmpty()) item {
                    val jam = com.agomm.music.Jam.room
                    LibraryItem("Jam", if (jam == null) tr("La cola entre todos") else (if (jam.members.size == 1) tr("1 persona") else tr("{0} personas", jam.members.size)) + " · " + (if (com.agomm.music.Jam.hosting) tr("lo has creado tú") else "de ${jam.host}"), Nav.screen == Screen.Jam, compact = c, playing = jam != null, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFE0527A)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.Group, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.Jam) }
                }
                if (f.isEmpty() && com.agomm.music.Account.email != null) item {
                    LibraryItem("Blend", tr("Tus gustos y los de un amigo"), Nav.screen == Screen.Blend, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF7358FF), Color(0xFF27A6C9)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.Shuffle, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.Blend) }
                }
                if (f.isEmpty()) item {
                    LibraryItem(tr("Descargas"), tr("Sin conexión · ") + songsLabel(com.agomm.music.Downloads.music.size), Nav.screen == Screen.Downloads, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF148A08), Color(0xFF1ED760)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.DownloadForOffline, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.Downloads) }
                }
                if (f.isEmpty() && com.agomm.music.LocalMusic.folder != null) item {
                    LaunchedEffect(com.agomm.music.LocalMusic.folder) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.agomm.music.LocalMusic.load() } }
                    LibraryItem(tr("Música de este PC"), tr("Sin conexión · ") + songsLabel(com.agomm.music.LocalMusic.songs?.size ?: 0), Nav.screen == Screen.Files, compact = c, cover = { LocalCover(Modifier.fillMaxSize(), 26.dp) }) { Nav.go(Screen.Files) }
                }
                if (f.isEmpty()) item {
                    LibraryItem(tr("Pódcasts"), com.agomm.music.podcastsLabel(), Nav.screen == Screen.Podcasts, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF6A3BA8), Color(0xFFB5479A)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.Mic, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }) { Nav.go(Screen.Podcasts) }
                }
                if (f.isEmpty()) item {
                    val saved = com.agomm.music.Stations.mine.size
                    LibraryItem(tr("Radio en directo"), if (saved == 0) tr("Busca una emisora") else if (saved == 1) tr("1 emisora guardada") else tr("{0} emisoras guardadas", saved), Nav.screen == Screen.Radio, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0F5C7A), Color(0xFF2BA6A0)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.Radio, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }) { Nav.go(Screen.Radio) }
                }
                val moments = com.agomm.music.Moments.all().size
                if (f.isEmpty() && moments > 0) item {
                    LibraryItem(tr("Tus momentos"), if (moments == 1) tr("1 momento guardado") else tr("{0} momentos guardados", moments), Nav.moments, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFB3541E), Color(0xFFE8A33D)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.Bookmark, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }) { Nav.moments = true }
                }
                if (f.isEmpty()) item {
                    LibraryItem(tr("Escuchado recientemente"), tr("Historial"), Nav.screen == Screen.History, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF1E3264), Color(0xFF477D95)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.History, null, tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }) { Nav.go(Screen.History) }
                }
                // Las fijadas, aunque estén en una carpeta; al buscar salen todas seguidas
                val pins = com.agomm.music.Pins.all(); val all = com.agomm.music.Settings.listOrder.sort(LibraryStore.playlists, { it.name }, { it.songs.size })
                val top = if (f.isEmpty()) com.agomm.music.Pins.first(LibraryStore.playlists.filter { LibraryStore.cloudId(it.id) in pins }) { LibraryStore.cloudId(it.id) } else emptyList()
                items(top, key = { "t" + it.id }) { PlaylistItem(it, c, pinned = true) }
                // Las carpetas, con sus playlists dentro
                val placed = Folders.placed()
                if (f.isEmpty()) Folders.all.forEach { d ->
                    val inside = all.filter { placed[LibraryStore.cloudId(it.id)] == d.id }
                    val open = d.id in Nav.openFolders
                    item(key = "d" + d.id) { FolderItem(d, inside, open, c) }
                    if (open) items(inside, key = { it.id }) { PlaylistItem(it, c, inside = true) }
                }
                // Busca en el nombre y también en las canciones de dentro
                val shownLists = all.filter { p ->
                    if (f.isEmpty()) p !in top && placed[LibraryStore.cloudId(p.id)] == null else com.agomm.music.SongList.matches(f, p.name) || p.songs.any { com.agomm.music.SongList.matches(f, it.title, it.artist) }
                }
                val smart = com.agomm.music.Smart.all.filter { f.isEmpty() || com.agomm.music.SongList.matches(f, it.name) }
                items(smart, key = { "smart" + it.id }) { r ->
                    var menu by remember { mutableStateOf(false) }
                    Box(Modifier.rightClick { menu = true }) {
                        LibraryItem(r.name, tr("Playlist inteligente"), Nav.screen == Screen.SmartView(r.id), compact = c, cover = { SmartCover(Modifier.fillMaxSize()) }, playing = Player.isPlaying && Player.queueSource == r.name) { Nav.go(Screen.SmartView(r.id)) }
                        SmartMenu(r, menu) { menu = false }
                    }
                }
                val discs = com.agomm.music.Discs.all.filter { f.isEmpty() || com.agomm.music.SongList.matches(f, it.name, it.artist) }
                discRows(discs, c)
                if (shownLists.isEmpty() && smart.isEmpty() && discs.isEmpty() && f.isNotEmpty()) item { Text(tr("Nada con «{0}»", find), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
                items(shownLists, key = { it.id }) { PlaylistItem(it, c) }
                val deleted = com.agomm.music.Trash.all.size
                if (f.isEmpty() && deleted > 0) item(key = "trash") {
                    LibraryItem(tr("Eliminadas hace poco"), com.agomm.music.listsLabel(deleted), Nav.trash, compact = c, cover = {
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2C2C2C), Color(0xFF4A4A4A)))), contentAlignment = Alignment.Center) {
                            Icon(Ico.Delete, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }) { Nav.trash = true }
                }
                }
            }
            com.agomm.music.Updater.ready?.let { v ->
                HoverRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), selected = true, onClick = { com.agomm.music.Updater.restart() }) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ico.SystemUpdateAlt, tr("Actualizar"), tint = Green)
                        if (!c) {
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(tr("AgommMusic {0} está lista", v), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(tr("Pulsa para reiniciar y actualizar"), color = TextSub, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            DeviceChip(c)
        }
    }
    if (creating) {
        NameDialog(tr("Nueva playlist"), "", onDismiss = { creating = false }) {
            val id = LibraryStore.createPlaylist(it)
            creating = false
            Nav.go(Screen.PlaylistView(id))
        }
    }
    if (making) NameDialog(tr("Nueva carpeta"), "", onDismiss = { making = false }) {
        making = false
        val d = Folders.create(it)
        Nav.toggleFolder(d.id)
        filling = d
    }
    filling?.let { FolderListsDialog(it) { filling = null } }
}

/** Una playlist en la barra; con el botón derecho se elige su carpeta. */
@Composable
private fun PlaylistItem(p: com.agomm.music.Playlist, compact: Boolean, inside: Boolean = false, pinned: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = if (inside && !compact) 18.dp else 0.dp).dropSongs((if (pinned) "t" else "p") + p.id) { addSongsTo(p, it); Nav.pick.clear() }.dragList(p).rightClick { menu = true }) {
        LibraryItem(p.name, tr("Playlist · ") + songsLabel(p.songs.size), Nav.screen == Screen.PlaylistView(p.id), compact = compact, cover = { PlaylistCover(p.face, Modifier.fillMaxSize()) }, playing = Player.queueSource == p.name && Player.isPlaying, end = { if (pinned) Icon(Ico.PushPin, null, tint = Green, modifier = Modifier.padding(start = 6.dp, end = 10.dp).size(14.dp).graphicsLayer { rotationZ = 45f }) }) {
            Nav.go(Screen.PlaylistView(p.id))
        }
        FolderMenu(menu, p.id, full = true) { menu = false }
    }
}

/** Mete la playlist en la carpeta, con «Deshacer». */
private fun moveToFolder(p: com.agomm.music.Playlist, d: Folders.Folder) {
    val id = LibraryStore.cloudId(p.id) ?: return
    val before = Folders.placed()[id]
    if (before == d.id) return
    Folders.put(id, d.id)
    Nav.toast(tr("«{0}» está en {1}", p.name, d.name)) { Folders.put(id, before) }
}

/** Una carpeta: al pulsarla se despliega. */
@Composable
private fun FolderItem(d: Folders.Folder, inside: List<com.agomm.music.Playlist>, open: Boolean, compact: Boolean) {
    var menu by remember { mutableStateOf(false) }
    // Con canciones cogidas, parándose un momento encima se abre para soltarlas en una de dentro
    val key = "d" + d.id
    LaunchedEffect(SongDrag.over == key) { if (SongDrag.over == key && !open) { kotlinx.coroutines.delay(550); Nav.toggleFolder(d.id) } }
    Box(Modifier.dropSongs(key, onList = { p -> moveToFolder(p, d) }) {}.rightClick { menu = true }) {
        // Plegada, se nota que dentro está lo que suena o lo que tienes abierto
        val here = !open && inside.any { Nav.screen == Screen.PlaylistView(it.id) }
        LibraryItem(d.name, tr("Carpeta · {0}", com.agomm.music.listsLabel(inside.size)), here, compact, cover = { FolderCover(open) }, playing = !open && Player.isPlaying && inside.any { it.name == Player.queueSource }, end = { hovered ->
            if (hovered || menu) HoverIcon(Ico.MoreHoriz, tr("Más opciones"), size = 18.dp) { menu = true }
            Icon(if (open) Ico.KeyboardArrowDown else Ico.KeyboardArrowRight, null, tint = TextSub, modifier = Modifier.size(20.dp))
        }) { Nav.toggleFolder(d.id) }
        FolderOptions(d, menu) { menu = false }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.rightClick(action: () -> Unit) = onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, androidx.compose.ui.input.pointer.PointerEventPass.Initial) { if (it.buttons.isSecondaryPressed) action() }

@Composable
private fun LibraryItem(title: String, subtitle: String, selected: Boolean, compact: Boolean = false, round: Boolean = false, cover: @Composable () -> Unit, playing: Boolean = false, end: @Composable (hovered: Boolean) -> Unit = {}, onClick: () -> Unit) {
    HoverRow(Modifier.fillMaxWidth(), selected = selected, onClick = onClick) { hovered ->
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp).clip(if (round) CircleShape else RoundedCornerShape(12.dp))) { cover() }
            if (compact) return@Row
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = if (playing) Green else TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = TextSub, fontSize = 13.sp, maxLines = 1)
            }
            if (playing) Equalizer()
            end(hovered)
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
                Icon(Ico.PhoneAndroid, null, tint = if (LinkServer.isLinked) Green else TextSub)
                if (online) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(Green))
            }
            if (compact) return@Row
            Spacer(Modifier.width(12.dp))
            Column {
                Text(if (LinkServer.isLinked) LinkServer.deviceName!! else tr("Vincular móvil"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (!LinkServer.isLinked) tr("Mando del PC y «Escuchar en el PC»")
                    else if (online) tr("Conectado") else if (LinkServer.lastSync > 0) tr("Hace {0}", ago(now - LinkServer.lastSync)) else tr("Abre AgommMusic en el móvil"),
                    color = TextSub, fontSize = 12.sp
                )
            }
        }
    }
}

// ====================================================================== Reproductor

@Composable
private fun PlayerBar() = androidx.compose.foundation.layout.BoxWithConstraints {
    // Con la ventana pequeña, más sitio a la derecha: si no, los dos últimos botones se quedaban fuera
    val edge = if (maxWidth < 1120.dp) 0.37f else 0.3f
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
                        val face = Modifier.size(62.dp).shadow(10.dp, RoundedCornerShape(8.dp)).pointerHoverIcon(PointerIcon.Hand).clickable { Nav.nowPlaying = true }
                        if (com.agomm.music.Stations.isOne(s.id)) StationLogo(s.thumbnailUrl, face, 8.dp) else Thumb(s.thumbnailUrl, face)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.widthIn(max = 220.dp)) {
                            Text(s.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            ArtistLink(s.artist, TextSub, 12.sp, s.id)
                        }
                        Spacer(Modifier.width(8.dp))
                        val liked = LibraryStore.isLiked(s.id)
                        LikeButton(liked, 18.dp) { toggleLike(s) }
                    }
                } else Spacer(Modifier.height(56.dp))
            }
        }
        // Centro: controles + progreso
        Column(Modifier.weight(0.7f - edge), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val episode = com.agomm.music.Podcasts.isEpisode(Player.current?.id)
                val fm = com.agomm.music.Stations.isOne(Player.current?.id) // de la radio no hay nada que barajar ni que repetir
                if (fm) Unit else if (episode) JumpButton(-15) else ShuffleButton(Player.shuffle, 20.dp, smart = Player.smartShuffle) { Player.cycleShuffle() }
                ControlIcon(Ico.SkipPrevious, tr("Anterior"), 28.dp) { Player.previous() }
                PlayCircleButton(Player.isPlaying, 40.dp, loading = Player.isLoading && Player.isPlaying) { Player.toggle() }
                ControlIcon(Ico.SkipNext, tr("Siguiente"), 28.dp) { Player.next() }
                if (fm) Unit else if (episode) JumpButton(30) else RepeatButton(Player.repeat, 20.dp) { Player.cycleRepeat() }
            }
            if (com.agomm.music.Stations.isOne(Player.current?.id)) OnAir(Modifier.padding(top = 4.dp).fillMaxWidth(), small = true)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                var preview by remember { mutableStateOf<Float?>(null) }
                val dur = Player.durationMs
                val pos = preview?.let { (it * dur).toLong() } ?: Player.positionMs
                Text(formatTime(pos), color = TextSub, fontSize = 11.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(if (dur >= 3_600_000) 48.dp else 40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Spacer(Modifier.width(8.dp))
                WaveSeekBar(
                    if (dur > 0) Player.positionMs.toFloat() / dur else 0f, dur, Player.isPlaying,
                    Modifier.weight(1f), loading = Player.isLoading && Player.isPlaying,
                    onPreview = { preview = it },
                    onSeek = { if (dur > 0) Player.seek((it * dur).toLong()) }
                )
                Spacer(Modifier.width(8.dp))
                Text(formatTime(dur), color = TextSub, fontSize = 11.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(if (dur >= 3_600_000) 48.dp else 40.dp))
            }
        }
        // Derecha: letra, cola, volumen
        Row(Modifier.weight(edge), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (LinkServer.isLinked && Player.current != null) {
                HoverIcon(Ico.SendToPhone, tr("Continuar en el móvil"), size = 19.dp, active = LinkServer.pendingHandoff != null) {
                    if (com.agomm.music.LocalMusic.isOne(Player.current?.id)) Nav.toast(tr("Es un archivo de este PC: no puede seguir en el móvil"))
                    else if (LinkServer.handOffToPhone()) Nav.toast(tr("Abre AgommMusic en el móvil y seguirá justo aquí"))
                }
            }
            ChaptersButton()
            SpeedButton()
            PracticeButton(always = false)
            SleepTimerButton()
            HoverIcon(Ico.GraphicEq, tr("Ecualizador"), size = 20.dp, active = com.agomm.music.Equalizer.enabled) { Nav.showEqualizer = true }
            HoverIcon(Ico.Lyrics, tr("Letra"), size = 18.dp, active = Nav.side == SidePanel.Lyrics) { Nav.toggleSide(SidePanel.Lyrics) }
            HoverIcon(Ico.QueueMusic, tr("Cola"), size = 20.dp, active = Nav.side == SidePanel.Queue) { Nav.toggleSide(SidePanel.Queue) }
            CastButton()
            HoverIcon(
                if (Player.muted || Player.volume == 0f) Ico.VolumeOff else Ico.VolumeUp,
                tr("Volumen"), size = 20.dp, modifier = Modifier.wheelVolume()
            ) { Player.toggleMute() }
            ThinSlider(if (com.agomm.music.Casting.active) com.agomm.music.Casting.volume else if (Player.muted) 0f else Player.volume, Modifier.weight(1f, fill = false).widthIn(max = 110.dp).wheelVolume(), onChange = { Player.changeVolume(it) }, onCommit = { Player.changeVolume(it) })
            HoverIcon(Ico.PictureInPictureAlt, tr("Minirreproductor"), size = 18.dp) { Nav.miniPlayer = true }
            HoverIcon(Ico.OpenInFull, tr("Pantalla completa"), size = 18.dp) { if (Player.current != null) Nav.nowPlaying = true }
        }
    }
}

/** La rueda del ratón encima sube o baja el volumen. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.wheelVolume() = onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll) { e ->
    val y = e.changes.firstOrNull()?.scrollDelta?.y ?: 0f
    val now = if (com.agomm.music.Casting.active) com.agomm.music.Casting.volume else if (Player.muted) 0f else Player.volume
    if (y != 0f) Player.changeVolume(now - y.coerceIn(-1f, 1f) * 0.05f)
    e.changes.forEach { it.consume() }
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
            Icon(if (Player.isPlaying) Ico.Pause else Ico.PlayArrow, tr("Reproducir"), tint = Color.Black, modifier = Modifier.size(24.dp))
        }
    }
}

// ====================================================================== Letra y cola

@Composable
private fun LyricsPanel() {
    val song = Player.current
    val lyrics by rememberLyrics(song)
    var adjusting by remember { mutableStateOf(false) }
    val color = animatedCoverColor(song?.thumbnailUrl, song?.let { colorFor(it.artist) } ?: Elevated)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.5f))))) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Letra"), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            lyrics?.takeIf { it.isSynced }?.let { l -> HoverIcon(Ico.Share, tr("Compartir la letra"), size = 20.dp) { song?.let { shareLyricNow(it, l) } } }
            if (lyrics != null) HoverIcon(Ico.Tune, tr("Ajustar la letra"), tint = if (adjusting) TextMain else TextMain.copy(alpha = 0.6f), size = 20.dp) { adjusting = !adjusting }
            SoundIcon(lyrics, TextMain)
            HoverIcon(Ico.DeskLyrics, if (DeskLyrics.on) tr("Quitar la letra del escritorio") else tr("Letra en el escritorio"), tint = if (DeskLyrics.on) TextMain else TextMain.copy(alpha = 0.6f), size = 20.dp) { DeskLyrics.turn(!DeskLyrics.on) }
            if (lyrics != null && com.agomm.music.LyricsTranslator.offered) HoverIcon(Ico.Translate, if (com.agomm.music.LyricsTranslator.on) tr("Quitar la traducción") else tr("Traducir la letra"), tint = if (com.agomm.music.LyricsTranslator.on) TextMain else TextMain.copy(alpha = 0.6f), size = 20.dp) { com.agomm.music.LyricsTranslator.turn(!com.agomm.music.LyricsTranslator.on) }
        }
        val l = lyrics
        if (adjusting && song != null && l != null) LyricsAdjust(song, l.isSynced, { Player.durationMs / 1000f }, Green, { Nav.toast(it) }, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp))
        if (song == null || l == null) {
            Text(if (song == null) tr("Pon una canción") else tr("Buscando la letra…"), color = TextMain.copy(alpha = 0.7f), modifier = Modifier.padding(20.dp))
            return@Column
        }
        if (!l.isSynced) {
            val plainState = androidx.compose.foundation.lazy.rememberLazyListState()
            WithScrollbar(plainState, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.smoothWheel(plainState).padding(horizontal = 20.dp), state = plainState) {
                    item { Text(l.plain, color = TextMain, fontSize = 20.sp * LyricsSize.scale, fontWeight = FontWeight.Bold, lineHeight = 30.sp * LyricsSize.scale) }
                }
            }
            return@Column
        }
        LyricsView(l, remember { LyricsClock() }, remember(LyricsSize.scale) { sideLyrics(LyricsSize.scale) }, Modifier.fillMaxSize().padding(horizontal = 20.dp), onHold = { shareLyric(song, l, it) }) { Player.seek(it) }
    }
}

private fun sideLyrics(scale: Float) = LyricsLook(androidx.compose.ui.text.TextStyle(fontFamily = Figtree, fontSize = 23.sp * scale, lineHeight = 29.sp * scale, fontWeight = FontWeight.ExtraBold), gap = 18.dp * scale, anchor = 0.3f)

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
    var find by remember { mutableStateOf("") }
    val hits = remember(q, idx, find) { com.agomm.music.SongList.where(q.drop(idx + 1), find).take(100) }
    var saving by remember { mutableStateOf(false) }
    if (saving) NameDialog(tr("Guardar la cola en una playlist"), Player.queueSource.ifBlank { tr("Mi cola") }, { saving = false }) { name ->
        val songs = Player.queue.drop(Player.index.coerceAtLeast(0)).filter { !com.agomm.music.Podcasts.isEpisode(it.id) }
        LibraryStore.addManyToPlaylist(LibraryStore.createPlaylist(name), songs)
        Nav.toast(tr("Creada «") + name + "»")
        saving = false
    }
    val listState = rememberLazyListState()
    LaunchedEffect(find.isBlank()) { listState.scrollToItem(0) }
    val reorder = sh.calvin.reorderable.rememberReorderableLazyListState(listState) { from, to ->
        val fi = keys.indexOf(from.key as? String)
        val ti = keys.indexOf(to.key as? String)
        if (fi >= 0 && ti >= 0) Player.moveInQueue(idx + 1 + fi, idx + 1 + ti)
    }
    ScrollColumn(Modifier.fillMaxSize().padding(8.dp).dropSongs("cola") { Player.addToQueue(it); Nav.pick.clear(); Nav.toast(if (it.size == 1) tr("Añadida a la cola") else tr("A la cola: {0}", songsLabel(it.size))) }, state = listState) {
        item {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Cola"), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                // Cuánta música queda y hasta qué hora
                val upcoming = remember(q, idx) { q.drop(idx + 1) }; val lengths by com.agomm.music.Lengths.changed.collectAsState()
                LaunchedEffect(upcoming) { com.agomm.music.Lengths.learn(upcoming.take(300)) }
                val left = remember(upcoming, lengths, Player.repeat) {
                    if (upcoming.isEmpty()) null else if (Player.repeat != Player.Repeat.OFF) com.agomm.music.Lengths.total(upcoming)?.let { com.agomm.music.spanLabel(it) }
                    else com.agomm.music.Lengths.left(upcoming, (Player.durationMs - Player.positionMs).coerceAtLeast(0))
                }
                left?.let { Text(it, color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp)) }
            }
        }
        if (find.isNotEmpty() || q.size - idx - 1 >= com.agomm.music.SongList.FIND_FROM) item(key = "find") { SearchPill(find, { find = it }, Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 4.dp, bottom = 4.dp), tr("Buscar en la cola")) }
        // Buscando no se arrastra: cada una se puede poner la siguiente
        if (find.isNotBlank()) {
            itemsIndexed(hits) { _, (at, s) -> QueueRow(s, false, onRemove = { Player.removeFromQueue(idx + 1 + at) }, onNext = { Player.moveInQueue(idx + 1 + at, idx + 1); find = "" }) { Player.jumpTo(idx + 1 + at) } }
            if (hits.isEmpty()) item { Text(tr("Nada en la cola coincide con «{0}»", find.trim()), color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(12.dp)) }
            return@ScrollColumn
        }
        if (idx in q.indices) {
            item { Text(tr("Sonando ahora"), color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            item { QueueRow(q[idx], true) {} }
        }
        Player.was?.let { w ->
            item(key = "before") {
                HoverRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), onClick = { Player.playBefore() }) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ico.History, null, tint = Green, modifier = Modifier.size(20.dp))
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(tr("Volver a «{0}»", w.name), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tr("Sigue con {0}, por {1}", w.song.title, com.agomm.music.formatTime(w.ms)), color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (idx + 1 < q.size) {
            item {
                Text(
                    if (Player.queueSource.isNotBlank()) tr("A continuación de: {0}", Player.queueSource) else tr("A continuación"),
                    color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
            item {
                Row(Modifier.padding(horizontal = 12.dp)) {
                    listOf<Pair<String, () -> Unit>>(
                        tr("Vaciar cola") to { Nav.toast(tr("Cola vacía"), Player.clearUpcoming()) },
                        tr("Guardar en una playlist") to { saving = true }
                    ).forEach { (label, action) ->
                        Text(label, color = TextSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = action).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
            itemsIndexed(upcoming, key = { i, _ -> keys[i] }) { i, s ->
                ReorderableItem(reorder, key = keys[i]) { dragging ->
                    val elev by androidx.compose.animation.core.animateDpAsState(if (dragging) 10.dp else 0.dp)
                    Row(
                        Modifier.shadow(elev, RoundedCornerShape(6.dp)).background(if (dragging) Elevated else Color.Transparent, RoundedCornerShape(6.dp)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Ico.DragIndicator, tr("Arrastrar"), tint = TextSub.copy(alpha = 0.5f),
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
private fun QueueRow(s: com.agomm.music.Song, current: Boolean, onRemove: (() -> Unit)? = null, onNext: (() -> Unit)? = null, onClick: () -> Unit) {
    HoverRow(Modifier.fillMaxWidth(), onClick = onClick) { hovered ->
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(s.thumbnailUrl, Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = if (current) Green else TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Añadida por el aleatorio inteligente
                    if (s.id in Player.smartIds) {
                        Icon(Ico.AutoAwesome, tr("Recomendada"), tint = Green, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    ArtistLink(s.artist, TextSub, 12.sp, s.id)
                }
            }
            if (onNext != null) HoverIcon(Ico.PlaylistPlay, tr("Que suene la siguiente"), size = 18.dp, onClick = onNext)
            if (onRemove != null && hovered) HoverIcon(Ico.Close, tr("Quitar de la cola"), size = 16.dp, onClick = onRemove)
        }
    }
}

/** Los avisos, en su propia capa: cada uno se crea al salir y queda por encima del diálogo que hubiera (detrás, «Deshacer» lo cerraba). */
@Composable
internal fun Toasts() = androidx.compose.runtime.key(Nav.toastTurn) {
    val seen = remember { androidx.compose.animation.core.MutableTransitionState(false) }
    seen.targetState = Nav.toast != null
    val up = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.roundToPx() }
    if (seen.currentState || seen.targetState) androidx.compose.ui.window.Popup(Alignment.BottomCenter, androidx.compose.ui.unit.IntOffset(0, -up)) {
        AnimatedVisibility(seen, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Green), verticalAlignment = Alignment.CenterVertically) {
                Text(Nav.toast.orEmpty(), color = Color.Black, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
                if (Nav.undo != null) {
                    Text(
                        Nav.undoLabel, color = Color.Black, fontWeight = FontWeight.Black,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { Nav.doUndo() }.background(Color.Black.copy(alpha = 0.12f)).padding(horizontal = 22.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

/** Los álbumes guardados, en la barra. */
private fun androidx.compose.foundation.lazy.LazyListScope.discRows(discs: List<com.agomm.music.Discs.Disc>, c: Boolean) {
    items(discs, key = { "disc" + it.id }) { d ->
        var menu by remember { mutableStateOf(false) }
        val to = Screen.AlbumView(d.src, d.name, d.cover, d.artist)
        Box(Modifier.rightClick { menu = true }) {
            LibraryItem(d.name, d.about, Nav.screen == to, compact = c, cover = { Thumb(d.cover, Modifier.fillMaxSize(), 0.dp) }, playing = Player.isPlaying && Player.queueSource == d.name) { Nav.go(to) }
            androidx.compose.material3.DropdownMenu(menu, { menu = false }, containerColor = MenuColor, border = MenuEdge) {
                androidx.compose.material3.DropdownMenuItem({ Text(tr("Quitar de Tu biblioteca"), color = TextMain) }, onClick = { menu = false; removeDisc(d) })
            }
        }
    }
}
