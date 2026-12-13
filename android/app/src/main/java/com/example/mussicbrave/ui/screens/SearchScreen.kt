package com.example.mussicbrave.ui.screens

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.filled.History
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.horizontalScroll
import com.example.mussicbrave.ui.theme.SpotifyGreen
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Categories
import com.example.mussicbrave.MusicCategory
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Song
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.ArtistSummary
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.SearchState
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.SongRow
import com.example.mussicbrave.ui.components.SongRowSkeleton
import com.example.mussicbrave.ui.components.UserAvatar
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.enterAnimation
import com.example.mussicbrave.ui.theme.SpotifyElevated
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    state: SearchState,
    bottomPadding: Dp
) {
    val keyboard = LocalSoftwareKeyboardController.current

    // Sugerencias casi al instante mientras se escribe
    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.isEmpty() || q == state.lastQuery) {
            state.suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(120)
        state.suggestions = YouTubeRepository.suggestions(q)
    }

    // Búsqueda automática con "debounce" mientras se escribe
    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.length < 2) {
            state.isLoading = false
            if (q.isEmpty()) {
                state.results = emptyList()
                state.artist = null
                state.lastQuery = ""
            }
            return@LaunchedEffect
        }
        if (q == state.lastQuery) return@LaunchedEffect
        delay(450)
        state.isLoading = true
        // A la vez: YouTube (artista, playlists, vídeos) y YouTube Music (canciones oficiales,
        // con título limpio y portada cuadrada). Estas van primero, como en Spotify.
        val (result, music) = coroutineScope {
            val web = async { YouTubeRepository.search(q) }
            val ytm = async {
                runCatching { com.example.mussicbrave.recommend.YouTubeMusic.searchSongs(q) }.getOrDefault(emptyList())
            }
            web.await() to ytm.await()
        }
        val clean = music.map { it.song }
        val norm = { t: String -> t.lowercase().filter(Char::isLetterOrDigit) }
        val cleanIds = clean.map { it.id }.toSet()
        val cleanTitles = clean.map { norm(it.title) }.filter { it.length >= 3 }
        // Los vídeos que son la misma canción que una oficial ya mostrada, fuera (evita duplicados)
        val rest = result.songs.filter { v -> v.id !in cleanIds && cleanTitles.none { norm(v.title).contains(it) } }
        state.results = clean + rest
        state.artist = result.artist
        state.playlists = result.playlists
        state.lastQuery = q
        state.isLoading = false
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                Modifier.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UserAvatar(Modifier.bounceClick(0.9f, actions.openSettings))
                Spacer(Modifier.width(12.dp))
                Text("Buscar", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            }
            // Búsqueda por voz (reconocimiento de voz de Google, en español)
            val voiceLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
            ) { result ->
                val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    state.query = text
                    state.addRecent(text)
                }
            }
            val voiceIntent = remember {
                android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres escuchar?")
            }
            SearchField(
                value = state.query,
                onVoice = { runCatching { voiceLauncher.launch(voiceIntent) } },
                onValueChange = { state.query = it },
                onSearch = { keyboard?.hide() },
                onClear = {
                    state.query = ""
                    state.results = emptyList()
                    state.artist = null
                    state.lastQuery = ""
                }
            )
            Spacer(Modifier.height(12.dp))
        }

        val mode = when {
            state.query.trim().length < 2 -> 0
            state.isLoading || state.lastQuery != state.query.trim() -> 1
            state.results.isEmpty() && state.artist == null -> 2
            else -> 3
        }

        AnimatedContent(
            targetState = mode,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
            label = "searchMode"
        ) { m ->
            when (m) {
                0 -> BrowseGrid(actions, state, bottomPadding)
                1 -> if (state.suggestions.isNotEmpty()) {
                    SuggestionList(state.query, state.suggestions) { suggestion ->
                        keyboard?.hide()
                        state.query = suggestion
                    }
                } else {
                    Column { repeat(8) { SongRowSkeleton() } }
                }
                2 -> EmptyResults(state.query)
                else -> {
                    val shown = remember { state.results }
                    val artist = remember { state.artist }
                    val playlists = remember { state.playlists }
                    // Al usar un resultado, guardamos la búsqueda en "recientes"
                    val recordingActions = remember(actions) {
                        actions.copy(
                            play = { songs, index, source ->
                                state.addRecent(state.query)
                                // Solo la canción elegida: al acabar sigue el autoplay con canciones
                                // del mismo artista y estilo (no el resto de resultados de la búsqueda)
                                val chosen = songs.getOrNull(index)
                                if (chosen != null) actions.play(listOf(chosen), 0, source)
                                else actions.play(songs, index, source)
                            },
                            openCollection = { collection ->
                                state.addRecent(state.query)
                                actions.openCollection(collection)
                            }
                        )
                    }
                    SearchResults(shown, artist, playlists, controller, library, recordingActions, bottomPadding)
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onVoice: (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF1F1F1F))
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
            cursorBrush = SolidColor(SpotifyGreen),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("¿Qué te apetece escuchar?", color = SpotifyTextSecondary, fontSize = 15.sp)
                    }
                    inner()
                }
            }
        )
        AnimatedVisibility(visible = value.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            IconButton(onClick = onClear) {
                Icon(Icons.Default.Close, "Borrar", tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp))
            }
        }
        if (onVoice != null) {
            AnimatedVisibility(visible = value.isEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(onClick = onVoice) {
                    Icon(Icons.Default.Mic, "Buscar por voz", tint = SpotifyTextSecondary)
                }
            }
        }
    }
}

