package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.agomm.music.*
import kotlinx.coroutines.delay

/** Atrás 15 s o adelante 30 s, para los episodios. */
@Composable
fun JumpButton(seconds: Int) = Box(
    Modifier.size(36.dp).bounceClick(0.8f, 1.08f) { Player.seek((Player.positionMs + seconds * 1000L).coerceIn(0, (Player.durationMs - 1000).coerceAtLeast(0))) }, Alignment.Center
) { Text(if (seconds < 0) "−${-seconds}" else "+$seconds", color = TextMain.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }

/** Los pódcasts: buscar, seguir escuchando los que están a medias y los que sigues. */
@Composable
fun PodcastsScreen() {
    var query by remember { mutableStateOf(Nav.podcastQuery) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    val found by produceState<List<Podcast>?>(null, query.trim(), retry) {
        Nav.podcastQuery = query
        value = null; failed = false
        if (query.isBlank()) return@produceState
        delay(350)
        val r = Podcasts.search(query.trim())
        failed = r == null
        value = r.orEmpty()
    }
    // Lo que hayas hecho en otro aparato, y si ha salido algo de los que sigues
    LaunchedEffect(Unit) { Extras.refresh(); Podcasts.lookSoon(60 * 60_000L) }
    Column(Modifier.fillMaxSize()) {
        Text(tr("Pódcasts"), color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 22.dp))
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 8.dp).width(480.dp).height(46.dp).clip(RoundedCornerShape(50)).background(Elevated).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ico.Search, null, tint = TextSub)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(tr("Busca un pódcast"), color = TextSub, fontSize = 15.sp)
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth().typing(), singleLine = true, textStyle = TextStyle(color = TextMain, fontSize = 15.sp), cursorBrush = SolidColor(Green))
            }
            if (query.isNotEmpty()) HoverIcon(Ico.Close, tr("Borrar"), size = 18.dp) { query = "" }
        }
        val list = found
        if (query.isNotBlank()) when {
            list == null -> Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = Green) }
            list.isEmpty() -> Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
                Text(if (failed) tr("Sin conexión. Prueba otra vez.") else tr("No hemos encontrado nada para «{0}»", query.trim()), color = TextSub)
                if (failed) SmallButton(tr("Reintentar")) { retry++ }
            }
            else -> Shows(list) {}
        } else {
            val started = Podcasts.started; val news = Podcasts.news
            val kept = Podcasts.kept.values.filter { it.song.id in Downloads.ids }.sortedByDescending { it.on }
            Shows(Podcasts.followed, if (Podcasts.followed.isEmpty()) null else tr("Los que sigues")) {
                if (started.isNotEmpty()) {
                    Head(tr("Seguir escuchando"))
                    Row(Modifier.padding(horizontal = 24.dp).smoothHorizontalScroll(), Arrangement.spacedBy(16.dp)) {
                        started.take(12).forEach { h -> EpisodeCard(h.episode, episodeLabel(h.episode, h), h.part) { Player.playEpisode(listOf(h.episode), h.episode, h.show) } }
                    }
                }
                if (news.isNotEmpty()) {
                    Head(tr("Episodios nuevos"))
                    Row(Modifier.padding(horizontal = 24.dp).smoothHorizontalScroll(), Arrangement.spacedBy(16.dp)) {
                        news.take(20).forEach { n -> EpisodeCard(n.episode, n.show.name, 0f) { Player.playEpisode(listOf(n.episode), n.episode, n.show) } }
                    }
                }
                if (kept.isNotEmpty()) {
                    Head(tr("Descargados"))
                    val all = kept.map { it.episode }
                    kept.forEach { h -> EpisodeRow(h.episode, h.show, withShow = true) { Player.playEpisode(all, h.episode, h.show) } }
                }
                Head(tr("Por temas"))
                BoxWithConstraints(Modifier.padding(horizontal = 24.dp)) {
                    val cols = (maxWidth / 200.dp).toInt().coerceIn(2, 5)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        podcastTopics().withIndex().chunked(cols).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { (i, t) ->
                                    val c = topicColor(i)
                                    Text(t, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).height(84.dp).bounceClick(0.98f, 1.02f) { query = t }.clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(c, lerp(c, Color.Black, 0.35f)))).padding(14.dp))
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                if (started.isEmpty() && Podcasts.followed.isEmpty()) Text(tr("Sigue los que te gusten: aquí los tendrás, con los episodios que dejes a medias."), color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(24.dp))
            }
        }
    }
}

