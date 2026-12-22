package com.agomm.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.LibraryStore
import com.agomm.music.LinkServer
import com.agomm.music.Player
import com.agomm.music.Playlist
import com.agomm.music.Song
import com.agomm.music.YouTubeMusic
import com.agomm.music.songsLabel
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import java.time.LocalTime

// ====================================================================== Inicio

@Composable
fun HomeScreen() {
    val greeting = when (LocalTime.now().hour) {
        in 6..13 -> "Buenos días"
        in 14..20 -> "Buenas tardes"
        else -> "Buenas noches"
    }
    val again by produceState<List<Song>>(emptyList()) {
        // Lo que más pones, sin que salgan todas del mismo artista
        value = with(com.agomm.music.Taste) { com.agomm.music.Recommender.taste().onRepeat().spread(2).take(12) }
    }
    // Si llega una lista nueva delante («Para esta tarde»), que se vea y no quede escondida a la izquierda
    val madeForYouState = androidx.compose.foundation.lazy.rememberLazyListState()
    val firstTitle = com.agomm.music.Recommender.all.firstOrNull()?.title
    var shownTitle by remember { mutableStateOf(firstTitle) }
    LaunchedEffect(firstTitle) { if (shownTitle != firstTitle) { shownTitle = firstTitle; madeForYouState.scrollToItem(0) } }
    ScrollColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
        item {
            // La cabecera toma el color de la portada de lo que suena (como en Spotify)
            val headerColor = animatedCoverColor(Player.current?.thumbnailUrl, Color(0xFF2A2A6A))
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(headerColor.copy(alpha = 0.85f), Panel))).padding(start = 28.dp, end = 28.dp, top = 34.dp, bottom = 24.dp)) {
                Column {
                    Text(greeting, color = TextMain, fontSize = 38.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(20.dp))
                    QuickGrid()
                }
            }
        }
        val recs = com.agomm.music.Recommender
        val madeForYou = recs.all
        if (madeForYou.isNotEmpty()) {
            item { Shelf("Hecho para ti") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), state = madeForYouState) {
                    items(madeForYou, key = { "c" + it.key }) { c ->
                        Card(c.title, c.subtitle, { MixCover(c, Modifier.fillMaxSize()) }, onOpen = { Nav.go(Screen.CuratedView(c.key)) }) {
                            Player.play(c.songs, source = c.title)
                        }
                    }
                }
            }
        } else if (recs.loading) {
            item { Shelf("Hecho para ti") }
            item { Text("Preparando tus mixes…", color = TextSub, modifier = Modifier.padding(horizontal = 24.dp)) }
        }
        recs.because.forEach { (seed, similar) ->
            item { Shelf("Porque escuchaste «" + seed.title + "»") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(similar, key = { "b" + seed.id + it.id }) { s ->
                        Card(s.title, s.artist, { Thumb(s.thumbnailUrl, Modifier.fillMaxSize(), 6.dp) }) {
                            Player.play(similar, similar.indexOf(s), source = "Porque escuchaste " + seed.title)
                        }
                    }
                }
            }
        }
        if (recs.artists.isNotEmpty()) {
            item { Shelf("Artistas que te pueden gustar") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(recs.artists, key = { "a" + it.channelId }) { a -> ArtistCircle(a) }
                }
            }
        }
        if (recs.newReleases.isNotEmpty()) {
            item { Shelf("Lo último de tus artistas") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(recs.newReleases, key = { "nr" + it.first.browseId }) { (rel, artist) ->
                        Card(rel.title, listOfNotNull(if (rel.isSingle) "Sencillo" else "Álbum", rel.year?.toString(), artist).joinToString(" · "),
                            { Thumb(rel.thumbnailUrl, Modifier.fillMaxSize(), 6.dp) },
                            onOpen = { Nav.go(Screen.AlbumView(rel.browseId, rel.title, rel.thumbnailUrl, artist)) }) {
                            Nav.go(Screen.AlbumView(rel.browseId, rel.title, rel.thumbnailUrl, artist))
                        }
                    }
                }
            }
        }
        if (com.agomm.music.Followed.artists.isNotEmpty()) {
            item { Shelf("Tus artistas") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(com.agomm.music.Followed.artists, key = { "fa" + it.channelId }) { a -> ArtistCircle(a) }
                }
            }
        }
        if (again.size >= 4) {
            item { Shelf("Volver a escuchar") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(again, key = { "ag" + it.id }) { s ->
                        Card(s.title, s.artist, { Thumb(s.thumbnailUrl, Modifier.fillMaxSize(), 6.dp) }) {
                            Player.play(again, again.indexOf(s), source = "Volver a escuchar")
                        }
                    }
                }
            }
        }
        if (LibraryStore.history.isNotEmpty()) {
            item { Shelf("Escuchado recientemente") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(LibraryStore.history.take(20), key = { "h" + it.id }) { s ->
                        Card(s.title, s.artist, { Thumb(s.thumbnailUrl, Modifier.fillMaxSize(), 6.dp) }) {
                            Player.startRadio(s)
                        }
                    }
                }
            }
        }
        if (LibraryStore.playlists.isNotEmpty()) {
            item { Shelf("Tus playlists") }
            item {
                ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    items(LibraryStore.playlists, key = { "p" + it.id }) { p ->
                        Card(p.name, songsLabel(p.songs.size), { PlaylistCover(p.songs, Modifier.fillMaxSize(), 6.dp) }, onOpen = { Nav.go(Screen.PlaylistView(p.id)) }) {
                            Player.play(p.songs, source = p.name)
                        }
                    }
                }
            }
        }
        item { Shelf("Para escuchar ahora") }
        item {
            ShelfRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                items(moods, key = { it.first }) { (title, query, color) ->
                    Box(Modifier.width(190.dp)) { MoodCard(title, color, query) { Nav.searchQuery = query; Nav.go(Screen.Search) } }
                }
            }
        }
    }
}

