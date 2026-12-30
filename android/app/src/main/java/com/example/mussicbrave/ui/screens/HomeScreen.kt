package com.example.mussicbrave.ui.screens

import com.example.mussicbrave.ui.columns
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.clickable
import com.example.mussicbrave.Categories
import com.example.mussicbrave.HomeRows
import com.example.mussicbrave.CoverStyle
import com.example.mussicbrave.recommend.DailyMix
import com.example.mussicbrave.ui.components.shimmer
import com.example.mussicbrave.ui.components.SongRowSkeleton
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.MusicCategory
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.RecommendationState
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.EqualizerIcon
import com.example.mussicbrave.ui.components.LikedCover
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.components.SectionTitle
import com.example.mussicbrave.ui.components.SongRow
import com.example.mussicbrave.ui.components.SpotifyChip
import com.example.mussicbrave.ui.components.UserAvatar
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.bounceCombinedClick
import com.example.mussicbrave.ui.components.enterAnimation
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyHighlight
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import java.util.Calendar
import kotlinx.coroutines.launch

private sealed class QuickItem {
    abstract val key: String
    data object Liked : QuickItem() { override val key = "q-liked" }
    data class OfPlaylist(val playlist: Playlist) : QuickItem() { override val key = "q-pl-${playlist.id}" }
    data class OfSong(val song: Song) : QuickItem() { override val key = "q-song-${song.id}" }
    data class OfCollection(val collection: MusicCollection.Curated) : QuickItem() { override val key = "q-c-${collection.key}" }
}

// Colores de las portadas "Hecho para ti" (como los de Spotify)
private val MixColors = listOf(
    Color(0xFF1E3264), Color(0xFFE8115B), Color(0xFF148A08), Color(0xFFBA5D07), Color(0xFF8D67AB), Color(0xFF477D95),
    Color(0xFFB02897), Color(0xFF0D73EC), Color(0xFFE1118C), Color(0xFF537AA1)
)
private val DiscoverColor = Color(0xFF1A6B8A)
private val RadarColor = Color(0xFF0D8C6E)
private val RepeatColor = Color(0xFFD7265F)
private val RewindColor = Color(0xFFE0751A)
private val MemoryColor = Color(0xFF7A4FBF)

private fun mixCollection(mix: DailyMix) = MusicCollection.Curated(
    key = "dailymix-${mix.number}",
    title = mix.title,
    subtitle = mix.subtitle,
    songs = mix.songs,
    style = CoverStyle(mix.title, "", mix.coverUrl, MixColors[(mix.number - 1) % MixColors.size])
)

/** «Para esta tarde», «Para esta noche»…: lo que sueles poner a esta hora. */
private fun nowCollection(mix: com.example.mussicbrave.recommend.NowMix) = MusicCollection.Curated(
    key = "now",
    title = mix.title,
    subtitle = mix.subtitle,
    songs = mix.songs,
    style = CoverStyle(tr("Para"), mix.title.substringAfter(tr("Para ")), mix.coverUrl, SpotifyGreen)
)

private fun discoverCollection(songs: List<Song>) = MusicCollection.Curated(
    key = "discover-weekly",
    title = tr("Descubrimiento semanal"),
    subtitle = tr("Tu mezcla semanal de música nueva, elegida para ti. Se actualiza cada lunes."),
    songs = songs,
    style = CoverStyle(tr("Descubrimiento"), tr("semanal"), songs.firstOrNull()?.thumbnailUrl, DiscoverColor)
)

private fun radarCollection(songs: List<Song>) = MusicCollection.Curated(
    key = "release-radar",
    title = tr("Radar de novedades"),
    subtitle = tr("Lo último de los artistas que escuchas. Se actualiza cada viernes."),
    songs = songs,
    style = CoverStyle(tr("Radar de"), tr("novedades"), songs.firstOrNull()?.thumbnailUrl, RadarColor)
)

