package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.mussicbrave.Lang
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.AutoLibrary
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.playback.toSong
import com.example.mussicbrave.playback.VideoFinder
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.CoverBackdrop
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.LikeButton
import com.example.mussicbrave.ui.components.PlayCircleButton
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.player.LyricsPane
import com.example.mussicbrave.ui.player.PlaybackSeekBar
import com.example.mussicbrave.ui.player.VideoSurface
import com.example.mussicbrave.ui.player.rememberLyrics
import com.example.mussicbrave.ui.player.rememberTicker
import com.example.mussicbrave.ui.theme.Accent
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTheme
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * AgommMusic a lo grande: portada a la izquierda, letra a la derecha y, arriba, el videoclip, la cola y
 * tu música. Se usa en dos sitios: desde Ajustes, en un móvil o tablet para los de atrás, y como la app
 * la pantalla de Android Auto (que solo la deja abierta con el coche parado). Por eso todo lo
 * pide al servicio de AgommMusic, que puede estar en otra app.
 */
class CarActivity : ComponentActivity() {
    companion object {
        /** Abre esta pantalla en este mismo aparato, tumbada y sin que se apague. */
        fun open(context: Context) = context.startActivity(android.content.Intent(context, CarActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        // En el propio aparato: tumbada, sin barras y sin apagarse. En el coche manda Android Auto
        if (windowManager.defaultDisplay.displayId == android.view.Display.DEFAULT_DISPLAY) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run {
                systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        // Dentro de otra app nuestra la pinta la AgommMusic instalada, para no tener que actualizarla
        if (packageName == HOME || !CarStage.borrow(this)) setContent { CarRoot(::finish) }
    }
}

private const val HOME = "com.example.mussicbrave"

/** Todo lo de dentro: se conecta a la música de AgommMusic y la enseña. */
@Composable
internal fun CarRoot(onExit: () -> Unit) {
    val context = LocalContext.current
    var media by remember { mutableStateOf<MediaBrowser?>(null) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val f = runCatching { MediaBrowser.Builder(context, SessionToken(context, ComponentName(HOME, PlaybackService::class.java.name))).buildAsync() }.getOrNull()
        failed = f == null
        f?.addListener({ media = runCatching { f.get() }.getOrNull(); failed = media == null }, ContextCompat.getMainExecutor(context))
        onDispose { f?.let { MediaController.releaseFuture(it) } }
    }
    // Desde otra app no se ven ni el color ni el idioma elegidos: los dice AgommMusic
    if (context.packageName != HOME) LaunchedEffect(media) {
        media?.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_LOOK, Bundle.EMPTY), Bundle.EMPTY)?.result()?.extras?.run {
            getString(PlaybackService.KEY_ACCENT)?.let { Accent.choose(context, it) }
            getString(PlaybackService.KEY_LANG)?.let(Lang::choose)
        }
    }
    SpotifyTheme {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val m = media
            if (m != null) CarScreen(m, onExit)
            else if (failed) Notice(tr("Instala AgommMusic en el móvil y ábrela una vez"))
        }
    }
}

private const val LYRICS = 0
private const val QUEUE = 1
private const val MUSIC = 2
private const val VIDEO = 3

private val Soft = Color.White.copy(alpha = 0.68f)

