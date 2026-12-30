package com.example.mussicbrave.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.mussicbrave.Heard
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.PlayEvent
import com.example.mussicbrave.Song
import com.example.mussicbrave.YearTale
import com.example.mussicbrave.playback.AudioCache
import com.example.mussicbrave.playback.Casting
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.playback.StreamResolver
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.CoverBackdrop
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.player.CoverMode
import com.example.mussicbrave.ui.player.MovingCover
import com.example.mussicbrave.ui.theme.AppFont
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val es: Locale get() = com.example.mussicbrave.Lang.locale
internal val momentNames: List<String> get() = listOf(tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno"))
private val Soft = Color.White.copy(alpha = 0.7f)

internal fun nice(v: Int) = "%,d".format(es, v)
internal fun nice(v: Long) = "%,d".format(es, v)

/** Los colores de una portada, quietos, y perdiéndose hacia el negro. */
@Composable
internal fun YearGlow(url: String?) {
    val still = remember { mutableStateOf(24_000L) }
    CoverBackdrop(url, still, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.28f), 0.6f to Color.Black.copy(alpha = 0.52f), 1f to Color.Black.copy(alpha = 0.85f))))
}

/** «Tu <año>» a pantalla completa: toca a la derecha o a la izquierda para pasar, mantén para pausar. [all]: todas las escuchas, también las de otros años. */
@Composable
fun YearStory(r: TasteEngine.YearRecap, all: List<PlayEvent>, first: Int = 0, onPlay: (List<Song>, Int, String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Con la letra del sistema muy grande, los titulares se saldrían
        val d = LocalDensity.current
        val lengths = remember(r) { all.filter { it.durationMs > 0 }.associate { it.song.id to it.durationMs } }
        val tale by produceState<YearTale?>(null, r) { value = if (r.isEmpty) null else withContext(Dispatchers.Default) { taleOf(r, all) } }
        CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.1f))) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (r.isEmpty) Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 28.dp)) {
                    YearBig(tr("Tu {0}", r.year), 64)
                    YearSub(tr("Todavía no hay escuchas este año. Pon música y vuelve en un rato."), Modifier.padding(top = 12.dp), wide = false)
                } else tale?.let { Story(r, it, lengths, first, onPlay, onDismiss) }
                RoundButton(Ico.Close, tr("Cerrar"), Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 26.dp, end = 16.dp), onDismiss)
            }
        }
    }
}

private fun taleOf(r: TasteEngine.YearRecap, all: List<PlayEvent>) = YearTale(
    r.year, r.stats.minutes.toLong(), r.stats.plays, r.stats.distinctSongs, r.stats.distinctArtists,
    r.stats.topArtists.map { YearTale.Star(it.name, it.minutes.toLong(), it.song) }, r.stats.topSongs.map { it.song to it.plays },
    r.months.map { it.toLong() }, r.hours.map { it.toLong() }, r.moment, TasteEngine.dayParts[r.moment], r.bestDay, r.bestDayMinutes.toLong(), r.days, r.playlist, all.map { Heard(it.song, it.timestamp, it.listenedMs) }
)

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, what: String, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).bounceClick(0.9f) { onClick() }, contentAlignment = Alignment.Center) { Icon(icon, what, tint = Color.White, modifier = Modifier.size(20.dp)) }

@Composable
private fun Story(r: TasteEngine.YearRecap, tale: YearTale, lengths: Map<String, Long>, first: Int, onPlay: (List<Song>, Int, String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val w = remember(tale) { YearWalk(tale, first) }
    val covers by produceState(emptyList<ImageBitmap>(), r) { value = ShareCard.small(context, r.covers) }
    val sound = rememberYearSound(lengths) { w.paused = it }
    val moves = remember { context.getSharedPreferences(PlaybackService.SETTINGS_PREFS, android.content.Context.MODE_PRIVATE).let { CoverMode.of(it.getString("cover_mode", null), it.getBoolean("living_cover", true)) != CoverMode.OFF } }
    val kit = remember(covers) { YearKit(false, AppFont, SpotifyGreen, es,
        cover = { url, m, shape -> Artwork(hiResThumbnail(url), m, shape, fallbackUrl = url) },
        moving = { url -> if (moves) MovingCover(url) },
        glow = { YearGlow(it) },
        click = { m, go -> m.bounceClick(0.96f, go) },
        end = { width, again -> Summary(r, covers, width, onPlay = { sound?.keepQuiet?.invoke(); onPlay(r.playlist, 0, tr("Tus canciones de {0}", r.year)); onDismiss() }, again = again) }) }
    Box(
        Modifier.fillMaxSize().pointerInput(w) {
            detectTapGestures(
                onPress = { w.paused = true; tryAwaitRelease(); w.paused = false },
                onTap = { o -> if (o.x < size.width / 3f) w.back() else if (w.now != YearPage.END) w.next() }
            )
        }
    ) {
        YearStage(w, covers, sound?.sound, kit)
        sound?.sound?.let { s -> RoundButton(if (s.muted) Ico.VolumeOff else Ico.VolumeUp, if (s.muted) tr("Activar la música") else tr("Quitar la música"), Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 26.dp, end = 66.dp)) { s.mute(!s.muted) } }
    }
}