private fun repeatCollection(songs: List<Song>) = MusicCollection.Curated(
    key = "on-repeat",
    title = tr("En repetición"),
    subtitle = tr("Las canciones que más has escuchado este mes."),
    songs = songs,
    style = CoverStyle(tr("En"), tr("repetición"), songs.firstOrNull()?.thumbnailUrl, RepeatColor)
)

private fun rewindCollection(songs: List<Song>) = MusicCollection.Curated(
    key = "repeat-rewind",
    title = tr("Cápsula del tiempo"),
    subtitle = tr("Canciones que escuchabas mucho y hace tiempo que no suenan."),
    songs = songs,
    style = CoverStyle(tr("Cápsula"), tr("del tiempo"), songs.firstOrNull()?.thumbnailUrl, RewindColor)
)

/** Lo que más sonaba por estas fechas, otro año. */
private fun memoryCollection(mix: com.example.mussicbrave.recommend.NowMix) = MusicCollection.Curated(
    key = "memory",
    title = mix.title,
    subtitle = mix.subtitle,
    songs = mix.songs,
    style = CoverStyle(tr("Por estas fechas"), mix.title.replaceFirstChar { it.lowercase() }, mix.coverUrl, MemoryColor)
)

private fun forYouCollection(songs: List<Song>) = MusicCollection.Curated(
    key = "for-you",
    title = tr("Recomendado para ti"),
    subtitle = tr("Canciones elegidas según lo que escuchas, tus me gusta y tus playlists."),
    songs = songs,
    style = CoverStyle(tr("Para"), tr("ti"), songs.firstOrNull()?.thumbnailUrl, Color(0xFF5B3FD6))
)