@Composable
private fun CarScreen(media: MediaBrowser, onExit: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(media) {
        PlayerController(
            media, PlaybackStore(context), onLibraryChanged = {}, onError = {}, scope = scope,
            settings = context.getSharedPreferences(PlaybackService.SETTINGS_PREFS, Context.MODE_PRIVATE)
        )
    }
    DisposableEffect(controller) { onDispose { controller.release() } }

    if (context.packageName != HOME) DisposableEffect(media) {
        LyricsRepository.remote = { s, seconds, fitted ->
            withContext(Dispatchers.Main) {
                media.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_LYRICS, Bundle.EMPTY), Bundle().apply {
                    putString(PlaybackService.KEY_SONG, s.id); putFloat(PlaybackService.KEY_SECONDS, seconds); putBoolean(PlaybackService.KEY_ENABLED, fitted)
                }).result()?.extras?.getString(PlaybackService.KEY_LYRICS)?.let { LyricsRepository.fromJson(it) }
            }
        }
        onDispose { LyricsRepository.remote = null }
    }

    val song = controller.currentSong
    var tab by rememberSaveable { mutableIntStateOf(if (song == null) MUSIC else LYRICS) }

    // El videoclip, preparado antes de pedirlo; al salir de él, cada canción vuelve a su propio audio
    LaunchedEffect(song?.id) { VideoFinder.init(context.applicationContext); song?.let { VideoFinder.prepare(it.id) } }
    val show = { to: Int -> if (tab == VIDEO && to != VIDEO) controller.useSongs(current = true); tab = to }

    var liked by remember { mutableStateOf(false) }
    val readLiked: suspend () -> Unit = {
        val id = controller.currentSong?.id
        liked = id != null && media.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_IS_LIKED, Bundle.EMPTY), Bundle().apply { putString(PlaybackService.KEY_SONG, id) })
            .result()?.extras?.getBoolean(PlaybackService.KEY_ENABLED) == true
    }
    LaunchedEffect(song?.id) { readLiked() }
    val like: () -> Unit = {
        liked = !liked
        scope.launch { media.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_TOGGLE_LIKE, Bundle.EMPTY), Bundle.EMPTY).result(); readLiked() }
    }

    if (song != null) CoverBackdrop(song.thumbnailUrl, rememberTicker(controller.isPlaying, 10), Modifier.fillMaxSize())
    // Si cambia la densidad de la pantalla, se mide todo otra vez
    key(LocalDensity.current.density) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val high = maxHeight
            val wide = maxWidth
            val menu: @Composable (Boolean) -> Unit = { tight ->
                Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tab(Ico.Lyrics, tr("Letra"), tab == LYRICS, tight) { show(LYRICS) }
                    Tab(Ico.OndemandVideo, tr("Vídeo"), tab == VIDEO, tight) { show(VIDEO) }
                    Tab(Ico.QueueMusic, tr("Cola"), tab == QUEUE, tight) { show(QUEUE) }
                    Tab(Ico.LibraryMusic, tr("Tu música"), tab == MUSIC, tight) { show(MUSIC) }
                    Spacer(Modifier.weight(1f))
                    Touch(Ico.Close, tr("Cerrar"), 28.dp, onClick = onExit)
                }
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                val panel: @Composable (Modifier) -> Unit = { m ->
                    Box(m) {
                        when {
                            tab == MUSIC -> Library(media) { tab = LYRICS }
                            song == null -> Notice(tr("Elige algo en «Tu música»"))
                            tab == QUEUE -> Queue(controller, media)
                            tab == VIDEO -> Box(Modifier.fillMaxSize().padding(bottom = 16.dp), Alignment.Center) {
                                VideoSurface(song, controller, Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(20.dp)))
                            }
                            else -> {
                                val lyrics by rememberLyrics(song, controller)
                                LyricsPane(controller, song, lyrics, (high.value * 0.075f).coerceIn(26f, 46f), 24.dp, { 0.8f }, { 1f }, share = false)
                            }
                        }
                    }
                }
                menu(wide < 640.dp)
                when {
                    song == null -> panel(Modifier.weight(1f).fillMaxWidth())
                    // Pantallas a lo ancho: la canción a la izquierda y el panel a la derecha
                    wide > high -> Row(Modifier.weight(1f).fillMaxWidth()) {
                        val left = (wide * 0.38f).coerceIn(250.dp, 520.dp)
                        Column(Modifier.width(left).fillMaxSize(), Arrangement.Center) {
                            val side = minOf(left, high - 68.dp - 206.dp).coerceAtLeast(84.dp)
                            Artwork(hiResThumbnail(song.thumbnailUrl), Modifier.size(side), RoundedCornerShape(20.dp), song.thumbnailUrl)
                            Controls(controller, song, liked, like)
                        }
                        Spacer(Modifier.width(16.dp))
                        panel(Modifier.weight(1f).fillMaxSize())
                    }
                    // Pantallas verticales: la canción arriba y el panel debajo
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Artwork(hiResThumbnail(song.thumbnailUrl), Modifier.size(wide * 0.32f), RoundedCornerShape(20.dp), song.thumbnailUrl)
                            Column(Modifier.weight(1f).padding(start = 20.dp)) { Controls(controller, song, liked, like) }
                        }
                        panel(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(c: PlayerController, song: Song, liked: Boolean, like: () -> Unit) {
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = Soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LikeButton(liked, like, size = 30.dp, inactiveTint = Color.White)
    }
    PlaybackSeekBar(c, rememberDominantColor(song.thumbnailUrl, Color.White))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Touch(Ico.Shuffle, tr("Aleatorio"), 27.dp, if (c.shuffle) SpotifyGreen else Color.White) { c.shuffle = !c.shuffle }
        Touch(Ico.SkipPrevious, tr("Anterior"), 34.dp) { c.previous() }
        PlayCircleButton(c.isPlaying, { c.togglePlayPause() }, size = 64.dp, containerColor = Color.White, contentColor = Color.Black)
        Touch(Ico.SkipNext, tr("Siguiente"), 34.dp) { c.next() }
        Touch(if (c.repeat == Player.REPEAT_MODE_ONE) Ico.RepeatOne else Ico.Repeat, tr("Repetir"), 27.dp, if (c.repeat != Player.REPEAT_MODE_OFF) SpotifyGreen else Color.White) { c.cycleRepeat() }
    }
}

