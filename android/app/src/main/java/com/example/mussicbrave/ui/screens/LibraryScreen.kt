package com.example.mussicbrave.ui.screens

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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.GradientCover
import com.example.mussicbrave.ui.components.DownloadsCover
import com.example.mussicbrave.ui.components.LocalDownloadedIds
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

@Composable
fun LibraryScreen(
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    followed: FollowedArtists,
    gridState: LazyGridState,
    bottomPadding: Dp
) {
    var filter by rememberSaveable { mutableIntStateOf(-1) } // -1 ninguno, 0 playlists, 1 canciones, 2 artistas
    var gridMode by rememberSaveable { mutableStateOf(false) }
    var addPressedCount by remember { mutableIntStateOf(0) }
    val addRotation by animateFloatAsState(addPressedCount * 90f, label = "addRotation")
    val scrolled by remember { derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 } }
    val headerColor by animateColorAsState(if (scrolled) Color(0xFF181818) else SpotifyBackground, label = "libHeader")

    val downloadedCount = LocalDownloadedIds.current.size
    val entries = remember(library.version, filter, downloadedCount, followed.artists) {
        buildList {
            if (filter == 2) {
                followed.artists.forEach { a ->
                    add(LibraryEntry("artist-${a.channelId}", a.name, "Artista", false, MusicCollection.Artist(a.name, a.channelId), avatarUrl = a.avatarUrl))
                }
                return@buildList
            }
            add(LibraryEntry("liked", "Tus me gusta", "Playlist · ${songsLabel(library.liked.size)}", true, MusicCollection.Liked))
            if (downloadedCount > 0) {
                add(LibraryEntry("downloads", "Descargas", "Sin conexión · ${songsLabel(downloadedCount)}", true, MusicCollection.Downloads))
            }
            if (filter != 0) {
                add(LibraryEntry("history", "Escuchado recientemente", "Historial · ${songsLabel(library.history.size)}", true, MusicCollection.History))
            }
            if (filter == -1) {
                followed.artists.forEach { a ->
                    add(LibraryEntry("artist-${a.channelId}", a.name, "Artista", false, MusicCollection.Artist(a.name, a.channelId), avatarUrl = a.avatarUrl))
                }
            }
            if (filter != 1) {
                library.playlists.forEach { p ->
                    add(
                        LibraryEntry(
                            "pl-${p.id}", p.name, "Playlist · ${songsLabel(p.songsCount)}", false,
                            MusicCollection.UserPlaylist(p.id, p.name), p
                        )
                    )
                }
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
                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = SpotifyTextSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Tu biblioteca",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = actions.goToSearch) {
                    Icon(Icons.Default.Search, "Buscar", tint = SpotifyTextSecondary, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = {
                    addPressedCount++
                    actions.createPlaylist()
                }) {
                    Icon(
                        Icons.Default.Add, "Crear playlist", tint = SpotifyTextSecondary,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer { rotationZ = addRotation }
                    )
                }
            }
            Row(
                Modifier.padding(bottom = 12.dp),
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
                        Icon(Icons.Default.Close, "Quitar filtro", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                AnimatedVisibility(visible = filter == -1 || filter == 0, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    SpotifyChip("Playlists", filter == 0, { filter = if (filter == 0) -1 else 0 })
                }
                AnimatedVisibility(visible = filter == -1 || filter == 1, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                    SpotifyChip("Canciones", filter == 1, { filter = if (filter == 1) -1 else 1 })
                }
                AnimatedVisibility(
                    visible = followed.artists.isNotEmpty() && (filter == -1 || filter == 2),
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally()
                ) {
                    SpotifyChip("Artistas", filter == 2, { filter = if (filter == 2) -1 else 2 })
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(if (gridMode) 3 else 1),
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
                    Icon(Icons.Default.SwapVert, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Recientes", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { gridMode = !gridMode }) {
                        AnimatedContent(
                            targetState = gridMode,
                            transitionSpec = { (scaleIn() + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
                            label = "gridToggle"
                        ) { grid ->
                            Icon(
                                if (grid) Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                                if (grid) "Ver como lista" else "Ver como cuadrícula",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            items(entries, key = { it.key }) { entry ->
                val onClick = { actions.openCollection(entry.collection) }
                val onLong = entry.playlist?.let { p -> { actions.showPlaylistOptions(p) } }
                if (gridMode) {
                    Column(
                        Modifier
                            .animateItem()
                            .bounceCombinedClick(0.95f, onLongClick = onLong, onClick = onClick)
                    ) {
                        EntryCover(entry, library, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(12.dp))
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
                        EntryCover(entry, library, Modifier.size(54.dp), RoundedCornerShape(12.dp))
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
                                        Icons.Default.PushPin, null, tint = SpotifyGreen,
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
                        Text("Crea tu primera playlist", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Es muy fácil, te ayudaremos.",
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
                            Text("Crear playlist", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryCover(entry: LibraryEntry, library: LibraryState, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)) {
    when (entry.collection) {
        MusicCollection.Liked -> LikedCover(modifier, shape)
        MusicCollection.Downloads -> DownloadsCover(modifier, shape)
        MusicCollection.History -> GradientCover(
            listOf(Color(0xFF1E3264), Color(0xFF477D95)),
            Icons.Default.History,
            modifier,
            shape
        )
        is MusicCollection.UserPlaylist -> MosaicCover(library.covers[entry.collection.id].orEmpty(), modifier, shape)
        is MusicCollection.Mix -> MixCover(entry.collection.category, modifier.clip(shape))
        is MusicCollection.Artist -> Artwork(entry.avatarUrl, modifier, CircleShape)
        else -> MosaicCover(emptyList(), modifier, shape)
    }
}
