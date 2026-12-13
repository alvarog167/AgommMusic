package com.example.mussicbrave.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.FollowedArtist
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.ArtistPage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import com.example.mussicbrave.AlbumInfo
import com.example.mussicbrave.ArtistSummary
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Song
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.staggeredEnter
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.SectionTitle
import com.example.mussicbrave.ui.components.SongRow
import com.example.mussicbrave.ui.components.SongRowSkeleton
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.components.shimmer
import com.example.mussicbrave.ui.theme.SpotifyBackground
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

private sealed class ArtistLoad {
    data object Loading : ArtistLoad()
    data object Error : ArtistLoad()
    data class Loaded(val page: ArtistPage, val summary: ArtistSummary?) : ArtistLoad()
}

@Composable
fun ArtistScreen(
    artist: MusicCollection.Artist,
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    followed: FollowedArtists,
    bottomPadding: Dp
) {
    var retry by remember { mutableIntStateOf(0) }
    val load by produceState<ArtistLoad>(ArtistLoad.Loading, artist.key, retry) {
        value = ArtistLoad.Loading
        var summary = artist.summary
        val channelId = artist.channelId ?: summary?.channelId ?: run {
            summary = YouTubeRepository.search(artist.name).artist
            summary?.channelId
        }
        val page = channelId?.let { YouTubeRepository.artist(it) }
        value = if (page != null) ArtistLoad.Loaded(page, summary) else ArtistLoad.Error
    }

    val loaded = load as? ArtistLoad.Loaded
    val name = loaded?.page?.name?.ifBlank { null } ?: artist.summary?.name ?: artist.name
    val avatar = loaded?.page?.avatarUrl ?: artist.summary?.avatarUrl
    val accent = rememberDominantColor(avatar, Color(0xFF404040))

    // Populares: las canciones destacadas de la búsqueda, o lo último del canal
    val popular: List<Song> = remember(loaded) {
        loaded?.let { l ->
            val n = l.page.name.ifBlank { l.summary?.name ?: artist.name }
            YouTubeRepository.fixForArtist(l.summary?.topSongs?.takeIf { it.size >= 3 } ?: l.page.latest, n)
        }.orEmpty()
    }
    var showAllPopular by remember { mutableStateOf(false) }

    // Toda la música del artista: se carga en segundo plano y la lista se va llenando
    val channelId = loaded?.page?.channelId
    var allSongs by remember(artist.key) { mutableStateOf<List<Song>>(emptyList()) }
    var allProgress by remember(artist.key) { mutableStateOf(0 to 0) }
    var allDone by remember(artist.key) { mutableStateOf(false) }
    var releases by remember(artist.key) { mutableStateOf<List<AlbumInfo>>(emptyList()) }
    // "A los fans también les gusta" (artistas parecidos, de YouTube Music)
    val context = androidx.compose.ui.platform.LocalContext.current
    val similar by produceState(emptyList<com.example.mussicbrave.recommend.RelatedArtist>(), channelId) {
        if (channelId != null) {
            com.example.mussicbrave.recommend.YouTubeMusic.init(context)
            value = com.example.mussicbrave.recommend.YouTubeMusic.artistReleases(channelId)?.similar.orEmpty()
        }
    }
    LaunchedEffect(channelId) {
        if (channelId == null) return@LaunchedEffect
        releases = YouTubeRepository.artistReleases(channelId)
        val fixName = loaded?.page?.name?.ifBlank { null } ?: artist.name
        val result = YouTubeRepository.artistAllSongs(channelId) { partial, done, total ->
            allSongs = YouTubeRepository.fixForArtist(partial, fixName)
            allProgress = done to total
        }
        allSongs = YouTubeRepository.fixForArtist(result, fixName)
        allDone = true
    }
    val source = name

    val listState = rememberLazyListState()
    val headerPx = with(LocalDensity.current) { 300.dp.toPx() }
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / headerPx).coerceIn(0f, 1f)
        }
    }
    val rawOffset by remember {
        derivedStateOf { if (listState.firstVisibleItemIndex > 0) headerPx else listState.firstVisibleItemScrollOffset.toFloat() }
    }

    val isThisSource = controller.source == source && controller.currentSong != null &&
        popular.any { it.id == controller.currentSong?.id }
    val playPopular: () -> Unit = {
        when {
            isThisSource -> controller.togglePlayPause()
            popular.isNotEmpty() -> actions.play(popular, if (controller.shuffle) popular.indices.random() else 0, source)
        }
    }

    Box(Modifier.fillMaxSize().background(SpotifyBackground)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomPadding),
            modifier = Modifier.fillMaxSize()
        ) {
            // Cabecera con la foto del artista a lo ancho y el nombre encima
            item(key = "header") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = rawOffset * 0.5f
                                val scale = 1f + collapse * 0.15f
                                scaleX = scale
                                scaleY = scale
                                alpha = 1f - collapse * 0.7f
                            }
                    ) {
                        if (avatar != null) {
                            Artwork(avatar, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
                        } else {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .then(if (load is ArtistLoad.Loading) Modifier.shimmer() else Modifier.background(accent))
                            )
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.25f),
                                    0.5f to Color.Transparent,
                                    1f to SpotifyBackground
                                )
                            )
                    )
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .graphicsLayer { alpha = 1f - collapse }
                    ) {
                        Text("Artista", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            name,
                            color = Color.White,
                            fontSize = if (name.length > 16) 36.sp else 48.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = if (name.length > 16) 40.sp else 52.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    val subs = loaded?.page?.subscribers?.ifBlank { null } ?: artist.summary?.subtitle.orEmpty()
                    if (subs.isNotBlank()) {
                        Text(subs, color = SpotifyTextSecondary, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayCircleButton(isPlaying = isThisSource && controller.isPlaying, onClick = playPopular)
                        Spacer(Modifier.width(10.dp))
                        IconButton(onClick = { controller.cycleShuffle() }) {
                            com.example.mussicbrave.ui.components.ShuffleGlyph(controller.shuffle, controller.smartShuffle, SpotifyTextSecondary, 28.dp)
                        }
                        IconButton(onClick = { popular.firstOrNull()?.let { actions.openCollection(MusicCollection.Radio(it)) } }) {
                            Icon(Icons.Default.Radio, "Radio del artista", tint = SpotifyTextSecondary, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        loaded?.page?.let { page ->
                            val following = followed.isFollowing(page.channelId)
                            val borderColor by animateColorAsState(
                                if (following) SpotifyGreen else Color.White.copy(alpha = 0.6f),
                                label = "followBorder"
                            )
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .border(1.dp, borderColor, RoundedCornerShape(50))
                                    .bounceClick(0.9f) {
                                        followed.toggle(FollowedArtist(page.name.ifBlank { name }, page.channelId, page.avatarUrl ?: avatar))
                                    }
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            ) {
                                AnimatedContent(following, label = "followText") { isFollowing ->
                                    Text(
                                        if (isFollowing) "Siguiendo" else "Seguir",
                                        color = if (isFollowing) SpotifyGreen else Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            when (val state = load) {
                ArtistLoad.Loading -> items(6) { SongRowSkeleton() }
                ArtistLoad.Error -> item(key = "error") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.CloudOff, null, tint = SpotifyTextSecondary, modifier = Modifier.size(48.dp))
                        Text(
                            "No se ha podido cargar el perfil de $name",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Box(
                            Modifier
                                .bounceClick(0.93f) { retry++ }
                                .clip(RoundedCornerShape(50))
                                .background(Color.White)
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            Text("Reintentar", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                is ArtistLoad.Loaded -> {
                    val page = state.page
                    if (popular.isNotEmpty()) {
                        item(key = "popular-title") { SectionTitle("Populares") }
                        val shown = if (showAllPopular) popular.take(10) else popular.take(5)
                        itemsIndexed(shown, key = { _, s -> "pop-${s.id}" }) { index, song ->
                            SongRow(
                                song = song,
                                isCurrent = controller.currentSong?.id == song.id,
                                isPlaying = controller.isPlaying,
                                isLiked = library.isLiked(song.id),
                                onClick = { actions.play(popular, popular.indexOf(song), source) },
                                onMore = { actions.showSongOptions(song, null) },
                                modifier = Modifier.animateItem(),
                                number = index + 1
                            )
                        }
                        if (popular.size > 5) {
                            item(key = "popular-more") {
                                Text(
                                    if (showAllPopular) "Ver menos" else "Ver más",
                                    color = SpotifyTextSecondary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .clip(RoundedCornerShape(50))
                                        .bounceClick(0.93f) { showAllPopular = !showAllPopular }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                        .animateContentSize()
                                )
                            }
                        }
                    }

                    // ---- Todas las canciones
                    item(key = "all-title") {
                        Row(
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Todas las canciones",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 21.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (allSongs.isNotEmpty()) {
                                Text("${allSongs.size}", color = SpotifyTextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (!allDone) {
                            val (done, total) = allProgress
                            Row(
                                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = SpotifyGreen,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (total > 0) "Cargando discografía… $done de $total lanzamientos" else "Buscando toda su música…",
                                    color = SpotifyTextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                    val allPreview = allSongs.take(8)
                    itemsIndexed(allPreview, key = { _, s -> "all-${s.id}" }) { index, song ->
                        SongRow(
                            song = song,
                            isCurrent = controller.currentSong?.id == song.id,
                            isPlaying = controller.isPlaying,
                            isLiked = library.isLiked(song.id),
                            onClick = { actions.play(allSongs, index, "Todo de ${page.name}") },
                            onMore = { actions.showSongOptions(song, null) },
                            modifier = Modifier.animateItem().staggeredEnter(index),
                            number = index + 1
                        )
                    }
                    if (allSongs.isNotEmpty()) {
                        item(key = "all-button") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(50))
                                        .bounceClick(0.94f) {
                                            actions.openCollection(
                                                MusicCollection.ArtistAllSongs(page.name.ifBlank { name }, page.channelId, page.avatarUrl ?: avatar)
                                            )
                                        }
                                        .padding(horizontal = 22.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        if (allDone) "Ver las ${allSongs.size} canciones" else "Ver todas las canciones",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }

                    val discography = releases.ifEmpty { page.albums }
                    if (discography.isNotEmpty()) {
                        item(key = "albums-title") { SectionTitle("Discografía · ${discography.size}") }
                        item(key = "albums") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(discography, key = { it.playlistId }) { album ->
                                    AlbumCard(
                                        title = album.title,
                                        subtitle = album.subtitle,
                                        onClick = {
                                            actions.openCollection(
                                                MusicCollection.YtPlaylist(album.playlistId, album.title, album.thumbnailUrl, album.subtitle, page.name)
                                            )
                                        }
                                    ) {
                                        Artwork(album.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (page.latest.isNotEmpty()) {
                        item(key = "latest-title") { SectionTitle("Lo más reciente") }
                        item(key = "latest") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                itemsIndexed(page.latest, key = { _, s -> "latest-${s.id}" }) { index, song ->
                                    AlbumCard(
                                        title = song.title,
                                        subtitle = song.artist,
                                        onClick = { actions.play(page.latest, index, "Lo más reciente de ${page.name}") }
                                    ) {
                                        Artwork(song.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (page.playlists.isNotEmpty()) {
                        item(key = "pl-title") { SectionTitle("Playlists de ${page.name}") }
                        item(key = "pls") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(page.playlists, key = { it.playlistId }) { pl ->
                                    AlbumCard(
                                        title = pl.title,
                                        subtitle = pl.subtitle,
                                        onClick = {
                                            actions.openCollection(
                                                MusicCollection.YtPlaylist(pl.playlistId, pl.title, pl.thumbnailUrl, "Playlist", page.name)
                                            )
                                        }
                                    ) {
                                        Artwork(pl.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (similar.isNotEmpty()) {
                        item(key = "similar-title") { SectionTitle("A los fans también les gusta") }
                        item(key = "similar") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(similar, key = { "sim-${it.channelId}" }) { a ->
                                    ArtistCircle(
                                        name = a.name,
                                        imageUrl = a.thumbnailUrl,
                                        onClick = { actions.openCollection(MusicCollection.Artist(a.name, a.channelId)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Barra superior
        val barColor = lerp(accent, Color.Black, 0.55f)
        Row(
            Modifier
                .fillMaxWidth()
                .background(barColor.copy(alpha = collapse))
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = actions.back) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f * (1f - collapse))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
                }
            }
            Text(
                name,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        alpha = ((collapse - 0.6f) / 0.4f).coerceIn(0f, 1f)
                        translationY = (1f - alpha) * 12.dp.toPx()
                    }
            )
            AnimatedVisibility(
                visible = collapse > 0.85f && popular.isNotEmpty(),
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                PlayCircleButton(
                    isPlaying = isThisSource && controller.isPlaying,
                    onClick = playPopular,
                    size = 42.dp,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
        }
    }
}
