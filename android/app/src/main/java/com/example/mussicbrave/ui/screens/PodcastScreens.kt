package com.example.mussicbrave.ui.screens

import com.example.mussicbrave.ui.columns
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.mussicbrave.introLabel
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Episode
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Podcast
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.episodeLabel
import com.example.mussicbrave.podcastTopics
import com.example.mussicbrave.tr
import com.example.mussicbrave.showsLabel
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.FollowedArtist
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.playback.OfflineDownloads
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.LocalDownloadedIds
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Los pódcasts: buscar, seguir escuchando los que están a medias y los que sigues. */
@Composable
fun PodcastsScreen(controller: PlayerController, actions: AppActions, bottomPadding: Dp) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    // null: buscando; lista vacía con [failed]: no se ha podido
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val found by produceState<List<Podcast>?>(null, query.trim(), retry) {
        value = null; failed = false
        if (query.isBlank()) return@produceState
        delay(400)
        val r = Podcasts.search(query.trim())
        failed = r == null
        value = r.orEmpty()
    }
    // Lo que hayas hecho en otro aparato, y si ha salido algo de los que sigues
    LaunchedEffect(Unit) { com.example.mussicbrave.Extras.refresh(); Podcasts.lookSoon(60 * 60_000L) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(actions.back) { Icon(Ico.ArrowBack, tr("Atrás"), tint = Color.White) }
            Text(tr("Pódcasts"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Color(0xFF1F1F1F)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (query.isEmpty()) Text(tr("Busca un pódcast"), color = SpotifyTextSecondary, fontSize = 15.sp)
                BasicTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(SpotifyGreen),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
                )
            }
            if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Ico.Close, tr("Borrar"), tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp)) }
        }
        val open = { p: Podcast -> keyboard?.hide(); actions.openCollection(MusicCollection.Show(p)) }
        val list = found
        if (query.isNotBlank()) when {
            list == null -> Waiting()
            list.isEmpty() -> Message(if (failed) tr("Sin conexión. Prueba otra vez.") else tr("No hemos encontrado nada para «{0}»", query.trim()), if (failed) ({ retry++ }) else null)
            else -> LazyColumn(Modifier.fillMaxSize(), com.example.mussicbrave.ui.rememberPlace(), contentPadding = PaddingValues(bottom = bottomPadding)) { items(list, { it.id }) { ShowRow(it) { open(it) } } }
        } else {
            val started = Podcasts.started; val followed = Podcasts.followed; val news = Podcasts.news
            val saved = LocalDownloadedIds.current
            val kept = Podcasts.kept.values.filter { it.song.id in saved }.sortedByDescending { it.on }
            val across = columns(2, 210)
            LazyColumn(Modifier.fillMaxSize(), com.example.mussicbrave.ui.rememberPlace(), contentPadding = PaddingValues(bottom = bottomPadding)) {
                if (started.isNotEmpty()) {
                    item { Head(tr("Seguir escuchando")) }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(started, { it.song.id }) { h ->
                                val e = h.episode
                                EpisodeCard(e, episodeLabel(e, h), h.part) { controller.playEpisode(listOf(e), e, h.show) }
                            }
                        }
                    }
                }
                if (news.isNotEmpty()) {
                    item { Head(tr("Episodios nuevos")) }
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(news, { it.episode.song.id }) { n -> EpisodeCard(n.episode, n.show.name, 0f) { controller.playEpisode(listOf(n.episode), n.episode, n.show) } }
                        }
                    }
                }
                if (kept.isNotEmpty()) {
                    item { Head(tr("Descargados")) }
                    val all = kept.map { it.episode }
                    items(kept, { "k" + it.song.id }) { h -> EpisodeRow(h.episode, h.show, controller, actions, withShow = true) { controller.playEpisode(all, h.episode, h.show) } }
                }
                if (followed.isNotEmpty()) {
                    item { Head(tr("Los que sigues")) }
                    items(followed, { it.id }) { ShowRow(it) { open(it) } }
                }
                item { Head(tr("Por temas")) }
                items(podcastTopics().withIndex().chunked(across)) { pair ->
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (i, topic) ->
                            val c = topicColor(i)
                            Text(
                                topic, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                modifier = Modifier.weight(1f).bounceClick(0.96f) { query = topic }.clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(c, lerp(c, Color.Black, 0.35f)))).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 34.dp)
                            )
                        }
                        repeat(across - pair.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (started.isEmpty() && followed.isEmpty()) item { Text(tr("Sigue los que te gusten: aquí los tendrás, con los episodios que dejes a medias."), color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp)) }
            }
        }
    }
}