private val moods = listOf(
    Triple("Éxitos de hoy", "exitos 2026", Color(0xFFE8115B)),
    Triple("Reggaeton", "reggaeton exitos", Color(0xFFE1118C)),
    Triple("Pop", "pop hits", Color(0xFF148A08)),
    Triple("Rock clásico", "rock clasico", Color(0xFFBA5D07)),
    Triple("Chill", "lofi chill", Color(0xFF477D95)),
    Triple("Para entrenar", "gym workout music", Color(0xFF1E3264)),
    Triple("Electrónica", "edm festival", Color(0xFF7358FF)),
    Triple("Años 80", "80s hits", Color(0xFFD84000)),
    Triple("Trap", "trap español", Color(0xFF8D67AB)),
    Triple("Flamenco", "flamenco pop", Color(0xFFBC5900)),
    Triple("Para dormir", "musica relajante dormir", Color(0xFF1E3264)),
    Triple("Fiesta", "musica fiesta 2026", Color(0xFFE91429)),
    Triple("Hip hop", "hip hop hits", Color(0xFF608108)),
    Triple("Indie", "indie español", Color(0xFF27856A)),
    Triple("Bachata", "bachata exitos", Color(0xFFDC148C)),
    Triple("Jazz", "jazz classics", Color(0xFF5038A0))
)

@Suppress("unused")
@Composable
private fun LinkBanner() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f)).padding(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.PhoneAndroid, null, tint = Green, modifier = Modifier.size(48.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text("Usa el móvil como mando", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Abre AgommMusic en el móvil con tu cuenta y se vinculará solo: maneja el PC y pasa la música de uno a otro.", color = TextSub, fontSize = 14.sp)
        }
        Spacer(Modifier.width(16.dp))
        PillButton("Vincular móvil") { Nav.go(Screen.Link) }
    }
}

/** Accesos rápidos (como la cuadrícula de arriba de Spotify). */
@Composable
private fun QuickGrid() {
    val tiles = buildList<Pair<String, @Composable () -> Unit>> {
        add("Tus me gusta" to { PlaylistCover(emptyList(), Modifier.fillMaxSize(), 0.dp, liked = true) })
    }
    val entries = listOf<Any>(Screen.Liked) + LibraryStore.playlists.take(7)
    BoxWithConstraints {
        val cols = if (maxWidth > 900.dp) 4 else if (maxWidth > 560.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { e ->
                        Box(Modifier.weight(1f)) {
                            when (e) {
                                is Playlist -> QuickTile(e.name, { PlaylistCover(e.songs, Modifier.fillMaxSize(), 0.dp) }, { Nav.go(Screen.PlaylistView(e.id)) }) {
                                    Player.play(e.songs, source = e.name)
                                }
                                else -> QuickTile("Tus me gusta", tiles[0].second, { Nav.go(Screen.Liked) }) {
                                    Player.play(LibraryStore.liked, source = "Tus me gusta")
                                }
                            }
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(title: String, cover: @Composable () -> Unit, onOpen: () -> Unit, onPlay: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val lift by animateFloatAsState(if (hovered) 1.02f else 1f, tween(160))
    Row(
        Modifier.fillMaxWidth().height(68.dp).graphicsLayer { scaleX = lift; scaleY = lift }.clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = if (hovered) 0.2f else 0.1f))
            .hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(68.dp)) { cover() }
        Spacer(Modifier.width(14.dp))
        Text(title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        AnimatedVisibility(hovered, enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
            GreenPlayButton(36.dp, Modifier.padding(end = 12.dp), onPlay)
        }
    }
}

@Composable
private fun Shelf(title: String) {
    Text(title, color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 28.dp, top = 30.dp, bottom = 10.dp))
}

/** Tarjeta de estantería: al pasar el ratón se aclara y sube el botón verde. */
@Composable
fun Card(title: String, subtitle: String, cover: @Composable () -> Unit, onOpen: (() -> Unit)? = null, onPlay: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    // Al pasar el ratón la portada crece un poco y se despega del fondo
    val zoom by animateFloatAsState(if (hovered) 1.04f else 1f, tween(180))
    val cardBg by androidx.compose.animation.animateColorAsState(Color.White.copy(alpha = if (hovered) 0.08f else 0f), tween(160))
    Column(
        Modifier.width(194.dp).clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .hoverable(source).pointerHoverIcon(PointerIcon.Hand)
            .clickable { (onOpen ?: onPlay)() }
            .padding(12.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = zoom; scaleY = zoom }) {
            Box(Modifier.fillMaxSize().shadow(if (hovered) 14.dp else 5.dp, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp))) { cover() }
            androidx.compose.animation.AnimatedVisibility(
                hovered, Modifier.align(Alignment.BottomEnd).padding(8.dp),
                enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { it / 3 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 3 }
            ) { GreenPlayButton(46.dp, onClick = onPlay) }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = TextMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = TextSub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Portada de los mixes: la foto, una franja de color y el nombre (como los Daily Mix). */
@Composable
fun MixCover(c: com.agomm.music.Curated, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(Color(c.color))) {
        Thumb(c.cover, Modifier.fillMaxSize(), 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
        Box(Modifier.align(Alignment.TopStart).padding(10.dp).size(26.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource("logo.png"), null, Modifier.size(22.dp))
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            Text(c.label, color = Color.White, fontWeight = FontWeight.Black, fontSize = if (c.label.length > 9) 16.sp else 20.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            Box(Modifier.fillMaxWidth().height(8.dp).background(Color(c.color)))
        }
    }
}

/** Artista redondo, como en Spotify. */
@Composable
private fun ArtistCard(name: String, image: String?, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Column(
        Modifier.width(170.dp).clip(RoundedCornerShape(14.dp)).background(if (hovered) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(12.dp)
    ) {
        Thumb(image, Modifier.fillMaxWidth().aspectRatio(1f), 200.dp)
        Spacer(Modifier.height(10.dp))
        Text(name, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Artista", color = TextSub, fontSize = 13.sp)
    }
}

@Composable
private fun MoodCard(title: String, color: Color, query: String = "", onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.03f else 1f, tween(150))
    // Portada inclinada en la esquina, como en Spotify (la primera canción del género)
    val cover by produceState<String?>(null, query) {
        if (query.isNotBlank()) value = runCatching { YouTubeMusic.searchSongs(query, 6).firstOrNull()?.song?.thumbnailUrl }.getOrNull()
    }
    val tilt by animateFloatAsState(if (hovered) 18f else 25f, tween(250))
    Box(
        Modifier.padding(6.dp).scale(scale).fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.6f))))
            .hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick)
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(14.dp))
        if (cover != null) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 8.dp).size(84.dp)
                    .graphicsLayer { rotationZ = tilt }.shadow(10.dp, RoundedCornerShape(4.dp))
            ) { Thumb(cover, Modifier.fillMaxSize(), 4.dp) }
        }
    }
}