private fun topicColor(i: Int) = listOf(0xFFE8115B, 0xFFBA5D07, 0xFF7D1F2F, 0xFF477D95, 0xFF148A08, 0xFF503750, 0xFF1E3264, 0xFFD84000, 0xFF8D67AB, 0xFF27856A).let { Color(it[i % it.size]) }

/** Pódcasts en columnas, con [top] encima. */
@Composable
private fun Shows(list: List<Podcast>, title: String? = null, top: @Composable () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val cols = (maxWidth / 340.dp).toInt().coerceAtLeast(1)
    ScrollColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Column { top(); if (title != null) Head(title) } }
        list.chunked(cols).forEach { row ->
            item {
                Row(Modifier.padding(horizontal = 16.dp)) {
                    row.forEach { p ->
                        HoverRow(Modifier.weight(1f), onClick = { Nav.go(Screen.Show(p)) }) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Thumb(p.cover, Modifier.size(64.dp), 10.dp)
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(p.name, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(p.author.ifEmpty { tr("Canal de pódcasts") }, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/** Los pódcasts de un canal, en fila. */
@Composable
fun ShowShelf(shows: List<Podcast>) = ShelfRow(contentPadding = PaddingValues(horizontal = 14.dp)) {
    shows.forEach { p ->
        item(key = p.id) {
            HoverRow(Modifier.width(176.dp), onClick = { Nav.go(Screen.Show(p)) }) {
                Column(Modifier.padding(10.dp)) {
                    Thumb(p.cover, Modifier.fillMaxWidth().aspectRatio(1f), 14.dp)
                    Text(p.name, color = TextMain, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }
}

private val Podcasts.Heard.episode get() = Episode(song, (length / 1000).toInt(), "")

@Composable
private fun EpisodeCard(e: Episode, label: String, part: Float, onPlay: () -> Unit) = Column(Modifier.width(230.dp).clip(RoundedCornerShape(12.dp)).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onPlay)) {
    Still(e, 230.dp, part)
    Text(e.song.title, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    Text(label, color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Los episodios a medias de este mes, en fila, para Inicio. */
@Composable
internal fun StartedShelf(list: List<Podcasts.Heard>) = Row(Modifier.padding(horizontal = 28.dp).smoothHorizontalScroll(), Arrangement.spacedBy(16.dp)) {
    list.forEach { h -> EpisodeCard(h.episode, episodeLabel(h.episode, h), h.part) { if (Player.current?.id == h.song.id) Player.toggle() else Player.playEpisode(listOf(h.episode), h.episode, h.show) } }
}

/** Un episodio en una lista: tocarlo lo pone; a la derecha se descarga y se marca como escuchado. */
@Composable
private fun EpisodeRow(e: Episode, show: Podcast?, withShow: Boolean = false, onPlay: () -> Unit) {
    val h = Podcasts.heard[e.song.id]; val now = Player.current?.id == e.song.id; val done = h?.done == true
    val saved = Downloads.isDownloaded(e.song.id)
    HoverRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp), onClick = { if (now) Player.toggle() else onPlay() }) { hovered ->
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Still(e, 128.dp, h?.part ?: 0f)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(e.song.title, color = if (now) Green else if (done) TextSub else TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(show?.name?.takeIf { withShow }, episodeLabel(e, h)).filter { it.isNotEmpty() }.joinToString(" · "), color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            // Siempre el mismo hueco, para que el texto no baile al pasar el ratón
            Box(Modifier.padding(start = 12.dp).size(34.dp), Alignment.Center) { if (hovered) HoverIcon(Ico.List, tr("De qué va"), size = 20.dp) { Nav.about = e.song } }
            Box(Modifier.size(34.dp), Alignment.Center) {
                if (e.song.id in Downloads.working) CircularProgressIndicator(Modifier.size(17.dp), color = Green, strokeWidth = 2.dp)
                else if (saved || hovered) HoverIcon(if (saved) Ico.DownloadForOffline else Ico.Download, if (saved) tr("Quitar descarga") else tr("Descargar"), tint = if (saved) Green else TextSub, size = 20.dp) {
                    if (saved) { Downloads.remove(listOf(e.song)); Nav.toast(tr("Descarga eliminada")) } else { Podcasts.keep(e, show); Downloads.download(listOf(e.song)) }
                }
            }
            Box(Modifier.size(34.dp), Alignment.Center) {
                if (done || hovered) HoverIcon(Ico.CheckCircle, if (done) tr("Marcar como no escuchado") else tr("Marcar como escuchado"), tint = if (done) Green else TextSub, size = 20.dp) {
                    Podcasts.know(listOf(e), show); Podcasts.mark(e.song.id, !done)
                }
            }
        }
    }
}

/** Un pódcast con sus episodios, el último primero; o un canal que solo hace pódcasts, con todos los suyos. */
@Composable
fun ShowScreen(podcast: Podcast) {
    var page by remember(podcast.id) { mutableStateOf<Podcasts.Page?>(null) }
    var failed by remember(podcast.id) { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    val episodes = remember(podcast.id) { mutableStateListOf<Episode>() }
    var next by remember(podcast.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(podcast.id, retry) {
        if (page != null) return@LaunchedEffect
        failed = false
        val p = Podcasts.page(podcast)
        if (p == null) failed = true else { episodes.clear(); episodes += p.episodes.distinctBy { it.song.id }; next = p.next; page = p }
    }
    LaunchedEffect(Unit) { Extras.refresh() }
    val state = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 8 } }
    var stuck by remember(podcast.id) { mutableStateOf(false) }
    // «Del primero al último»: hacen falta todos, así que se piden enteros, sin prisa
    var oldest by remember(podcast.id) { mutableStateOf(false) }
    LaunchedEffect(nearEnd, next, stuck, oldest) {
        val token = next
        if (!nearEnd && !oldest || token == null || stuck) return@LaunchedEffect
        if (oldest) kotlinx.coroutines.delay(500)
        val more = Podcasts.more(page?.show ?: podcast, token)
        if (more == null) { stuck = true; return@LaunchedEffect } // sin conexión
        val known = episodes.map { it.song.id }.toSet()
        episodes += more.first.filter { it.song.id !in known }.distinctBy { it.song.id }
        next = more.second
    }
    val show = page?.show ?: podcast
    var find by remember(podcast.id) { mutableStateOf("") }; var unheard by remember(podcast.id) { mutableStateOf(false) }
    // Con un filtro caben menos en pantalla: se van pidiendo más hasta llenarla o hasta el primero de todos
    val waiting = oldest && next != null
    val some = if (find.isBlank() && !unheard) episodes else episodes.filter { (!unheard || Podcasts.heard[it.song.id]?.done != true) && (find.isBlank() || SongList.matches(find, it.song.title)) }
    val shown = if (waiting) emptyList() else if (oldest) some.asReversed() else some
    ScrollColumn(Modifier.fillMaxSize(), state, PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(show.cover, Modifier.size(168.dp), if (show.isChannel) 100.dp else 16.dp)
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    if (show.isChannel) Text(if (page?.only == false) tr("Pódcasts") else tr("Canal de pódcasts"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(show.name, color = TextMain, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val link = if (show.channel.isEmpty() || show.isChannel) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { Nav.go(Screen.ArtistView(show.channel, show.author)) }
                    Text(if (!show.isChannel) show.author else page?.shows?.size?.takeIf { it > 0 }?.let(::showsLabel).orEmpty(), color = TextSub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp).then(link))
                    // Un canal que ya seguías como artista también cuenta
                    val asArtist = show.isChannel && Followed.isFollowing(show.id)
                    val on = asArtist || Podcasts.isFollowed(show.id)
                    SmallButton(if (on) tr("Siguiendo") else tr("Seguir"), filled = !on) {
                        if (asArtist) Followed.toggle(RelatedArtist(show.id, show.name, show.cover, tr("Artista")))
                        if (!on || Podcasts.isFollowed(show.id)) Podcasts.toggle(show)
                    }
                    if (!show.isChannel && page != null) Box(Modifier.padding(top = 8.dp)) {
                        var choosing by remember { mutableStateOf(false) }; val skip = Podcasts.intro(show.name)
                        Row(Modifier.clip(RoundedCornerShape(50)).pointerHoverIcon(PointerIcon.Hand).clickable { choosing = true }.padding(horizontal = 6.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            Icon(Ico.SkipNext, null, tint = if (skip > 0) Green else TextSub, modifier = Modifier.size(16.dp))
                            Text(if (skip > 0) tr("Se salta la intro: {0}", introLabel(skip)) else tr("Saltar la intro"), color = if (skip > 0) Green else TextSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        androidx.compose.material3.DropdownMenu(choosing, { choosing = false }, containerColor = MenuColor, border = MenuEdge) {
                            Podcasts.introChoices.forEach { n -> androidx.compose.material3.DropdownMenuItem({ Text(if (n == 0) tr("No saltar nada") else introLabel(n), color = if (n == skip) Green else TextMain) }, onClick = { Podcasts.skipIntro(show.name, n); choosing = false }) }
                        }
                    }
                }
            }
        }
        val about = page?.about.orEmpty()
        if (about.isNotEmpty()) item {
            var open by remember { mutableStateOf(false) }
            Text(about, color = TextSub, fontSize = 13.sp, lineHeight = 19.sp, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { open = !open }.padding(horizontal = 24.dp, vertical = 4.dp))
        }
        if (page == null) item {
            if (failed) Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) { Text(tr("Sin conexión. Prueba otra vez."), color = TextSub); SmallButton(tr("Reintentar")) { retry++ } }
            else Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = Green) }
        }
        if (show.isChannel) {
            item { Head(tr("Pódcasts")) }
            item { ShowShelf(page?.shows.orEmpty()) }
            item { Head(tr("Todos los episodios")) }
        }
        if (episodes.size > 9) item(key = "find") {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                SearchPill(find, { find = it }, Modifier.width(320.dp), tr("Buscar un episodio"))
                PillButton(tr("Por escuchar"), filled = unheard) { unheard = !unheard }
                if (!show.isChannel) PillButton(tr("Del primero al último"), filled = oldest) { oldest = !oldest }
            }
        }
        if (waiting) item(key = "waiting") { Text(tr("Buscando los primeros · van {0} episodios", episodes.size), color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) }
        if (page != null && episodes.isNotEmpty() && shown.isEmpty() && next == null) item { Text(if (find.isBlank()) tr("Los has escuchado todos") else tr("Ningún episodio se llama así"), color = TextSub, modifier = Modifier.padding(24.dp)) }
        shown.forEach { e ->
            item(key = e.song.id) {
                EpisodeRow(e, show) { Player.playEpisode(episodes, e, show) }
            }
        }
        if (page != null && next != null) item {
            if (stuck) Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) { Text(tr("Sin conexión. Prueba otra vez."), color = TextSub); SmallButton(tr("Reintentar")) { stuck = false } }
            else Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Green, strokeWidth = 2.dp) }
        }
    }
}

@Composable
private fun Still(e: Episode, width: Dp, part: Float) = Box(Modifier.width(width).aspectRatio(16f / 9).clip(RoundedCornerShape(10.dp)).background(Elevated)) {
    AsyncImage(if (width > 200.dp) e.still else e.smallStill, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    if (part > 0) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.55f))) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(Green)) }
}

@Composable
private fun Head(text: String) = Text(text, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 18.dp, bottom = 12.dp))
