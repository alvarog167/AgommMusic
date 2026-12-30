package com.example.mussicbrave.ui

import com.example.mussicbrave.es
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.animation.core.animateFloatAsState
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.IconButton
import androidx.activity.compose.BackHandler
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import com.example.mussicbrave.playback.AudioCache
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.playback.OfflineDownloads
import com.example.mussicbrave.ui.components.LocalDownloadedIds
import com.example.mussicbrave.ui.components.LocalDownloadedSongs
import androidx.compose.runtime.CompositionLocalProvider
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.playback.VoiceFinder
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.playback.VoiceHands
import com.example.mussicbrave.playback.VoiceOrders
import com.example.mussicbrave.playback.SleepTimer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.session.MediaController
import com.example.mussicbrave.playback.PlaybackEvents
import androidx.compose.runtime.DisposableEffect
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.PlaylistImportResult
import com.example.mussicbrave.SpotifyImporter
import com.example.mussicbrave.Song
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.player.MiniPlayer
import com.example.mussicbrave.ui.player.MiniPlayerHeight
import com.example.mussicbrave.ui.player.NowPlayingEnter
import com.example.mussicbrave.ui.player.NowPlayingExit
import com.example.mussicbrave.ui.player.NowPlayingScreen
import com.example.mussicbrave.ui.screens.PodcastsScreen
import com.example.mussicbrave.ui.screens.ShowScreen
import com.example.mussicbrave.ui.screens.CollectionScreen
import com.example.mussicbrave.ui.screens.FolderScreen
import com.example.mussicbrave.ui.screens.ArtistScreen
import com.example.mussicbrave.ui.screens.HomeScreen
import com.example.mussicbrave.ui.screens.LibraryScreen
import com.example.mussicbrave.ui.screens.SearchScreen
import com.example.mussicbrave.ui.theme.SpotifyBackground
import com.example.mussicbrave.ui.theme.SpotifyGreen
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.statusBarsPadding
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class Tab(private val name1: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home(es("Inicio"), com.example.mussicbrave.ui.components.AppIcons.Home, com.example.mussicbrave.ui.components.AppIcons.HomeFilled),
    Search(es("Buscar"), com.example.mussicbrave.ui.components.AppIcons.Search, com.example.mussicbrave.ui.components.AppIcons.SearchFilled),
    Library(es("Tu biblioteca"), com.example.mussicbrave.ui.components.AppIcons.Library, com.example.mussicbrave.ui.components.AppIcons.LibraryFilled);

    val label: String get() = tr(name1)
}

private data class NavState(val tab: Tab, val stack: List<MusicCollection>)

private val BottomBarHeight = 62.dp