@Composable
private fun BrowseGrid(actions: AppActions, state: SearchState, bottomPadding: Dp) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (state.recent.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.padding(top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Búsquedas recientes",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Borrar",
                        color = SpotifyTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { state.clearRecent() }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            item(key = "recent-chips", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    Modifier.animateItem().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.recent.take(10).forEach { text ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF1F1F1F))
                                .clickable { state.query = text }
                                .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text, color = Color.White, fontSize = 14.sp, maxLines = 1, softWrap = false)
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).clickable { state.removeRecent(text) },
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.Close, "Quitar", tint = SpotifyTextSecondary, modifier = Modifier.size(14.dp)) }
                        }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "Explorar todo",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
            )
        }
        itemsIndexed(Categories) { index, category ->
            CategoryTile(
                category = category,
                onClick = { actions.openCollection(MusicCollection.Mix(category)) },
                modifier = Modifier.enterAnimation("cat-${category.title}", index)
            )
        }
    }
}

/** Tarjeta de género con la portada inclinada en la esquina, como en Spotify. */
@Composable
private fun CategoryTile(category: MusicCategory, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(112.dp)
            .bounceClick(0.95f, onClick)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(category.color, category.color.copy(alpha = 0.6f))))
    ) {
        Text(
            category.title,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 2,
            modifier = Modifier
                .padding(12.dp)
                .width(140.dp)
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 14.dp, y = 8.dp)
                .rotate(25f)
                .size(76.dp)
                .shadow(8.dp, RoundedCornerShape(4.dp))
        ) {
            // Portada: la fija si la hay; si no, la de la primera canción del género en YouTube Music
            // (se guarda en caché, así que solo se pide una vez por semana)
            val cover by androidx.compose.runtime.produceState(category.coverUrl, category.title) {
                if (value == null) {
                    value = runCatching {
                        com.example.mussicbrave.recommend.YouTubeMusic.searchSongs(category.searchQuery).firstOrNull()?.song?.thumbnailUrl
                    }.getOrNull()
                }
            }
            if (cover != null) {
                Artwork(cover, Modifier.fillMaxSize(), RoundedCornerShape(4.dp))
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.25f))
                )
            }
        }
    }
}