/** La cola en el orden en que va a sonar: se arrastra por las rayas, se quita con la cruz y tocarla la pone. */
@Composable
private fun Queue(c: PlayerController, player: MediaController) {
    fun load() = HashMap<String, Int>().let { seen ->
        player.upcoming().map { s -> val n = seen.merge(s.id, 1, Int::plus); "${s.id}#$n" to s }
    }
    var songs by remember { mutableStateOf(load()) }
    val list = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        val a = songs.indexOfFirst { it.first == from.key }
        val b = songs.indexOfFirst { it.first == to.key }
        if (a >= 0 && b >= 0 && player.upcoming().size == songs.size) {
            player.queue(PlaybackService.COMMAND_QUEUE_MOVE, a, b)
            songs = songs.toMutableList().apply { add(b, removeAt(a)) }
        }
    }
    // Mientras se arrastra no se toca; al soltar, o si cambia por fuera, vuelve a leerse
    LaunchedEffect(c.queue, c.currentIndex, c.shuffle, reorder.isAnyItemDragging) {
        if (reorder.isAnyItemDragging) return@LaunchedEffect
        delay(300) // que AgommMusic haya terminado de moverla
        songs = load()
    }

    if (songs.isEmpty()) {
        Notice(if (c.autoplay) tr("Cuando acabe, seguirán canciones parecidas") else tr("No hay más canciones en la cola"))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 20.dp)) {
        itemsIndexed(songs, key = { _, e -> e.first }) { i, (key, song) ->
            ReorderableItem(reorder, key) { dragging ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(if (dragging) Color(0xFF3A3A3A) else Color.Transparent)
                        .clickable { player.queue(PlaybackService.COMMAND_QUEUE_JUMP, i) }.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Artwork(song.thumbnailUrl, Modifier.size(56.dp), RoundedCornerShape(10.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(song.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = Soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Touch(Ico.Close, tr("Quitar de la cola"), 22.dp, Soft) { player.queue(PlaybackService.COMMAND_QUEUE_REMOVE, i); songs = songs.filter { it.first != key } }
                    Box(Modifier.size(60.dp).draggableHandle(), Alignment.Center) {
                        Icon(Ico.DragHandle, tr("Mover"), tint = if (dragging) SpotifyGreen else Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

/** Me gusta, recientes, tus mixes y tus playlists: tocar una la pone. */
@Composable
private fun Library(browser: MediaBrowser, onPlay: () -> Unit) {
    val scope = rememberCoroutineScope()
    val folders by produceState<List<MediaItem>?>(null) {
        val own = browser.children(AutoLibrary.ROOT).filter { it.mediaId == AutoLibrary.LIKED || it.mediaId == AutoLibrary.RECENT }
        val yours = browser.children(AutoLibrary.PLAYLISTS)
        value = (own + browser.children(AutoLibrary.FOR_YOU) + yours + yours.filter { it.mediaId.startsWith(AutoLibrary.FOLDER_PREFIX) }.flatMap { browser.children(it.mediaId) })
            .filter { (it.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_PLAYLIST || it.mediaId == AutoLibrary.RECENT) && it.mediaId != AutoLibrary.QUEUE }.distinctBy { it.mediaId }
    }
    var empty by remember { mutableStateOf<String?>(null) }
    LazyVerticalGrid(
        GridCells.Adaptive(132.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(folders.orEmpty(), key = { it.mediaId }) { f ->
            val title = f.mediaMetadata.title?.toString().orEmpty()
            Column(Modifier.bounceClick {
                scope.launch {
                    // AgommMusic pone la carpeta entera, empezando por la primera
                    val first = browser.children(f.mediaId).firstOrNull { it.mediaMetadata.isPlayable == true && !it.mediaId.endsWith(AutoLibrary.MIXED) }
                    if (first == null) empty = f.mediaId
                    else { browser.setMediaItem(first); browser.prepare(); browser.play(); onPlay() }
                }
            }) {
                val shape = RoundedCornerShape(14.dp)
                val cover = Modifier.fillMaxWidth().aspectRatio(1f)
                if (f.mediaId == AutoLibrary.LIKED) com.example.mussicbrave.ui.components.LikedCover(cover, shape, 44.dp)
                else coil.compose.AsyncImage(f.mediaMetadata.artworkUri?.takeIf { it.scheme == "content" }, null, cover.clip(shape).background(Color.White.copy(alpha = 0.08f)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                if (empty == f.mediaId) Text(tr("Está vacía"), color = Soft, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun Tab(icon: ImageVector, label: String, on: Boolean, tight: Boolean, onClick: () -> Unit) {
    val ink = if (on) Color.Black else Color.White
    Row(
        Modifier.height(50.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = ink, modifier = Modifier.size(22.dp))
        if (on || !tight) Text(label, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Un botón cómodo de acertar con el dedo en la pantalla del coche. */
@Composable
private fun Touch(icon: ImageVector, description: String, size: Dp, tint: Color = Color.White, onClick: () -> Unit) =
    Box(Modifier.size(54.dp).bounceClick(0.84f, onClick), Alignment.Center) { Icon(icon, description, tint = tint, modifier = Modifier.size(size)) }

@Composable
private fun Notice(text: String) = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
    Text(text, color = Soft, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
}

/** Espera la respuesta de AgommMusic; null si falla. */
internal suspend fun <T> ListenableFuture<T>.result(): T? = suspendCancellableCoroutine { c ->
    addListener({ c.resume(runCatching { get() }.getOrNull()) }, { it.run() })
}

private suspend fun MediaBrowser.children(id: String): List<MediaItem> = getChildren(id, 0, 200, null).result()?.value.orEmpty()

/** Lo que viene después, en el orden en que va a sonar (también en aleatorio). */
private fun MediaController.upcoming(): List<Song> {
    val t = currentTimeline
    if (t.isEmpty || currentMediaItemIndex !in 0 until t.windowCount) return emptyList()
    return generateSequence(t.getNextWindowIndex(currentMediaItemIndex, Player.REPEAT_MODE_OFF, shuffleModeEnabled)) { t.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffleModeEnabled) }
        .takeWhile { it != C.INDEX_UNSET }.map { getMediaItemAt(it).toSong() }.toList()
}

private fun MediaController.queue(command: String, from: Int, to: Int = -1) {
    sendCustomCommand(SessionCommand(command, Bundle.EMPTY), Bundle().apply { putInt(PlaybackService.KEY_FROM, from); putInt(PlaybackService.KEY_TO, to) })
}
