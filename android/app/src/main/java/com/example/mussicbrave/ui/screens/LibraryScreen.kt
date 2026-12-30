package com.example.mussicbrave.ui.screens

import com.example.mussicbrave.ui.columns
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.listsLabel
import com.example.mussicbrave.podcastsLabel
import com.example.mussicbrave.Folders
import com.example.mussicbrave.Pins
import com.example.mussicbrave.ListOrder
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.ui.FolderCover
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.GradientCover
import com.example.mussicbrave.ui.components.DownloadsCover
import com.example.mussicbrave.ui.components.LocalDownloadedSongs
import com.example.mussicbrave.ui.components.LikedCover
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.components.SpotifyChip
import com.example.mussicbrave.ui.components.UserAvatar
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.bounceCombinedClick
import com.example.mussicbrave.ui.theme.SpotifyBackground
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

private data class LibraryEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val pinned: Boolean,
    val collection: MusicCollection,
    val playlist: Playlist? = null,
    val avatarUrl: String? = null
)

private fun entryOf(p: Playlist, pinned: Boolean = false) = LibraryEntry("pl-${p.id}", p.name, tr("Playlist · {0}", songsLabel(p.songsCount)), pinned, MusicCollection.UserPlaylist(p.id, p.name), p)

/** En cuadrícula o en lista; en las carpetas, igual que fuera. */
private var gridMode by mutableStateOf(false)
/** En qué orden salen las playlists. */
private var listOrder by mutableStateOf(ListOrder.RECENT)
private var looked = false

private fun looks(c: android.content.Context) = c.getSharedPreferences("library_ui", android.content.Context.MODE_PRIVATE)
/** Cómo la dejaste la última vez. */
private fun recall(c: android.content.Context) {
    if (looked) return
    looked = true
    gridMode = looks(c).getBoolean("grid", false); listOrder = ListOrder.entries.getOrElse(looks(c).getInt("order", 0)) { ListOrder.RECENT }
}