@Composable
fun MussicApp(
    mediaController: MediaController,
    sharedLink: String? = null,
    onSharedLinkConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val library = remember { LibraryState(PlaylistDatabaseHelper(context)) }
    val appScope = rememberCoroutineScope()
    val toast = remember { ToastState().also { ToastState.now = it } }
    // Varias tandas de "canciones recomendadas" con semillas distintas hasta tener las que hacen falta
    suspend fun similar(songs: List<Song>, count: Int): List<Song> {
        val out = LinkedHashMap<String, Song>()
        val firstPage = (0..1000).random()
        for (page in firstPage until firstPage + 4) {
            if (out.size >= count) break
            val batch = com.example.mussicbrave.recommend.TasteEngine.playlistSuggestions(context, library.db, songs, page, out.keys)
            if (batch.isEmpty()) break
            batch.forEach { out.putIfAbsent(it.id, it) }
        }
        return out.values.take(count)
    }
    val controller = remember(mediaController) {
        PlayerController(
            player = mediaController,
            store = PlaybackStore(context),
            onLibraryChanged = { library.refresh() },
            onError = { toast.show(it) },
            scope = appScope,
            settings = context.getSharedPreferences(com.example.mussicbrave.playback.PlaybackService.SETTINGS_PREFS, android.content.Context.MODE_PRIVATE),
            suggest = { songs, count -> similar(songs, count) }
        ).also { c ->
            c.onQueueLost = { lost ->
                toast.offer(tr("Tenías {0} en la cola", if (lost.size == 1) tr("1 canción") else tr("{0} canciones", lost.size)), tr("Recuperar")) { c.playNext(lost) }
            }
        }
    }
    DisposableEffect(controller) { onDispose { controller.release() } }
    val recommendations = remember { RecommendationState(context, library.db) }
    val searchState = remember { SearchState(context) }
    val followed = remember { FollowedArtists(context) }
    LaunchedEffect(com.example.mussicbrave.PcLink.libraryVersion) { if (com.example.mussicbrave.PcLink.libraryVersion > 0) library.refresh() }
    LaunchedEffect(com.example.mussicbrave.PcLink.followedVersion, FollowedArtists.version) { if (com.example.mussicbrave.PcLink.followedVersion + FollowedArtists.version > 0) followed.reload() }
    // Llegan cambios de tus otros dispositivos (por la cuenta): se refresca todo
    LaunchedEffect(com.example.mussicbrave.AccountSync.version) {
        if (com.example.mussicbrave.AccountSync.version > 0) { library.refresh(); followed.reload() }
    }
    val importState = remember { ImportState() }

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val backStack = remember { mutableStateListOf<MusicCollection>() }
    DisposableEffect(Unit) {
        Places.alive = { p -> val (at, key) = p as Pair<*, *>; at !is Int || backStack.getOrNull(at - 1)?.key == key }
        onDispose { Places.alive = { true } }
    }
    var isPlayerOpen by rememberSaveable { mutableStateOf(false) }

    var songOptions by remember { mutableStateOf<Pair<Song, MusicCollection?>?>(null) }
    var stationOptions by remember { mutableStateOf<Song?>(null) }
    var localOptions by remember { mutableStateOf<Song?>(null) }
    var addToPlaylistSong by remember { mutableStateOf<Song?>(null) }
    var playlistOptions by remember { mutableStateOf<Playlist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var pendingSongForNewPlaylist by remember { mutableStateOf<Song?>(null) }
    var showQueue by remember { mutableStateOf(false) }
    var showSpotifyAccount by remember { mutableStateOf(false) }
    // La música que ya está en el móvil: el permiso se pide solo al querer verla
    val showLocal = { isPlayerOpen = false; if (backStack.lastOrNull() != MusicCollection.Local) backStack.add(MusicCollection.Local) }
    val askLocal = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok -> if (ok) showLocal() else toast.show(tr("Sin permiso no podemos ver tu música. Se puede dar en los ajustes del móvil.")) }
    val openLocal = { if (com.example.mussicbrave.LocalMusic.allowed(context)) showLocal() else askLocal.launch(com.example.mussicbrave.LocalMusic.permission) }
    var showHistoryTrip by remember { mutableStateOf(false) }
    var offerSpotify by remember { mutableStateOf(false) }
    var showYtAccount by remember { mutableStateOf(false) }
    var showCarGuide by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    val folders = remember { FolderFlow() }
    var showSleepTimer by remember { mutableStateOf(false) }
    var songStory by remember { mutableStateOf<Song?>(null) }
    var creditsOf by remember { mutableStateOf<Song?>(null) }
    var aboutOf by remember { mutableStateOf<Song?>(null) }
    var numbersOf by remember { mutableStateOf<Pair<String, List<Song>>?>(null) }
    var practicing by remember { mutableStateOf(false) }
    var smartEdit by remember { mutableStateOf<com.example.mussicbrave.Smart.Rule?>(null) }
    var showMoments by remember { mutableStateOf(false) }
    var showQuiz by remember { mutableStateOf(false) }
    var showTasting by remember { mutableStateOf(false) }
    var quizFrom by remember { mutableStateOf<com.example.mussicbrave.Quiz.From?>(null) }
    var showTrash by remember { mutableStateOf(false) }
    val playBest: (List<Song>, String) -> Unit = { songs, name ->
        if (com.example.mussicbrave.Jam.active || com.example.mussicbrave.playback.Casting.active) toast.show(tr("En un Jam o en otro altavoz las canciones suenan enteras"))
        else if (songs.isEmpty()) toast.show(tr("La playlist está vacía"))
        else { controller.playBest(songs, name); toast.show(tr("Suena solo el estribillo de cada canción")) }
    }
    val playMoment: (com.example.mussicbrave.Moments.Moment) -> Unit = { m ->
        if (controller.currentSong?.id == m.song.id) { controller.seek(m.ms / 1000f); if (!controller.isPlaying) controller.togglePlayPause() }
        else controller.playFrom(listOf(m.song), 0, tr("Tus momentos"), m.ms)
    }
    var showSettings by remember { mutableStateOf(false) }
    var showCleaner by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var statsFrom by remember { mutableStateOf(1) } // con qué periodo se abre
    var showBlend by remember { mutableStateOf(false) }
    var showJam by remember { mutableStateOf(false) }
    var showFriends by remember { mutableStateOf(false) }
    var friendLink by remember { mutableStateOf<String?>(null) }
    var friendOpen by remember { mutableStateOf<Long?>(null) }
    var inviting by remember { mutableStateOf<com.example.mussicbrave.Friends.Person?>(null) }
    var sendingSong by remember { mutableStateOf<Song?>(null) }
    FriendsNews { text -> if (!showFriends) toast.offer(text, tr("Ver")) { friendOpen = null; showFriends = true } }
    var jamCode by remember { mutableStateOf<String?>(null) }
    var blendCode by remember { mutableStateOf<String?>(null) }
    var showEqualizer by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var askWriteSettings by remember { mutableStateOf(false) }
    var showPcRemote by remember { mutableStateOf(false) }
    // Despertador: null = cerrado; con preset = abierto ya con una playlist/canción elegida
    var alarmSheet by remember { mutableStateOf<AlarmSheetRequest?>(null) }
    var clipboardPlaylist by remember { mutableStateOf<com.example.mussicbrave.SharedPlaylist.Parsed?>(null) }
    var sharingPlaylist by remember { mutableStateOf<Pair<String, List<Song>>?>(null) }
    var sharingPlaylistId by remember { mutableStateOf<Long?>(null) }
    // Meter en esta playlist todas las canciones de otra
    var addingInto by remember { mutableStateOf<com.example.mussicbrave.Playlist?>(null) }
    // Enlace para colaborar abierto: (id, clave, nombre) — se pregunta antes de unirse
    var joinAsk by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var lastClipboardPlaylist by rememberSaveable { mutableStateOf<String?>(null) }
    var renamingPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var aboutList by remember { mutableStateOf<String?>(null) }
    aboutList?.let { uid -> AboutListDialog(uid) { aboutList = null } }
    var savingSongs by remember { mutableStateOf<Pair<String, List<Song>>?>(null) }
    var creatingFromSongs by remember { mutableStateOf<Pair<String, List<Song>>?>(null) }
    val sleepState by SleepTimer.state.collectAsState()
    remember { OfflineDownloads.init(context) }
    LaunchedEffect(Unit) { delay(20_000); withContext(Dispatchers.IO) { runCatching { com.example.mussicbrave.playback.CleanDownloads.run(context) } }; com.example.mussicbrave.Podcasts.over(controller.currentSong?.id).let { if (it.isNotEmpty()) OfflineDownloads.remove(it) } }
    // Lo nuevo de las listas que se quieren siempre descargadas
    LaunchedEffect(library.version, com.example.mussicbrave.KeepNew.on) { delay(4_000); withContext(Dispatchers.IO) { runCatching { OfflineDownloads.keepNew(context) } } }
    val downloadedMap by OfflineDownloads.downloaded.collectAsState()
    val mixDownloads by OfflineDownloads.auto.collectAsState()
    val castNotice by com.example.mussicbrave.playback.Casting.notice.collectAsState()
    val signalNotice by com.example.mussicbrave.playback.NoSignal.notice.collectAsState()
    LaunchedEffect(signalNotice) { signalNotice?.let { toast.show(it); com.example.mussicbrave.playback.NoSignal.notice.value = null } }
    LaunchedEffect(castNotice) { castNotice?.let { toast.show(it); com.example.mussicbrave.playback.Casting.notice.value = null } }

    // Compartir como Spotify: tarjeta con la portada + enlace
    fun shareSong(song: Song, ms: Long = 0) {
        if (com.example.mussicbrave.LocalMusic.isOne(song.id)) { toast.show(tr("Es un archivo de este móvil: no tiene enlace para compartir")); return }
        toast.show(tr("Preparando la tarjeta…"))
        appScope.launch { ShareCard.share(context, song, ms) }
    }

    // Enlace compartido desde la app de YouTube ("Compartir → AgommMusic")
    // ---- Playlists compartidas desde AgommMusic (enlace "watch_videos" con las canciones)
    fun openSharedPlaylist(parsed: com.example.mussicbrave.SharedPlaylist.Parsed) {
        toast.show(tr("Abriendo «{0}»…", parsed.name))
        appScope.launch {
            // Enlace de AgommMusic (music.gomezcloud.es/p/…): la playlist viene del servidor
            parsed.shareId?.let { id ->
                val got = com.example.mussicbrave.AccountSync.fetchShared(id)
                if (got == null) { toast.show(tr("Esta playlist ya no está compartida o no hay conexión")); return@launch }
                val name = got.name; val list = got.songs
                isPlayerOpen = false
                tab = Tab.Home
                backStack.clear()
                backStack.add(MusicCollection.Curated(
                    key = "share-$id", title = name,
                    subtitle = (if (got.by.isNotBlank()) tr("De @{0}", got.by) + " · " else "") + (if (parsed.key != null) tr("Te invitan a colaborar") else tr("Playlist compartida contigo")) + " · ${songsLabel(list.size)}." + (if (parsed.key == null) tr(" Pulsa + para guardarla.") else ""),
                    songs = list
                ))
                if (parsed.key != null) joinAsk = Triple(id, parsed.key, name)
                return@launch
            }
            val songs = YouTubeRepository.songsForIds(parsed.ids)
            if (songs.isEmpty()) {
                toast.show(tr("No se ha podido abrir la playlist. Comprueba tu conexión."))
                return@launch
            }
            isPlayerOpen = false
            tab = Tab.Home
            backStack.clear()
            backStack.add(
                MusicCollection.Curated(
                    key = "shared-${parsed.ids.hashCode()}",
                    title = parsed.name,
                    subtitle = tr("Playlist compartida contigo · {0}. Pulsa + para guardarla.", songsLabel(songs.size)),
                    songs = songs
                )
            )
        }
    }

    // Al volver a la app: si has copiado un enlace de playlist compartida, te ofrecemos abrirla
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    // PC vinculado: mientras la app está en pantalla, la biblioteca se mantiene igual en los dos
    // El PC nos pasa lo que sonaba para seguir aquí en el mismo segundo
    DisposableEffect(Unit) {
        com.example.mussicbrave.PcLink.onHandoff = { songs, pos, source ->
            controller.playFrom(songs, 0, source.ifBlank { tr("Desde el PC") }, pos)
            toast.show(tr("Sigues escuchando en el móvil"))
        }
        onDispose { com.example.mussicbrave.PcLink.onHandoff = null }
    }
    LaunchedEffect(lifecycleOwner) {
        com.example.mussicbrave.PcLink.init(context)
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            com.example.mussicbrave.PcLink.live(context, "ui", true)
            try {
                com.example.mussicbrave.PcLink.runWhileVisible(context, library)
            } finally {
                com.example.mussicbrave.PcLink.live(context, "ui", false)
            }
        }
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            delay(400) // Android solo deja leer el portapapeles con la app ya en primer plano
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            // Miramos primero el tipo (no avisa al usuario) y solo leemos si es texto
            val isText = clipboard?.primaryClipDescription?.hasMimeType("text/*") == true
            if (!isText) return@repeatOnLifecycle
            val text = runCatching { clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
            val parsed = com.example.mussicbrave.SharedPlaylist.parse(text)
            if (parsed != null && text != lastClipboardPlaylist) {
                lastClipboardPlaylist = text
                clipboardPlaylist = parsed
            }
        }
    }

    // Vincular con el PC: se hace solo con tu cuenta (sin QR); aquí solo se busca ya
    val linkByAccount: () -> Unit = {
        toast.show(tr("Buscando tu PC…"))
        appScope.launch {
            com.example.mussicbrave.PcLink.linkWithAccount(context, force = true)
            toast.show(com.example.mussicbrave.PcLink.linkedName?.let { tr("Vinculado con {0}", it) } ?: tr("No encuentro tu PC: ábrelo con la misma cuenta y en la misma Wi-Fi"))
        }
    }
    // Android 17+: permiso para hablar con aparatos de tu red (el PC). Se pide antes de vincular.
    val localNetworkPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) toast.show(tr("Sin el permiso de «dispositivos cercanos» el móvil no puede hablar con el PC")) else linkByAccount()
    }
    val needsLocalNetwork: () -> Boolean = {
        val perm = "android.permission.ACCESS_LOCAL_NETWORK"
        runCatching { context.packageManager.getPermissionInfo(perm, 0) }.isSuccess &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val startPcLink: () -> Unit = {
        if (needsLocalNetwork()) localNetworkPermission.launch("android.permission.ACCESS_LOCAL_NETWORK") else linkByAccount()
    }

    // Cada vez que abres la app (también al volver desde segundo plano) se busca si hay versión nueva,
    // y el aviso vuelve a salir aunque antes pulsaras «Luego»
    androidx.compose.runtime.LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            com.example.mussicbrave.Updater.dismissed = false
            com.example.mussicbrave.Updater.clearNotification(context)
            com.example.mussicbrave.Updater.checkOnOpen(context)
            // Biblioteca de la cuenta: una vez al día (y la primera vez, lo de este móvil se sube)
            com.example.mussicbrave.AccountSync.syncIfDue(context)
            kotlinx.coroutines.awaitCancellation()
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // Copia en la nube diaria (si hay cuenta y ha cambiado algo)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mussicbrave.CloudAccount.autoBackupIfDue(context) }
    }
    // Versión nueva: aviso en pantalla con «Actualizar» («Luego» lo oculta hasta la próxima vez que abras la app)
    val newVersion = com.example.mussicbrave.Updater.available ?: com.example.mussicbrave.Updater.ready
    // (espera a que cierres «Novedades», para no salir uno encima del otro)
    if (newVersion != null && !com.example.mussicbrave.Updater.dismissed &&
        !WhatsNew.reopen && !WhatsNew.shouldShow(context) && !showSpotifyAccount && !showCarGuide) {
        val up = com.example.mussicbrave.Updater
        val p = up.progress
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (!up.installing) up.dismissed = true },
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(tr("AgommMusic {0} ya está aquí", newVersion), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(up.notes.ifBlank { tr("Mejoras y arreglos.") }, color = SpotifyTextSecondary)
                    when {
                        up.installing && p != null -> {
                            Text(tr("Descargando… {0} %", (p * 100).toInt()), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontSize = 13.sp)
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { p }, modifier = Modifier.fillMaxWidth(),
                                color = com.example.mussicbrave.ui.theme.SpotifyGreen, trackColor = Color.White.copy(alpha = 0.12f)
                            )
                        }
                        up.installing -> Text(tr("Instalando…"), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontSize = 13.sp)
                        up.needsPermission(context) -> Text(tr("Android te pedirá una vez permiso para que AgommMusic se actualice: actívalo, vuelve aquí y pulsa Actualizar."), color = SpotifyTextSecondary, fontSize = 13.sp)
                        else -> Text(tr("No se pierde nada: tus playlists y descargas siguen igual."), color = SpotifyTextSecondary, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(enabled = !up.installing, onClick = {
                    if (up.needsPermission(context)) up.askPermission(context) else up.updateNow(context)
                }) { Text(if (up.installing) tr("Actualizando…") else tr("Actualizar"), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { if (!up.installing) androidx.compose.material3.TextButton(onClick = { up.dismissed = true }) { Text(tr("Luego"), color = Color.White) } }
        )
    }
    joinAsk?.let { (id, key, name) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { joinAsk = null },
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(tr("¿Colaborar en «{0}»?", name), color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(tr("Se añadirá a tu biblioteca y podrás añadir y quitar canciones. Los cambios los verán todos los que la tengan."), color = Color.White.copy(alpha = 0.8f)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    joinAsk = null
                    toast.show(tr("Uniéndote…"))
                    appScope.launch {
                        val err = com.example.mussicbrave.AccountSync.joinShared(context, id, key)
                        if (err != null) toast.show(err) else {
                            library.refresh()
                            backStack.removeAll { it is MusicCollection.Curated && it.key == "share-$id" }
                            toast.show(tr("«{0}» ya está en tu biblioteca: añade lo que quieras", name))
                        }
                    }
                }) { Text(tr("Unirme"), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { joinAsk = null }) { Text(tr("Solo mirar"), color = Color.White) } }
        )
    }

    // Al abrir una playlist compartida, se trae lo que hayan añadido los demás
    val topCollection = backStack.lastOrNull()
    LaunchedEffect(topCollection) {
        val pl = topCollection as? MusicCollection.UserPlaylist ?: return@LaunchedEffect
        com.example.mussicbrave.AccountSync.refreshShared(context, pl.id)
    }

    val hands = remember(controller) {
        object : VoiceHands {
            override fun pause() = controller.pause()
            override fun resume() { if (!controller.isPlaying) controller.togglePlayPause() }
            override fun next() = controller.next()
            override fun previous() = controller.previous()
            override fun play(found: VoiceFinder.Found) {
                if (found.inOrder) controller.shuffle = false
                if (found.mixed) controller.playShuffled(found.songs, found.name) else controller.playFrom(found.songs, found.from, found.name, found.startMs)
            }
            override fun tell(text: String) = toast.show(text)
            override fun lost(what: String) { isPlayerOpen = false; backStack.clear(); tab = Tab.Search; searchState.query = what }
        }
    }
    val orders = remember(hands) { VoiceOrders(context, library.db, VoiceFinder(context, library.db), appScope, hands) }
    DisposableEffect(hands) { Assistant.hands = hands; onDispose { if (Assistant.hands === hands) Assistant.hands = null } }
    val listen = rememberListener({ toast.show(tr("Este móvil no tiene reconocimiento de voz")) }) { orders.obey(it) }

    LaunchedEffect(sharedLink) {
        val link = sharedLink ?: return@LaunchedEffect
        val shared = com.example.mussicbrave.SharedPlaylist.parse(link)
        if (link == com.example.mussicbrave.MainActivity.OPEN_ALARMS_LINK) {
            alarmSheet = AlarmSheetRequest()
        } else if (link == com.example.mussicbrave.MainActivity.OPEN_PODCASTS_LINK) {
            isPlayerOpen = false
            if (backStack.lastOrNull() != MusicCollection.Podcasts) backStack.add(MusicCollection.Podcasts)
        } else if (link == AppShortcuts.LIKED) {
            isPlayerOpen = false
            tab = Tab.Library
            backStack.clear()
            backStack.add(MusicCollection.Liked)
        } else if (link.startsWith(AppShortcuts.LIST)) {
            // El icono de una playlist en la pantalla de inicio: se abre y suena, salvo que ya sea la que suena
            val id = library.db.localIdOf(link.removePrefix(AppShortcuts.LIST)); val list = library.playlists.firstOrNull { it.id == id }
            if (list == null) toast.show(tr("Esa playlist ya no está en tu biblioteca")) else {
                isPlayerOpen = false; tab = Tab.Library; backStack.clear()
                backStack.add(MusicCollection.UserPlaylist(list.id, list.name))
                val songs = library.songsOf(list.id)
                if (songs.isNotEmpty() && !(controller.isPlaying && controller.source == list.name)) controller.playFrom(songs, 0, list.name)
            }
        } else if (link.startsWith(AppShortcuts.STATION)) {
            // El icono de una emisora: suena, salvo que ya sea la que suena
            val id = com.example.mussicbrave.Stations.MARK + link.removePrefix(AppShortcuts.STATION)
            if (!(controller.isPlaying && controller.currentSong?.id == id)) {
                val s = com.example.mussicbrave.Stations.find(id)
                if (s == null) toast.show(tr("Ahora mismo no se encuentra esa emisora"))
                else if (!controller.playStation(listOf(s), s)) toast.show(tr("En un Jam no se puede poner la radio"))
            }
        } else if (link == AppShortcuts.SEARCH) {
            isPlayerOpen = false
            tab = Tab.Search
            backStack.clear()
            searchState.focus = true
        } else if (link == AppShortcuts.JAM) {
            showJam = true
        } else if (link.startsWith(AppShortcuts.OPEN + "search?q=")) {
            isPlayerOpen = false; backStack.clear(); tab = Tab.Search
            searchState.query = android.net.Uri.parse(link).getQueryParameter("q").orEmpty()
        } else if (link == AppShortcuts.GEMINI) {
            when (controller.onGemini) {
                PlayerController.GEMINI_LISTEN -> { kotlinx.coroutines.delay(600); listen() } // que Gemini termine de hablar
                PlayerController.GEMINI_LIKED -> if (!controller.isPlaying) orders.obey(listOf("pon mis me gusta"))
                PlayerController.GEMINI_GO_ON -> if (!controller.isPlaying) controller.togglePlayPause()
            }
        } else if (link.startsWith(AppShortcuts.OPEN)) {
            when (link.removePrefix(AppShortcuts.OPEN)) {
                "queue" -> showQueue = true
                "share" -> controller.currentSong?.let(::shareSong)
                "blend" -> showBlend = true
                "friends" -> showFriends = true
                "settings" -> showSettings = true
                "stats" -> showStats = true
                "week" -> { statsFrom = 0; showStats = true }
                "equalizer" -> showEqualizer = true
                "moments" -> if (com.example.mussicbrave.Moments.all().isEmpty()) toast.show(tr("Todavía no has guardado ningún momento")) else showMoments = true
                "quiz" -> { quizFrom = null; showQuiz = true }
                "tasting" -> { isPlayerOpen = false; showTasting = true }
                "history" -> { isPlayerOpen = false; if (backStack.lastOrNull() != MusicCollection.History) backStack.add(MusicCollection.History) }
                "alarms" -> alarmSheet = AlarmSheetRequest()
                "podcasts" -> { isPlayerOpen = false; if (backStack.lastOrNull() != MusicCollection.Podcasts) backStack.add(MusicCollection.Podcasts) }
                "radio" -> { isPlayerOpen = false; if (backStack.lastOrNull() != MusicCollection.Live) backStack.add(MusicCollection.Live) }
                "library" -> { isPlayerOpen = false; backStack.clear(); tab = Tab.Library }
                "car" -> CarActivity.open(context)
                "devices" -> showDevices = true
                "lyrics" -> if (controller.currentSong != null) { controller.lyricsAsked = true; isPlayerOpen = true }
            }
        } else if (com.example.mussicbrave.Blend.codeFromLink(link) != null) {
            blendCode = com.example.mussicbrave.Blend.codeFromLink(link)
            showBlend = true
        } else if (com.example.mussicbrave.Jam.codeFrom(link) != null) {
            jamCode = com.example.mussicbrave.Jam.codeFrom(link)
            showJam = true
        } else if (com.example.mussicbrave.Friends.codeFrom(link) != null) {
            friendLink = com.example.mussicbrave.Friends.codeFrom(link)
            showFriends = true
        } else if (com.example.mussicbrave.SongLink.parse(link) != null) {
            val song = com.example.mussicbrave.SongLink.fetch(context, com.example.mussicbrave.SongLink.parse(link)!!)
            if (song != null) controller.playFrom(listOf(song), 0, tr("Compartida contigo"), com.example.mussicbrave.Moments.at(link)) else toast.show(tr("No se ha podido abrir la canción"))
        } else if (link.startsWith("agomm://link")) {
            toast.show(tr("Ya no hace falta el código QR: el móvil se vincula solo con tu cuenta"))
        } else if (shared != null) {
            openSharedPlaylist(shared)
        } else if (YouTubeRepository.extractPlaylistId(link) == null && com.example.mussicbrave.LinkImport.maybeSong(link)) {
            // Una canción compartida desde YouTube, Spotify, Deezer o Apple Music: suena aquí
            toast.show(tr("Buscando la canción…"))
            val song = com.example.mussicbrave.LinkImport.song(link) { com.example.mussicbrave.SongLink.fetch(context, it) }
            if (song != null) controller.playFrom(listOf(song), 0, tr("Compartida contigo"), com.example.mussicbrave.Moments.at(link))
            else if (com.example.mussicbrave.LinkImport.isLink(link)) importState.open(link) // un enlace corto de una playlist
            else toast.show(tr("No se ha podido abrir la canción"))
        } else if (YouTubeRepository.extractPlaylistId(link) != null || SpotifyImporter.isSpotifyLink(link) || com.example.mussicbrave.LinkImport.isLink(link)) {
            importState.open(link)
        } else {
            toast.show(tr("Comparte el enlace de una playlist para importarla"))
        }
        onSharedLinkConsumed()
    }

    val runImport: () -> Unit = {
        if (!importState.isLoading) {
            importState.isLoading = true
            importState.error = null
            importState.progress = 0
            importState.total = 0
            appScope.launch {
                val link = importState.link
                val csv = importState.csv
                val result = if (csv != null) {
                    SpotifyImporter.importCsv(csv, importState.csvName) { done, total, reading ->
                        appScope.launch {
                            importState.readingSpotify = reading
                            importState.progress = done
                            importState.total = total
                        }
                    }
                } else if (SpotifyImporter.isSpotifyLink(link) || com.example.mussicbrave.LinkImport.isLink(link)) {
                    val read: suspend (String, (Int, Int, Boolean) -> Unit) -> PlaylistImportResult = if (SpotifyImporter.isSpotifyLink(link)) SpotifyImporter::import else com.example.mussicbrave.LinkImport::import
                    read(link) { done, total, reading ->
                        appScope.launch {
                            importState.readingSpotify = reading
                            importState.progress = done
                            importState.total = total
                        }
                    }
                } else {
                    YouTubeRepository.importPlaylist(link) { count ->
                        appScope.launch { importState.progress = count }
                    }
                }
                importState.isLoading = false
                when (result) {
                    is PlaylistImportResult.Failure -> importState.error = result.message
                    is PlaylistImportResult.Success -> {
                        val had = library.alreadyImported(context, result.title, result.songs, if (csv == null) link else "")
                        val new = had?.let { library.addSongsToPlaylist(it.id, result.songs) } ?: 0
                        val id = had?.id ?: library.importPlaylist(result.title, result.songs)
                        if (csv == null) com.example.mussicbrave.Origins.set(library.uids[id], link)
                        importState.visible = false
                        toast.show(when {
                            had == null -> tr("Importadas {0}", songsLabel(result.songs.size)) + (result.note?.let { " ($it)" } ?: "")
                            new == 0 -> tr("Ya tenías «{0}» y está al día", had.name)
                            else -> tr("Ya tenías «{0}»: añadidas {1}", had.name, songsLabel(new))
                        })
                        isPlayerOpen = false
                        backStack.clear()
                        tab = Tab.Library
                        backStack.add(MusicCollection.UserPlaylist(id, had?.name ?: result.title))
                    }
                }
            }
        }
    }

    // Copia de seguridad semanal (una sola, se sustituye) y restaurar desde un archivo
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences(com.example.mussicbrave.playback.PlaybackService.SETTINGS_PREFS, android.content.Context.MODE_PRIVATE)
        val changed = withContext(Dispatchers.IO) {
            // Una sola vez: títulos "ARTISTA - Canción (Video Oficial)" guardados → "Canción" + artista.
            // Antes, copia de seguridad (por si acaso) para poder volver atrás.
            if (!prefs.getBoolean("titles_cleaned_v2", false)) {
                com.example.mussicbrave.Backup.autoBackupIfDue(context, force = true)
                val n = runCatching { library.db.cleanStoredTitles() }.getOrDefault(0)
                prefs.edit().putBoolean("titles_cleaned_v2", true).apply()
                n
            } else {
                com.example.mussicbrave.Backup.autoBackupIfDue(context)
                0
            }
        }
        if (changed > 0) library.refresh()
    }
    val restoreFrom: (android.net.Uri) -> Unit = { uri ->
        appScope.launch {
            runCatching { com.example.mussicbrave.Backup.restore(context, uri) }
                .onSuccess {
                    toast.show(tr("Biblioteca restaurada: {0} playlists y {1} me gusta", it.playlists, it.liked))
                    PlaybackEvents.notifyCarLibraryChanged()
                    // Recargamos la pantalla para que todo (biblioteca, artistas, recomendaciones) salga de la copia
                    kotlinx.coroutines.delay(600)
                    (context as? android.app.Activity)?.recreate()
                }
                .onFailure { toast.show(it.message?.takeIf { m -> m.contains("copia") } ?: tr("No se ha podido restaurar la copia")) }
        }
    }
    // Una playlist en un archivo: se elige dónde y se escribe
    var toFile by remember { mutableStateOf<List<Song>>(emptyList()) }
    val saveList = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val songs = toFile; toFile = emptyList()
        if (uri != null && songs.isNotEmpty()) appScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(com.example.mussicbrave.ListFile.csv(songs).toByteArray()) } }.isSuccess }
            toast.show(if (ok) tr("Playlist guardada en un archivo") else tr("No se ha podido guardar el archivo"))
        }
    }
    val restoreBackup = androidx.activity.compose.rememberLauncherForActivityResult(com.example.mussicbrave.Backup.PickBackup()) { uri ->
        if (uri != null) restoreFrom(uri)
    }
    // Restaurar: primero la copia en su sitio (Descargas/AgommMusic); si no está, elegir el archivo
    val startRestore: () -> Unit = {
        appScope.launch {
            val found = withContext(Dispatchers.IO) { com.example.mussicbrave.Backup.findDefault(context) }
            if (found != null) {
                toast.show(tr("Restaurando la copia de Descargas/AgommMusic…"))
                restoreFrom(found)
            } else {
                toast.show(tr("No hay copia en Descargas/AgommMusic: selecciona el archivo"))
                restoreBackup.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*"))
            }
        }
    }

    // Playlist como melodía del Reloj del móvil (Samsung…): un sonido de ~30 min que cambia cada día
    val useInClock: (com.example.mussicbrave.playback.NativeAlarmMix.Source) -> Unit = { source ->
        alarmSheet = null // cerramos Alarmas para que se vean los avisos de progreso
        toast.show(tr("Preparando «") + source.title + tr("» para el Reloj… (1-2 min)"))
        appScope.launch {
            var lastShown = -1
            val uri = com.example.mussicbrave.playback.NativeAlarmMix.build(context, source) { done, total ->
                val step = if (total > 0) done * 100 / total / 25 else 0
                if (step != lastShown && done in 1 until total) {
                    lastShown = step
                    appScope.launch { toast.show(tr("Preparando el sonido… ") + (done * 100 / total) + " %") }
                }
            }
            if (uri == null) {
                toast.show(tr("No se ha podido preparar (¿sin conexión o playlist vacía?)"))
            } else if (com.example.mussicbrave.playback.NativeAlarmMix.makeDefault(context, uri)) {
                toast.show(tr("Listo: «AgommMusic · ") + source.title + tr("» es ya el sonido de alarma del móvil"))
                com.example.mussicbrave.playback.NativeAlarm.openClockWithSound(context, uri, source.title)
            } else {
                // Falta el permiso: lo pedimos y, al volver, se aplica solo (MainActivity.onResume)
                com.example.mussicbrave.playback.NativeAlarmMix.setPendingDefault(context, uri, source.title)
                askWriteSettings = true
            }
        }
    }

    if (showPcRemote) PcRemoteSheet { showPcRemote = false }

    // Un trozo de una canción, de tono de llamada
    var askTone by remember { mutableStateOf<String?>(null) }
    val makeTone: (Song, LongRange?) -> Unit = { song, part ->
        toast.show(tr("Preparando «{0}» como tono…", song.title))
        appScope.launch {
            val uri = com.example.mussicbrave.playback.Ringtone.build(context, song, part)
            if (uri == null) toast.show(tr("No se ha podido preparar la canción (¿sin conexión?)"))
            else if (com.example.mussicbrave.playback.Ringtone.use(context, uri)) toast.show(tr("«{0}» ya es tu tono de llamada", song.title))
            else { com.example.mussicbrave.playback.Ringtone.wait(context, uri); askTone = song.title }
        }
    }
    askTone?.let { title ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askTone = null; com.example.mussicbrave.playback.Ringtone.wait(context, null) },
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(tr("Falta un permiso"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(tr("«{0}» ya está guardada con tus tonos. Para ponerla de tono de llamada, activa «Modificar ajustes del sistema» y vuelve: se pone sola. Si no, también puedes elegirla en los ajustes de sonido del móvil.", title), color = Color.White.copy(alpha = 0.8f)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    askTone = null
                    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + context.packageName))) }
                }) { Text(tr("Permitir"), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { askTone = null; com.example.mussicbrave.playback.Ringtone.wait(context, null) }) { Text(tr("Ahora no"), color = Color.White) } }
        )
    }

    // Novedades (una vez por versión; también desde Ajustes)
    var showNews by remember { mutableStateOf(WhatsNew.shouldShow(context)) }
    val closeNews = { showNews = false; WhatsNew.reopen = false; WhatsNew.markSeen(context) }
    // El asistente se puede activar desde ahí: lo demás espera a que termine
    var startingAssistant by remember { mutableStateOf(false) }
    var teaching by remember { mutableStateOf(false) }
    val startAssistant = rememberMic({ startingAssistant = false }) { if (Assistant.trained && !Assistant.stale) { Assistant.turn(context, true); startingAssistant = false } else teaching = true }
    if (teaching) TeachSheet { teaching = false; startingAssistant = false }
    if (showNews || WhatsNew.reopen) WhatsNewDialog({ startingAssistant = true; closeNews(); startAssistant() }, closeNews)
    // Después de las novedades (o al abrir, si ya se vieron): una sola vez, importar desde Spotify
    LaunchedEffect(showNews, WhatsNew.reopen, startingAssistant) {
        if (!showNews && !WhatsNew.reopen && !startingAssistant && WhatsNew.shouldOfferSpotify(context)) {
            WhatsNew.markSpotifyOffered(context)
            kotlinx.coroutines.delay(400) // que se cierre antes el diálogo de novedades
            offerSpotify = true; showSpotifyAccount = true
        }
    }
    // Y cuando ya no hay nada más en pantalla, también una sola vez: ¿la usas en el coche?
    LaunchedEffect(showNews, WhatsNew.reopen, showSpotifyAccount, startingAssistant) {
        if (!showNews && !WhatsNew.reopen && !showSpotifyAccount && !startingAssistant && CarGuide.shouldAsk(context)) {
            kotlinx.coroutines.delay(900) // si antes sale lo de Spotify, esto se cancela y espera a que se cierre
            CarGuide.markAsked(context)
            showCarGuide = true
        }
    }
    if (showCarGuide) CarGuideDialog { showCarGuide = false }

    // El @usuario: cómo está en tu cuenta, y si no tienes se ofrece una vez, cuando no hay nada más en pantalla
    val names = com.example.mussicbrave.Names
    LaunchedEffect(com.example.mussicbrave.CloudAccount.email) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { names.refresh() } }
    LaunchedEffect(names.offer, showNews, WhatsNew.reopen, showSpotifyAccount, showCarGuide, startingAssistant, isPlayerOpen) {
        if (names.offer && !showNews && !WhatsNew.reopen && !showSpotifyAccount && !showCarGuide && !startingAssistant && !isPlayerOpen && !CarGuide.shouldAsk(context) && (newVersion == null || com.example.mussicbrave.Updater.dismissed)) {
            kotlinx.coroutines.delay(1200)
            names.open = true
        }
    }
    if (names.open) NameSheet { names.answered(); names.open = false }

    if (askWriteSettings) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askWriteSettings = false },
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(tr("Que se elija sola"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr("Para poner tu música como sonido de alarma del móvil, activa «Permitir modificar ajustes del sistema» para AgommMusic en la siguiente pantalla y vuelve atrás."),
                    color = SpotifyTextSecondary
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    askWriteSettings = false
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + context.packageName))
                        )
                    }
                }) { Text(tr("Permitir"), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    askWriteSettings = false
                    // Sin permiso: al menos abrimos el Reloj con el sonido para crear la alarma
                    com.example.mussicbrave.playback.NativeAlarmMix.pendingDefault(context)?.let { (u, t) ->
                        com.example.mussicbrave.playback.NativeAlarmMix.setPendingDefault(context, null, null)
                        com.example.mussicbrave.playback.NativeAlarm.openClockWithSound(context, u, t)
                    }
                }) { Text(tr("Ahora no"), color = Color.White) }
            }
        )
    }

    // Primera vez con la biblioteca vacía (móvil nuevo o reinstalada): ofrecer recuperar la copia
    val firstRunPrefs = remember { context.getSharedPreferences("first_run", android.content.Context.MODE_PRIVATE) }
    var offerRestore by remember {
        mutableStateOf(
            library.playlists.isEmpty() && library.liked.isEmpty() && library.history.isEmpty() &&
                !firstRunPrefs.getBoolean("restore_offered", false)
        )
    }
    if (offerRestore && !showNews && !WhatsNew.reopen) {
        val close = { offerRestore = false; firstRunPrefs.edit().putBoolean("restore_offered", true).apply() }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = close,
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(tr("¿Vienes de otro móvil?"), color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    tr("Si tienes una copia de AgommMusic (Descargas/AgommMusic/AgommMusic-copia.json), recupera tus playlists, me gusta y gustos en un momento."),
                    color = SpotifyTextSecondary
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    close()
                    startRestore()
                }) { Text(tr("Restaurar copia"), color = com.example.mussicbrave.ui.theme.SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = close) { Text(tr("Empezar de cero"), color = Color.White) } }
        )
    }

    val homeListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()

    // "Me gusta" pulsado en la notificación: el servicio avisa y refrescamos la biblioteca
    LaunchedEffect(Unit) {
        PlaybackEvents.libraryChanged.collect { library.refresh() }
    }

    // "Me gusta" pulsado en la app: actualizamos el corazón de la notificación
    LaunchedEffect(library.likedIds) {
        controller.refreshNotificationLike()
    }

    // Recomendaciones: primero lo guardado (instantáneo) y luego se recalculan en segundo plano
    // cuando cambia lo que has escuchado o tus me gusta (el propio estado limita la frecuencia)
    LaunchedEffect(Unit) {
        recommendations.loadCached()
        // Lo marcado como «No me interesa» (aquí o en otro aparato) deja de verse al momento
        androidx.compose.runtime.snapshotFlow { com.example.mussicbrave.Hidden.all }.collect { recommendations.dropHidden() }
    }
    LaunchedEffect(library.history.firstOrNull()?.id, library.liked.size) {
        recommendations.loadCached()
        // Con algo ya en pantalla no hay prisa: dejamos que la app termine de arrancar antes de pedir más
        if (!recommendations.home.isEmpty) delay(2500)
        recommendations.refresh()
    }

    LaunchedEffect(isPlayerOpen) { if (isPlayerOpen) library.pick.clear() }

    LaunchedEffect(toast.id) {
        if (toast.message != null) {
            delay(if (toast.undo != null) 5000 else 2200)
            toast.dismiss()
        }
    }

    // Atrás predictivo (Android 14+): mientras deslizas desde el borde, la pantalla (o el reproductor)
    // se encoge siguiendo el dedo; al soltar vuelve atrás y, si te arrepientes, se recoloca suave.
    val backProgress = remember { androidx.compose.animation.core.Animatable(0f) }
    var backFromPlayer by remember { mutableStateOf(false) }
    androidx.activity.compose.PredictiveBackHandler(enabled = isPlayerOpen || backStack.isNotEmpty() || tab != Tab.Home) { events ->
        backFromPlayer = isPlayerOpen
        try {
            events.collect { e -> backProgress.snapTo(e.progress) }
            when {
                isPlayerOpen -> isPlayerOpen = false
                backStack.isNotEmpty() -> backStack.removeAt(backStack.lastIndex)
                else -> tab = Tab.Home
            }
            backProgress.animateTo(0f, tween(250))
        } catch (e: kotlinx.coroutines.CancellationException) {
            backProgress.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.75f))
            throw e
        }
    }

    val actions = remember {
        AppActions(
            play = { songs, index, source -> controller.playFrom(songs, index, source) },
            openCollection = { if (it == MusicCollection.Moments) showMoments = true else if (it == MusicCollection.Trash) showTrash = true else backStack.add(it) },
            showSongOptions = { song, from -> if (com.example.mussicbrave.Stations.isOne(song.id)) stationOptions = song else if (com.example.mussicbrave.LocalMusic.isOne(song.id)) localOptions = song else songOptions = song to from },
            showPlaylistOptions = { playlistOptions = it },
            toggleLike = { song ->
                val liked = library.toggleLike(song)
                if (com.example.mussicbrave.LocalMusic.isOne(song.id)) Unit // ya lo dice [LibraryState.toggleLike]
                else if (liked) toast.show(tr("Añadida a Tus me gusta"))
                else toast.show(tr("Eliminada de Tus me gusta")) { if (!library.isLiked(song.id)) library.toggleLike(song) }
            },
            createPlaylist = { showCreateMenu = true },
            openSettings = { showSettings = true },
            download = { songs ->
                OfflineDownloads.enqueue(songs)
                toast.show(
                    if (OfflineDownloads.wifiOnly && !OfflineDownloads.isOnWifi()) tr("Se descargará cuando tengas Wi-Fi (sin gastar datos)")
                    else if (songs.size == 1) tr("Descargando…") else tr("Descargando {0}", songsLabel(songs.size))
                )
            },
            removeDownload = { songs ->
                OfflineDownloads.remove(songs)
                toast.show(tr("Descarga eliminada"))
            },
            saveSongs = { title, all -> val songs = all.filter { !com.example.mussicbrave.LocalMusic.isOne(it.id) }; if (songs.isEmpty()) toast.show(tr("Son archivos de este móvil: no se pueden guardar en una playlist")) else savingSongs = title to songs },
            openNumbers = { name, songs -> numbersOf = name to songs },
            playLike = { songs ->
                val mine = songs.filter { !com.example.mussicbrave.Podcasts.isEpisode(it.id) }.shuffled(); val was = controller.queue
                if (mine.isNotEmpty()) appScope.launch {
                    toast.show(tr("Buscando canciones parecidas…"))
                    val more = runCatching { similar(mine, 40) }.getOrDefault(emptyList())
                    // Si mientras tanto se ha puesto otra cosa, se queda
                    if (controller.queue.map { it.id } != was.map { it.id }) return@launch
                    if (more.isEmpty()) toast.show(tr("No he encontrado canciones parecidas"))
                    else controller.playFrom(com.example.mussicbrave.SongList.weave(mine.take(20), more), 0, com.example.mussicbrave.SongList.like(mine))
                }
            },
            queueSongs = { songs, next ->
                if (next) controller.playNext(songs) else controller.addToQueue(songs)
                toast.show(if (next) tr("Suenan a continuación: {0}", songsLabel(songs.size)) else tr("A la cola: {0}", songsLabel(songs.size)))
            },
            removeFromPlaylist = { pl, song -> toast.show(tr("Eliminada de {0}", pl.name), library.removeFromPlaylist(pl.id, song.id)) },
            notify = { text, undo -> toast.show(text, undo) },
            goToSearch = {
                backStack.clear()
                tab = Tab.Search
            },
            back = { if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex) },
            importLink = { importState.open(it) },
            openStats = { showStats = true },
            openAlarms = { alarmSheet = AlarmSheetRequest() },
            openPcRemote = { showPcRemote = true },
            openBlend = { showBlend = true },
            openTasting = { showTasting = true },
            openQuiz = { quizFrom = it; showQuiz = true },
            playBest = playBest,
            openFriends = { friendOpen = it?.id; showFriends = true },
            openJam = { showJam = true },
            editSmart = { smartEdit = it ?: com.example.mussicbrave.Smart.new() },
            obey = { orders.obey(it) },
            showFolderOptions = { folders.options = it },
            fillFolder = { folders.filling = it }
        )
    }

    // El panel del contenido acaba encima del minirreproductor y las pestañas: solo hace falta un poco de aire
    val bottomPadding = 24.dp

    CompositionLocalProvider(
        LocalDownloadedIds provides downloadedMap.keys,
        LocalDownloadedSongs provides downloadedMap.values.filter { it.id !in mixDownloads && !com.example.mussicbrave.Podcasts.isEpisode(it.id) }.asReversed(),
        com.example.mussicbrave.ui.components.LocalAddToQueue provides { song ->
            controller.addToQueue(song)
            toast.show(tr("Añadida a la cola"))
        }
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
      // Como en el PC: fondo negro con un resplandor suave del color de la portada que suena
      val glow = com.example.mussicbrave.ui.components.rememberDominantColor(controller.currentSong?.thumbnailUrl, Color(0xFF1E3264))
      Box(
          Modifier
              .fillMaxSize()
              .background(
                  Brush.verticalGradient(
                      0f to androidx.compose.ui.graphics.lerp(Color.Black, glow, 0.42f),
                      0.3f to androidx.compose.ui.graphics.lerp(Color.Black, glow, 0.12f),
                      0.7f to Color.Black,
                      1f to androidx.compose.ui.graphics.lerp(Color.Black, glow, 0.2f)
                  )
              )
      )
      Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = if (backFromPlayer) 0f else backProgress.value
                val scale = 1f - 0.08f * p
                scaleX = scale
                scaleY = scale
                translationX = p * 24.dp.toPx()
                shape = RoundedCornerShape((28 * p).dp)
                clip = p > 0f
            }
      ) {
        val big = bigScreen()
        val selectTab = { selected: Tab ->
            backStack.clear()
            tab = selected
        }
        Row(Modifier.weight(1f).fillMaxWidth().statusBarsPadding()) {
        // En tablets y plegables, las pestañas a un lado: abajo quedaban lejísimos unas de otras
        if (big) Column(Modifier.width(RAIL.dp).fillMaxHeight().padding(vertical = 12.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            Tab.entries.forEach { t -> NavTab(t, t == tab, Modifier.fillMaxWidth().height(72.dp)) { selectTab(t) } }
        }
        // El contenido va en un panel redondeado con borde fino, como en el PC
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = if (big) 0.dp else 8.dp, end = 8.dp, top = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(com.example.mussicbrave.ui.theme.PanelColor)
                .border(1.dp, com.example.mussicbrave.ui.theme.PanelBorder, RoundedCornerShape(16.dp))
        ) {
        // Contenido con transiciones animadas
        AnimatedContent(
            targetState = NavState(tab, backStack.toList()),
            transitionSpec = {
                val push = targetState.stack.size > initialState.stack.size
                val pop = targetState.stack.size < initialState.stack.size
                when {
                    targetState.tab != initialState.tab ->
                        (fadeIn(tween(240)) + scaleIn(tween(260), initialScale = 0.97f)) togetherWith
                            (fadeOut(tween(140)) + scaleOut(tween(200), targetScale = 1.01f))
                    push ->
                        (slideInHorizontally(tween(350)) { it / 3 } + fadeIn(tween(300))) togetherWith
                            (slideOutHorizontally(tween(350)) { -it / 6 } + fadeOut(tween(200)))
                    pop ->
                        (slideInHorizontally(tween(350)) { -it / 6 } + fadeIn(tween(300))) togetherWith
                            (slideOutHorizontally(tween(350)) { it / 3 } + fadeOut(tween(200)))
                    else -> fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                }.using(SizeTransform(clip = false))
            },
            contentKey = { it.tab to it.stack.lastOrNull()?.key },
            label = "nav"
        ) { state ->
            val top = state.stack.lastOrNull()
            CompositionLocalProvider(LocalPlace provides (if (top == null) state.tab to searchState.query else state.stack.size to top.key)) {
            if (top is MusicCollection.Artist) {
                ArtistScreen(top, controller, library, actions, followed, bottomPadding)
            } else if (top is MusicCollection.Podcasts) {
                PodcastsScreen(controller, actions, bottomPadding)
            } else if (top is MusicCollection.Live) {
                com.example.mussicbrave.ui.screens.RadioScreen(controller, library, actions, bottomPadding)
            } else if (top is MusicCollection.Show) {
                ShowScreen(top.podcast, controller, actions, followed, bottomPadding)
            } else if (top is MusicCollection.Folder) {
                FolderScreen(top.id, controller, library, actions, bottomPadding)
            } else if (top != null) {
                CollectionScreen(top, controller, library, actions, bottomPadding)
            } else {
                when (state.tab) {
                    Tab.Home -> HomeScreen(controller, library, actions, recommendations, followed, homeListState, bottomPadding)
                    Tab.Search -> SearchScreen(controller, library, actions, searchState, bottomPadding)
                    Tab.Library -> LibraryScreen(controller, library, actions, followed, libraryGridState, bottomPadding)
                }
            }
            }
        }


        // Avisos: encima del borde inferior del panel
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
            // Playlist compartida copiada en el portapapeles: ofrecemos abrirla
            AnimatedVisibility(
                visible = clipboardPlaylist != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                val parsed = clipboardPlaylist
                Row(
                    Modifier
                        .padding(bottom = 10.dp)
                        .fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(10.dp))
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF2E77D0))
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Playlist copiada"), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            parsed?.name.orEmpty(), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        parsed?.let { openSharedPlaylist(it) }
                        clipboardPlaylist = null
                    }) { Text(tr("Abrir"), color = Color.White, fontWeight = FontWeight.Black) }
                    IconButton(onClick = { clipboardPlaylist = null }) {
                        Icon(Ico.Close, tr("Cerrar"), tint = Color.White)
                    }
                }
            }
            // Con el reproductor delante se pinta encima de él (más abajo): aquí no se vería
            AnimatedVisibility(
                visible = toast.message != null && toast.inSheet == 0 && !(isPlayerOpen && controller.currentSong != null) && !showTasting,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { ToastCard(toast) }
        }
        }
        }

        // Debajo del panel: el minirreproductor (su propio panel) y las pestañas. Con el móvil tumbado, en la misma fila
        val mini = @Composable { m: Modifier ->
            AnimatedVisibility(
                visible = controller.currentSong != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = m
            ) {
                MiniPlayer(
                    controller = controller,
                    library = library,
                    onOpen = { isPlayerOpen = true },
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        val tabs = @Composable { m: Modifier ->
            BottomNavBar(
                selected = tab,
                onSelect = selectTab,
                modifier = m
            )
        }
        if (LocalConfiguration.current.run { screenHeightDp < 480 && screenWidthDp > 560 }) Row(Modifier.fillMaxWidth().navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            val alone = controller.currentSong == null
            if (!alone) mini(Modifier.weight(1f))
            tabs(if (alone) Modifier.fillMaxWidth() else Modifier.width(270.dp))
        } else Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            mini(Modifier)
            if (big) Spacer(Modifier.height(8.dp)) else tabs(Modifier.fillMaxWidth())
        }
      }
        // Reproductor a pantalla completa
        AnimatedVisibility(
            visible = isPlayerOpen && controller.currentSong != null,
            enter = NowPlayingEnter,
            exit = NowPlayingExit
        ) {
            Box(Modifier.graphicsLayer {
                val p = if (backFromPlayer) backProgress.value else 0f
                val scale = 1f - 0.1f * p
                scaleX = scale
                scaleY = scale
                translationY = p * 60.dp.toPx()
                shape = RoundedCornerShape((32 * p).dp)
                clip = p > 0f
            }) {
            NowPlayingScreen(
                controller = controller,
                library = library,
                onClose = { isPlayerOpen = false },
                onOpenQueue = { showQueue = true },
                onOpenSleepTimer = { showSleepTimer = true },
                onPractice = { practicing = true },
                onGoToArtist = { name ->
                    isPlayerOpen = false
                    actions.openCollection(artistOf(name, controller.currentSong?.id))
                },
                onMore = { song -> if (com.example.mussicbrave.Stations.isOne(song.id)) stationOptions = song else if (com.example.mussicbrave.LocalMusic.isOne(song.id)) localOptions = song else songOptions = song to null },
                onShare = { song -> shareSong(song) }
            )
            }
        }
        AnimatedVisibility(showTasting, enter = NowPlayingEnter, exit = NowPlayingExit) {
            TastingScreen(library, covered = addToPlaylistSong != null, { actions.toggleLike(it) }, { addToPlaylistSong = it }, { showTasting = false; controller.playFrom(listOf(it), 0, tr("Descubre deslizando")) }, { toast.show(it) }) { showTasting = false }
        }
        // Los avisos, por encima del reproductor y sin tapar sus botones
        AnimatedVisibility(
            visible = toast.message != null && toast.inSheet == 0 && ((isPlayerOpen && controller.currentSong != null) || showTasting),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 60.dp)
        ) { ToastCard(toast) }
        AssistantOverlay(Modifier.align(Alignment.BottomCenter))
    }
    }

    // ---------- Menús y diálogos ----------

    songOptions?.let { (song, from) ->
        SongOptionsSheet(
            song = song,
            from = from,
            isLiked = library.isLiked(song.id),
            onDismiss = { songOptions = null },
            onToggleLike = { actions.toggleLike(song) },
            onPlayOnPc = if (com.example.mussicbrave.PcLink.linkedName == null) null else ({
                appScope.launch {
                    toast.show(if (com.example.mussicbrave.PcLink.playOnPc(context, listOf(song), 0, song.title)) tr("Sonando en el PC") else tr("No llego al PC: ¿está AgommMusic abierta en el PC?"))
                }
            }),
            onUseAsAlarm = {
                // Alarma NATIVA del móvil: guardamos la canción como sonido y abrimos el Reloj con ella
                toast.show(tr("Preparando «{0}» para tu alarma…", song.title))
                appScope.launch {
                    val uri = com.example.mussicbrave.playback.NativeAlarmMix.buildSingle(context, song)
                    if (uri == null) {
                        toast.show(tr("No se ha podido preparar la canción (¿sin conexión?)"))
                    } else if (!com.example.mussicbrave.playback.NativeAlarm.openClockWithSound(context, uri, song.title)) {
                        toast.show(tr("Guardada en los sonidos de alarma: elígela en el Reloj"))
                    }
                }
            },
            onShareFrom = { shareSong(song, it) },
            onTone = if (com.example.mussicbrave.playback.Ringtone.possible && !com.example.mussicbrave.Podcasts.isEpisode(song.id)) ({ makeTone(song, null) }) else null,
            onAddToPlaylist = { addToPlaylistSong = song },
            // Solo en las canciones de la lista que se está viendo
            onPickSeveral = from?.takeIf { it == backStack.lastOrNull() && !isPlayerOpen && it !is MusicCollection.Artist && it !is MusicCollection.Show }?.let { list ->
                { if (song.id !in library.pick.ids || library.pick.list != list.key) library.pick.toggle(list.key, song.id) }
            },
            onPlayNext = {
                controller.playNext(song)
                toast.show(tr("Se reproducirá a continuación"))
            },
            onGoToArtist = { name ->
                isPlayerOpen = false
                actions.openCollection(artistOf(name, song.id))
            },
            onStartRadio = {
                isPlayerOpen = false
                actions.openCollection(MusicCollection.Radio(song))
            },
            onShare = { shareSong(song) },
            // El momento y la práctica son de la que está sonando
            nowAt = if (song.id == controller.currentSong?.id && !com.example.mussicbrave.Podcasts.isEpisode(song.id)) controller.currentPositionMs else null,
            onKeepMoment = { ms ->
                val m = com.example.mussicbrave.Moments.add(song, ms)
                toast.show(if (m == null) tr("Ese momento ya lo tenías") else tr("Momento guardado. Está en Tu biblioteca"), m?.let { { com.example.mussicbrave.Moments.remove(it); Unit } })
            },
            onPlayMoment = playMoment,
            onWhole = { com.example.mussicbrave.Best.stop(); toast.show(tr("Desde ahora suenan enteras")) },
            onUncut = { val undo = com.example.mussicbrave.Cuts.remove(song.id); toast.show(tr("Vuelve a sonar entera"), undo) },
            onPractice = if (song.id == controller.currentSong?.id && !com.example.mussicbrave.Podcasts.isEpisode(song.id) && !com.example.mussicbrave.Jam.active && !com.example.mussicbrave.playback.Casting.active) ({ practicing = true }) else null,
            onAlbum = if (com.example.mussicbrave.Podcasts.isEpisode(song.id) || com.example.mussicbrave.SoundCloud.isOne(song.id)) null else ({
                appScope.launch {
                    val about = com.example.mussicbrave.recommend.YouTubeMusic.about(song)
                    val songs = about?.let { com.example.mussicbrave.recommend.YouTubeMusic.albumTracks(it.albumId).map { t -> t.song } }.orEmpty()
                    if (about == null || songs.isEmpty()) toast.show(com.example.mussicbrave.YtRest.why() ?: tr("No sé de qué disco es"))
                    else { isPlayerOpen = false; backStack.add(MusicCollection.YtPlaylist(about.albumId, about.album, songs.first().thumbnailUrl, about.year?.toString().orEmpty(), songs.first().artist)) }
                }
            }),
            onVersions = if (com.example.mussicbrave.Podcasts.isEpisode(song.id)) null else ({
                appScope.launch {
                    toast.show(tr("Buscando otras versiones…"))
                    val found = com.example.mussicbrave.recommend.YouTubeMusic.versions(song)
                    if (found.all.isEmpty()) toast.show(if (found.failed) com.example.mussicbrave.YtRest.why() ?: tr("Ahora mismo no se puede buscar. Prueba en un rato") else tr("No he encontrado otras versiones"))
                    else { isPlayerOpen = false; backStack.add(MusicCollection.Curated("vers-${song.id}", com.example.mussicbrave.Versions.base(song), found.line(), found.songs)) }
                }
            }),
            onAbout = if (com.example.mussicbrave.Podcasts.isEpisode(song.id) && !com.example.mussicbrave.Stations.isOne(song.id)) ({ aboutOf = song }) else null,
            onCredits = if (com.example.mussicbrave.Podcasts.isEpisode(song.id) || com.example.mussicbrave.SoundCloud.isOne(song.id)) null else ({ creditsOf = song }),
            onStory = if (com.example.mussicbrave.Podcasts.isEpisode(song.id)) null else ({ songStory = song }),
            onSend = if (com.example.mussicbrave.Friends.list.isEmpty()) null else ({ sendingSong = song }),
            isDownloaded = song.id in downloadedMap,
            onToggleDownload = {
                if (song.id in downloadedMap) actions.removeDownload(listOf(song)) else actions.download(listOf(song))
            },
            onRemoveFromPlaylist = (from as? MusicCollection.UserPlaylist)?.let { pl -> { actions.removeFromPlaylist(pl, song) } },
            onUseCover = (from as? MusicCollection.UserPlaylist)?.let { pl -> library.uids[pl.id] }?.let { uid ->
                {
                    val before = com.example.mussicbrave.Faces.of(uid)
                    com.example.mussicbrave.Faces.set(uid, song.thumbnailUrl)
                    toast.show(tr("Portada cambiada")) { com.example.mussicbrave.Faces.set(uid, before) }
                }
            },
            onAddToQueue = {
                controller.addToQueue(song)
                toast.show(tr("Añadida a la cola"))
            },
            onNotInterested = {
                appScope.launch {
                    library.hideSong(song)
                    toast.show(tr("Vale, no te recomendaremos esta canción"))
                    recommendations.refresh(force = true)
                }
            },
            onRest = {
                appScope.launch {
                    val until = com.example.mussicbrave.Hidden.rest(song)
                    toast.show(com.example.mussicbrave.restLabel(until), { com.example.mussicbrave.Hidden.show(com.example.mussicbrave.Hidden.Entry(false, song.id, "", "", 0)) })
                    recommendations.refresh(force = true)
                }
            },
            onHideArtist = { name ->
                appScope.launch {
                    library.hideArtist(name)
                    toast.show(tr("Vale, no te recomendaremos a {0}", name))
                    recommendations.refresh(force = true)
                }
            }
        )
    }

    addToPlaylistSong?.let { song ->
        // Las que se desmarcan: si se vuelven a marcar, la canción vuelve a su sitio
        val taken = remember(song.id) { HashMap<Long, () -> Unit>() }
        AddToPlaylistSheet(
            song = song,
            playlists = com.example.mussicbrave.Pins.first(library.playlists) { library.uids[it.id] },
            covers = library.covers,
            onDismiss = { addToPlaylistSong = null },
            onSelect = { playlist ->
                val (added, undo) = library.addUndoable(playlist.id, listOf(song))
                toast.show(if (added > 0) tr("Añadida a {0}", playlist.name) else tr("Ya estaba en {0}", playlist.name), undo)
            },
            onNewPlaylist = {
                pendingSongForNewPlaylist = song
                showCreatePlaylist = true
            },
            inside = remember(song.id, library.version) { library.db.playlistsWith(song.id) },
            onMark = { p, on -> if (!on) taken[p.id] = library.removeFromPlaylist(p.id, song.id) else taken.remove(p.id)?.invoke() ?: library.addSongsToPlaylist(p.id, listOf(song)) }
        )
    }

    playlistOptions?.let { playlist ->
        PlaylistOptionsSheet(
            playlist = playlist,
            covers = library.covers[playlist.id].orEmpty(),
            onDismiss = { playlistOptions = null },
            onPlay = {
                val songs = library.songsOf(playlist.id)
                if (songs.isNotEmpty()) controller.playFrom(songs, 0, playlist.name)
            },
            onShuffle = { controller.playShuffled(library.songsOf(playlist.id), playlist.name) },
            onBest = { playBest(library.songsOf(playlist.id), playlist.name) },
            onNumbers = { library.songsOf(playlist.id).let { if (it.isEmpty()) toast.show(tr("La playlist está vacía")) else numbersOf = playlist.name to it } },
            onQuiz = remember(playlist.id) { library.songsOf(playlist.id) }.takeIf(com.example.mussicbrave.Quiz::enough)?.let { songs -> { quizFrom = com.example.mussicbrave.Quiz.From(playlist.name, songs); showQuiz = true } },
            onPlayOnPc = if (com.example.mussicbrave.PcLink.linkedName == null) null else ({
                appScope.launch {
                    val songs = library.songsOf(playlist.id)
                    toast.show(if (com.example.mussicbrave.PcLink.playOnPc(context, songs, 0, playlist.name)) "«" + playlist.name + tr("» suena en el PC") else tr("No llego al PC: ¿está AgommMusic abierta en el PC?"))
                    if (songs.isNotEmpty()) showPcRemote = true
                }
            }),
            onUseAsAlarm = {
                alarmSheet = AlarmSheetRequest(com.example.mussicbrave.playback.MusicAlarm.Alarm(kind = "playlist", playlistId = playlist.id, title = playlist.name))
            },
            onUseInClock = { useInClock(com.example.mussicbrave.playback.NativeAlarmMix.Source("playlist:" + playlist.id, playlist.name)) },
            onPinHome = library.uids[playlist.id]?.takeIf { AppShortcuts.canPin(context) }?.let { uid ->
                { appScope.launch { if (!AppShortcuts.pin(context, uid, playlist.name, com.example.mussicbrave.Faces.of(uid) ?: library.covers[playlist.id]?.firstOrNull())) toast.show(tr("Tu móvil no ha dejado ponerla")) } }
            },
            onRename = { renamingPlaylist = playlist },
            onAbout = library.uids[playlist.id]?.let { uid -> { aboutList = uid } },
            onAddToOther = {
                val songs = library.songsOf(playlist.id)
                if (songs.isEmpty()) toast.show(tr("La playlist está vacía")) else savingSongs = playlist.name to songs
            },
            onAddFromOther = { addingInto = playlist },
            onMove = { folders.moving = playlist },
            pinned = com.example.mussicbrave.Pins.has(library.uids[playlist.id]),
            onPin = { on ->
                library.uids[playlist.id]?.let { com.example.mussicbrave.Pins.set(it, on) }
                toast.show(if (on) tr("«{0}» sale arriba en tu biblioteca", playlist.name) else tr("«{0}» ya no está fijada", playlist.name))
            },
            onPlainCover = library.uids[playlist.id]?.takeIf { com.example.mussicbrave.Faces.of(it) != null }?.let { uid -> { com.example.mussicbrave.Faces.set(uid, null) } },
            onCopy = {
                val songs = library.songsOf(playlist.id); val name = tr("{0} (copia)", playlist.name)
                val id = library.createPlaylist(name); library.addSongsToPlaylist(id, songs)
                toast.offer(tr("Hecha: «{0}»", name), tr("Abrir")) { backStack.add(MusicCollection.UserPlaylist(id, name)) }
            },
            onSaveFile = {
                toFile = library.songsOf(playlist.id)
                if (toFile.isEmpty()) toast.show(tr("Esta playlist está vacía")) else runCatching { saveList.launch(com.example.mussicbrave.ListFile.name(playlist.name)) }.onFailure { toast.show(tr("No se ha podido guardar el archivo")) }
            },
            onFetchNew = com.example.mussicbrave.Origins.of(library.uids[playlist.id])
                ?.takeIf { com.example.mussicbrave.AccountSync.shareInfo(context, playlist.id) == null }?.let { from -> { importState.open(from); runImport() } },
            kept = library.uids[playlist.id] in com.example.mussicbrave.KeepNew.on,
            onKeep = { on -> library.uids[playlist.id]?.let { keepList(it, library.songsOf(playlist.id), on) { t -> toast.show(t) } } },
            onShare = {
                val songs = library.songsOf(playlist.id)
                if (songs.isEmpty()) toast.show(tr("La playlist está vacía"))
                else { sharingPlaylistId = playlist.id; sharingPlaylist = playlist.name to songs }
            },
            onDelete = { deletingPlaylist = playlist }
        )
    }

    FolderFlowUi(folders, library, toast) { backStack.add(MusicCollection.Folder(it.id, it.name)) }

    deletingPlaylist?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deletingPlaylist = null },
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(tr("¿Eliminar «{0}»?", playlist.name), color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(tr("Se elimina en todos tus dispositivos."), color = SpotifyTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    deletingPlaylist = null
                    backStack.removeAll { it is MusicCollection.UserPlaylist && it.id == playlist.id }
                    library.uids[playlist.id]?.let(com.example.mussicbrave.KeepNew::stop)
                    toast.show(tr("Playlist eliminada"), library.deletePlaylist(playlist.id))
                }) { Text(tr("Eliminar"), color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { deletingPlaylist = null }) { Text(tr("Cancelar"), color = Color.White) } }
        )
    }

    if (practicing) PracticeSheet(controller, { text, undo -> toast.show(text, undo) }, if (com.example.mussicbrave.playback.Ringtone.possible) makeTone else null) { practicing = false }
    if (showQuiz) QuizSheet(library.db, quizFrom, { songs, i, src -> controller.playFrom(songs, i, src) }) { showQuiz = false }
    if (showTrash) TrashSheet({ library.importPlaylist(it.name, it.songs); com.example.mussicbrave.Trash.remove(it); toast.show(tr("«{0}» vuelve a estar en tu biblioteca", it.name)) }, { text, undo -> toast.show(text, undo) }) { showTrash = false }
    if (showMoments) MomentsSheet(playMoment, { m -> shareSong(m.song, m.ms) }, { text, undo -> toast.show(text, undo) }) { showMoments = false }
    songStory?.let { SongStorySheet(it, library) { songStory = null } }
    creditsOf?.let { CreditsSheet(it) { creditsOf = null } }
    aboutOf?.let { EpisodeAboutSheet(it) { aboutOf = null } }
    numbersOf?.let { (name, songs) -> ListNumbersSheet(name, songs, library, { list, from -> numbersOf = null; controller.playFrom(list, 0, from) }) { numbersOf = null } }

    localOptions?.let { s ->
        LocalSheet(
            s, onNext = { controller.playNext(s); toast.show(tr("Sonará a continuación")) }, onQueue = { controller.addToQueue(s); toast.show(tr("Añadida a la cola")) },
            onFind = {
                toast.show(tr("Buscando «{0}»…", s.title))
                appScope.launch {
                    val found = runCatching { SpotifyImporter.findSure(s.title, s.artist) ?: com.example.mussicbrave.recommend.YouTubeMusic.searchSongs("${s.title} ${s.artist.takeIf { it != tr("Artista desconocido") }.orEmpty()}").firstOrNull()?.song }.getOrNull()
                    if (found == null) toast.show(tr("No la encontramos en internet")) else songOptions = found to null
                }
            }
        ) { localOptions = null }
    }
    stationOptions?.let { s ->
        com.example.mussicbrave.ui.StationSheet(
            s, com.example.mussicbrave.Stations.isMine(s.id), onToggle = { library.toggleLike(s) },
            onAlarm = { alarmSheet = AlarmSheetRequest(com.example.mussicbrave.playback.MusicAlarm.Alarm(kind = "songs", songs = listOf(s), title = s.title)) },
            onPin = if (AppShortcuts.canPin(context)) ({ appScope.launch { if (!AppShortcuts.pin(context, s)) toast.show(tr("Tu móvil no ha dejado ponerla")) } }) else null,
            onForget = if (com.example.mussicbrave.Stations.recent.any { it.song.id == s.id } && !com.example.mussicbrave.Stations.isMine(s.id)) ({ com.example.mussicbrave.Stations.forget(s.id) }) else null
        ) { stationOptions = null }
    }
    if (showSleepTimer) {
        SleepTimerSheet(state = sleepState, live = com.example.mussicbrave.Stations.isOne(controller.currentSong?.id),
            onChapter = controller.currentSong?.id?.takeIf { com.example.mussicbrave.Chapters.ready(it).isNotEmpty() }?.let { id -> { SleepTimer.setChapter(id, controller.currentPositionMs) } }, onDismiss = { showSleepTimer = false })
    }

    addingInto?.let { target ->
        PickPlaylistSheet(
            title = tr("¿Qué playlist quieres añadir a «{0}»?", target.name),
            playlists = library.playlists.filter { it.id != target.id },
            covers = library.covers,
            onDismiss = { addingInto = null },
            onPick = { src ->
                val (added, undo) = library.addUndoable(target.id, library.songsOf(src.id))
                toast.show(if (added == 0) tr("Ya estaban todas en {0}", target.name) else tr("Añadidas {0} de {1} a {2}", songsLabel(added), src.name, target.name), undo)
            }
        )
    }

    savingSongs?.let { (title, songs) ->
        SaveSongsSheet(
            title = title,
            songs = songs,
            // ella misma, no
            playlists = com.example.mussicbrave.Pins.first(library.playlists.filterNot { it.name == title && it.songsCount == songs.size }) { library.uids[it.id] },
            covers = library.covers,
            onDismiss = { savingSongs = null },
            onCreateNew = { creatingFromSongs = title to songs },
            onAddTo = { playlist ->
                val (added, undo) = library.addUndoable(playlist.id, songs)
                toast.show(
                    if (added == 0) tr("Ya estaban todas en {0}", playlist.name)
                    else tr("Añadidas {0} a {1}", songsLabel(added), playlist.name),
                    undo
                )
            }
        )
    }

    creatingFromSongs?.let { (title, songs) ->
        CreatePlaylistDialog(
            onDismiss = { creatingFromSongs = null },
            onCreate = { name ->
                val id = library.importPlaylist(name, songs)
                creatingFromSongs = null
                toast.show(tr("Playlist \"{0}\" creada con {1}", name, songsLabel(songs.distinctBy { it.id }.size)))
                isPlayerOpen = false
                backStack.add(MusicCollection.UserPlaylist(id, name))
            },
            title = tr("Nueva playlist"),
            initialName = title.take(60),
            confirmLabel = tr("Crear")
        )
    }

    renamingPlaylist?.let { playlist ->
        CreatePlaylistDialog(
            onDismiss = { renamingPlaylist = null },
            onCreate = { name ->
                library.renamePlaylist(playlist.id, name)
                // Actualizamos la pantalla abierta de esa playlist con el nombre nuevo
                val index = backStack.indexOfFirst { it is MusicCollection.UserPlaylist && it.id == playlist.id }
                if (index >= 0) backStack[index] = MusicCollection.UserPlaylist(playlist.id, name)
                renamingPlaylist = null
                toast.show(tr("Playlist renombrada"))
            },
            title = tr("Cambiar nombre"),
            initialName = playlist.name,
            confirmLabel = tr("Guardar")
        )
    }

    sharingPlaylist?.let { (name, songs) ->
        SharePlaylistSheet(
            name = name,
            songs = songs,
            playlistId = sharingPlaylistId,
            // Lo que copias tú no debe saltar luego como "Playlist copiada"
            onCopied = { lastClipboardPlaylist = it },
            onDismiss = { sharingPlaylist = null }
        )
    }

    alarmSheet?.let { request ->
        AlarmSheet(library = library, request = request, onDismiss = { alarmSheet = null; library.refresh() }, onUseInClock = useInClock)
    }

    if (showFriends) FriendsScreen(
        friendLink, friendOpen, controller.currentSong,
        onPlay = { song, source -> controller.playFrom(listOf(song), 0, source) },
        onGift = { g ->
            when (g.kind) {
                com.example.mussicbrave.Friends.Kind.SONG, com.example.mussicbrave.Friends.Kind.LIKE -> g.song?.let { controller.playFrom(listOf(it), 0, tr("De {0}", g.shown)) }
                com.example.mussicbrave.Friends.Kind.LIST -> { showFriends = false; openSharedPlaylist(com.example.mussicbrave.SharedPlaylist.Parsed(g.title, emptyList(), g.code, g.key.ifEmpty { null })) }
                com.example.mussicbrave.Friends.Kind.JAM -> { jamCode = g.code; showFriends = false; showJam = true }
                com.example.mussicbrave.Friends.Kind.BLEND -> { blendCode = g.code; showFriends = false; showBlend = true }
            }
            // Las invitaciones sirven una vez; lo demás se queda hasta que lo quites
            if (g.kind == com.example.mussicbrave.Friends.Kind.JAM || g.kind == com.example.mussicbrave.Friends.Kind.BLEND) appScope.launch(Dispatchers.IO) { com.example.mussicbrave.Friends.done(g) }
        },
        onJam = { inviting = it; showFriends = false; showJam = true },
        onBlend = { inviting = it; showFriends = false; showBlend = true },
        onDismiss = { showFriends = false; friendLink = null; friendOpen = null }
    )
    sendingSong?.let { s -> SendSongSheet(s) { sendingSong = null } }

    if (showJam) JamScreen(jamCode, controller.currentSong, inviting) { showJam = false; jamCode = null; inviting = null }

    if (showBlend) {
        BlendSheet(
            initialCode = blendCode,
            now = controller.currentSong,
            invite = inviting,
            onPlay = { songs, index, source -> controller.playFrom(songs, index, source) },
            onSave = { title, songs -> savingSongs = title to songs },
            onDismiss = { showBlend = false; blendCode = null; inviting = null }
        )
    }

    if (showStats) {
        StatsSheet(
            db = library.db,
            onPlay = { songs, index, source -> controller.playFrom(songs, index, source) },
            onSave = { name, songs ->
                val id = library.importPlaylist(name, songs)
                toast.show(tr("Playlist \"{0}\" creada", name))
                isPlayerOpen = false; backStack.add(MusicCollection.UserPlaylist(id, name))
            },
            onArtist = { name, song -> isPlayerOpen = false; actions.openCollection(artistOf(name, song.id)) },
            start = statsFrom,
            onDismiss = { showStats = false; statsFrom = 1 }
        )
    }

    if (showCleaner) CleanLibrarySheet(library, onDone = { toast.show(it) }) { showCleaner = false }
    if (showSettings) {
        val cacheBytes by produceState(0L) {
            value = withContext(Dispatchers.IO) { AudioCache.usedBytes(context) }
        }
        val downloadBytes by produceState(0L) {
            value = withContext(Dispatchers.IO) { AudioCache.downloadedBytes(context) + com.example.mussicbrave.playback.DownloadFiles.info(context).values.sumOf { it.bytes } }
        }
        SettingsSheet(
            controller = controller,
            cacheBytes = cacheBytes,
            downloadBytes = downloadBytes,
            onClearDownloads = {
                OfflineDownloads.remove(downloadedMap.values.filter { it.id !in mixDownloads })
                toast.show(tr("Descargas borradas"))
            },
            onClearCache = {
                appScope.launch {
                    withContext(Dispatchers.IO) { AudioCache.clear(context) }
                    toast.show(tr("Caché borrada"))
                }
            },
            onClearHistory = {
                library.clearHistory()
                toast.show(tr("Historial borrado"))
            },
            librarySize = library.playlists.size to library.likedIds.size,
            onCleanLibrary = { showCleaner = true },
            onClearLibrary = {
                toast.show(tr("Borrando la biblioteca…"))
                appScope.launch {
                    val problem = com.example.mussicbrave.AccountSync.clearLibrary(context)
                    if (problem == null) {
                        library.refresh()
                        followed.reload()
                        backStack.clear()
                    }
                    toast.show(problem ?: tr("Biblioteca borrada"))
                }
            },
            onOpenEqualizer = { showEqualizer = true },
            onOpenStats = { showStats = true },
            onOpenAlarm = { alarmSheet = AlarmSheetRequest() },
            onExportBackup = {
                appScope.launch {
                    withContext(Dispatchers.IO) { com.example.mussicbrave.Backup.autoBackupIfDue(context, force = true) }
                    toast.show(tr("Copia guardada en Descargas/AgommMusic"))
                }
            },
            onRestoreBackup = { startRestore() },
            onLinkPc = startPcLink,
            onSpotifyAccount = { showSpotifyAccount = true },
            onYtAccount = { showYtAccount = true },
            onSpotifyHistory = { showHistoryTrip = true },
            onLocal = openLocal,
            onImportLink = { importState.open("") },
            onPcRemote = { showPcRemote = true },
            onSyncPc = {
                appScope.launch {
                    toast.show(if (com.example.mussicbrave.PcLink.sync(context, library)) tr("Sincronizado con el PC") else tr("No llego al PC: ¿está AgommMusic abierta en el PC?"))
                }
            },
            onDismiss = { showSettings = false }
        )
    }

    if (com.example.mussicbrave.CloudAccount.showSheet) {
        CloudSheet(
            onDismiss = { com.example.mussicbrave.CloudAccount.showSheet = false },
            onRestored = { s ->
                toast.show(tr("Biblioteca restaurada de la nube: {0} playlists y {1} me gusta", s.playlists, s.liked))
                PlaybackEvents.notifyCarLibraryChanged()
                appScope.launch {
                    // Recargamos la pantalla para que todo salga de la copia
                    kotlinx.coroutines.delay(600)
                    com.example.mussicbrave.CloudAccount.showSheet = false
                    (context as? android.app.Activity)?.recreate()
                }
            }
        )
    }

    if (showDevices) DevicesSheet({ com.example.mussicbrave.ui.player.handOffToPc(context, controller, appScope) }) { showDevices = false }
    if (showEqualizer) {
        EqualizerSheet(
            onDismiss = { showEqualizer = false },
            onOpenSystemEqualizer = {
                controller.requestAudioSession { sessionId ->
                    val intent = Intent(android.media.audiofx.AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                        .putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)
                    runCatching { (context as? android.app.Activity)?.startActivityForResult(intent, 0) ?: context.startActivity(intent) }
                        .onFailure { toast.show(tr("Tu móvil no tiene ecualizador del sistema")) }
                }
            },
        )
    }

    if (showCreateMenu) {
        CreateMenuSheet(
            onDismiss = { showCreateMenu = false },
            onCreatePlaylist = { showCreatePlaylist = true },
            onCreateFolder = { folders.create() },
            onImport = { importState.open() },
            onCreateSmart = { smartEdit = com.example.mussicbrave.Smart.new() }
        )
    }
    smartEdit?.let { r ->
        SmartSheet(r, library, { smartEdit = null }, { text, undo -> toast.show(text, undo) }) { saved -> if (backStack.lastOrNull()?.key != "smart-" + saved.id) { isPlayerOpen = false; backStack.add(MusicCollection.Smart(saved.id, saved.name)) } }
    }

    if (importState.visible) {
        ImportPlaylistDialog(
            state = importState,
            onDismiss = { importState.visible = false },
            onImport = runImport,
            onSpotifyAccount = {
                importState.visible = false
                showSpotifyAccount = true
            },
            onYtAccount = {
                importState.visible = false
                showYtAccount = true
            }
        )
    }

    if (showHistoryTrip) HistorySheet(library.db) { showHistoryTrip = false }

    if (showSpotifyAccount || showYtAccount) {
        SpotifyAccountSheet(
            yt = showYtAccount,
            offered = offerSpotify,
            importedNames = library.playlists.map { it.name }.toSet(),
            onDismiss = { showSpotifyAccount = false; showYtAccount = false; offerSpotify = false },
            onImported = { title, songs ->
                // Volver a importar la misma añade lo nuevo, sin otra copia (las compartidas con amigos no se tocan)
                val same = if (showYtAccount) library.playlists.firstOrNull { it.name == title && com.example.mussicbrave.AccountSync.shareInfo(context, it.id) == null } else library.alreadyImported(context, title, songs)
                if (same != null) library.addSongsToPlaylist(same.id, songs)
                else { library.importPlaylist(title, songs); songs.distinctBy { it.id }.size }
            },
            onLiked = { songs -> library.likeAll(songs) },
            onFinished = { lists, songs, failed ->
                showSpotifyAccount = false; showYtAccount = false
                toast.show(
                    if (lists == 0) tr("No se ha podido importar nada")
                    else tr("Importadas {0} listas ({1})", lists, songsLabel(songs)) + if (failed > 0) tr(" · {0} han fallado", failed) else ""
                )
                if (lists > 0) {
                    isPlayerOpen = false
                    backStack.clear()
                    tab = Tab.Library
                }
            }
        )
    }

    if (showQueue) {
        QueueSheet(controller = controller, onSave = { savingSongs = it }, onDismiss = { showQueue = false })
    }

    if (showCreatePlaylist) {
        CreatePlaylistDialog(
            onDismiss = {
                showCreatePlaylist = false
                pendingSongForNewPlaylist = null
            },
            onCreate = { name ->
                val id = library.createPlaylist(name)
                pendingSongForNewPlaylist?.let { library.addToPlaylist(id, it) }
                showCreatePlaylist = false
                pendingSongForNewPlaylist = null
                toast.show(tr("Playlist \"{0}\" creada", name))
                backStack.add(MusicCollection.UserPlaylist(id, name))
            }
        )
    }
}