// ====================================================================== Buscar

@Composable
fun SearchScreen() {
    var query by remember { mutableStateOf(Nav.searchQuery) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    var artists by remember { mutableStateOf<List<com.agomm.music.RelatedArtist>>(emptyList()) }
    var albums by remember { mutableStateOf<List<com.agomm.music.Release>>(emptyList()) }
    val results by produceState<List<Song>?>(emptyList(), query) {
        Nav.searchQuery = query
        // Pegar un enlace de playlist compartida en el buscador la abre
        if (com.agomm.music.PlaylistShare.open(query)) { query = ""; return@produceState }
        if (query.isBlank()) { value = emptyList(); artists = emptyList(); albums = emptyList(); return@produceState }
        delay(350)
        value = null
        kotlinx.coroutines.coroutineScope {
            val a = async { YouTubeMusic.searchArtists(query.trim()) }
            val al = async { YouTubeMusic.searchAlbums(query.trim()) }
            val s = async { YouTubeMusic.searchSongs(query.trim(), 40).map { it.song } }
            artists = a.await()
            value = s.await()
            albums = al.await()
        }
    }
    // Sugerencias mientras escribes (las de YouTube)
    var focused by remember { mutableStateOf(false) }
    var typedByUser by remember { mutableStateOf(false) }
    val suggestions by produceState<List<String>>(emptyList(), query, typedByUser) {
        if (!typedByUser || query.isBlank()) { value = emptyList(); return@produceState }
        delay(150)
        value = SearchHelp.suggestions(query).filter { !it.equals(query, true) }
    }
    // Lo que buscas (y no cambias en un rato) se guarda en "Búsquedas recientes"
    LaunchedEffect(query) {
        delay(2500)
        if ((results?.isNotEmpty() == true) || artists.isNotEmpty()) SearchHelp.remember(query)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp).width(480.dp).height(48.dp).clip(RoundedCornerShape(50)).background(PanelHover).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Search, null, tint = TextSub)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("¿Qué te apetece escuchar?", color = TextSub, fontSize = 15.sp)
                BasicTextField(
                    query, { query = it; typedByUser = true }, singleLine = true,
                    textStyle = TextStyle(color = TextMain, fontSize = 15.sp),
                    cursorBrush = SolidColor(Green),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { Nav.textFocused = it.isFocused; focused = it.isFocused }
                )
            }
            if (query.isNotEmpty()) HoverIcon(Icons.Default.Close, "Borrar", size = 18.dp) { query = "" }
        }
        androidx.compose.animation.AnimatedVisibility(suggestions.isNotEmpty() && typedByUser) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp).smoothHorizontalScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions.forEach { sug ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f))
                            .pointerHoverIcon(PointerIcon.Hand).clickable { query = sug; typedByUser = false }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, null, tint = TextSub, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(sug, color = TextMain, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        val list = results
        when {
            list == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
            query.isBlank() -> ScrollColumn(Modifier.fillMaxSize()) {
                if (SearchHelp.recent.isNotEmpty()) {
                    item { Text("Búsquedas recientes", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 10.dp)) }
                    item {
                        Row(Modifier.padding(horizontal = 24.dp).smoothHorizontalScroll(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SearchHelp.recent.take(10).forEach { r ->
                                Row(
                                    Modifier.clip(RoundedCornerShape(50)).background(PanelHover).clickable { query = r; typedByUser = false }
                                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(r, color = TextMain, fontSize = 14.sp, maxLines = 1, softWrap = false)
                                    HoverIcon(Icons.Default.Close, "Quitar", size = 14.dp) { SearchHelp.forget(r) }
                                }
                            }
                        }
                    }
                }
                item { Text("Explorar todo", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 10.dp)) }
                item {
                    BoxWithConstraints(Modifier.padding(horizontal = 18.dp)) {
                        val cols = (maxWidth / 200.dp).toInt().coerceAtLeast(2)
                        Column {
                            moods.chunked(cols).forEach { row ->
                                Row {
                                    row.forEach { (title, q, color) -> Box(Modifier.weight(1f)) { MoodCard(title, color, q) { query = q; typedByUser = false } } }
                                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
            list.isEmpty() && artists.isEmpty() -> Text("No hemos encontrado nada para «$query»", color = TextSub, modifier = Modifier.padding(horizontal = 24.dp))
            else -> ScrollColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                item { Column {
                    // Si buscas un artista (su nombre coincide), sale él como resultado principal
                    val norm = { t: String -> t.lowercase().filter { it.isLetterOrDigit() } }
                    val topArtist = artists.firstOrNull()?.takeIf { a ->
                        norm(a.name) == norm(query) || (norm(query).length >= 4 && norm(a.name).startsWith(norm(query)))
                    }
                    if (topArtist != null) TopArtistResult(topArtist)
                    else if (list.isNotEmpty()) TopResult(list.first()) { Player.play(list, 0, source = "Búsqueda: $query") }
                    if (artists.isNotEmpty()) {
                        Text("Artistas", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                        LazyRow { items(artists, key = { "sa" + it.channelId }) { a -> ArtistCircle(a, a.subtitle.substringAfter("•").trim().ifBlank { "Artista" }) } }
                    }
                    if (albums.isNotEmpty()) {
                        Text("Álbumes y sencillos", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                        LazyRow {
                            items(albums, key = { "al" + it.browseId }) { rel ->
                                val artistName = YouTubeMusic.albumArtists[rel.browseId].orEmpty()
                                Card(rel.title, listOfNotNull(rel.year?.toString(), artistName.ifBlank { null }).joinToString(" · "),
                                    { Thumb(rel.thumbnailUrl, Modifier.fillMaxSize(), 6.dp) },
                                    onOpen = { Nav.go(Screen.AlbumView(rel.browseId, rel.title, rel.thumbnailUrl, artistName)) }) {
                                    Nav.go(Screen.AlbumView(rel.browseId, rel.title, rel.thumbnailUrl, artistName))
                                }
                            }
                        }
                    }
                    if (list.isNotEmpty()) Text("Canciones", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
                } }
                itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                    SongRow(s, i + 1, onPlay = { Player.play(list, i, source = "Búsqueda: $query") })
                }
            }
        }
    }
}

@Composable
private fun TopArtistResult(a: com.agomm.music.RelatedArtist) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Box(
        Modifier.padding(12.dp).width(440.dp).clip(RoundedCornerShape(8.dp))
            .background(if (hovered) Elevated else PanelHover).hoverable(source).pointerHoverIcon(PointerIcon.Hand)
            .clickable { Nav.go(Screen.ArtistView(a.channelId, a.name)) }.padding(20.dp)
    ) {
        Column {
            Thumb(a.thumbnailUrl, Modifier.size(110.dp), 100.dp)
            Spacer(Modifier.height(16.dp))
            Text(a.name, color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Artista", color = TextSub, fontSize = 14.sp)
        }
    }
}

@Composable
private fun TopResult(song: Song, onPlay: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Box(
        Modifier.padding(12.dp).width(440.dp).clip(RoundedCornerShape(8.dp))
            .background(if (hovered) Elevated else PanelHover).hoverable(source).padding(20.dp)
    ) {
        Column {
            Thumb(song.thumbnailUrl, Modifier.size(96.dp), 6.dp)
            Spacer(Modifier.height(16.dp))
            Text(song.title, color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = TextSub, fontSize = 14.sp)
        }
        androidx.compose.animation.AnimatedVisibility(hovered, Modifier.align(Alignment.BottomEnd), enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut()) {
            GreenPlayButton(52.dp, onClick = onPlay)
        }
    }
}

// ====================================================================== Playlist / Tus me gusta

@Composable
fun CollectionScreen(title: String, songs: List<Song>, liked: Boolean, playlistId: Long?, curated: com.agomm.music.Curated? = null, downloads: Boolean = false) {
    // La cabecera toma el color de la portada de la lista
    val color = if (liked) Color(0xFF5038A0) else animatedCoverColor(curated?.cover ?: songs.firstOrNull()?.thumbnailUrl, curated?.let { Color(it.color) } ?: colorFor(title))
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    // Orden local mientras arrastras (se guarda al soltar)
    var dragOrder by remember(songs) { mutableStateOf(songs) }
    val canReorder = playlistId != null
    val reorderState = sh.calvin.reorderable.rememberReorderableLazyListState(state) { from, to ->
        val fk = from.key as? String ?: return@rememberReorderableLazyListState
        val tk = to.key as? String ?: return@rememberReorderableLazyListState
        val list = dragOrder.toMutableList()
        val fi = list.indexOfFirst { it.id == fk }
        val ti = list.indexOfFirst { it.id == tk }
        if (fi >= 0 && ti >= 0) { list.add(ti, list.removeAt(fi)); dragOrder = list }
    }
    var filter by remember(title) { mutableStateOf("") }
    var sort by remember(title) { mutableStateOf(0) } // 0 orden propio, 1 título, 2 artista, 3 recientes
    val shown = remember(songs, dragOrder, filter, sort) {
        val f = filter.trim().lowercase()
        val src = if (canReorder) dragOrder else songs
        val base = if (f.isEmpty()) src else src.filter { it.title.lowercase().contains(f) || it.artist.lowercase().contains(f) }
        when (sort) {
            1 -> base.sortedBy { it.title.lowercase() }
            2 -> base.sortedBy { it.artist.lowercase() }
            3 -> base.reversed()
            else -> base
        }
    }
    ScrollColumn(Modifier.fillMaxSize(), state = state) {
        item {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.35f)))).padding(24.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                val isAlbum = curated?.key?.startsWith("album-") == true
                if (isAlbum) Thumb(curated!!.cover, Modifier.size(200.dp).shadow(24.dp, RoundedCornerShape(12.dp)), 12.dp)
                else if (curated != null) MixCover(curated, Modifier.size(200.dp))
                else PlaylistCover(songs, Modifier.size(200.dp).shadow(24.dp, RoundedCornerShape(12.dp)), 12.dp, liked = liked)
                Spacer(Modifier.width(24.dp))
                Column {
                    val shareInfo = playlistId?.let { LibraryStore.shareInfo(it) }
                    Text(if (isAlbum) "Álbum" else if (curated?.key?.startsWith("share-") == true) "Playlist compartida" else if (curated != null) "Hecho para ti"
                        else if (shareInfo == null) "Playlist" else if (shareInfo.optInt("n", 1) > 1) "Playlist colaborativa · ${shareInfo.optInt("n")} personas" else "Playlist compartida por enlace",
                        color = TextMain, fontSize = 13.sp)
                    Text(title, color = TextMain, fontSize = if (title.length > 20) 44.sp else 64.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (curated != null) curated.subtitle + " · " + songsLabel(songs.size)
                        else (if (playlistId != null && playlistId < 0) "Creada en el PC · " else LinkServer.deviceName?.let { "Desde $it · " } ?: "") + songsLabel(songs.size),
                        color = TextMain.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Panel))).padding(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GreenPlayButton(56.dp) { Player.play(shown, source = title) }
                Spacer(Modifier.width(20.dp))
                HoverIcon(ShuffleIcon, "Aleatorio", size = 28.dp, active = Player.shuffle && Player.queueSource == title) {
                    if (shown.isNotEmpty()) Player.play(shown, shown.indices.random(), source = title, shuffled = true)
                }
                Spacer(Modifier.width(8.dp))
                if (downloads) {
                    PillButton("Abrir carpeta", filled = false) { com.agomm.music.Downloads.openFolder() }
                    Spacer(Modifier.width(8.dp))
                    if (songs.isNotEmpty()) PillButton("Borrar descargas", filled = false) {
                        com.agomm.music.Downloads.remove(songs); Nav.toast("Descargas borradas")
                    }
                } else if (songs.isNotEmpty()) {
                    val all = songs.all { com.agomm.music.Downloads.isDownloaded(it.id) }
                    val prog = com.agomm.music.Downloads.progress
                    HoverIcon(
                        if (all) Icons.Default.DownloadDone else Icons.Default.Download,
                        if (all) "Descargada" else "Descargar", size = 28.dp, active = all
                    ) {
                        if (all) { com.agomm.music.Downloads.remove(songs); Nav.toast("Quitada de Descargas") }
                        else { com.agomm.music.Downloads.download(songs); Nav.toast("Descargando " + songsLabel(songs.size) + " para escuchar sin conexión") }
                    }
                    if (prog != null) Text("${prog.first}/${prog.second}", color = Green, fontSize = 12.sp)
                    HoverIcon(Icons.Default.Share, "Copiar enlace para compartir", size = 24.dp) {
                        if (playlistId == null || com.agomm.music.Account.email == null) {
                            com.agomm.music.SharedPlaylist.copyToClipboard(com.agomm.music.SharedPlaylist.buildLink(title, songs))
                            Nav.toast("Enlace copiado: pégalo en WhatsApp o donde quieras")
                        } else {
                            Nav.toast("Preparando el enlace…")
                            Thread {
                                val l = com.agomm.music.PlaylistShare.links(playlistId)
                                if (l == null) Nav.toast("No se ha podido crear el enlace. Comprueba la conexión")
                                else {
                                    com.agomm.music.SharedPlaylist.copyToClipboard(com.agomm.music.PlaylistShare.listenText(title, songs.size, l.url))
                                    Nav.toast("Enlace copiado: quien lo abra podrá escucharla y guardarla")
                                }
                            }.start()
                        }
                    }
                    if (playlistId != null && com.agomm.music.Account.email != null && LibraryStore.shareInfo(playlistId)?.optBoolean("own", true) != false) {
                        HoverIcon(Icons.Default.GroupAdd, "Invitar a colaborar (copia el enlace)", size = 24.dp) {
                            Nav.toast("Preparando la invitación…")
                            Thread {
                                val l = com.agomm.music.PlaylistShare.links(playlistId)
                                if (l?.collab == null) Nav.toast("No se ha podido crear la invitación. Comprueba la conexión")
                                else {
                                    com.agomm.music.SharedPlaylist.copyToClipboard(com.agomm.music.PlaylistShare.collabText(title, l.collab))
                                    Nav.toast("Invitación copiada: quien la abra podrá añadir y quitar canciones")
                                }
                            }.start()
                        }
                    }
                    // Meter todas las canciones en otra playlist
                    Box {
                        var toOther by remember { mutableStateOf(false) }
                        HoverIcon(Icons.Default.LibraryAdd, "Añadir a otra playlist", size = 24.dp) { toOther = true }
                        androidx.compose.material3.DropdownMenu(toOther, { toOther = false }, containerColor = Elevated) {
                            LibraryStore.playlists.filter { it.id != playlistId }.forEach { p ->
                                androidx.compose.material3.DropdownMenuItem({ Text(p.name, color = TextMain) }, onClick = {
                                    toOther = false
                                    val n = LibraryStore.addManyToPlaylist(p.id, songs)
                                    Nav.toast(if (n == 0) "Ya estaban todas en «${p.name}»" else "Añadidas ${songsLabel(n)} a «${p.name}»")
                                })
                            }
                        }
                    }
                }
                if (playlistId != null) {
                    // Meter aquí todas las canciones de otra playlist
                    Box {
                        var fromOther by remember { mutableStateOf(false) }
                        HoverIcon(Icons.Default.PlaylistAdd, "Añadir canciones de otra playlist", size = 26.dp) { fromOther = true }
                        androidx.compose.material3.DropdownMenu(fromOther, { fromOther = false }, containerColor = Elevated) {
                            val others = LibraryStore.playlists.filter { it.id != playlistId }
                            if (others.isEmpty()) androidx.compose.material3.DropdownMenuItem({ Text("No tienes otras playlists", color = TextSub) }, onClick = { fromOther = false })
                            others.forEach { p ->
                                androidx.compose.material3.DropdownMenuItem({ Text(p.name + " · " + songsLabel(p.songs.size), color = TextMain) }, onClick = {
                                    fromOther = false
                                    val n = LibraryStore.addManyToPlaylist(playlistId, p.songs)
                                    Nav.toast(if (n == 0) "Ya estaban todas" else "Añadidas ${songsLabel(n)} de «${p.name}»")
                                })
                            }
                        }
                    }
                }
                if (curated != null) {
                    Spacer(Modifier.width(16.dp))
                    PillButton("Guardar como playlist", filled = false) {
                        val id = LibraryStore.createPlaylist(curated.title)
                        LibraryStore.addManyToPlaylist(id, songs)
                        Nav.toast("Guardada «" + curated.title + "» (también en el móvil)")
                    }
                }
                if (playlistId != null) {
                    Spacer(Modifier.width(8.dp))
                    HoverIcon(Icons.Default.Edit, "Cambiar nombre", size = 24.dp) { renaming = true }
                    HoverIcon(Icons.Default.Delete, "Borrar playlist", size = 24.dp) { confirmDelete = true }
                }
                Spacer(Modifier.weight(1f))
                if (songs.size > 5) {
                    // Buscar dentro de la lista
                    Row(
                        Modifier.width(220.dp).height(36.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Search, null, tint = TextSub, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (filter.isEmpty()) Text("Buscar en la lista", color = TextSub, fontSize = 13.sp)
                            BasicTextField(
                                filter, { filter = it }, singleLine = true,
                                textStyle = TextStyle(color = TextMain, fontSize = 13.sp), cursorBrush = SolidColor(Green),
                                modifier = Modifier.fillMaxWidth().onFocusChanged { Nav.textFocused = it.isFocused }
                            )
                        }
                        if (filter.isNotEmpty()) HoverIcon(Icons.Default.Close, "Borrar", size = 14.dp) { filter = "" }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box {
                        var sortMenu by remember { mutableStateOf(false) }
                        val labels = listOf("Orden de la lista", "Título", "Artista", "Añadidas recientemente")
                        Text(
                            labels[sort], color = TextSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).pointerHoverIcon(PointerIcon.Hand).clickable { sortMenu = true }.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                        androidx.compose.material3.DropdownMenu(sortMenu, { sortMenu = false }, containerColor = Elevated) {
                            labels.forEachIndexed { i, l ->
                                androidx.compose.material3.DropdownMenuItem(
                                    { Text(l, color = if (i == sort) Green else TextMain) },
                                    onClick = { sort = i; sortMenu = false }
                                )
                            }
                        }
                    }
                }
            }
        }
        if (filter.isNotBlank() && shown.isEmpty()) {
            item { Text("Nada en esta lista coincide con «$filter»", color = TextSub, modifier = Modifier.padding(24.dp)) }
        }
        if (songs.isEmpty()) {
            item {
                Text(
                    if (liked) "Las canciones que te gusten en el móvil o aquí aparecerán en esta lista." else "Esta playlist está vacía. Busca canciones y añádelas con clic derecho.",
                    color = TextSub, modifier = Modifier.padding(24.dp)
                )
            }
        }
        val dragEnabled = canReorder && sort == 0 && filter.isBlank()
        itemsIndexed(shown, key = { _, s -> s.id }) { i, s ->
            ReorderableItem(reorderState, key = s.id, enabled = dragEnabled) { dragging ->
                val elevation by androidx.compose.animation.core.animateDpAsState(if (dragging) 12.dp else 0.dp)
                Row(
                    Modifier.padding(horizontal = 12.dp).shadow(elevation, RoundedCornerShape(6.dp))
                        .background(if (dragging) Elevated else Color.Transparent, RoundedCornerShape(6.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dragEnabled) {
                        Icon(
                            Icons.Default.DragIndicator, "Arrastrar para ordenar", tint = TextSub.copy(alpha = 0.6f),
                            modifier = Modifier.padding(start = 4.dp).size(20.dp).pointerHoverIcon(PointerIcon.Hand)
                                .draggableHandle(onDragStopped = {
                                    if (playlistId != null && dragOrder.map { it.id } != songs.map { it.id }) LibraryStore.reorderPlaylist(playlistId, dragOrder)
                                })
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        SongRow(s, i + 1, onPlay = { Player.play(shown, i, source = title) }, playlistId = playlistId)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
    if (renaming && playlistId != null) {
        NameDialog("Cambiar nombre", title, onDismiss = { renaming = false }) {
            LibraryStore.renamePlaylist(playlistId, it)
            renaming = false
        }
    }
    if (confirmDelete && playlistId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Elevated,
            title = { Text("¿Borrar «$title»?", color = TextMain, fontWeight = FontWeight.Bold) },
            text = { Text("Se borrará también en el móvil.", color = TextSub) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    LibraryStore.deletePlaylist(playlistId)
                    Nav.back()
                    Nav.toast("Playlist borrada")
                }) { Text("Borrar", color = Color(0xFFE35A5A), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar", color = TextMain) } }
        )
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Elevated,
        title = { Text(title, color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = Green, cursorColor = Green),
                modifier = Modifier.fillMaxWidth().onFocusChanged { Nav.textFocused = it.isFocused }
            )
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onDone(name.trim()) }) { Text("Guardar", color = Green, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMain) } }
    )
}

// ====================================================================== Vincular

@Composable
fun LinkScreen() {
    // El móvil de tu cuenta se vincula solo (sin QR): al abrir esta pantalla se busca enseguida
    LaunchedEffect(Unit) { com.agomm.music.AccountLink.refreshInBackground() }
    val ips = remember { LinkServer.localIps() }
    val center = Modifier.fillMaxWidth()
    ScrollColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        item { Column(center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (LinkServer.isLinked) "Tu móvil" else "Vincula tu móvil", color = TextMain, fontSize = 38.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(8.dp))
            Text(
                "Maneja el PC desde el móvil y pasa la música de uno a otro al momento. En casa, tu biblioteca va directa entre los dos; fuera, por tu cuenta.",
                color = TextSub, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 640.dp)
            )
            Spacer(Modifier.height(26.dp))
        } }
        if (LinkServer.isLinked) item { Column(center, horizontalAlignment = Alignment.CenterHorizontally) {
            LinkStatusCard()
            Spacer(Modifier.height(12.dp))
            Text(
                "¿Otro móvil? Ábrelo con tu cuenta y pasará a ser este.",
                color = TextSub, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp)
            )
            Spacer(Modifier.height(22.dp))
        } }
        else item { Column(center, horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.width(560.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Se vincula solo con tu cuenta", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Step(1, "Abre AgommMusic en el móvil o en el iPhone")
                Step(2, "Entra con la misma cuenta: ${com.agomm.music.Account.email ?: ""}")
                Step(3, "Listo: en unos segundos aparece aquí")
                Text("Para manejar el PC desde casa, los dos en la misma Wi-Fi. Si Windows pregunta, permite el acceso en redes privadas.", color = TextSub, fontSize = 13.sp)
            }
            if (ips.isEmpty()) Text("Este PC no parece estar conectado a una red Wi-Fi o por cable.", color = Color(0xFFE8833A), modifier = Modifier.padding(top = 14.dp))
            Spacer(Modifier.height(26.dp))
        } }
        item { Column(center, horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.width(560.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SecurityLine("Todo va cifrado con una clave que solo tienen este PC y tu móvil")
                SecurityLine("El servidor de tu cuenta solo ve claves públicas: la clave nace en el PC y en el móvil y nunca viaja")
                SecurityLine("La clave se guarda protegida con tu cuenta de Windows")
                SecurityLine("No se abre ningún puerto hacia internet: el PC solo atiende a tu red de casa")
                SecurityLine(
                    if (com.agomm.music.Relay.active) "Fuera de casa: el mando va por un buzón cifrado (ntfy.sh ve tu IP, pero no los mensajes)"
                    else "Fuera de casa: el mando se activa al vincular el móvil", com.agomm.music.Relay.active
                )
            }
            LinkServer.error?.let { Text(it, color = Color(0xFFE35A5A), modifier = Modifier.padding(top = 12.dp)) }
        } }
    }
}

@Composable
private fun SecurityLine(text: String, ok: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Lock, null, tint = if (ok) Green else TextSub, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = TextSub, fontSize = 14.sp)
    }
}

