package com.example.mussicbrave.ui.screens

import com.example.mussicbrave.ui.heard
import com.example.mussicbrave.ui.columns
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRequester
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.example.mussicbrave.SongList
import com.example.mussicbrave.LyricFind
import com.example.mussicbrave.SongLink
import com.example.mussicbrave.LinkImport
import com.example.mussicbrave.SpotifyImporter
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
    val context = androidx.compose.ui.platform.LocalContext.current
    var cloudFor by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }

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

    LaunchedEffect(state.lastQuery) {
        val q = state.lastQuery
        if (q == cloudFor) return@LaunchedEffect
        state.cloud = emptyList()
        if (q.length >= 2 && "http" !in q) state.cloud = com.example.mussicbrave.SoundCloud.search(q).orEmpty().map { it.song }
        cloudFor = q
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
        // Un enlace pegado: el de una canción, esa canción; el de una playlist, a importarla
        if ("http" in q) {
            val song = if (LinkImport.maybeSong(q)) { state.isLoading = true; LinkImport.song(q) { SongLink.fetch(context, it) } } else null
            if (song != null) {
                state.results = listOf(song); state.artist = null; state.playlists = emptyList(); state.albums = emptyList(); state.lastQuery = q; state.isLoading = false
                return@LaunchedEffect
            }
            state.isLoading = false
            if (YouTubeRepository.extractPlaylistId(q) != null || LinkImport.isLink(q) || SpotifyImporter.isSpotifyLink(q)) { state.query = ""; actions.importLink(q); return@LaunchedEffect }
        }
        state.isLoading = true
        suspend fun look() {
            // A la vez: YouTube (artista, playlists, vídeos) y YouTube Music (canciones oficiales,
            // con título limpio y portada cuadrada). Estas van primero, como en Spotify.
            val (result, music, discs) = coroutineScope {
                val web = async { YouTubeRepository.search(q) }
                val ytm = async {
                    runCatching { com.example.mussicbrave.recommend.YouTubeMusic.searchSongs(q) }.getOrDefault(emptyList())
                }
                val lps = async { kotlinx.coroutines.withTimeoutOrNull(4000) { runCatching { com.example.mussicbrave.recommend.YouTubeMusic.searchAlbums(q) }.getOrNull() }.orEmpty() }
                Triple(web.await(), ytm.await(), lps.await())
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
            state.albums = discs.distinctBy { it.first.browseId }.take(12).map { (r, about) -> com.example.mussicbrave.AlbumInfo(r.browseId, r.title, r.thumbnailUrl, about.split("•").map { it.trim() }.getOrNull(1).orEmpty()) }
            state.lastQuery = q
            state.isLoading = false
        }
        look()
        // YouTube frena la conexión: en cuanto deje, se busca sola
        repeat(3) { if (state.results.isEmpty() && state.artist == null && com.example.mussicbrave.YtRest.resting()) { com.example.mussicbrave.YtRest.pass(); look() } }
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
                Text(tr("Buscar"), style = MaterialTheme.typography.headlineMedium, color = Color.White)
            }
            // Hablando se busca; y si es una orden («pon…»), se cumple. Con el asistente encendido, con su burbuja
            val talkContext = androidx.compose.ui.platform.LocalContext.current
            val dictate = com.example.mussicbrave.ui.rememberListener({ actions.notify(tr("Este móvil no tiene reconocimiento de voz"), null) }) { said ->
                if (com.example.mussicbrave.Voice.isOrder(said.first(), com.example.mussicbrave.Lang.en)) actions.obey(said)
                else { state.query = said.first(); state.addRecent(said.first()) }
            }
            val field = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(state.focus) {
                if (!state.focus) return@LaunchedEffect
                delay(250) // cuando ya se ve la pantalla
                runCatching { field.requestFocus() }
                keyboard?.show()
                state.focus = false
            }
            SearchField(
                value = state.query,
                focus = field,
                onVoice = {
                    val assistant = com.example.mussicbrave.playback.Assistant
                    if (!assistant.on || !assistant.talk(talkContext) { state.query = it; state.addRecent(it) }) dictate()
                },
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

        val own = rememberOwnMatches(state.query, library)
        val mode = when {
            state.query.trim().length < 2 -> 0
            state.isLoading || state.lastQuery != state.query.trim() -> 1
            state.results.isEmpty() && state.artist == null && state.cloud.isEmpty() -> 2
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
                2 -> if (own.isEmpty) EmptyResults(state.query) else LazyColumn(contentPadding = PaddingValues(bottom = bottomPadding), modifier = Modifier.fillMaxSize()) {
                    restNote()
                    ownResults(own, controller, library, actions)
                }
                else -> {
                    val shown = remember { state.results }
                    val artist = remember { state.artist }
                    val playlists = remember { state.playlists }
                    val albums = remember { state.albums }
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
                    SearchResults(shown, state.cloud, artist, playlists, albums, own, controller, library, recordingActions, bottomPadding)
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
    focus: androidx.compose.ui.focus.FocusRequester,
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
        Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
            cursorBrush = SolidColor(SpotifyGreen),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f).focusRequester(focus),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(tr("Canción, artista o un trozo de la letra"), color = SpotifyTextSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
            }
        )
        AnimatedVisibility(visible = value.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            IconButton(onClick = onClear) {
                Icon(Ico.Close, tr("Borrar"), tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp))
            }
        }
        if (onVoice != null) {
            AnimatedVisibility(visible = value.isEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                IconButton(onClick = onVoice) {
                    Icon(Ico.Mic, tr("Buscar por voz"), tint = SpotifyTextSecondary)
                }
            }
        }
    }
}

