package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import com.agomm.music.ArtistReleases
import com.agomm.music.Player
import com.agomm.music.RelatedArtist
import com.agomm.music.Song
import com.agomm.music.YouTubeMusic

/** Artista redondo (búsqueda, similares, recomendaciones). */
@Composable
fun ArtistCircle(a: RelatedArtist, subtitle: String = tr("Artista")) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Column(
        Modifier.width(170.dp).clip(RoundedCornerShape(8.dp)).background(if (hovered) PanelHover else Color.Transparent)
            .hoverable(source).pointerHoverIcon(PointerIcon.Hand)
            .clickable { Nav.go(Screen.ArtistView(a.channelId, a.name)) }.padding(12.dp)
    ) {
        Thumb(a.thumbnailUrl, Modifier.fillMaxWidth().aspectRatio(1f), 200.dp)
        Spacer(Modifier.height(10.dp))
        Text(a.name, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** El perfil de un artista. Si solo hace pódcasts, son sus pódcasts y todos sus episodios. */
@Composable
fun ArtistScreen(channelId: String, fallbackName: String) {
    var checked by remember(channelId) { androidx.compose.runtime.mutableStateOf(false) }
    val podcasts by produceState<com.agomm.music.Podcasts.Channel?>(null, channelId) { value = com.agomm.music.Podcasts.channel(channelId); checked = true }
    // Con canciones es un músico seguro: no hay que esperar a saber si tiene pódcasts
    val music by produceState(false, channelId) { value = YouTubeMusic.artistPage(channelId)?.topSongs?.isNotEmpty() == true }
    val p = podcasts?.takeIf { it.self.id == channelId }
    when {
        p?.only == true -> ShowScreen(p.self.copy(name = p.self.name.ifEmpty { fallbackName }))
        music || checked -> MusicianScreen(channelId, fallbackName, p)
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
    }
}

/** Página de un músico: foto grande, populares, lanzamientos, sus pódcasts si tiene y artistas parecidos. */
@Composable
private fun MusicianScreen(channelId: String, fallbackName: String, podcasts: com.agomm.music.Podcasts.Channel?) {
    // Si ese canal ya no tiene página de artista, buscamos al artista por su nombre
    var loaded by androidx.compose.runtime.remember(channelId) { androidx.compose.runtime.mutableStateOf(false) }
    val page by produceState<YouTubeMusic.ArtistPage?>(null, channelId) {
        value = YouTubeMusic.artistPage(channelId)
            ?: YouTubeMusic.searchArtists(fallbackName).firstOrNull { it.name.equals(fallbackName, true) && it.channelId != channelId }?.let { YouTubeMusic.artistPage(it.channelId) }
        loaded = true
    }
    val releases by produceState<ArtistReleases?>(null, channelId, page) {
        value = YouTubeMusic.artistReleases(channelId)
            ?: if (page != null) YouTubeMusic.searchArtists(fallbackName).firstOrNull { it.name.equals(fallbackName, true) }?.let { YouTubeMusic.artistReleases(it.channelId) } else null
    }
    // Discografía completa y todas sus canciones (como en YouTube Music)
    val disco by produceState<YouTubeMusic.Discography?>(null, channelId) { value = YouTubeMusic.discography(channelId) }
    val allSongs by produceState<List<Song>?>(null, disco) {
        val d = disco ?: return@produceState
        value = d.songsPlaylist?.let { YouTubeMusic.playlistTracks(it).map { t -> t.song } }.orEmpty()
    }
    var discoFilter by androidx.compose.runtime.remember(channelId) { androidx.compose.runtime.mutableStateOf(0) }
    var discoOpen by androidx.compose.runtime.remember(channelId) { androidx.compose.runtime.mutableStateOf(false) }
    val name = page?.name?.ifBlank { null } ?: fallbackName
    val top = page?.topSongs.orEmpty()
    val color = animatedCoverColor(page?.image, colorFor(name))
    ScrollColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillMaxWidth().height(320.dp).background(color)) {
                page?.image?.let {
                    AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(24.dp)) {
                    Text(tr("Artista"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(name, color = TextMain, fontSize = if (name.length > 18) 52.sp else 80.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (loaded && page == null) item { Text(tr("No se ha podido cargar este artista. Comprueba la conexión."), color = TextSub, modifier = Modifier.padding(24.dp)) }
        item {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Panel))).padding(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GreenPlayButton(56.dp) { if (top.isNotEmpty()) Player.play(top, source = name) }
                Spacer(Modifier.width(20.dp))
                HoverIcon(Ico.Shuffle, tr("Aleatorio"), size = 28.dp) {
                    if (top.isNotEmpty()) Player.play(top, top.indices.random(), source = name, shuffled = true)
                }
                Spacer(Modifier.width(8.dp))
                HoverIcon(Ico.Radio, tr("Radio del artista"), size = 26.dp) { top.firstOrNull()?.let { Player.startRadio(it) } }
                Spacer(Modifier.width(16.dp))
                val following = com.agomm.music.Followed.isFollowing(channelId)
                PillButton(if (following) tr("Siguiendo") else tr("Seguir"), filled = false) {
                    val now = com.agomm.music.Followed.toggle(RelatedArtist(channelId, name, page?.image, tr("Artista")))
                    Nav.toast(if (now) tr("Ahora sigues a {0}", name) else tr("Has dejado de seguir a {0}", name))
                }
            }
        }
        if (page == null) {
            item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) } }
        }
        if (top.isNotEmpty()) {
            item { Text(tr("Populares"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, bottom = 8.dp)) }
            itemsIndexed(top, key = { _, s -> "t" + s.id }) { i, s ->
                Box(Modifier.padding(horizontal = 12.dp)) { SongRow(s, i + 1, onPlay = { Player.play(top, i, source = name) }) }
            }
        }
        // ---- Todas las canciones
        val everything = allSongs.orEmpty()
        if (everything.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Todas las canciones"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    Text(if (everything.size >= 150) "150+" else "${everything.size}", color = TextSub, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    PillButton(tr("Ver todas"), filled = false) { Nav.go(Screen.ArtistSongs(channelId, name)) }
                }
            }
            val preview = everything.take(5)
            itemsIndexed(preview, key = { _, s -> "a" + s.id }) { i, s ->
                Box(Modifier.padding(horizontal = 12.dp)) { SongRow(s, i + 1, onPlay = { Player.play(everything, i, source = tr("Todo de {0}", name)) }) }
            }
        }

        // ---- Discografía: álbumes y sencillos/EP, todos (filtro como en Spotify)
        val r = releases
        val d = disco
        val albums = (d?.albums?.takeIf { it.isNotEmpty() } ?: r?.albums.orEmpty())
        val singles = (d?.singles?.takeIf { it.isNotEmpty() } ?: r?.singles.orEmpty())
        val shown = when (discoFilter) {
            1 -> albums
            2 -> singles
            else -> (albums + singles).distinctBy { it.browseId }.sortedByDescending { it.year ?: 0 }
        }
        if (albums.isNotEmpty() || singles.isNotEmpty()) {
            item {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 8.dp)) {
                    Text(tr("Discografía"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    Row {
                        listOf(tr("Todo") to 0, tr("Álbumes ({0})", albums.size) to 1, tr("Sencillos y EP ({0})", singles.size) to 2).forEach { (label, i) ->
                            if (i == 1 && albums.isEmpty() || i == 2 && singles.isEmpty()) return@forEach
                            PillButton(label, filled = discoFilter == i) { discoFilter = i; discoOpen = false }
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }
            item {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    val cols = (maxWidth / 200.dp).toInt().coerceAtLeast(1)
                    val rows = shown.chunked(cols)
                    Column {
                        (if (discoOpen) rows else rows.take(2)).forEach { row ->
                            Row {
                                row.forEach { rel ->
                                    Card(
                                        rel.title,
                                        listOfNotNull(rel.year?.toString(), if (rel.isSingle) tr("Sencillo") else tr("Álbum")).joinToString(" · "),
                                        { Thumb(rel.thumbnailUrl, Modifier.fillMaxSize(), 6.dp) },
                                        onOpen = { Nav.go(Screen.AlbumView(rel.browseId, rel.title, rel.thumbnailUrl, name)) }
                                    ) { playAlbum(rel.browseId, rel.title) }
                                }
                            }
                        }
                        if (rows.size > 2) {
                            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                                PillButton(if (discoOpen) tr("Mostrar menos") else tr("Mostrar todo ({0})", shown.size), filled = false) { discoOpen = !discoOpen }
                            }
                        }
                    }
                }
            }
        }
        val shows = podcasts?.shows.orEmpty()
        if (shows.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Pódcasts"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    PillButton(tr("Todos los episodios"), filled = false) { Nav.go(Screen.Show(podcasts!!.self)) }
                }
            }
            item { ShowShelf(shows) }
        }
        if (!r?.similar.isNullOrEmpty()) {
            item { Text(tr("A sus fans también les gusta"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 8.dp)) }
            item {
                ShelfRow(contentPadding = PaddingValues(horizontal = 16.dp)) {
                    items(r!!.similar, key = { "s" + it.channelId }) { ArtistCircle(it) }
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

private val albumScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

private fun playAlbum(browseId: String, title: String) {
    albumScope.launch {
        val songs = YouTubeMusic.albumTracks(browseId).map { it.song }
        if (songs.isNotEmpty()) Player.play(songs, source = title) else Nav.toast(tr("No se ha podido abrir «{0}»", title))
    }
}


/** Disco o sencillo. */
@Composable
fun AlbumScreen(browseId: String, title: String, cover: String?, artist: String) {
    val songs by produceState<List<Song>?>(null, browseId) { value = YouTubeMusic.albumTracks(browseId).map { it.song } }
    val list = songs
    if (list == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
    } else {
        CollectionScreen(
            title, list, liked = false, playlistId = null,
            curated = com.agomm.music.Curated("album-$browseId", title, artist, list, title, colorFor(title).value.toLong() ushr 32, cover)
        )
    }
}

/** Todas las canciones de un artista (la lista de YouTube Music con toda su música). */
@Composable
fun ArtistSongsScreen(channelId: String, name: String) {
    var loading by remember(channelId) { androidx.compose.runtime.mutableStateOf(true) }
    val songs by produceState<List<Song>?>(null, channelId) {
        value = YouTubeMusic.artistAllSongs(channelId) { partial -> if (partial.isNotEmpty()) value = partial }
        loading = false
    }
    val list = songs
    when {
        list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
        list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(tr("No se han podido cargar las canciones de {0}", name), color = TextSub) }
        else -> Column(Modifier.fillMaxSize()) {
            if (loading) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Green, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(tr("Buscando más canciones en sus discos… ({0})", list.size), color = TextSub, fontSize = 13.sp)
            }
            CollectionScreen(
            tr("Todo de {0}", name), list, liked = false, playlistId = null,
            curated = com.agomm.music.Curated("artist-all-$channelId", tr("Todo de {0}", name), tr("Todas las canciones de {0}", name), list, tr("Artista"), colorFor(name).value.toLong() ushr 32, list.firstOrNull()?.thumbnailUrl)
            )
        }
    }
}