@Composable
fun LibraryScreen(
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    followed: FollowedArtists,
    gridState: LazyGridState,
    bottomPadding: Dp
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { recall(context) }
    var filter by rememberSaveable { mutableIntStateOf(-1) } // -1 ninguno, 0 playlists, 1 canciones, 2 artistas
    var addPressedCount by remember { mutableIntStateOf(0) }
    val addRotation by animateFloatAsState(addPressedCount * 90f, label = "addRotation")
    val scrolled by remember { derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 } }
    val headerColor by animateColorAsState(if (scrolled) Color(0xFF181818) else SpotifyBackground, label = "libHeader")

    val downloadedCount = LocalDownloadedSongs.current.size
    val podcasts = if (Podcasts.followed.isEmpty() && Podcasts.started.isEmpty() && Podcasts.kept.isEmpty()) null else podcastsLabel()
    val moments = com.example.mussicbrave.Moments.all().size
    val deleted = com.example.mussicbrave.Trash.all.size
    val folders = Folders.all; val placed = Folders.placed(); val pins = Pins.all()
    val radios = com.example.mussicbrave.Stations.mine.size
    val smart = remember(com.example.mussicbrave.Extras.version) { com.example.mussicbrave.Smart.all }
    val discs = remember(com.example.mussicbrave.Extras.version) { com.example.mussicbrave.Discs.all }
    val filesContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { if (com.example.mussicbrave.LocalMusic.allowed(filesContext)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mussicbrave.LocalMusic.load(filesContext) } }
    val files = com.example.mussicbrave.LocalMusic.songs?.size ?: 0
    val entries = remember(library.version, smart, discs, files, filter, downloadedCount, followed.artists, podcasts, radios, moments, deleted, folders, placed, pins, listOrder) {
        buildList {
            if (filter == 2) {
                followed.artists.forEach { a ->
                    add(LibraryEntry("artist-${a.channelId}", a.name, tr("Artista"), false, MusicCollection.Artist(a.name, a.channelId), avatarUrl = a.avatarUrl))
                }
                return@buildList
            }
            fun disc(d: com.example.mussicbrave.Discs.Disc) = LibraryEntry("disc-${d.id}", d.name, d.about, false, MusicCollection.YtPlaylist(d.src, d.name, d.cover, "", d.artist), avatarUrl = d.cover)
            if (filter == 3) { discs.filter { !it.isList }.forEach { add(disc(it)) }; return@buildList }
            add(LibraryEntry("liked", tr("Tus me gusta"), tr("Playlist · {0}", songsLabel(library.liked.size)), true, MusicCollection.Liked))
            if (downloadedCount > 0) {
                add(LibraryEntry("downloads", tr("Descargas"), tr("Sin conexión · {0}", songsLabel(downloadedCount)), true, MusicCollection.Downloads))
            }
            if (filter != 0 && filter != 1 && files > 0) add(LibraryEntry("local", tr("Música de este móvil"), tr("Sin conexión · {0}", songsLabel(files)), true, MusicCollection.Local))
            if (filter != 0 && filter != 1 && podcasts != null) add(LibraryEntry("podcasts", tr("Pódcasts"), podcasts, true, MusicCollection.Podcasts))
            if (filter != 0 && filter != 1 && radios > 0) add(LibraryEntry("radio", tr("Radio en directo"), if (radios == 1) tr("1 emisora guardada") else tr("{0} emisoras guardadas", radios), true, MusicCollection.Live))
            if (filter != 1 && moments > 0) add(LibraryEntry("moments", tr("Tus momentos"), if (moments == 1) tr("1 momento guardado") else tr("{0} momentos guardados", moments), true, MusicCollection.Moments))
            if (filter != 0) {
                add(LibraryEntry("history", tr("Escuchado recientemente"), tr("Historial · {0}", songsLabel(library.history.size)), true, MusicCollection.History))
            }
            // Las que has fijado, aunque estén en una carpeta
            val top = if (filter == 1) emptyList() else Pins.first(library.playlists.filter { library.uids[it.id] in pins }) { library.uids[it.id] }
            top.forEach { add(entryOf(it, true)) }
            if (filter == -1) {
                followed.artists.forEach { a ->
                    add(LibraryEntry("artist-${a.channelId}", a.name, tr("Artista"), false, MusicCollection.Artist(a.name, a.channelId), avatarUrl = a.avatarUrl))
                }
            }
            if (filter != 1) {
                // Las de una carpeta salen dentro de ella
                val (loose, kept) = library.playlists.partition { placed[library.uids[it.id]] == null }
                folders.forEach { f ->
                    add(LibraryEntry("dir-${f.id}", f.name, tr("Carpeta · {0}", listsLabel(kept.count { placed[library.uids[it.id]] == f.id })), false, MusicCollection.Folder(f.id, f.name)))
                }
                smart.forEach { add(LibraryEntry("smart-${it.id}", it.name, tr("Playlist inteligente"), false, MusicCollection.Smart(it.id, it.name))) }
                discs.forEach { if (filter == -1 || it.isList) add(disc(it)) }
                listOrder.sort(loose, { it.name }, { it.songsCount }).forEach { if (it !in top) add(entryOf(it)) }
                if (deleted > 0) add(LibraryEntry("trash", tr("Eliminadas hace poco"), listsLabel(deleted), false, MusicCollection.Trash))
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(if (scrolled) 8.dp else 0.dp)
                .background(headerColor)
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(Modifier.bounceClick(0.9f, actions.openSettings))
                Spacer(Modifier.width(12.dp))
                Icon(Ico.QueueMusic, null, tint = SpotifyTextSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("Tu biblioteca"),
                    color = Color.White,
                    autoSize = TextAutoSize.StepBased(13.sp, 20.sp, 0.5.sp),
                    maxLines = 1,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = actions.goToSearch) {
                    Icon(Ico.Search, tr("Buscar"), tint = SpotifyTextSecondary, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = {
                    addPressedCount++
                    actions.createPlaylist()
                }) {
                    Icon(
                        Ico.Add, tr("Crear playlist"), tint = SpotifyTextSecondary,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer { rotationZ = addRotation }
                    )
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = filter != -1,
                    enter = expandHorizontally() + scaleIn(),
                    exit = shrinkHorizontally() + scaleOut()
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2A2A2A))
                            .bounceClick(0.85f) { filter = -1 },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Ico.Close, tr("Quitar filtro"), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                AnimatedVisibility(visible = filter == -1 || filter == 0, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    SpotifyChip("Playlists", filter == 0, { filter = if (filter == 0) -1 else 0 })
                }
                AnimatedVisibility(visible = filter == -1 || filter == 1, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    SpotifyChip(tr("Canciones"), filter == 1, { filter = if (filter == 1) -1 else 1 })
                }
                AnimatedVisibility(
                    visible = followed.artists.isNotEmpty() && (filter == -1 || filter == 2),
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    SpotifyChip(tr("Artistas"), filter == 2, { filter = if (filter == 2) -1 else 2 })
                }
                AnimatedVisibility(visible = (discs.any { !it.isList } && filter == -1) || filter == 3, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    SpotifyChip(tr("Álbumes"), filter == 3, { filter = if (filter == 3) -1 else 3 })
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(if (gridMode) columns(3, 160) else columns(1, 340)),
            state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(if (gridMode) 16.dp else 2.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "sort", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        var choosing by remember { mutableStateOf(false) }
                        Row(Modifier.clip(RoundedCornerShape(50)).bounceClick(0.95f) { choosing = true }.padding(vertical = 10.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Ico.SwapVert, tr("Cambiar el orden"), tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(listOrder.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        androidx.compose.material3.DropdownMenu(choosing, { choosing = false }, containerColor = com.example.mussicbrave.ui.theme.DialogColor) {
                            ListOrder.entries.forEach { o ->
                                androidx.compose.material3.DropdownMenuItem({ Text(o.label, color = if (o == listOrder) SpotifyGreen else Color.White) }, {
                                    choosing = false; listOrder = o; looks(context).edit().putInt("order", o.ordinal).apply()
                                })
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { gridMode = !gridMode; looks(context).edit().putBoolean("grid", gridMode).apply() }) {
                        AnimatedContent(
                            targetState = gridMode,
                            transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                            label = "gridToggle"
                        ) { grid ->
                            Icon(
                                if (grid) Ico.List else Ico.GridView,
                                if (grid) tr("Ver como lista") else tr("Ver como cuadrícula"),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            entries(entries, controller, library, actions)

            if (library.playlists.isEmpty() && filter != 1) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier
                            .animateItem()
                            .padding(top = 24.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1F1F1F))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(tr("Crea tu primera playlist"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("Es muy fácil, te ayudaremos."),
                            color = SpotifyTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        Box(
                            Modifier
                                .bounceClick(0.93f, actions.createPlaylist)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White)
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            Text(tr("Crear playlist"), color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.entries(entries: List<LibraryEntry>, controller: PlayerController, library: LibraryState, actions: AppActions) {
    items(entries, key = { it.key }) { entry ->
        val onClick = { actions.openCollection(entry.collection) }
        var menu by remember { mutableStateOf(false) }
        val discMenu: @Composable () -> Unit = { (entry.collection as? MusicCollection.YtPlaylist)?.disc?.let { d ->
            androidx.compose.material3.DropdownMenu(menu, { menu = false }, containerColor = com.example.mussicbrave.ui.theme.DialogColor) {
                androidx.compose.material3.DropdownMenuItem({ Text(tr("Quitar de Tu biblioteca"), color = Color.White) }, {
                    menu = false; com.example.mussicbrave.Discs.remove(d); actions.notify(tr("Quitado de Tu biblioteca")) { com.example.mussicbrave.Discs.save(d) }
                })
            }
        } }
        val onLong = entry.playlist?.let { p -> { actions.showPlaylistOptions(p) } }
            ?: (entry.collection as? MusicCollection.Folder)?.let { f -> { actions.showFolderOptions(Folders.Folder(f.id, f.name)) } }
            ?: (entry.collection as? MusicCollection.Smart)?.let { s -> { com.example.mussicbrave.Smart.get(s.id)?.let { actions.editSmart(it) } ?: Unit } }
            ?: (entry.collection as? MusicCollection.YtPlaylist)?.let { { menu = true } }
        if (gridMode) {
            Column(
                Modifier
                    .animateItem()
                    .bounceCombinedClick(0.95f, onLongClick = onLong, onClick = onClick)
            ) {
                Box { EntryCover(entry, library, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(12.dp)); discMenu() }
                Spacer(Modifier.height(6.dp))
                Text(entry.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.subtitle, color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Row(
                Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .bounceCombinedClick(0.98f, onLongClick = onLong, onClick = onClick)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isSource = controller.source == entry.collection.title && controller.currentSong != null
                Box { EntryCover(entry, library, Modifier.size(54.dp), RoundedCornerShape(12.dp)); discMenu() }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.title,
                        color = if (isSource) SpotifyGreen else Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (entry.pinned) {
                            Icon(
                                Ico.PushPin, null, tint = SpotifyGreen,
                                modifier = Modifier
                                    .size(13.dp)
                                    .graphicsLayer { rotationZ = 45f }
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(entry.subtitle, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1)
                    }
                }
                if (isSource && controller.isPlaying) {
                    com.example.mussicbrave.ui.components.EqualizerIcon(true, Modifier.padding(end = 8.dp))
                }
            }
        }
    }
}

/** Una carpeta, con las playlists que tiene dentro. */
@Composable
fun FolderScreen(id: String, controller: PlayerController, library: LibraryState, actions: AppActions, bottomPadding: Dp) {
    val folder = Folders.all.firstOrNull { it.id == id }
    if (folder == null) { LaunchedEffect(Unit) { actions.back() }; return } // la acabas de quitar, aquí o en otro aparato
    val placed = Folders.placed()
    val inside = listOrder.sort(library.playlists.filter { placed[library.uids[it.id]] == id }, { it.name }, { it.songsCount })
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(actions.back) { Icon(Ico.ArrowBack, tr("Atrás"), tint = Color.White) }
            Text(folder.name, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton({ actions.fillFolder(folder) }) { Icon(Ico.Add, tr("Elegir sus playlists"), tint = SpotifyTextSecondary) }
            IconButton({ actions.showFolderOptions(folder) }) { Icon(Ico.MoreHoriz, tr("Más opciones"), tint = SpotifyTextSecondary) }
        }
        if (inside.isEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
            FolderCover(Modifier.size(72.dp), RoundedCornerShape(18.dp), 34.dp)
            Text(tr("Aquí aún no hay ninguna playlist"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Box(Modifier.bounceClick(0.93f) { actions.fillFolder(folder) }.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 22.dp, vertical = 10.dp)) {
                Text(tr("Elegir playlists"), color = Color.Black, fontWeight = FontWeight.Bold)
            }
        } else LazyVerticalGrid(
            GridCells.Fixed(if (gridMode) columns(3, 160) else columns(1, 340)), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(if (gridMode) 16.dp else 2.dp)
        ) { entries(inside.map(::entryOf), controller, library, actions) }
    }
}

@Composable
private fun EntryCover(entry: LibraryEntry, library: LibraryState, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)) {
    when (entry.collection) {
        MusicCollection.Liked -> LikedCover(modifier, shape)
        MusicCollection.Downloads -> DownloadsCover(modifier, shape)
        MusicCollection.History -> GradientCover(
            listOf(Color(0xFF1E3264), Color(0xFF477D95)),
            Ico.History,
            modifier,
            shape
        )
        MusicCollection.Moments -> GradientCover(listOf(Color(0xFFB3541E), Color(0xFFE8A33D)), Ico.Bookmark, modifier, shape)
        MusicCollection.Trash -> GradientCover(listOf(Color(0xFF2C2C2C), Color(0xFF4A4A4A)), Ico.Delete, modifier, shape)
        MusicCollection.Podcasts -> GradientCover(listOf(Color(0xFF6A3BA8), Color(0xFFB5479A)), Ico.Mic, modifier, shape)
        MusicCollection.Live -> GradientCover(listOf(Color(0xFF0F5C7A), Color(0xFF2BA6A0)), Ico.Radio, modifier, shape)
        is MusicCollection.Folder -> FolderCover(modifier, shape)
        is MusicCollection.Smart -> com.example.mussicbrave.ui.SmartCover(modifier, shape)
        MusicCollection.Local -> GradientCover(listOf(Color(0xFFB3541E), Color(0xFF6A3BA8)), Ico.MusicNote, modifier, shape)
        is MusicCollection.UserPlaylist -> MosaicCover(library.covers[entry.collection.id].orEmpty(), modifier, shape)
        is MusicCollection.Mix -> MixCover(entry.collection.category, modifier.clip(shape))
        is MusicCollection.Artist -> Artwork(entry.avatarUrl, modifier, CircleShape)
        is MusicCollection.YtPlaylist -> Artwork(entry.avatarUrl, modifier, shape)
        else -> MosaicCover(emptyList(), modifier, shape)
    }
}