@Composable
private fun BrowseGrid(actions: AppActions, state: SearchState, bottomPadding: Dp) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns(2, 210)),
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
                        tr("Búsquedas recientes"),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        tr("Borrar"),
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
                            ) { Icon(Ico.Close, tr("Quitar"), tint = SpotifyTextSecondary, modifier = Modifier.size(14.dp)) }
                        }
                    }
                }
            }
        }
        item(key = "podcasts", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.padding(top = 14.dp).fillMaxWidth().bounceClick(0.97f) { actions.openCollection(MusicCollection.Podcasts) }.clip(RoundedCornerShape(16.dp))
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF6A3BA8), Color(0xFFB5479A)))).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.Mic, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Pódcasts"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(tr("Busca, sigue los tuyos y sigue por donde ibas"), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }
        }
        item(key = "radio", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().bounceClick(0.97f) { actions.openCollection(MusicCollection.Live) }.clip(RoundedCornerShape(16.dp))
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF0F5C7A), Color(0xFF2BA6A0)))).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.Radio, null, tint = Color.White, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Radio en directo"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(tr("Tus emisoras de siempre, y guarda lo que suene"), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                tr("Explorar todo"),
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
        // Encima de la portada, y sin crecer tanto con la letra grande: «Entrenamiento» se partía por la mitad
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        Text(category.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (18f * minOf(scale, 1.1f) / scale).sp, maxLines = 2, modifier = Modifier.fillMaxWidth().padding(12.dp))
    }
}