/** Los episodios a medias de este mes, en fila, para Inicio. */
@Composable
internal fun StartedShelf(list: List<Podcasts.Heard>, controller: PlayerController) = LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    items(list, { it.song.id }) { h ->
        val e = h.episode
        EpisodeCard(e, episodeLabel(e, h), h.part) { if (controller.currentSong?.id == e.song.id) controller.togglePlayPause() else controller.playEpisode(listOf(e), e, h.show) }
    }
}

/** Los pódcasts de un canal, en fila. */
@Composable
fun ShowShelf(shows: List<Podcast>, actions: AppActions) = LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    items(shows, { it.id }) { p ->
        Column(Modifier.width(140.dp).bounceClick(0.96f) { actions.openCollection(MusicCollection.Show(p)) }) {
            Artwork(p.cover, Modifier.size(140.dp), RoundedCornerShape(14.dp))
            Text(p.name, color = Color.White, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private val Podcasts.Heard.episode get() = Episode(song, (length / 1000).toInt(), "")

@Composable
private fun EpisodeCard(e: Episode, label: String, part: Float, onPlay: () -> Unit) = Column(Modifier.width(210.dp).bounceClick(0.97f, onPlay)) {
    Box(Modifier.clip(RoundedCornerShape(12.dp))) {
        Artwork(e.still, Modifier.fillMaxWidth().aspectRatio(16f / 9), fallbackUrl = e.smallStill)
        if (part > 0) Progress(part, Modifier.align(Alignment.BottomCenter))
    }
    Text(e.song.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    Text(label, color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Un episodio en una lista: tocarlo lo pone; a la derecha se descarga y se marca como escuchado. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeRow(e: Episode, show: Podcast?, controller: PlayerController, actions: AppActions, withShow: Boolean = false, onPlay: () -> Unit) {
    val h = Podcasts.heard[e.song.id]; val now = controller.currentSong?.id == e.song.id; val done = h?.done == true
    val saved = e.song.id in LocalDownloadedIds.current
    val coming by remember(e.song.id) { OfflineDownloads.progress.map { it[e.song.id] }.distinctUntilChanged() }.collectAsState(OfflineDownloads.progress.value[e.song.id])
    Row(
        Modifier.fillMaxWidth().combinedClickable(
            onLongClick = { Podcasts.know(listOf(e), show); actions.showSongOptions(e.song, null) },
            onClick = { if (now) controller.togglePlayPause() else onPlay() }
        ).padding(start = 16.dp, end = 8.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.clip(RoundedCornerShape(10.dp))) {
            Artwork(e.smallStill, Modifier.width(104.dp).height(58.5.dp))
            if (h != null && h.part > 0) Progress(h.part, Modifier.align(Alignment.BottomCenter).width(104.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.song.title, color = if (now) SpotifyGreen else if (done) SpotifyTextSecondary else Color.White, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(show?.name?.takeIf { withShow }, episodeLabel(e, h)).filter { it.isNotEmpty() }.joinToString(" · "), color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(4.dp))
        val part = coming
        when {
            saved -> RowIcon(Ico.DownloadForOffline, tr("Quitar descarga"), SpotifyGreen) { actions.removeDownload(listOf(e.song)) }
            part != null -> Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClickLabel = tr("Cancelar")) { actions.removeDownload(listOf(e.song)) }, Alignment.Center) {
                if (part > 0f) CircularProgressIndicator(progress = { part }, color = SpotifyGreen, trackColor = Color.White.copy(alpha = 0.15f), strokeWidth = 2.dp, modifier = Modifier.size(19.dp))
                else CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(19.dp))
            }
            else -> RowIcon(Ico.Download, tr("Descargar"), Color.White.copy(alpha = 0.45f)) { Podcasts.keep(e, show); actions.download(listOf(e.song)) }
        }
        RowIcon(Ico.CheckCircle, if (done) tr("Marcar como no escuchado") else tr("Marcar como escuchado"), if (done) SpotifyGreen else Color.White.copy(alpha = 0.25f)) { Podcasts.know(listOf(e), show); Podcasts.mark(e.song.id, !done) }
    }
}

@Composable
private fun RowIcon(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) =
    Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) { Icon(icon, label, tint = tint, modifier = Modifier.size(21.dp)) }

/** Un pódcast con sus episodios, el último primero; o un canal que solo hace pódcasts, con todos los suyos. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShowScreen(podcast: Podcast, controller: PlayerController, actions: AppActions, artists: FollowedArtists, bottomPadding: Dp) {
    val scope = rememberCoroutineScope()
    var page by remember(podcast.id) { mutableStateOf<Podcasts.Page?>(null) }
    var failed by remember(podcast.id) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val episodes = remember(podcast.id) { mutableStateListOf<Episode>() }
    var next by remember(podcast.id) { mutableStateOf<String?>(null) }
    var loading by remember(podcast.id) { mutableStateOf(false) }
    LaunchedEffect(podcast.id, retry) {
        if (page != null) return@LaunchedEffect
        failed = false
        val p = Podcasts.page(podcast)
        if (p == null) failed = true else { episodes.clear(); episodes += p.episodes.distinctBy { it.song.id }; next = p.next; page = p }
    }
    LaunchedEffect(Unit) { com.example.mussicbrave.Extras.refresh() }
    val list = com.example.mussicbrave.ui.rememberPlace()
    val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 8 } }
    var stuck by remember(podcast.id) { mutableStateOf(false) }
    // «Desde el primero»: hacen falta todos, así que se piden enteros, sin prisa
    var oldest by rememberSaveable(podcast.id) { mutableStateOf(false) }
    LaunchedEffect(nearEnd, next, stuck, oldest) {
        val token = next
        if (!nearEnd && !oldest || token == null || loading || stuck) return@LaunchedEffect
        loading = true
        scope.launch {
            if (oldest) kotlinx.coroutines.delay(500)
            val more = Podcasts.more(page?.show ?: podcast, token)
            if (more == null) stuck = true // sin conexión
            else { val known = episodes.map { it.song.id }.toSet(); episodes += more.first.filter { it.song.id !in known }.distinctBy { it.song.id }; next = more.second }
            loading = false
        }
    }
    val show = page?.show ?: podcast
    var find by rememberSaveable(podcast.id) { mutableStateOf("") }; var unheard by rememberSaveable(podcast.id) { mutableStateOf(false) }
    // Con un filtro caben menos en pantalla: se van pidiendo más hasta llenarla o hasta el primero de todos
    val waiting = oldest && next != null
    val some = if (find.isBlank() && !unheard) episodes else episodes.filter { (!unheard || Podcasts.heard[it.song.id]?.done != true) && (find.isBlank() || com.example.mussicbrave.SongList.matches(find, it.song.title)) }
    val shown = if (waiting) emptyList() else if (oldest) some.asReversed() else some
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        IconButton(actions.back, Modifier.padding(start = 4.dp, top = 4.dp)) { Icon(Ico.ArrowBack, tr("Atrás"), tint = Color.White) }
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = bottomPadding)) {
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(show.cover, Modifier.size(116.dp), if (show.isChannel) CircleShape else RoundedCornerShape(16.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        if (show.isChannel) Text(if (page?.only == false) tr("Pódcasts") else tr("Canal de pódcasts"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(show.name, color = Color.White, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val link = if (show.channel.isEmpty() || show.isChannel) Modifier else Modifier.clickable { actions.openCollection(MusicCollection.Artist(show.author, show.channel)) }
                        Text(if (!show.isChannel) show.author else page?.shows?.size?.takeIf { it > 0 }?.let(::showsLabel).orEmpty(), color = SpotifyTextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp).then(link))
                        // Un canal que ya seguías como artista también cuenta
                        val asArtist = show.isChannel && artists.isFollowing(show.id)
                        val on = asArtist || Podcasts.isFollowed(show.id)
                        Text(
                            if (on) tr("Siguiendo") else tr("Seguir"), color = if (on) SpotifyGreen else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.bounceClick(0.93f) {
                                if (asArtist) artists.toggle(FollowedArtist(show.name, show.id, show.cover))
                                if (!on || Podcasts.isFollowed(show.id)) Podcasts.toggle(show)
                            }.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                        if (!show.isChannel && page != null) {
                            var choosing by remember { mutableStateOf(false) }; val skip = Podcasts.intro(show.name)
                            Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { choosing = true }.padding(horizontal = 6.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                                Icon(Ico.SkipNext, null, tint = if (skip > 0) SpotifyGreen else SpotifyTextSecondary, modifier = Modifier.size(16.dp))
                                Text(if (skip > 0) tr("Se salta la intro: {0}", introLabel(skip)) else tr("Saltar la intro"), color = if (skip > 0) SpotifyGreen else SpotifyTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (choosing) IntroDialog(show.name) { choosing = false }
                        }
                    }
                }
            }
            val about = page?.about.orEmpty()
            if (about.isNotEmpty()) item {
                var open by remember { mutableStateOf(false) }
                Text(
                    about, color = SpotifyTextSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { open = !open }.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            if (page == null) item { if (failed) Message(tr("Sin conexión. Prueba otra vez.")) { retry++ } else Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen) } }
            if (show.isChannel) {
                item { Head(tr("Pódcasts")) }
                item { ShowShelf(page?.shows.orEmpty(), actions) }
                item { Head(tr("Todos los episodios")) }
            }
            if (episodes.size > 9) item(key = "find") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    SearchPill(find, { find = it }, Modifier.weight(1f), tr("Buscar un episodio"))
                    Text(
                        tr("Por escuchar"), color = if (unheard) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.height(36.dp).clip(RoundedCornerShape(50)).background(if (unheard) SpotifyGreen else Color.White.copy(alpha = 0.08f)).toggleable(unheard, role = Role.Checkbox) { unheard = it }.padding(horizontal = 14.dp).wrapContentHeight()
                    )
                    if (!show.isChannel) Box(Modifier.size(36.dp).clip(CircleShape).background(if (oldest) SpotifyGreen else Color.White.copy(alpha = 0.08f)).toggleable(oldest, role = Role.Checkbox) { oldest = it }, Alignment.Center) {
                        Icon(Ico.SwapVert, tr("Del primero al último"), tint = if (oldest) Color.Black else Color.White, modifier = Modifier.size(19.dp))
                    }
                }
            }
            if (waiting) item(key = "waiting") { Text(tr("Buscando los primeros · van {0} episodios", episodes.size), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) }
            if (page != null && episodes.isNotEmpty() && shown.isEmpty() && next == null) item { Message(if (find.isBlank()) tr("Los has escuchado todos") else tr("Ningún episodio se llama así"), null) }
            items(shown, { it.song.id }) { e ->
                EpisodeRow(e, show, controller, actions) { controller.playEpisode(episodes, e, show) }
            }
            if (stuck) item { Message(tr("Sin conexión. Prueba otra vez.")) { stuck = false } }
            if (loading) item { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen, modifier = Modifier.size(24.dp), strokeWidth = 2.dp) } }
        }
    }
}

/** Cuánto se salta del principio de cada episodio de [show]. */
@Composable
private fun IntroDialog(show: String, onDismiss: () -> Unit) = androidx.compose.material3.AlertDialog(
    onDismissRequest = onDismiss, containerColor = Color(0xFF121212), confirmButton = {},
    title = { Text(tr("Saltar la intro"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("Cada episodio de «{0}» empezará pasado ese tiempo.", show), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            Podcasts.introChoices.forEach { n ->
                val on = Podcasts.intro(show) == n
                Text(if (n == 0) tr("No saltar nada") else introLabel(n), color = if (on) SpotifyGreen else Color.White, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).selectable(on, role = Role.RadioButton) { Podcasts.skipIntro(show, n); onDismiss() }.padding(horizontal = 12.dp, vertical = 13.dp))
            }
        }
    }
)

@Composable
private fun ShowRow(p: Podcast, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Artwork(p.cover, Modifier.size(60.dp), RoundedCornerShape(10.dp))
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
        Text(p.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.author.ifEmpty { tr("Canal de pódcasts") }, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Progress(part: Float, modifier: Modifier) = Box(modifier.fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.55f))) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(SpotifyGreen)) }

@Composable
private fun Head(text: String) = Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 10.dp))

@Composable
private fun Waiting() = Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen) }

@Composable
private fun Message(text: String, onRetry: (() -> Unit)?) = Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
    Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)), Alignment.Center) { Icon(Ico.Mic, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
    Text(text, color = SpotifyTextSecondary, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (onRetry != null) Text(tr("Reintentar"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.bounceClick(0.93f, onRetry).clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 22.dp, vertical = 10.dp))
}

private fun topicColor(i: Int) = listOf(0xFFE8115B, 0xFFBA5D07, 0xFF7D1F2F, 0xFF477D95, 0xFF148A08, 0xFF503750, 0xFF1E3264, 0xFFD84000, 0xFF8D67AB, 0xFF27856A).let { Color(it[i % it.size]) }