@Composable
private fun BottomNavBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    Row(
        modifier.height(BottomBarHeight),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        Tab.entries.forEach { tab -> NavTab(tab, tab == selected, Modifier.weight(1f).fillMaxHeight()) { onSelect(tab) } }
    }
}

@Composable
private fun NavTab(tab: Tab, isSelected: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val color by animateColorAsState(if (isSelected) Color.White else SpotifyTextSecondary, label = "navColor")
    // El icono de la pestaña elegida da un pequeño salto
    val iconScale = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(isSelected) {
        if (isSelected) {
            iconScale.animateTo(0.8f, tween(90))
            iconScale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 600f))
        }
    }
    Column(
        modifier.bounceClick(0.85f, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            if (isSelected) tab.selectedIcon else tab.icon,
            contentDescription = tab.label,
            tint = color,
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    scaleX = iconScale.value
                    scaleY = iconScale.value
                }
        )
        Spacer(Modifier.height(3.dp))
        // Con la letra del móvil muy grande crece solo hasta donde caben las tres
        Text(tab.label, color = color, fontSize = (12f * (1.3f / androidx.compose.ui.platform.LocalDensity.current.fontScale).coerceAtMost(1f)).sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        // Punto del color de la app bajo la pestaña elegida, como los iconos activos del PC
        val dot by animateFloatAsState(if (isSelected) 1f else 0f, tween(220), label = "navDot")
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .size(4.dp)
                .graphicsLayer { scaleX = dot; scaleY = dot; alpha = dot }
                .clip(RoundedCornerShape(50))
                .background(SpotifyGreen)
        )
    }
}

/** El perfil al que lleva el nombre del artista; el de un episodio, a su pódcast. */
private fun artistOf(name: String, song: String?): MusicCollection = com.example.mussicbrave.Podcasts.showOf(song)?.let { p ->
    if (p.isChannel) MusicCollection.Artist(p.name, p.id) else MusicCollection.Show(p)
} ?: MusicCollection.Artist(name)