/** Si faltan los resultados de YouTube porque está frenando la conexión, se dice: abajo solo sale lo tuyo y lo de SoundCloud. */
private fun androidx.compose.foundation.lazy.LazyListScope.restNote() {
    val why = com.example.mussicbrave.YtRest.why() ?: return
    item(key = "rest") { Text(why, color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
}

@Composable
private fun EmptyResults(query: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 64.dp, start = 32.dp, end = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Ico.SearchOff, null, tint = SpotifyTextSecondary, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            com.example.mussicbrave.YtRest.why() ?: tr("No se han encontrado resultados para \"{0}\"", query.trim()),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        if (!com.example.mussicbrave.YtRest.resting()) Text(
            tr("Comprueba la ortografía o prueba con otras palabras."),
            color = SpotifyTextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SearchResults(
    results: List<Song>,
    cloud: List<Song>,
    artist: ArtistSummary?,
    playlists: List<com.example.mussicbrave.AlbumInfo>,
    albums: List<com.example.mussicbrave.AlbumInfo>,
    own: OwnMatches,
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    bottomPadding: Dp
) {
    val source = tr("Búsqueda")
    var allCloud by remember { androidx.compose.runtime.mutableStateOf(false) }
    LazyColumn(state = com.example.mussicbrave.ui.rememberPlace(), contentPadding = PaddingValues(bottom = bottomPadding), modifier = Modifier.fillMaxSize()) {
        if (artist == null && results.isEmpty()) restNote()
        if (artist != null) {
            item(key = "top-title") { ResultHeader(tr("Resultado principal")) }
            item(key = "artist-${artist.channelId}") {
                ArtistResultCard(artist) {
                    actions.openCollection(MusicCollection.Artist(artist.name, artist.channelId, artist))
                }
            }
        } else results.firstOrNull()?.let { top ->
            item(key = "top-title") { ResultHeader(tr("Resultado principal")) }
            item(key = "top-${top.id}") { TopSongCard(top, results, controller, actions, source) }
        }
        if (!own.isEmpty) ownResults(own, controller, library, actions, top = 24.dp)
        // Primero unas canciones; después, los álbumes y las playlists, y el resto debajo
        val first = if (albums.isEmpty() && playlists.isEmpty()) results.size else minOf(4, results.size)
        fun songs(from: Int, to: Int) = items(to - from, key = { "r-${from + it}-${results[from + it].id}" }) { n ->
            val index = from + n; val song = results[index]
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
        if (first > 0) item(key = "songs-title") { ResultHeader(tr("Canciones"), top = 24.dp) }
        songs(0, first)
        if (albums.isNotEmpty()) {
            item(key = "disc-title") { ResultHeader(tr("Álbumes"), top = 24.dp) }
            item(key = "disc-row") {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(albums, key = { it.playlistId }) { a ->
                        AlbumCard(title = a.title, subtitle = a.subtitle, size = 132.dp, onClick = { actions.openCollection(MusicCollection.YtPlaylist(a.playlistId, a.title, a.thumbnailUrl, "", a.subtitle)) }) {
                            Artwork(a.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                        }
                    }
                }
            }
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
        if (first < results.size) item(key = "more-title") { ResultHeader(tr("Más canciones"), top = 24.dp) }
        songs(first, results.size)
        if (cloud.isNotEmpty()) {
            item(key = "cloud-title") { ResultHeader(tr("En SoundCloud"), top = 24.dp) }
            itemsIndexed(if (allCloud) cloud else cloud.take(5), key = { _, s -> "c-${s.id}" }) { index, song ->
                SongRow(
                    song = song,
                    isCurrent = controller.currentSong?.id == song.id,
                    isPlaying = controller.isPlaying,
                    isLiked = library.isLiked(song.id),
                    onClick = { actions.play(cloud, index, source) },
                    onMore = { actions.showSongOptions(song, null) },
                    number = index + 1
                )
            }
            if (cloud.size > 5) item(key = "cloud-more") {
                Text(
                    if (allCloud) tr("Ver menos") else tr("Ver más"), color = SpotifyTextSecondary, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).bounceClick(0.93f) { allCloud = !allCloud }.padding(vertical = 6.dp)
                )
            }
        }
    }
}

/** Lo que ya tienes y coincide con lo que buscas: sale aunque no haya conexión. */
private class OwnMatches(val lists: List<com.example.mussicbrave.Playlist>, val songs: List<Song>, /** Por un trozo de su letra. */ val sung: List<LyricFind.Hit> = emptyList(), val stations: List<com.example.mussicbrave.Station> = emptyList(), val smart: List<com.example.mussicbrave.Smart.Rule> = emptyList(), val discs: List<com.example.mussicbrave.Discs.Disc> = emptyList()) {
    val isEmpty get() = stations.isEmpty() && smart.isEmpty() && discs.isEmpty() && lists.isEmpty() && songs.isEmpty() && sung.isEmpty()
}

@Composable
private fun rememberOwnMatches(query: String, library: LibraryState): OwnMatches {
    val downloaded = com.example.mussicbrave.ui.components.LocalDownloadedSongs.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val all by androidx.compose.runtime.produceState(emptyList<Song>(), library.version, downloaded) {
        val liked = library.liked
        value = withContext(Dispatchers.IO) { (liked + library.db.getAllPlaylistSongs() + downloaded + (com.example.mussicbrave.LocalMusic.songs ?: com.example.mussicbrave.LocalMusic.load(context))).distinctBy { it.id } }
    }
    val sung by androidx.compose.runtime.produceState(emptyList<LyricFind.Hit>(), query, all) {
        if (!LyricFind.enough(query)) { value = emptyList(); return@produceState }
        kotlinx.coroutines.delay(250)
        value = LyricFind.find(query, withContext(Dispatchers.IO) { (all + library.db.heard(0, 20_000).map { it.song }).distinctBy { it.id } })
    }
    val stations by androidx.compose.runtime.produceState(emptyList<com.example.mussicbrave.Station>(), query) {
        kotlinx.coroutines.delay(400)
        value = com.example.mussicbrave.Stations.matching(query)
    }
    val smart = com.example.mussicbrave.Smart.all
    val discs = com.example.mussicbrave.Discs.all
    return remember(query, all, library.playlists, sung, stations, smart, discs) {
        if (query.trim().length < 2) return@remember OwnMatches(emptyList(), emptyList())
        val songs = SongList.search(all, query).sortedBy { !SongList.matches(query, it.title) }.take(4) // antes las que lo llevan en el título
        OwnMatches(library.playlists.filter { SongList.matches(query, it.name) }.take(3), songs, sung.filter { h -> songs.none { it.id == h.song.id } }, stations, smart.filter { SongList.matches(query, it.name) }.take(3), discs.filter { SongList.matches(query, it.name) }.take(3))
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.ownResults(own: OwnMatches, controller: PlayerController, library: LibraryState, actions: AppActions, top: Dp = 4.dp) {
    if (own.stations.isNotEmpty()) item(key = "fm-title") { ResultHeader(tr("Radio en directo"), top) }
    items(own.stations, key = { "own-${it.song.id}" }) { s ->
        val context = androidx.compose.ui.platform.LocalContext.current
        StationRow(s, controller, library, { com.example.mussicbrave.Stations.know(listOf(s)); actions.showSongOptions(s.song, null) }) {
            if (controller.currentSong?.id == s.song.id) controller.togglePlayPause()
            else if (!controller.playStation(own.stations, s)) android.widget.Toast.makeText(context, tr("En un Jam no se puede poner la radio"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    if (own.lists.isNotEmpty() || own.songs.isNotEmpty() || own.smart.isNotEmpty() || own.discs.isNotEmpty()) item(key = "own-title") { ResultHeader(tr("En tu biblioteca"), if (own.stations.isEmpty()) top else 20.dp) }
    items(own.lists, key = { "own-pl-${it.id}" }) { p ->
        Row(
            Modifier.fillMaxWidth().bounceClick(0.98f) { actions.openCollection(MusicCollection.UserPlaylist(p.id, p.name)) }.padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.mussicbrave.ui.components.MosaicCover(library.covers[p.id].orEmpty(), Modifier.size(46.dp), RoundedCornerShape(6.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(p.name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Playlist · {0}", com.example.mussicbrave.songsLabel(p.songsCount)), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
    }
    items(own.smart, key = { "own-smart-${it.id}" }) { r ->
        Row(
            Modifier.fillMaxWidth().bounceClick(0.98f) { actions.openCollection(MusicCollection.Smart(r.id, r.name)) }.padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.mussicbrave.ui.SmartCover(Modifier.size(46.dp), RoundedCornerShape(6.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(r.name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Playlist inteligente"), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
    }
    items(own.discs, key = { "own-disc-${it.id}" }) { d ->
        Row(
            Modifier.fillMaxWidth().bounceClick(0.98f) { actions.openCollection(MusicCollection.YtPlaylist(d.src, d.name, d.cover, "", d.artist)) }.padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(d.cover, Modifier.size(46.dp), RoundedCornerShape(6.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(d.name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(d.about, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    itemsIndexed(own.songs, key = { _, s -> "own-${s.id}" }) { index, song ->
        SongRow(
            song = song,
            isCurrent = controller.currentSong?.id == song.id,
            isPlaying = controller.isPlaying,
            isLiked = library.isLiked(song.id),
            onClick = { actions.play(listOf(own.songs[index]), 0, tr("Tu biblioteca")) },
            onMore = { actions.showSongOptions(song, null) }
        )
    }
    if (own.sung.isEmpty()) return
    item(key = "sung-title") { ResultHeader(tr("Por la letra, entre lo tuyo"), if (own.lists.isEmpty() && own.songs.isEmpty() && own.smart.isEmpty() && own.discs.isEmpty()) top else 20.dp) }
    items(own.sung, key = { "sung-${it.song.id}" }) { h ->
        SongRow(
            song = h.song, isCurrent = controller.currentSong?.id == h.song.id, isPlaying = controller.isPlaying, isLiked = library.isLiked(h.song.id), subtitle = "«${h.line}» · ${h.song.artist}",
            // Desde ese verso, con un segundo de aire
            onClick = { controller.playFrom(listOf(h.song), 0, tr("Tu biblioteca"), (h.ms - 1_000).coerceAtLeast(0)) },
            onMore = { actions.showSongOptions(h.song, null) }
        )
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
                Text(tr("Artista"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
            Text(tr("Canción · {0}", top.artist), color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1)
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
                Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(22.dp))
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
                    Ico.CallMade,
                    null,
                    tint = SpotifyTextSecondary,
                    modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = -90f }
                )
            }
        }
    }
}