@Composable
fun LinkStatusCard() {
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(5000); value = System.currentTimeMillis() } }
    val last = LinkServer.lastSync
    val online = last > 0 && now - last < 75_000
    Row(
        Modifier.width(560.dp).clip(RoundedCornerShape(12.dp)).background(PanelHover).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (online) Green else TextSub))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Vinculado con " + LinkServer.deviceName, color = TextMain, fontWeight = FontWeight.Bold)
            Text(
                when {
                    online -> "Conectado · el mando y «Escuchar en el PC» están listos"
                    last > 0 -> "Última conexión: hace " + ago(now - last)
                    else -> "Abre AgommMusic en el móvil para conectar"
                },
                color = TextSub, fontSize = 13.sp
            )
        }
        PillButton("Desvincular", filled = false) {
            LinkServer.unlink()
            Nav.toast("Móvil desvinculado")
        }
    }
}

fun ago(ms: Long): String {
    val m = ms / 60_000
    return when {
        m < 1 -> "unos segundos"
        m < 60 -> "$m min"
        m < 60 * 24 -> "${m / 60} h"
        else -> "${m / (60 * 24)} días"
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Green), contentAlignment = Alignment.Center) {
            Text(n.toString(), color = Color.Black, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Text(text, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ====================================================================== Ajustes

/** Solo en el PC del autor: cuántos dispositivos usan AgommMusic. */
@Composable
private fun StatsCard() {
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.agomm.music.Stats.load() }
            delay(30_000)
        }
    }
    val d = com.agomm.music.Stats.data
    Column(Modifier.width(640.dp).clip(RoundedCornerShape(12.dp)).background(PanelHover).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dispositivos usando AgommMusic", color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Solo lo ves tú", color = TextSub, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        if (d == null) Text(if (com.agomm.music.Stats.error) "No se ha podido cargar" else "Cargando…", color = TextSub, fontSize = 13.sp)
        else {
            val col = { k: String -> if (k == "windows") Color(0xFF4AA8FF) else if (k == "iphone") Color(0xFFE6E6EB) else Color(0xFF3DDC84) }
            val pn = { k: String -> if (k == "windows") "PC" else if (k == "iphone") "iPhone" else "Android" }
            val order = listOf("android", "iphone", "windows")

            // Conectados ahora mismo
            Text(d.now.values.sum().toString(), color = Green, fontSize = 46.sp, fontWeight = FontWeight.Black)
            Text("conectados ahora mismo", color = TextSub, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))

            // Reparto por plataforma: barra apilada + leyenda
            val tot = d.total
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.06f))) {
                order.forEach { k -> if ((tot[k] ?: 0) > 0) Box(Modifier.weight((tot[k] ?: 0).toFloat()).fillMaxHeight().background(col(k))) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                order.forEach { k ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(col(k)))
                        Spacer(Modifier.width(6.dp))
                        Text(pn(k) + " ", color = TextSub, fontSize = 13.sp)
                        Text((tot[k] ?: 0).toString(), color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // Hoy / Este mes / En total
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Hoy" to d.day, "Este mes" to d.month, "En total" to d.total).forEach { (label, m) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.06f)).padding(vertical = 12.dp, horizontal = 14.dp)) {
                        Text(m.values.sum().toString(), color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Black)
                        Text(label, color = TextSub, fontSize = 12.sp)
                    }
                }
            }

            // Versiones en barras
            if (d.versions.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Versiones", color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                val maxv = d.versions.maxOf { it.third }.coerceAtLeast(1)
                d.versions.forEach { (k, v, n) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pn(k) + " " + v, color = TextSub, fontSize = 12.sp, modifier = Modifier.width(96.dp))
                        Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.06f))) {
                            Box(Modifier.fillMaxWidth(n.toFloat() / maxv).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(col(k)))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(n.toString(), color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
                    }
                }
            }

            // Lista de dispositivos
            if (d.devices.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Dispositivos", color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
            }
            var all by remember { mutableStateOf(false) }
            (if (all) d.devices else d.devices.take(8)).forEach { x ->
                val min = x.ago / 60_000
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(col(x.kind).copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Icon(if (x.kind == "windows") Icons.Default.Computer else Icons.Default.PhoneAndroid, null, tint = col(x.kind), modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(x.name.ifBlank { "Sin nombre" }, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(pn(x.kind) + " · " + x.ver, color = TextSub, fontSize = 11.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    if (min < 7) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(Green))
                        Spacer(Modifier.width(6.dp))
                        Text("En línea", color = Green, fontSize = 12.sp)
                    } else Text(
                        if (min < 60) "Hace $min min" else if (min < 1440) "Hace ${min / 60} h" else "Hace ${min / 1440} d",
                        color = TextSub, fontSize = 12.sp
                    )
                }
            }
            if (d.devices.size > 8) TextButton(onClick = { all = !all }) { Text(if (all) "Ver menos" else "Ver los ${d.devices.size}", color = TextMain) }
        }
    }
}