/** [keepQuiet]: lo que sonaba antes ya no tiene que volver. */
internal class StorySound(val sound: YearSound, val keepQuiet: () -> Unit)

/** La música de la historia. Lo que estuviera sonando se para al empezar y sigue al salir. En un Jam o en otro altavoz no suena: se oiría en otro sitio. */
@Suppress("DEPRECATION") // la petición nueva es de Android 8 en adelante
@Composable
internal fun rememberYearSound(lengths: Map<String, Long>, pause: (Boolean) -> Unit): StorySound? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (!remember { !com.example.mussicbrave.Jam.active && !Casting.active }) return null
    val audio = remember { context.getSystemService(android.media.AudioManager::class.java) }
    val held = remember { booleanArrayOf(false, false) } // se ha empezado, y sonaba algo que hay que devolver
    // Una llamada, otra app, o el play de la notificación: se queda en pausa
    val focus = remember { android.media.AudioManager.OnAudioFocusChangeListener { if (it < 0) { pause(true); if (it == android.media.AudioManager.AUDIOFOCUS_LOSS) held[1] = false } } }
    val sound = remember {
        YearSound(scope, false, lengths, { s, start -> exoDeck(context.applicationContext, s, start(lengths[s.id] ?: 0L)) }, { s, ms -> (if (ms > 0) LyricsRepository.lyricsFor(s, ms / 1000f)?.synced.orEmpty() else LyricsRepository.timed(s)).map { it.timeMs to it.text } }) {
            if (!held[0]) {
                held[0] = true
                PlaybackService.live?.let { if (it.playWhenReady && it.mediaItemCount > 0) { held[1] = true; it.pause() } }
                audio.requestAudioFocus(focus, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN)
            }
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(Unit) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) pause(true) else if (e == androidx.lifecycle.Lifecycle.Event.ON_START) pause(false) }
        lifecycle.addObserver(watch)
        onDispose {
            lifecycle.removeObserver(watch)
            sound.close(outside) { audio.abandonAudioFocus(focus); if (held[1]) PlaybackService.live?.play() }
        }
    }
    return remember { StorySound(sound) { held[1] = false } }
}

private val outside = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private suspend fun exoDeck(context: android.content.Context, s: Song, at: Long): YearDeck? {
    StreamResolver.know(s)
    val p = ExoPlayer.Builder(context)
        .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context).setDataSourceFactory(AudioCache.playbackFactory(context)))
        .setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 20_000, 500, 1_000).build())
        .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA).setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        .setHandleAudioBecomingNoisy(true).build()
    suspend fun ready() { while (p.playbackState != Player.STATE_READY) { p.playerError?.let { throw it }; delay(40) } }
    p.volume = 0f
    try {
        p.setMediaItem(androidx.media3.common.MediaItem.Builder().setMediaId(s.id).setUri("${PlaybackService.YT_SCHEME}:${s.id}").build(), at)
        p.prepare(); ready()
    } catch (e: Exception) { p.release(); throw e }
    return object : YearDeck {
        override val durationMs get() = p.duration.coerceAtLeast(0)
        override val positionMs get() = p.currentPosition
        override fun play() { p.play() }
        override fun pause() { p.pause() }
        override fun level(v: Float) { p.volume = v }
        override fun close() { p.release() }
    }
}

@Composable
internal fun Facts(r: TasteEngine.YearRecap, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
    listOf(r.stats.plays to tr("escuchas"), r.stats.distinctSongs to tr("canciones"), r.stats.distinctArtists to tr("artistas")).forEach { (v, t) ->
        Column { Text(nice(v), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black); Text(t, color = Soft, fontSize = 13.sp) }
    }
}

@Composable
private fun Summary(r: TasteEngine.YearRecap, covers: List<ImageBitmap>, width: Dp, onPlay: () -> Unit, again: () -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image by produceState<ImageBitmap?>(null, r) { value = ShareCard.year(context, r, nice(r.stats.minutes)) }
    CoverText("${r.year}", covers, with(LocalDensity.current) { (width / 5f).toSp() }, AppFont, Modifier.enter(0))
    YearBig(tr("Llévatelo contigo"), 30, Modifier.padding(top = 14.dp).enter(120))
    Box(Modifier.weight(1f).padding(vertical = 18.dp).enter(150), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.08f))) {
            image?.let { Image(it, tr("Tu resumen de {0}", r.year), Modifier.fillMaxSize()) }
        }
    }
    YearButton(tr("Escuchar mis canciones"), true, Modifier.enter(350), onPlay)
    YearButton(tr("Compartir"), false, Modifier.padding(top = 10.dp).enter(450)) { scope.launch { ShareCard.shareYear(context, r, nice(r.stats.minutes), image) } }
    Text(tr("Volver a verlo"), color = Soft, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.enter(550).bounceClick(0.96f, again).padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun YearButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.fillMaxWidth().bounceClick(0.96f, onClick).clip(RoundedCornerShape(50)).background(if (primary) SpotifyGreen else Color.White.copy(alpha = 0.14f)).padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (primary) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