@Composable
private fun EmptyResults(query: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 64.dp, start = 32.dp, end = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.SearchOff, null, tint = SpotifyTextSecondary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "No se han encontrado resultados para \"${query.trim()}\"",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Comprueba la ortografía o prueba con otras palabras.",
            color = SpotifyTextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SearchResults(
    results: List<Song>,
    artist: ArtistSummary?,
    playlists: List<com.example.mussicbrave.AlbumInfo>,
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    bottomPadding: Dp
) {
    val source = "Búsqueda"
    LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding), modifier = Modifier.fillMaxSize()) {
        if (artist != null) {
            item(key = "top-title") { ResultHeader("Resultado principal") }
            item(key = "artist-${artist.channelId}") {
                ArtistResultCard(artist) {
                    actions.openCollection(MusicCollection.Artist(artist.name, artist.channelId, artist))
                }
            }
        } else {
            // Durante la animación de salida la lista puede llegar vacía: no hay nada que dibujar
            val top = results.firstOrNull() ?: return@LazyColumn
            item(key = "top-title") { ResultHeader("Resultado principal") }
            item(key = "top-${top.id}") { TopSongCard(top, results, controller, actions, source) }
        }
        if (playlists.isNotEmpty()) {
            item(key = "pl-title") { ResultHeader("Playlists", top = 24.dp) }
            item(key = "pl-row") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(playlists.take(10), key = { it.playlistId }) { pl ->
                        AlbumCard(
                            title = pl.title,
                            subtitle = pl.subtitle,
                            size = 132.dp,
                            onClick = {
                                actions.openCollection(
                                    MusicCollection.YtPlaylist(pl.playlistId, pl.title, pl.thumbnailUrl, pl.subtitle)
                                )
                            }
                        ) {
                            Artwork(pl.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                        }
                    }
                }
            }
        }
        if (results.isEmpty()) return@LazyColumn
        item(key = "songs-title") { ResultHeader("Canciones", top = 24.dp) }
        itemsIndexed(results, key = { i, s -> "r-$i-${s.id}" }) { index, song ->
            SongRow(
                song = song,
                isCurrent = controller.currentSong?.id == song.id,
                isPlaying = controller.isPlaying,
                isLiked = library.isLiked(song.id),
                onClick = { actions.play(results, index, source) },
                onMore = { actions.showSongOptions(song, null) },
                modifier = Modifier.enterAnimation("res-${song.id}-$index", index),
                number = index + 1
            )
        }
    }
}

@Composable
private fun ResultHeader(text: String, top: Dp = 4.dp) {
    Text(
        text,
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        modifier = Modifier.padding(start = 16.dp, top = top, bottom = 12.dp)
    )
}

@Composable
private fun ArtistResultCard(artist: ArtistSummary, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1F1F1F))
            .bounceClick(0.97f, onClick)
            .padding(16.dp)
            .enterAnimation("artist-${artist.channelId}")
    ) {
        Artwork(artist.avatarUrl, Modifier.size(96.dp), CircleShape)
        Spacer(Modifier.height(14.dp))
        Text(
            artist.name,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text("Artista", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            if (artist.subtitle.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(artist.subtitle, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TopSongCard(
    top: Song,
    results: List<Song>,
    controller: PlayerController,
    actions: AppActions,
    source: String
) {
    val isCurrent = controller.currentSong?.id == top.id
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1F1F1F))
            .bounceClick(0.97f) { actions.play(results, 0, source) }
            .padding(16.dp)
            .enterAnimation("top-${top.id}")
    ) {
        Column {
            Artwork(top.thumbnailUrl, Modifier.size(92.dp), RoundedCornerShape(6.dp))
            Spacer(Modifier.height(14.dp))
            Text(
                top.title,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 64.dp)
            )
            Text("Canción · ${top.artist}", color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1)
        }
        PlayCircleButton(
            isPlaying = isCurrent && controller.isPlaying,
            onClick = {
                if (isCurrent) controller.togglePlayPause() else actions.play(results, 0, source)
            },
            modifier = Modifier.align(Alignment.BottomEnd),
            size = 50.dp
        )
    }
}

/** Sugerencias mientras se escribe: lo ya escrito en gris y el resto en negrita. */
@Composable
private fun SuggestionList(query: String, suggestions: List<String>, onPick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(suggestions, key = { _, s -> s }) { index, suggestion ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onPick(suggestion) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .enterAnimation("sugg-$suggestion", index),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(16.dp))
                val typed = query.trim()
                Text(
                    buildAnnotatedString {
                        if (suggestion.startsWith(typed, ignoreCase = true)) {
                            withStyle(SpanStyle(color = SpotifyTextSecondary)) { append(suggestion.take(typed.length)) }
                            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(suggestion.drop(typed.length)) }
                        } else {
                            withStyle(SpanStyle(color = Color.White)) { append(suggestion) }
                        }
                    },
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.AutoMirrored.Filled.CallMade,
                    null,
                    tint = SpotifyTextSecondary,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = -90f }
                )
            }
        }
    }
}