@Composable
fun SettingsScreen() {
    var cache by remember { mutableStateOf(Player.cacheBytes()) }
    // Vuelve a mirar si están los archivos del administrador (para enseñar el panel de dispositivos)
    androidx.compose.runtime.LaunchedEffect(Unit) { com.agomm.music.Stats.refresh() }
    val settingsScroll = androidx.compose.foundation.rememberScrollState()
    WithScrollbar(settingsScroll, Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().smoothVerticalScroll(settingsScroll).padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Ajustes", color = TextMain, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            if (com.agomm.music.Stats.available) StatsCard()
            SettingCard(
                Icons.Default.SystemUpdateAlt, "Actualizaciones · versión " + com.agomm.music.AppRelease.name,
                com.agomm.music.Updater.ready?.let { "La versión $it está lista" } ?: com.agomm.music.Updater.status.ifBlank { "Se descargan solas y se ponen al volver a abrir la app" }
            ) {
                val up = com.agomm.music.Updater
                if ((up.ready != null || up.available != null) && up.canInstall) PillButton("Actualizar") { up.dismissed = false; up.updateNow() }
                else PillButton("Buscar", filled = false) { up.checkNow() }
            }
            SettingCard(Icons.Default.PhoneAndroid, "Móvil", if (LinkServer.isLinked) "Vinculado con " + LinkServer.deviceName else "Sin vincular") {
                PillButton(if (LinkServer.isLinked) "Ver" else "Vincular", filled = !LinkServer.isLinked) { Nav.go(Screen.Link) }
            }
            if (com.agomm.music.Account.available) AccountCard()
            // Spotify: vincular la cuenta e importar desde aquí cuando quieras (la ventana del principio sale solo una vez)
            var spotifyLinked by remember(Nav.showSpotifyAccount) { mutableStateOf(com.agomm.music.SpotifyAccount.isSignedIn()) }
            SettingCard(androidx.compose.material.icons.Icons.Default.LibraryMusic, "Spotify",
                if (spotifyLinked) "Cuenta vinculada · importa tus listas y tus Me gusta" else "Vincula tu cuenta para importar tus listas y tus Me gusta") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (spotifyLinked) PillButton("Desvincular", filled = false) {
                        com.agomm.music.SpotifyAccount.signOut(); spotifyLinked = false; Nav.toast("Cuenta de Spotify desvinculada")
                    }
                    PillButton(if (spotifyLinked) "Importar" else "Vincular") { Nav.showSpotifyAccount = true }
                }
            }
            SettingCard(Icons.Default.Storage, "Música guardada en el PC", "Ocupa " + (cache / (1024 * 1024)) + " MB de 1 GB · lo que más escuchas suena al instante") {
                PillButton("Vaciar", filled = false) { Player.clearCache(); cache = Player.cacheBytes(); Nav.toast("Caché vaciada") }
            }
            Column(Modifier.width(640.dp).clip(RoundedCornerShape(12.dp)).background(PanelHover).padding(18.dp)) {
                Text("Color de la app", color = TextMain, fontWeight = FontWeight.Bold)
                Text("Botones, barras y detalles", color = TextSub, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Accent.options.forEach { (name, c) ->
                        val sel = Accent.name == name
                        val ring by animateFloatAsState(if (sel) 1f else 0f, tween(200))
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { Accent.choose(name) }.padding(6.dp)) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = ring)).padding(3.dp)) {
                                Box(Modifier.fillMaxSize().clip(CircleShape).background(c))
                            }
                            Text(name, color = if (sel) TextMain else TextSub, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            SettingSwitchRow("Reproducción automática", "Al acabar la cola, sigue con canciones parecidas", com.agomm.music.Settings.autoplay) { com.agomm.music.Settings.changeAutoplay(it) }
            SettingSwitchRow("Sesión privada", "No se guarda en el historial ni cambia tus recomendaciones", com.agomm.music.Settings.privateSession) { com.agomm.music.Settings.changePrivate(it) }
            SettingSwitchRow("Igualar volumen", "Todas las canciones suenan a un volumen parecido, sin saltos de una a otra", com.agomm.music.Settings.normalize) { com.agomm.music.Settings.changeNormalize(it) }
            Column(Modifier.width(640.dp).clip(RoundedCornerShape(12.dp)).background(PanelHover).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Fundido entre canciones", color = TextMain, fontWeight = FontWeight.Bold)
                        Text("Mezcla el final de una con el principio de la siguiente", color = TextSub, fontSize = 13.sp)
                    }
                    Text(if (com.agomm.music.Settings.crossfadeSec == 0) "No" else "${com.agomm.music.Settings.crossfadeSec} s", color = Green, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                ThinSlider(com.agomm.music.Settings.crossfadeSec / 12f, Modifier.fillMaxWidth(),
                    onChange = { com.agomm.music.Settings.changeCrossfade((it * 12).toInt()) }, onCommit = { com.agomm.music.Settings.changeCrossfade((it * 12).toInt()) })
            }
            SettingCard(Icons.Default.HighQuality, "Calidad de audio", if (com.agomm.music.Settings.quality == 1) "Alta · el mejor sonido" else "Ahorro · gasta menos datos") {
                PillButton(if (com.agomm.music.Settings.quality == 1) "Alta" else "Ahorro", filled = com.agomm.music.Settings.quality == 1) {
                    com.agomm.music.Settings.changeQuality(1 - com.agomm.music.Settings.quality)
                }
            }
            SettingCard(Icons.Default.GraphicEq, "Ecualizador", if (com.agomm.music.Equalizer.enabled) "Activado · " + com.agomm.music.Equalizer.preset else "Desactivado") {
                PillButton("Abrir", filled = false) { Nav.showEqualizer = true }
            }
            SettingCard(Icons.Default.DownloadForOffline, "Descargas", "Ocupan " + (com.agomm.music.Downloads.bytes() / (1024 * 1024)) + " MB · " + songsLabel(com.agomm.music.Downloads.songs.size)) {
                PillButton("Abrir carpeta", filled = false) { com.agomm.music.Downloads.openFolder() }
                PillButton("Ver", filled = false) { Nav.go(Screen.Downloads) }
            }
            SettingCard(
                Icons.Default.Folder, "Carpeta de descargas",
                com.agomm.music.Downloads.dir.absolutePath + (if (com.agomm.music.Downloads.isDefaultDir) " · carpeta por defecto" else "")
            ) {
                PillButton("Cambiar", filled = false) {
                    javax.swing.SwingUtilities.invokeLater {
                        val chooser = javax.swing.JFileChooser(com.agomm.music.Downloads.dir).apply {
                            fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
                            dialogTitle = "Elige dónde guardar las descargas"
                        }
                        if (chooser.showDialog(null, "Usar esta carpeta") == javax.swing.JFileChooser.APPROVE_OPTION) {
                            val ok = com.agomm.music.Downloads.changeDir(chooser.selectedFile)
                            Nav.toast(if (ok) "Las descargas se guardarán en esta carpeta" else "No se pudo usar esa carpeta")
                        }
                    }
                }
            }
            SettingSwitchRow("Abrir al encender el PC", "AgommMusic se abre sola (minimizada) al iniciar Windows", com.agomm.music.Settings.startWithWindows) { com.agomm.music.Settings.changeStartWithWindows(it) }
            SettingSwitchRow("Avisar al cambiar de canción", "Un aviso de Windows con la canción nueva cuando AgommMusic está en segundo plano", com.agomm.music.Settings.songNotifications) { com.agomm.music.Settings.changeSongNotifications(it) }
            SettingSwitchRow("Seguir sonando al cerrar", "Al cerrar la ventana se queda en el icono junto al reloj", com.agomm.music.Settings.closeToTray) { com.agomm.music.Settings.changeCloseToTray(it) }
            SettingCard(Icons.Default.Keyboard, "Atajos de teclado", "Pulsa F1 en cualquier momento para verlos") {
                PillButton("Ver", filled = false) { Nav.showShortcuts = true }
            }
            SettingCard(Icons.Default.Policy, "Privacidad", "Qué datos se guardan y tus derechos") {
                PillButton("Ver", filled = false) { Legal.open(Legal.PRIVACY) }
            }
            SettingCard(Icons.Default.Gavel, "Condiciones de uso y aviso legal", "Las normas de la app") {
                PillButton("Ver", filled = false) { Legal.open(Legal.TERMS) }
            }
            SettingCard(Icons.Default.Code, "Licencias", "Código abierto (GPLv3) y librerías que usa") {
                PillButton("Ver", filled = false) { Legal.showLicenses = true }
            }
            SettingCard(Icons.Default.Computer, "AgommMusic para Windows", "Versión " + com.agomm.music.AppRelease.name + " · software libre (GPLv3) · no está afiliada a YouTube, Google ni Spotify") {}
        }
    }
    LicensesDialog()
}

@Composable
private fun SettingCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, action: @Composable () -> Unit) {
    Row(
        Modifier.width(640.dp).clip(RoundedCornerShape(12.dp)).background(PanelHover).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Green.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Green)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSub, fontSize = 13.sp)
        }
        action()
    }
}

@Suppress("unused")
private val centered = TextAlign.Center