@Composable
fun HomeScreen(
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    recs: RecommendationState,
    followed: FollowedArtists,
    listState: LazyListState,
    bottomPadding: Dp
) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 6..12 -> tr("Buenos días")
            in 13..20 -> tr("Buenas tardes")
            else -> tr("Buenas noches")
        }
    }
    var filter by rememberSaveable { mutableIntStateOf(0) } // 0 Todo, 1 Música, 2 Favoritos
    val home = recs.home

    val accentUrl = controller.currentSong?.thumbnailUrl ?: library.history.firstOrNull()?.thumbnailUrl
    val accent = rememberDominantColor(accentUrl, fallback = Color(0xFF3A2A6E))
    val headerAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 0.25f
            else 1f - (listState.firstVisibleItemScrollOffset / 700f).coerceIn(0f, 0.75f)
        }
    }

    val history = library.history
    // Listas "Hecho para ti" en el orden de Spotify
    val madeForYou = remember(home) {
        buildList {
            home.nowMix?.let { add(nowCollection(it)) }
            home.dailyMixes.forEach { add(mixCollection(it)) }
            if (home.discoverWeekly.isNotEmpty()) add(discoverCollection(home.discoverWeekly))
            if (home.releaseRadar.isNotEmpty()) add(radarCollection(home.releaseRadar))
            if (home.onRepeat.isNotEmpty()) add(repeatCollection(home.onRepeat))
            if (home.repeatRewind.isNotEmpty()) add(rewindCollection(home.repeatRewind))
            home.memory?.let { add(memoryCollection(it)) }
        }
    }
    // Si llega una lista nueva delante («Para esta tarde»), que se vea y no quede escondida a la izquierda
    val madeForYouState = androidx.compose.foundation.lazy.rememberLazyListState()
    val firstTitle = madeForYou.firstOrNull()?.title
    var shownTitle by rememberSaveable { androidx.compose.runtime.mutableStateOf(firstTitle) }
    androidx.compose.runtime.LaunchedEffect(firstTitle) { if (shownTitle != firstTitle) { shownTitle = firstTitle; madeForYouState.scrollToItem(0) } }
    val pins = com.example.mussicbrave.Pins.all()
    val quickItems = remember(library.version, madeForYou, pins) {
        buildList {
            add(QuickItem.Liked)
            madeForYou.take(2).forEach { add(QuickItem.OfCollection(it)) }
            // Las que has fijado arriba, las primeras; con muchas fijadas salen más
            com.example.mussicbrave.Pins.first(library.playlists) { library.uids[it.id] }.take(library.playlists.count { library.uids[it.id] in pins }.coerceIn(3, 5)).forEach { add(QuickItem.OfPlaylist(it)) }
            madeForYou.drop(2).take(2).forEach { add(QuickItem.OfCollection(it)) }
            history.forEach { if (size < 8) add(QuickItem.OfSong(it)) }
        }.take(8)
    }

    // Deslizar hacia abajo: vuelve a calcular tus recomendaciones
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var userRefreshing by remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(recs.isLoading) { if (!recs.isLoading) userRefreshing = false }
    val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = userRefreshing,
        onRefresh = {
            userRefreshing = true
            scope.launch { recs.refresh(force = true) }
        },
        state = pullState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = userRefreshing,
                containerColor = com.example.mussicbrave.ui.theme.DialogColor,
                color = SpotifyGreen,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
            )
        }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(340.dp)
                .graphicsLayer { alpha = headerAlpha }
                .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.6f), Color.Transparent)))
        )

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomPadding),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "top") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .horizontalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UserAvatar(Modifier.bounceClick(0.9f, actions.openSettings))
                    Spacer(Modifier.width(2.dp))
                    // Si en el PC está sonando algo: acceso directo al mando
                    com.example.mussicbrave.PcLink.pcNowPlaying?.let { now ->
                        SpotifyChip(now.take(28) + if (now.length > 28) "…" else "", true, actions.openPcRemote, icon = com.example.mussicbrave.ui.components.Ico.Computer)
                    }
                    SpotifyChip(tr("Todo"), filter == 0, { filter = 0 })
                    SpotifyChip(tr("Música"), filter == 1, { filter = 1 })
                    SpotifyChip(tr("Favoritos"), filter == 2, { filter = 2 })
                    // Acceso directo a tus alarmas con música
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    val nextAlarm = remember(library.version) { com.example.mussicbrave.playback.MusicAlarm.next(ctx) }
                    SpotifyChip(
                        nextAlarm?.let { tr("Alarma ") + "%02d:%02d".format(it.first.hour, it.first.minute) } ?: tr("Alarmas"),
                        false, actions.openAlarms
                    )
                }
            }

            item(key = "greeting") {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        greeting,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        modifier = Modifier
                            .weight(1f)
                            .enterAnimation("home-greeting")
                    )
                    // Pedirle algo al asistente sin decir su nombre
                    val here = androidx.compose.ui.platform.LocalContext.current
                    val talk = com.example.mussicbrave.ui.rememberMic { com.example.mussicbrave.playback.Assistant.talk(here) }
                    if (com.example.mussicbrave.playback.Assistant.on) androidx.compose.material3.IconButton(talk) { androidx.compose.material3.Icon(com.example.mussicbrave.ui.components.Ico.Mic, tr("Pedir por voz"), tint = Color.White) }
                    // Aviso de sesión privada (como el candado azul de Spotify)
                    androidx.compose.animation.AnimatedVisibility(controller.privateSession) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF2E77D0))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Icon(
                                Ico.Lock, null,
                                tint = Color.White, modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Sesión privada"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (filter == 2) {
                item(key = "fav-title") { SectionTitle(tr("Tus me gusta")) }
                if (library.liked.isEmpty()) {
                    item(key = "fav-empty") {
                        Text(
                            tr("Pulsa el corazón en cualquier canción para guardarla aquí."),
                            color = SpotifyTextSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
                itemsIndexed(library.liked, key = { _, s -> "fav-${s.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        isCurrent = controller.currentSong?.id == song.id,
                        isPlaying = controller.isPlaying,
                        isLiked = true,
                        onClick = { actions.play(library.liked, index, tr("Tus me gusta")) },
                        onMore = { actions.showSongOptions(song, MusicCollection.Liked) },
                        modifier = Modifier.animateItem()
                    )
                }
                return@LazyColumn
            }

            item(key = "quick") {
                Column(
                    Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val across = if (columns(2, 200) >= 4) 4 else 2
                    quickItems.chunked(across).forEachIndexed { row, pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEachIndexed { col, item ->
                                QuickTile(
                                    item = item,
                                    controller = controller,
                                    library = library,
                                    actions = actions,
                                    modifier = Modifier
                                        .weight(1f)
                                        .enterAnimation("home-${item.key}", row * across + col)
                                )
                            }
                            repeat(across - pair.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            // ---------------- Hecho para ti (Daily Mix, Descubrimiento semanal, Radar…)
            if (HomeRows.shows("mixes") && (madeForYou.isNotEmpty() || recs.isLoading)) {
                item(key = "mfy-title") { SectionTitle(tr("Hecho para ti")) }
                item(key = "mfy") {
                    LazyRow(
                        state = madeForYouState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (madeForYou.isEmpty()) {
                            items(4) { CardSkeleton() }
                        }
                        itemsIndexed(madeForYou, key = { _, c -> "mfy-${c.key}" }) { index, collection ->
                            AlbumCard(
                                title = collection.title,
                                subtitle = collection.subtitle,
                                onClick = { actions.openCollection(collection) },
                                modifier = Modifier.enterAnimation("mfy-${collection.key}", index)
                            ) {
                                collection.style?.let { MadeForYouCover(it, Modifier.fillMaxSize()) }
                            }
                        }
                    }
                }
            }

            // ---------------- Tu resumen (estilo Wrapped)
            if (history.isNotEmpty() && HomeRows.shows("stats")) {
                item(key = "stats-card") {
                    Row(
                        Modifier
                            .padding(start = 16.dp, end = 16.dp, top = 24.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF1ED760), Color(0xFF0B7A3B), Color(0xFF1E3264))))
                            .bounceClick(0.97f, actions.openStats)
                            .padding(horizontal = 18.dp, vertical = 16.dp)
                            .enterAnimation("stats-card"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Tu resumen"), color = Color.Black, fontWeight = FontWeight.Black, fontSize = 22.sp)
                            Text(tr("Tus minutos, artistas y canciones top"), color = Color.Black.copy(alpha = 0.75f),
                                fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.material3.Icon(
                                Ico.AutoAwesome, null,
                                tint = SpotifyGreen, modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // ---------------- Tus amigos
            if (com.example.mussicbrave.CloudAccount.email != null && HomeRows.shows("friends")) item(key = "friends") {
                Box(Modifier.padding(top = 26.dp, bottom = 4.dp).enterAnimation("friends")) { com.example.mussicbrave.ui.FriendsStrip(actions.openFriends) }
            }

            // ---------------- Con tus amigos: Jam (la cola entre todos) y Blend (la mezcla de dos)
            if (HomeRows.shows("together")) item(key = "together") {
                val jam = com.example.mussicbrave.Jam.room
                // Cada una con dos de los colores de lo último que has puesto
                val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
                val covers = history.take(8).map { it.thumbnailUrl }
                val colors by produceState(emptyList<Color>(), covers) { value = com.example.mussicbrave.ui.components.livelyColors(app, covers) }
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp).fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min).enterAnimation("together"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TogetherCard(
                        "Jam",
                        if (jam == null) tr("La cola entre todos")
                        else (if (com.example.mussicbrave.Jam.hosting) tr("Tu Jam") else tr("Jam de {0}", jam.host)) + " · " + (if (jam.members.size == 1) tr("1 persona") else tr("{0} personas", jam.members.size)),
                        Ico.Group, colors.take(2), Modifier.weight(1f).fillMaxHeight(), actions.openJam
                    )
                    TogetherCard("Blend", tr("Tus gustos y los de un amigo"), Ico.Shuffle, colors.drop(2), Modifier.weight(1f).fillMaxHeight(), actions.openBlend)
                }
            }
            // ---------------- Música nueva, por el estribillo
            if (HomeRows.shows("tasting")) item(key = "tasting") {
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().enterAnimation("tasting").bounceClick(0.97f, actions.openTasting).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.07f)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(Ico.Discover, null, tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(tr("Descubre deslizando"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(tr("Música nueva, por el estribillo"), color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            // ---------------- Un juego con tu música
            if (HomeRows.shows("quiz")) item(key = "quiz") {
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().enterAnimation("quiz").bounceClick(0.97f, { actions.openQuiz(null) }).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.07f)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(Ico.Quiz, null, tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(tr("Adivina la canción"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(tr("Un juego con tu música"), color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // ---------------- Los episodios a medias y tus emisoras; con «Música» o «Favoritos», no
            if (filter == 0) {
                val started = com.example.mussicbrave.Podcasts.started.filter { it.on > System.currentTimeMillis() - 30 * 24 * 3600_000L }.take(8)
                if (started.isNotEmpty() && HomeRows.shows("started")) {
                    item(key = "started-title") { SectionTitle(tr("Seguir escuchando")) }
                    item(key = "started") { StartedShelf(started, controller) }
                }
                val stations = com.example.mussicbrave.Stations.mine
                if (stations.isNotEmpty() && HomeRows.shows("stations")) {
                    item(key = "stations-title") { SectionTitle(tr("Tus emisoras")) }
                    item(key = "stations") { StationShelf(stations, controller) { s -> com.example.mussicbrave.Stations.know(listOf(s)); actions.showSongOptions(s.song, null) } }
                }
            }

            val discs = com.example.mussicbrave.Discs.all.take(15)
            if (discs.isNotEmpty() && HomeRows.shows("discs")) {
                item(key = "discs-title") { SectionTitle(tr("Tus álbumes")) }
                item(key = "discs") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(discs, key = { _, d -> d.id }) { _, d ->
                            AlbumCard(title = d.name, subtitle = d.artist, size = 128.dp, onClick = { actions.openCollection(MusicCollection.YtPlaylist(d.src, d.name, d.cover, "", d.artist)) }) {
                                Artwork(d.cover, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                            }
                        }
                    }
                }
            }

            if (history.isNotEmpty() && HomeRows.shows("recent")) {
                item(key = "recent-title") { SectionTitle(tr("Escuchado recientemente")) }
                item(key = "recent") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(history, key = { _, s -> s.id }) { index, song ->
                            AlbumCard(
                                title = song.title,
                                subtitle = song.artist,
                                size = 128.dp,
                                onClick = { actions.play(history, index, tr("Escuchado recientemente")) },
                                modifier = Modifier.enterAnimation("recent-${song.id}", index)
                            ) {
                                Artwork(song.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                            }
                        }
                    }
                }
            }

            // ---------------- Porque escuchaste…
            if (HomeRows.shows("because")) home.becauseYouListened.forEach { row ->
                val seed = row.seed
                item(key = "byl-title-${seed.id}") {
                    Row(
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Artwork(seed.thumbnailUrl, Modifier.size(44.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                tr("PORQUE ESCUCHASTE"),
                                color = SpotifyTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                seed.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                item(key = "byl-${seed.id}") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(row.songs, key = { _, s -> "byl-${seed.id}-${s.id}" }) { index, song ->
                            AlbumCard(
                                title = song.title,
                                subtitle = song.artist,
                                onClick = { actions.play(row.songs, index, tr("Porque escuchaste {0}", seed.title)) },
                                modifier = Modifier.enterAnimation("byl-${seed.id}-${song.id}", index)
                            ) {
                                Artwork(song.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                            }
                        }
                    }
                }
            }

            // ---------------- Tus artistas favoritos: primero los que sigues y después los que más escuchas
            val followedNames = followed.artists.map { it.name.lowercase() }.toSet()
            val artistCircles = followed.artists.map { a ->
                Triple(a.name, a.avatarUrl, MusicCollection.Artist(a.name, a.channelId))
            } + home.topArtists
                .filter { it.name.lowercase() !in followedNames }
                .map { a -> Triple(a.name, a.song.thumbnailUrl, MusicCollection.Artist(a.name, a.channelId)) }
            if (artistCircles.isNotEmpty() && HomeRows.shows("artists")) {
                item(key = "artists-title") { SectionTitle(tr("Tus artistas favoritos")) }
                item(key = "artists") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(artistCircles.take(12), key = { _, a -> "fa-${a.first}" }) { index, (artistName, image, destination) ->
                            ArtistCircle(
                                name = artistName,
                                imageUrl = image,
                                onClick = { actions.openCollection(destination) },
                                modifier = Modifier.enterAnimation("fa-$artistName", index)
                            )
                        }
                    }
                }
            }

            // ---------------- Recomendado para ti (canciones)
            if (!HomeRows.shows("recs")) Unit
            else if (home.forYou.isNotEmpty()) {
                item(key = "rec-title") {
                    SectionHeaderWithAction(tr("Recomendado para ti"), tr("Ver todo")) {
                        actions.openCollection(forYouCollection(home.forYou))
                    }
                }
                val preview = home.forYou.take(6)
                itemsIndexed(preview, key = { _, s -> "rec-${s.id}" }) { index, song ->
                    SongRow(
                        song = song,
                        isCurrent = controller.currentSong?.id == song.id,
                        isPlaying = controller.isPlaying,
                        isLiked = library.isLiked(song.id),
                        onClick = { actions.play(home.forYou, index, tr("Recomendado para ti")) },
                        onMore = { actions.showSongOptions(song, null) },
                        modifier = Modifier.enterAnimation("rec-${song.id}", index)
                    )
                }
            } else if (recs.isLoading) {
                item(key = "rec-title") { SectionTitle(tr("Recomendado para ti")) }
                items(4, key = { "rec-skel-$it" }) { SongRowSkeleton() }
            }

            // ---------------- Fans de… también escuchan
            if (HomeRows.shows("similar")) home.similarArtists.forEach { group ->
                item(key = "sim-title-${group.artist}") { SectionTitle(tr("Fans de {0} también escuchan", group.artist)) }
                item(key = "sim-${group.artist}") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        itemsIndexed(group.artists, key = { _, a -> "sim-${group.artist}-${a.channelId}" }) { index, a ->
                            ArtistCircle(
                                name = a.name,
                                imageUrl = a.thumbnailUrl,
                                onClick = { actions.openCollection(MusicCollection.Artist(a.name, a.channelId)) },
                                modifier = Modifier.enterAnimation("sim-${a.channelId}", index)
                            )
                        }
                    }
                }
            }

            if (filter != 1 && library.playlists.isNotEmpty() && HomeRows.shows("playlists")) {
                item(key = "pl-title") { SectionTitle(tr("Tus playlists")) }
                item(key = "pls") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(library.playlists, key = { it.id }) { playlist ->
                            AlbumCard(
                                title = playlist.name,
                                subtitle = songsLabel(playlist.songsCount),
                                onClick = { actions.openCollection(MusicCollection.UserPlaylist(playlist.id, playlist.name)) }
                            ) {
                                MosaicCover(library.covers[playlist.id].orEmpty(), Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                            }
                        }
                    }
                }
            }

            // ---------------- Géneros (siempre útiles, y el punto de partida si aún no has escuchado nada)
            if (HomeRows.shows("genres")) item(key = "genres-title") { SectionTitle(if (madeForYou.isEmpty()) tr("Empieza por un género") else tr("Explora géneros")) }
            if (HomeRows.shows("genres")) item(key = "genres") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(Categories.take(10)) { index, category ->
                        AlbumCard(
                            title = tr("Mix {0}", category.title),
                            subtitle = tr("Lo mejor de {0}", category.title.lowercase()),
                            onClick = { actions.openCollection(MusicCollection.Mix(category)) },
                            modifier = Modifier.enterAnimation("mix-${category.title}", index)
                        ) {
                            MixCover(category, Modifier.fillMaxSize())
                        }
                    }
                }
            }
            item(key = "rows") {
                var choosing by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth().padding(top = 26.dp), contentAlignment = Alignment.Center) {
                    Text(tr("Elegir qué sale en Inicio"), color = SpotifyTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = androidx.compose.ui.semantics.Role.Button) { choosing = true }.padding(horizontal = 18.dp, vertical = 12.dp))
                }
                if (choosing) com.example.mussicbrave.ui.HomeRowsDialog { choosing = false }
            }
        }
    }
}

/** Título de sección con un enlace a la derecha ("Ver todo"), como en Spotify. */
@Composable
private fun SectionHeaderWithAction(title: String, action: String, onAction: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            fontSize = 23.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        Text(
            action,
            color = SpotifyTextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.bounceClick(0.95f, onAction)
        )
    }
}

@Composable
private fun CardSkeleton() {
    Column(Modifier.width(148.dp)) {
        Box(
            Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(6.dp))
                .shimmer()
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .width(110.dp)
                .height(12.dp)
                .clip(RoundedCornerShape(3.dp))
                .shimmer()
        )
    }
}

/** Una de las dos tarjetas para escuchar con otros. */
@Composable
private fun TogetherCard(title: String, text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    val from by androidx.compose.animation.animateColorAsState(colors.getOrElse(0) { Color(0xFF1C1C1C) }, label = "from"); val to by androidx.compose.animation.animateColorAsState(colors.getOrElse(1) { Color(0xFF1C1C1C) }, label = "to")
    Box(modifier.bounceClick(0.96f, onClick).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(from, to)))) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 14.dp))
            Text(text, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Portada "Hecho para ti" estilo Spotify: imagen de fondo tintada con el color de la lista,
 * el nombre en grande y la marca de la app en la esquina.
 */
@Composable
fun MadeForYouCover(style: CoverStyle, modifier: Modifier = Modifier, animated: Boolean = false) {
    // Zoom lento de la foto (efecto "Ken Burns"); solo en la cabecera, para no gastar batería en listas
    val clock = if (animated) com.example.mussicbrave.ui.player.rememberTicker(true, 15) else null
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(style.color)
    ) {
        if (style.imageUrl != null) {
            Artwork(
                style.imageUrl,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { if (clock != null) { val x = clock.value % 18_000 / 9_000f; scaleX = 1 + 0.12f * if (x < 1) x else 2 - x; scaleY = scaleX } },
                RoundedCornerShape(0.dp)
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to style.color.copy(alpha = 0.15f),
                        0.45f to style.color.copy(alpha = 0.35f),
                        1f to style.color.copy(alpha = 0.97f)
                    )
                )
        )
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(SpotifyGreen)
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            // Una palabra larga («Descubrimiento») no se parte: se escribe más pequeña
            val size = 19f * (11f / (style.label.split(' ').maxOf { it.length })).coerceIn(0.7f, 1f)
            Text(
                style.label,
                color = Color.White,
                fontSize = size.sp,
                lineHeight = (size + 1).sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (style.sublabel.isNotBlank()) {
                Text(
                    style.sublabel,
                    color = Color.White,
                    fontSize = size.sp,
                    lineHeight = (size + 1).sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun QuickTile(
    item: QuickItem,
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    modifier: Modifier = Modifier
) {
    val isCurrent = item is QuickItem.OfSong && controller.currentSong?.id == item.song.id
    Row(
        modifier
            .height(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.1f))
            // Mantener pulsado: su menú, como en la biblioteca
            .bounceCombinedClick(0.96f, onLongClick = when (item) {
                is QuickItem.OfPlaylist -> ({ actions.showPlaylistOptions(item.playlist) })
                is QuickItem.OfSong -> ({ actions.showSongOptions(item.song, null) })
                else -> null
            }) {
                when (item) {
                    QuickItem.Liked -> actions.openCollection(MusicCollection.Liked)
                    is QuickItem.OfPlaylist -> actions.openCollection(
                        MusicCollection.UserPlaylist(item.playlist.id, item.playlist.name)
                    )
                    is QuickItem.OfCollection -> actions.openCollection(item.collection)
                    is QuickItem.OfSong -> {
                        val list = library.history
                        actions.play(list, list.indexOfFirst { it.id == item.song.id }.coerceAtLeast(0), tr("Inicio"))
                    }
                }
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        val coverModifier = Modifier.size(58.dp)
        val title = when (item) {
            QuickItem.Liked -> {
                LikedCover(coverModifier, RoundedCornerShape(0.dp), 20.dp)
                tr("Tus me gusta")
            }
            is QuickItem.OfPlaylist -> {
                MosaicCover(library.covers[item.playlist.id].orEmpty(), coverModifier, RoundedCornerShape(0.dp))
                item.playlist.name
            }
            is QuickItem.OfCollection -> {
                val style = item.collection.style
                if (style != null) MadeForYouCover(style.copy(label = "", sublabel = ""), coverModifier)
                else Artwork(null, coverModifier, RoundedCornerShape(0.dp))
                item.collection.title
            }
            is QuickItem.OfSong -> {
                Artwork(item.song.thumbnailUrl, coverModifier, RoundedCornerShape(0.dp))
                item.song.title
            }
        }
        Text(
            title,
            color = if (isCurrent) SpotifyGreen else Color.White,
            // Una sola palabra larga se encoge un poco en vez de partirse por la mitad
            autoSize = TextAutoSize.StepBased(11.sp, 14.sp, 0.5.sp),
            fontWeight = FontWeight.Bold,
            maxLines = if (title.trim().contains(' ')) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp)
        )
        if (isCurrent) {
            EqualizerIcon(controller.isPlaying, Modifier.padding(end = 10.dp))
        }
    }
}

@Composable
fun AlbumCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 148.dp,
    cover: @Composable () -> Unit
) {
    Column(
        modifier
            .width(size)
            .bounceClick(0.95f, onClick)
    ) {
        // Portada con esquinas suaves y sombra, como las tarjetas del PC
        Box(
            Modifier
                .size(size)
                .shadow(6.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
        ) { cover() }
        Spacer(Modifier.height(10.dp))
        Text(
            title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            subtitle,
            color = SpotifyTextSecondary,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Portada estilo "Daily Mix": imagen + banda de color con el nombre. */
@Composable
fun MixCover(category: MusicCategory, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SpotifyHighlight)
    ) {
        if (category.coverUrl != null) {
            Artwork(category.coverUrl, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(category.color, Color.Black)))
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, category.color.copy(alpha = 0.95f))))
                .padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 8.dp)
        ) {
            Text(
                category.title,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .size(10.dp)
                .clip(RoundedCornerShape(50))
                .background(SpotifyGreen)
        )
    }
}

@Composable
fun ArtistCircle(name: String, imageUrl: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .width(112.dp)
            .bounceClick(0.94f, onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Artwork(imageUrl, Modifier.size(112.dp), CircleShape)
        Spacer(Modifier.height(8.dp))
        Text(
            name,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(tr("Artista"), color = SpotifyTextSecondary, fontSize = 12.sp)
    }
}

/** Portada de "Descubrimientos": mosaico de las canciones con un degradado y el título encima. */
@Composable
private fun DiscoverCover(songs: List<Song>, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp))) {
        MosaicCover(songs.map { it.thumbnailUrl }.distinct().take(4), Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF8D67AB).copy(alpha = 0.35f), Color(0xFF3A1F5D).copy(alpha = 0.95f))
                    )
                )
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            Text(tr("Descubrimientos"), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            Text(tr("para ti"), color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
