package com.example.mussicbrave.ui.screens

import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import sh.calvin.reorderable.ReorderableItem
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.Song
import com.example.mussicbrave.SongList
import com.example.mussicbrave.SongStory
import com.example.mussicbrave.ui.heard
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.mussicbrave.ui.components.PickBar
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.staggeredEnter
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.DownloadButton
import com.example.mussicbrave.ui.components.DownloadsCover
import com.example.mussicbrave.ui.components.LocalDownloadedSongs
import com.example.mussicbrave.ui.components.GradientCover
import com.example.mussicbrave.ui.components.LikedCover
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.SongRow
import com.example.mussicbrave.ui.components.SongRowSkeleton
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.theme.LikedGradientStart
import com.example.mussicbrave.ui.theme.SpotifyBackground
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

private object RemoteSongsCache {
    val songs = HashMap<String, List<Song>>()
}

/** Pantalla de detalle de una playlist / me gusta / historial / mix, con cabecera "parallax" estilo Spotify. */
@Composable
fun CollectionScreen(
    collection: MusicCollection,
    controller: PlayerController,
    library: LibraryState,
    actions: AppActions,
    bottomPadding: Dp
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // null = cargando
    val songs: List<Song>? = when (collection) {
        MusicCollection.Liked -> library.liked
        MusicCollection.Downloads -> LocalDownloadedSongs.current
        MusicCollection.History -> library.history
        MusicCollection.Local -> {
            val list = com.example.mussicbrave.LocalMusic.songs
            LaunchedEffect(Unit) { withContext(Dispatchers.IO) { com.example.mussicbrave.LocalMusic.load(context) } }
            if (list == null && !com.example.mussicbrave.LocalMusic.allowed(context)) emptyList() else list
        }
        is MusicCollection.UserPlaylist -> remember(library.version, collection.id) { library.songsOf(collection.id) }
        is MusicCollection.Curated -> collection.songs
        is MusicCollection.Smart -> {
            val rule = remember(com.example.mussicbrave.Extras.version, collection.id) { com.example.mussicbrave.Smart.get(collection.id) }
            if (rule == null) LaunchedEffect(Unit) { actions.back() } // la acabas de borrar, aquí o en otro aparato
            // No cambia mientras se mira, aunque suene algo de ella: al volver a entrar, al día
            val found by produceState<List<Song>?>(null, rule, library.liked, library.playlists) { if (rule != null) value = withContext(Dispatchers.IO) { com.example.mussicbrave.ui.smartSongs(rule, library.db) } }
            found
        }
        is MusicCollection.Mix, is MusicCollection.YtPlaylist, is MusicCollection.Radio, is MusicCollection.Artist,
        is MusicCollection.ArtistAllSongs -> {
            val loaded by produceState(RemoteSongsCache.songs[collection.key], collection.key) {
                if (value == null) {
                    val result = when (collection) {
                        is MusicCollection.Mix -> com.example.mussicbrave.recommend.YouTubeMusic.genre(collection.category)
                        // En un álbum, todas con la portada del álbum: YouTube da un fotograma de cada vídeo
                        is MusicCollection.YtPlaylist -> YouTubeRepository.discSongs(collection.playlistId).let { l -> collection.thumbnailUrl?.takeIf { !collection.disc.isList && "googleusercontent" in it }?.let { c -> l.map { it.copy(thumbnailUrl = c) } } ?: l }
                        is MusicCollection.Radio -> com.example.mussicbrave.recommend.TasteEngine.radioFor(context, library.db, collection.seed)
                            .ifEmpty { listOf(collection.seed) + com.example.mussicbrave.Hidden.filter(YouTubeRepository.radio(collection.seed.id)) }
                        is MusicCollection.ArtistAllSongs -> YouTubeRepository.artistAllSongs(collection.channelId)
                        else -> emptyList()
                    }
                    if (result.size > 1) RemoteSongsCache.songs[collection.key] = result
                    value = result
                }
            }
            loaded
        }
        MusicCollection.Moments, MusicCollection.Trash, MusicCollection.Podcasts, MusicCollection.Live, is MusicCollection.Show, is MusicCollection.Folder -> emptyList() // tienen su propia pantalla
    }

    val fallbackColor = when (collection) {
        MusicCollection.Liked -> LikedGradientStart
        MusicCollection.Downloads -> Color(0xFF0F7A3F)
        MusicCollection.History -> Color(0xFF1E5A7A)
        MusicCollection.Local -> Color(0xFF7A4A1E)
        is MusicCollection.Mix -> collection.category.color
        is MusicCollection.Smart -> Color(0xFF4B3FA8)
        is MusicCollection.Curated -> collection.style?.color ?: Color(0xFF8D67AB)
        else -> Color(0xFF535353)
    }
    val colorUrl = when (collection) {
        is MusicCollection.UserPlaylist -> songs?.firstOrNull()?.thumbnailUrl
        is MusicCollection.YtPlaylist -> collection.thumbnailUrl ?: songs?.firstOrNull()?.thumbnailUrl
        is MusicCollection.Radio -> collection.seed.thumbnailUrl
        is MusicCollection.ArtistAllSongs -> collection.avatarUrl
        else -> null
    }
    val accent = rememberDominantColor(colorUrl, fallbackColor)

    val subtitle = when (collection) {
        MusicCollection.Liked -> tr("Tus canciones favoritas, todas en un sitio.")
        MusicCollection.Downloads -> tr("Disponibles sin conexión.")
        MusicCollection.History -> tr("Lo último que has escuchado.")
        MusicCollection.Local -> tr("Archivos que solo están aquí. Suenan sin internet.")
        is MusicCollection.UserPlaylist -> {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val sh = remember(library.version, collection.id) { com.example.mussicbrave.AccountSync.shareInfo(ctx, collection.id) }
            when {
                sh == null -> tr("Tu playlist")
                sh.people > 1 -> tr("Colaborativa · {0} personas", sh.people) + if (sh.own) "" else tr(" · te invitaron")
                else -> tr("Compartida por enlace")
            }
        }
        is MusicCollection.Mix -> tr("Lo mejor de {0}, seleccionado para ti.", collection.category.title.lowercase())
        is MusicCollection.YtPlaylist -> listOf(collection.artistName, collection.subtitle.takeUnless { Regex("""^\d+ """).containsMatchIn(it) || it == "Playlist" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
        is MusicCollection.Radio -> tr("Canciones parecidas a {0} de {1}.", collection.seed.title, collection.seed.artist)
        is MusicCollection.Curated -> collection.subtitle
        is MusicCollection.Smart -> com.example.mussicbrave.Smart.get(collection.id)?.let { r -> com.example.mussicbrave.Smart.about(r) { uid -> library.playlists.firstOrNull { library.uids[it.id] == uid }?.name } }.orEmpty()
        is MusicCollection.Artist -> collection.name
        is MusicCollection.ArtistAllSongs -> tr("Todas las canciones de {0}, de la más nueva a la más antigua.", collection.name)
        MusicCollection.Moments, MusicCollection.Trash, MusicCollection.Podcasts, MusicCollection.Live, is MusicCollection.Show, is MusicCollection.Folder -> ""
    }

    val listState = com.example.mussicbrave.ui.rememberPlace()
    val density = LocalDensity.current
    val headerPx = with(density) { 320.dp.toPx() }
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / headerPx).coerceIn(0f, 1f)
        }
    }

    val isThisSource = controller.source == collection.title && controller.currentSong != null &&
        songs?.any { it.id == controller.currentSong?.id } == true
    // "Canciones recomendadas" de tus playlists: cada "Actualizar" pide otra tanda
    var suggestionPage by rememberSaveable(collection.key) { mutableIntStateOf(0) }
    val seenSuggestions = remember(collection.key) { HashSet<String>() }
    var addedSuggestions by remember(collection.key) { mutableStateOf(emptySet<String>()) }
    val rawSuggestions by produceState<List<Song>?>(null, collection.key, suggestionPage, songs.isNullOrEmpty()) {
        value = null
        val list = songs
        value = if (collection is MusicCollection.UserPlaylist && !list.isNullOrEmpty()) {
            com.example.mussicbrave.recommend.TasteEngine.playlistSuggestions(context, library.db, list, suggestionPage, seenSuggestions, repeat = true)
                .also { seenSuggestions.addAll(it.map(Song::id)) }
        } else emptyList()
    }
    // Las que acabas de añadir desaparecen de la lista (ya están en la playlist)
    val suggestions = rawSuggestions?.filter { it.id !in addedSuggestions }
    // ---- Editar el orden de tus playlists arrastrando (como "Editar playlist" en Spotify)
    var editOrder by remember(collection.key) { mutableStateOf(false) }
    // Con qué nombre se apunta si está siempre descargada
    val keepId = when (collection) { is MusicCollection.Liked -> com.example.mussicbrave.KeepNew.LIKED; is MusicCollection.UserPlaylist -> library.uids[collection.id]; is MusicCollection.Smart -> com.example.mussicbrave.Smart.keep(collection.id); else -> null }
    var orderList by remember(collection.key, editOrder) { mutableStateOf(songs.orEmpty().distinctBy { it.id }) }
    val reorderState = sh.calvin.reorderable.rememberReorderableLazyListState(listState) { from, to ->
        val fromId = (from.key as? String)?.removePrefix("ed-") ?: return@rememberReorderableLazyListState
        val toId = (to.key as? String)?.removePrefix("ed-") ?: return@rememberReorderableLazyListState
        val fromIndex = orderList.indexOfFirst { it.id == fromId }
        val toIndex = orderList.indexOfFirst { it.id == toId }
        if (fromIndex >= 0 && toIndex >= 0) {
            orderList = orderList.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }
    }
    // Buscar y ordenar dentro de la lista
    var filterText by rememberSaveable(collection.key) { mutableStateOf("") }
    // En tus listas el orden elegido se recuerda
    val sortPrefs = remember { context.getSharedPreferences("list_sort", android.content.Context.MODE_PRIVATE) }
    val mine = collection is MusicCollection.UserPlaylist || collection is MusicCollection.Liked || collection is MusicCollection.Downloads || collection is MusicCollection.Local
    var chosenSort by rememberSaveable(collection.key) { mutableIntStateOf(if (mine) sortPrefs.getInt(collection.key, 0) else 0) }
    val sortMode = if ((songs?.size ?: 0) >= 6) chosenSort else 0
    /** Lo que se ha escuchado cada una: solo se cuenta si se ordena por eso. */
    val heard by produceState(emptyMap<String, SongStory.Tally>(), songs, SongList.counts(sortMode)) {
        val all = songs.orEmpty()
        if (SongList.counts(sortMode)) value = withContext(Dispatchers.IO) { SongStory.tally(all, library.db.heard(), com.example.mussicbrave.recommend.Taste::trackKey) }
    }
    val lengths by com.example.mussicbrave.Lengths.changed.collectAsState()
    val plainSongs: List<Song>? = remember(songs, filterText, sortMode, heard, if (SongList.timed(sortMode)) lengths else 0) { songs?.let { SongList.sort(SongList.search(it, filterText), sortMode, heard) } }

    // El historial va por días (ordenado por título o artista, es una lista normal)
    val days by produceState(emptyList<SongStory.Day>(), library.history, collection.key) {
        if (collection == MusicCollection.History) value = withContext(Dispatchers.IO) { if (library.history.isEmpty()) emptyList() else SongStory.days(library.db.heard(library.db.historySince, 6_000)) }
    }
    val timeline = remember(days, filterText, sortMode) {
        if (sortMode != 0) emptyList() else days.mapNotNull { d -> SongList.search(d.songs, filterText).takeIf { it.isNotEmpty() }?.let { d to it } }
    }
    val shownSongs: List<Song>? = if (days.isEmpty() || sortMode != 0) plainSongs else remember(timeline) { timeline.flatMap { it.second } }
    /** Por cada fila del historial, su día. */
    val dayOf = remember(timeline) { timeline.flatMap { (d, l) -> l.map { d } } }

    // Elegir varias
    val pick = library.pick
    val picking = pick.list == collection.key
    androidx.activity.compose.BackHandler(picking) { pick.clear() }
    androidx.compose.runtime.DisposableEffect(collection.key) { onDispose { if (pick.list == collection.key) pick.clear() } }

    val playThis: () -> Unit = {
        val list = shownSongs.orEmpty().ifEmpty { songs.orEmpty() } // en el orden en que se ve
        when {
            isThisSource -> controller.togglePlayPause()
            list.isNotEmpty() && collection == MusicCollection.History -> list.distinctBy { it.id }.take(200).let { actions.play(it, if (controller.shuffle) it.indices.random() else 0, collection.title) }
            list.isNotEmpty() -> actions.play(list, if (controller.shuffle) com.example.mussicbrave.Shuffle.start(list) else 0, collection.title)
        }
    }

    Box(Modifier.fillMaxSize().background(SpotifyBackground)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomPadding + if (picking) 120.dp else 0.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "header") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(accent, accent.copy(alpha = 0.35f), SpotifyBackground)
                            )
                        )
                        .statusBarsPadding()
                        .padding(top = 64.dp)
                ) {
                    // Como en el PC: portada a la izquierda y, a su lado, el tipo de lista, el nombre en grande y los datos
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .graphicsLayer { alpha = 1f - collapse * 0.8f },
                        verticalAlignment = Alignment.Bottom
                    ) {
                        val coverModifier = Modifier
                            .size(136.dp)
                            .shadow(24.dp, RoundedCornerShape(12.dp))
                        val coverShape = RoundedCornerShape(12.dp)
                        when (collection) {
                            MusicCollection.Liked -> LikedCover(coverModifier, coverShape, iconSize = 52.dp)
                            MusicCollection.Downloads -> DownloadsCover(coverModifier, coverShape, iconSize = 52.dp)
                            MusicCollection.History -> GradientCover(
                                listOf(Color(0xFF1E3264), Color(0xFF477D95)), Ico.History, coverModifier, coverShape, iconSize = 52.dp
                            )
                            MusicCollection.Local -> GradientCover(listOf(Color(0xFFB3541E), Color(0xFF6A3BA8)), Ico.MusicNote, coverModifier, coverShape, iconSize = 52.dp)
                            is MusicCollection.Mix -> MixCover(collection.category, coverModifier)
                            is MusicCollection.Smart -> com.example.mussicbrave.ui.SmartCover(coverModifier, coverShape, 52.dp)
                            is MusicCollection.Curated if collection.style != null -> MadeForYouCover(collection.style, coverModifier.clip(coverShape), animated = true)
                            is MusicCollection.UserPlaylist, is MusicCollection.Curated, is MusicCollection.Artist -> MosaicCover(
                                (collection as? MusicCollection.UserPlaylist)?.let { com.example.mussicbrave.Faces.of(library.uids[it.id]) }?.let(::listOf)
                                    ?: songs.orEmpty().map { it.thumbnailUrl }.distinct().take(4), coverModifier, coverShape
                            )
                            is MusicCollection.YtPlaylist -> Artwork(
                                collection.thumbnailUrl ?: songs?.firstOrNull()?.thumbnailUrl, coverModifier, coverShape
                            )
                            is MusicCollection.Radio -> RadioCover(collection.seed, coverModifier.clip(coverShape))
                            is MusicCollection.ArtistAllSongs -> Artwork(collection.avatarUrl, coverModifier, CircleShape)
                            MusicCollection.Moments, MusicCollection.Trash, MusicCollection.Podcasts, MusicCollection.Live, is MusicCollection.Show, is MusicCollection.Folder -> Unit
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                when (collection) {
                                    MusicCollection.Downloads -> tr("Sin conexión")
                                    MusicCollection.History -> tr("Historial")
                                    MusicCollection.Local -> tr("Sin conexión")
                                    is MusicCollection.Mix, is MusicCollection.Curated -> if (collection.key.startsWith("mine-")) tr("De tu biblioteca") else if (collection.key.startsWith("vers-")) tr("Otras versiones") else if (collection.key.startsWith("album-")) tr("Álbum") else tr("Hecho para ti")
                                    is MusicCollection.Radio -> "Radio"
                                    is MusicCollection.Smart -> tr("Playlist inteligente")
                                    is MusicCollection.YtPlaylist -> if (collection.disc.isList) "Playlist" else tr("Álbum")
                                    is MusicCollection.Artist, is MusicCollection.ArtistAllSongs -> tr("Artista")
                                    else -> "Playlist"
                                },
                                color = Color.White, fontSize = 12.sp
                            )
                            Text(
                                collection.title,
                                color = Color.White,
                                fontSize = if (collection.title.length > 14) 24.sp else 32.sp,
                                lineHeight = if (collection.title.length > 14) 27.sp else 35.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Spacer(Modifier.height(14.dp))
                        LaunchedEffect(songs) { songs?.let { delay(600); com.example.mussicbrave.Lengths.learn(it) } }
                        val size = remember(songs, lengths) { songs?.let(com.example.mussicbrave.Lengths::label) }
                        Text(
                            listOfNotNull(subtitle.takeIf { it.isNotBlank() }, size).joinToString(" · "),
                            color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                        (collection as? MusicCollection.UserPlaylist)?.let { com.example.mussicbrave.Notes.ofList(library.uids[it.id]) }?.let { Text(it, color = SpotifyTextSecondary, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp)) }
                        Spacer(Modifier.height(6.dp))

                        // Acciones
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayCircleButton(
                                isPlaying = isThisSource && controller.isPlaying,
                                onClick = playThis,
                                size = 56.dp
                            )
                            Spacer(Modifier.width(10.dp))
                            IconButton(onClick = { controller.cycleShuffle() }) {
                                com.example.mussicbrave.ui.components.ShuffleGlyph(controller.shuffle, controller.smartShuffle, SpotifyTextSecondary, 28.dp)
                            }
                            if (!songs.isNullOrEmpty() && collection !is MusicCollection.Local) {
                                // Guardar en playlist (si hay filtro, solo las canciones filtradas)
                                val toSave = shownSongs.orEmpty().ifEmpty { songs }
                                val saveTitle = if (filterText.isBlank()) collection.title else "${collection.title} · ${filterText.trim()}"
                                IconButton(onClick = { actions.saveSongs(saveTitle, toSave) }) {
                                    Icon(
                                        com.example.mussicbrave.ui.components.AppIcons.AddCircle,
                                        tr("Guardar en una playlist"),
                                        tint = SpotifyTextSecondary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            if (collection is MusicCollection.YtPlaylist) {
                                val disc = collection.disc; val kept = remember(com.example.mussicbrave.Extras.version, disc) { com.example.mussicbrave.Discs.has(disc) }
                                IconButton(onClick = {
                                    if (kept) { com.example.mussicbrave.Discs.remove(disc); actions.notify(tr("Quitado de Tu biblioteca")) { com.example.mussicbrave.Discs.save(disc) } }
                                    else { com.example.mussicbrave.Discs.save(disc); actions.notify(tr("Guardado en Tu biblioteca"), null) }
                                }) {
                                    Icon(if (kept) Ico.Favorite else Ico.FavoriteBorder, if (kept) tr("Quitar de Tu biblioteca") else tr("Guardar en Tu biblioteca"), tint = if (kept) com.example.mussicbrave.ui.theme.SpotifyGreen else SpotifyTextSecondary, modifier = Modifier.size(26.dp))
                                }
                            }
                            if (!songs.isNullOrEmpty() && collection !is MusicCollection.Downloads && collection !is MusicCollection.Local) {
                                DownloadButton(
                                    songs = songs,
                                    onDownload = { actions.download(songs) },
                                    onRemove = { keepId?.let(com.example.mussicbrave.KeepNew::stop); actions.removeDownload(songs) }
                                )
                            }
                            if ((songs?.size ?: 0) > 1 && collection !is MusicCollection.Downloads && collection !is MusicCollection.Local && collection !is MusicCollection.UserPlaylist && collection !is MusicCollection.Liked) {
                                IconButton(onClick = { actions.playBest(shownSongs.orEmpty().ifEmpty { songs.orEmpty() }, collection.title) }) {
                                    Icon(Ico.Chorus, tr("Escuchar solo los estribillos"), tint = SpotifyTextSecondary, modifier = Modifier.size(26.dp))
                                }
                            }
                            if (collection is MusicCollection.Downloads) {
                                val fctx = androidx.compose.ui.platform.LocalContext.current
                                IconButton(onClick = {
                                    if (!com.example.mussicbrave.playback.DownloadFiles.openFolder(fctx))
                                        android.widget.Toast.makeText(fctx, tr("Están en Música/AgommMusic"), android.widget.Toast.LENGTH_LONG).show()
                                }) { Icon(Ico.FolderOpen, tr("Abrir la carpeta de descargas"), tint = SpotifyTextSecondary, modifier = Modifier.size(28.dp)) }
                            }
                            if (collection is MusicCollection.UserPlaylist && (songs?.size ?: 0) > 1) {
                                IconButton(onClick = { editOrder = true }) {
                                    Icon(Ico.SwapVert, tr("Editar orden"), tint = SpotifyTextSecondary, modifier = Modifier.size(28.dp))
                                }
                            }
                            // Escuchar esta lista en el PC vinculado
                            if (!songs.isNullOrEmpty() && collection !is MusicCollection.Local && com.example.mussicbrave.PcLink.linkedName != null) {
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                val pcScope = androidx.compose.runtime.rememberCoroutineScope()
                                IconButton(onClick = {
                                    val list = shownSongs.orEmpty().ifEmpty { songs }
                                    pcScope.launch {
                                        val ok = com.example.mussicbrave.PcLink.playOnPc(ctx, list, 0, collection.title)
                                        android.widget.Toast.makeText(ctx, if (ok) "«" + collection.title + tr("» suena en el PC") else tr("No llego al PC: ¿está AgommMusic abierta en el PC?"), android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Icon(Ico.SendToPc, tr("Escuchar en el PC"), tint = if (com.example.mussicbrave.PcLink.online) com.example.mussicbrave.ui.theme.SpotifyGreen else SpotifyTextSecondary, modifier = Modifier.size(26.dp))
                                }
                            }
                            if (collection is MusicCollection.Liked) {
                                var more by remember { mutableStateOf(false) }
                                IconButton(onClick = { more = true }) { Icon(Ico.MoreHoriz, tr("Opciones"), tint = SpotifyTextSecondary) }
                                if (more) com.example.mussicbrave.ui.LikedOptionsSheet(keepId in com.example.mussicbrave.KeepNew.on, { on ->
                                    com.example.mussicbrave.ui.keepList(com.example.mussicbrave.KeepNew.LIKED, library.liked, on) { actions.notify(it, null) }
                                }, { actions.playBest(library.liked, collection.title) }, { actions.openQuiz(com.example.mussicbrave.Quiz.From(collection.title, library.liked)) }.takeIf { com.example.mussicbrave.Quiz.enough(library.liked) }, { if (library.liked.isNotEmpty()) actions.openNumbers(collection.title, library.liked) }) { more = false }
                            }
                            if (collection is MusicCollection.Smart) {
                                IconButton(onClick = { com.example.mussicbrave.Smart.get(collection.id)?.let { actions.editSmart(it) } }) { Icon(Ico.Tune, tr("Cambiar las reglas"), tint = SpotifyTextSecondary, modifier = Modifier.size(26.dp)) }
                            }
                            if (collection is MusicCollection.UserPlaylist) {
                                IconButton(onClick = {
                                    library.playlists.firstOrNull { it.id == collection.id }?.let(actions.showPlaylistOptions)
                                }) {
                                    Icon(Ico.MoreHoriz, tr("Opciones"), tint = SpotifyTextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            when {
                songs == null -> items(6) { SongRowSkeleton() }
                songs.isEmpty() -> item(key = "empty") { EmptyCollection(collection, actions) }
                editOrder && collection is MusicCollection.UserPlaylist -> {
                    item(key = "edit-bar") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(tr("Arrastra ≡ para cambiar el orden"), color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                                    .bounceClick(0.95f) {
                                        library.reorderPlaylist(collection.id, orderList)
                                        editOrder = false
                                    }
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            ) {
                                Text(tr("Listo"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                    items(orderList, key = { "ed-${it.id}" }) { song ->
                        ReorderableItem(reorderState, key = "ed-${song.id}") { dragging ->
                            val lift by androidx.compose.animation.core.animateFloatAsState(if (dragging) 1.03f else 1f, label = "lift")
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { scaleX = lift; scaleY = lift }
                                    .background(if (dragging) Color(0xFF2A2A2A) else Color.Transparent)
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Artwork(song.thumbnailUrl, Modifier.size(48.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(song.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(
                                    Ico.DragHandle, tr("Mover"),
                                    tint = if (dragging) SpotifyGreen else SpotifyTextSecondary,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .padding(10.dp)
                                        .draggableHandle()
                                )
                            }
                        }
                    }
                }
                else -> {
                    if (songs.size >= 6) {
                        item(key = "filter") {
                            FilterBar(
                                text = filterText,
                                onTextChange = { filterText = it },
                                sortMode = sortMode,
                                onSortChange = { mode ->
                                    chosenSort = mode
                                    if (mine) sortPrefs.edit().apply { if (mode == 0) remove(collection.key) else putInt(collection.key, mode) }.apply()
                                },
                                onKeep = (collection as? MusicCollection.UserPlaylist)?.let { list -> {
                                    val before = songs; val mode = sortMode
                                    fun put(order: List<Song>, sort: Int) { library.reorderPlaylist(list.id, order); chosenSort = sort; sortPrefs.edit().apply { if (sort == 0) remove(collection.key) else putInt(collection.key, sort) }.apply() }
                                    put(SongList.sort(songs, mode, heard), 0)
                                    actions.notify(tr("La playlist se queda en este orden")) { put(before, mode) }
                                } },
                                // En «Tus me gusta» lo último ya va delante
                                reversedLabel = when (collection) {
                                    is MusicCollection.UserPlaylist -> tr("Añadidas recientemente")
                                    MusicCollection.Liked -> tr("Las más antiguas primero")
                                    else -> null
                                }
                            )
                        }
                    }
                    val list = shownSongs.orEmpty()
                    if (list.isEmpty()) {
                        item(key = "no-match") {
                            Text(
                                tr("No hay canciones que coincidan con \"{0}\"", filterText.trim()),
                                color = SpotifyTextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp)
                            )
                        }
                    }
                    itemsIndexed(list, key = { i, s -> "$i-${s.id}" }) { index, song ->
                    val day = dayOf.getOrNull(index)
                    if (day != null && dayOf.getOrNull(index - 1) !== day) Text(
                        SongStory.name(day.date), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (index == 0) 10.dp else 26.dp, bottom = 6.dp).semantics { heading() }
                    )
                    SongRow(
                        song = song,
                        isCurrent = controller.currentSong?.id == song.id,
                        isPlaying = controller.isPlaying,
                        isLiked = library.isLiked(song.id),
                        onClick = {
                            if (picking) pick.toggle(collection.key, song.id)
                            // En el historial suena desde ahí hacia atrás en el tiempo, sin repetir
                            else if (day != null) actions.play(list.drop(index).distinctBy { it.id }.take(200), 0, collection.title)
                            else actions.play(list, index, collection.title)
                        },
                        onMore = { actions.showSongOptions(song, collection) },
                        modifier = Modifier.animateItem().staggeredEnter(index),
                        subtitle = day?.times?.get(song.id)?.let { (at, n) -> "%d:%02d · ".format(at.hour, at.minute) + (if (n > 1) tr("{0} veces", n) + " · " else "") + song.artist } ?: (if (SongList.timed(sortMode)) com.example.mussicbrave.Lengths.clock(song.id) else SongStory.note(heard[song.id], sortMode))?.let { it + " · " + song.artist } ?: song.artist,
                        number = if (day != null) null else index + 1,
                        picked = if (picking) song.id in pick.ids else null,
                        onRemove = (collection as? MusicCollection.UserPlaylist)?.let { pl -> { actions.removeFromPlaylist(pl, song) } }
                    )
                    }
                }
            }

            // "Canciones recomendadas" al final de tus playlists, como en Spotify
            if (collection is MusicCollection.UserPlaylist && !songs.isNullOrEmpty()) {
                item(key = "suggest-title") {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 32.dp, bottom = 8.dp)) {
                        Text(tr("Canciones recomendadas"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(tr("Basadas en lo que hay en esta playlist"), color = SpotifyTextSecondary, fontSize = 13.sp)
                    }
                }
                if (suggestions == null) {
                    items(4, key = { "suggest-skel-$it" }) { SongRowSkeleton() }
                } else {
                    itemsIndexed(suggestions.orEmpty(), key = { _, s -> "suggest-${s.id}" }) { index, song ->
                        SuggestionRow(
                            song = song,
                            onPlay = { actions.play(suggestions.orEmpty(), index, tr("Recomendadas para {0}", collection.title)) },
                            onAdd = {
                                library.addToPlaylist(collection.id, song)
                                addedSuggestions = addedSuggestions + song.id
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
                item(key = "suggest-refresh") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, SpotifyTextSecondary, RoundedCornerShape(50))
                                .bounceClick(0.95f) { suggestionPage++ }
                                .padding(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            Text(tr("Actualizar"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        PickBar(
            collection, SongList.sort(songs.orEmpty(), sortMode, heard).filter { it.id in pick.ids }.distinctBy { it.id },
            shownSongs.orEmpty().map { it.id }.distinct(), library, actions, Modifier.align(Alignment.BottomCenter)
        )

        // Barra superior que aparece con color al hacer scroll
        val barColor = lerp(accent, Color.Black, 0.5f)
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
                    Icon(Ico.ArrowBack, tr("Volver"), tint = Color.White)
                }
            }
            Text(
                collection.title,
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
                visible = collapse > 0.85f && !songs.isNullOrEmpty(),
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                PlayCircleButton(
                    isPlaying = isThisSource && controller.isPlaying,
                    onClick = playThis,
                    size = 42.dp,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
        }
    }
}

/** Canción recomendada con botón "+" para añadirla a la playlist. */
@Composable
private fun SuggestionRow(song: Song, onPlay: () -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .bounceClick(0.98f, onPlay)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(song.thumbnailUrl, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onAdd) {
            Icon(com.example.mussicbrave.ui.components.AppIcons.AddCircle, tr("Añadir a la playlist"), tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun EmptyCollection(collection: MusicCollection, actions: AppActions) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val (title, text) = when (collection) {
            MusicCollection.Liked -> tr("Las canciones que te gusten aparecerán aquí") to tr("Pulsa el corazón para guardar canciones.")
            MusicCollection.Downloads -> tr("Aún no has descargado nada") to tr("Pulsa el botón de descarga en una playlist o disco para escucharlo sin conexión.")
            MusicCollection.Local -> tr("No hay música en este móvil") to tr("Aquí salen los archivos de audio que copies al teléfono, como los MP3.")
            MusicCollection.History -> tr("Aún no has escuchado nada") to tr("Empieza a reproducir música para verla aquí.")
            is MusicCollection.UserPlaylist -> tr("Vamos a empezar con tu playlist") to tr("Busca canciones y añádelas desde su menú de opciones.")
            is MusicCollection.Mix, is MusicCollection.YtPlaylist, is MusicCollection.Radio, is MusicCollection.Artist,
            is MusicCollection.ArtistAllSongs ->
                tr("No se ha podido cargar") to tr("Comprueba tu conexión e inténtalo de nuevo.")
            is MusicCollection.Smart -> tr("Ahora mismo no hay ninguna") to tr("Ninguna canción tuya cumple todas las reglas. Prueba a quitar alguna.")
            is MusicCollection.Curated -> tr("Aún no hay recomendaciones") to tr("Escucha algo de música y vuelve en un rato.")
            MusicCollection.Moments, MusicCollection.Trash, MusicCollection.Podcasts, MusicCollection.Live, is MusicCollection.Show, is MusicCollection.Folder -> "" to ""
        }
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
        Text(text, color = SpotifyTextSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .bounceClick(0.93f, actions.goToSearch)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text(tr("Buscar canciones"), color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

/** Portada de radio: la carátula de la canción con un círculo y la etiqueta "RADIO". */
@Composable
fun RadioCover(seed: Song, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFF1F1F1F)), contentAlignment = Alignment.Center) {
        Artwork(seed.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.1f), Color.Black.copy(alpha = 0.55f))))
        )
        Text(
            "RADIO",
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            letterSpacing = 3.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(12.dp)
                .clip(CircleShape)
                .background(SpotifyGreen)
        )
    }
}

/** El hueco redondo para escribir y buscar, el mismo en las listas y en la cola. */
@Composable
internal fun SearchPill(text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = tr("Buscar en la lista")) {
    Row(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
            cursorBrush = SolidColor(SpotifyGreen),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(hint, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            }
        )
        if (text.isNotEmpty()) {
            Icon(
                Ico.Close, tr("Borrar"), tint = SpotifyTextSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onTextChange("") }
            )
        }
    }
}

/** Campo para buscar dentro de la lista y botón para cambiar el orden. */
@Composable
private fun FilterBar(text: String, onTextChange: (String) -> Unit, sortMode: Int, onSortChange: (Int) -> Unit, reversedLabel: String?, /** Dejar la lista así para siempre, no solo en esta pantalla. */ onKeep: (() -> Unit)? = null) {
    val sortLabels = listOfNotNull(
        SongList.OWN to tr("Orden de la lista"), SongList.TITLE to tr("Título"), SongList.ARTIST to tr("Artista"), reversedLabel?.let { SongList.REVERSED to it },
        SongList.MOST to tr("Más escuchadas"), SongList.RUSTY to tr("Olvidadas"),
        SongList.SHORT to tr("Las más cortas"), SongList.LONG to tr("Las más largas")
    )
    var choosing by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchPill(text, onTextChange, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(50))
                .clickable(onClickLabel = tr("Cambiar el orden")) { choosing = true }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(sortLabels.firstOrNull { it.first == sortMode }?.second ?: sortLabels[0].second, color = SpotifyTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            androidx.compose.material3.DropdownMenu(choosing, { choosing = false }, containerColor = com.example.mussicbrave.ui.theme.DialogColor) {
                sortLabels.forEach { (mode, label) ->
                    androidx.compose.material3.DropdownMenuItem({ Text(label, color = if (mode == sortMode) SpotifyGreen else Color.White) }, { choosing = false; onSortChange(mode) })
                }
                if (onKeep != null && sortMode != SongList.OWN) {
                    androidx.compose.material3.HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    androidx.compose.material3.DropdownMenuItem({ Text(tr("Dejar la playlist en este orden"), color = Color.White) }, { choosing = false; onKeep() }, leadingIcon = { Icon(Ico.Check, null, tint = SpotifyTextSecondary, modifier = Modifier.size(18.dp)) })
                }
            }
        }
    }
}
