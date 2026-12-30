package com.agomm.music.ui

import com.agomm.music.CoverMode
import com.agomm.music.Heard
import com.agomm.music.PlayLog
import com.agomm.music.Player
import com.agomm.music.Settings
import com.agomm.music.Song
import com.agomm.music.YearRecap
import com.agomm.music.YearTale
import com.agomm.music.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

private val es: Locale get() = com.agomm.music.Lang.locale
internal val momentNames: List<String> get() = listOf(tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno"))
private val Soft = Color.White.copy(alpha = 0.7f)

internal fun nice(v: Long) = "%,d".format(es, v)
internal fun monthNames(style: TextStyle) = (1..12).map { m -> java.time.Month.of(m).getDisplayName(style, es).replaceFirstChar { it.uppercase() }.removeSuffix(".") }

/** Las portadas de lo más escuchado, listas para pintar el número del año. */
@Composable
internal fun yearCovers(r: YearRecap?): List<ImageBitmap> {
    val l by produceState(emptyList<ImageBitmap>(), r?.covers) { value = r?.let { ShareImages.covers(it.covers) }.orEmpty() }
    return l
}

/** Los colores de una portada, quietos, y perdiéndose hacia el negro. */
@Composable
internal fun YearGlow(url: String?) {
    val still = remember { mutableStateOf(24_000L) }
    CoverBackdrop(url, still, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.28f), 0.6f to Color.Black.copy(alpha = 0.52f), 1f to Color.Black.copy(alpha = 0.85f))))
}

/** «Tu <año>»: el que se haya elegido en «Tu resumen» o, si no, el que toca por la fecha. */
@Composable
fun YearScreen() {
    val year = remember { Nav.year ?: YearRecap.current() }
    val first = remember { Nav.yearPage }
    val both by produceState<Triple<YearRecap, YearTale, Map<String, Long>>?>(null) { value = withContext(Dispatchers.IO) { val all = PlayLog.entries(0); YearRecap.compute(year, all).let { Triple(it, taleOf(it, all), all.filter { e -> e.durationMs > 0 }.associate { e -> e.song.id to e.durationMs }) } } }
    val r = both?.first
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            r == null -> Text(tr("Preparando tu año…"), color = TextSub, modifier = Modifier.align(Alignment.Center))
            r.isEmpty -> Column(Modifier.align(Alignment.CenterStart).padding(start = 72.dp)) {
                Text(tr("Tu {0}", year), color = TextMain, fontSize = 72.sp, fontWeight = FontWeight.Black)
                Text(tr("Todavía no hay escuchas este año. Pon música y vuelve en un rato."), color = TextSub, fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp))
            }
            else -> Story(r, both!!.second, both!!.third, first)
        }
        RoundButton(Ico.Close, tr("Cerrar"), Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 24.dp)) { Nav.back() }
    }
}

private fun taleOf(r: YearRecap, all: List<PlayLog.Entry>) = YearTale(
    r.year, r.minutes, r.plays, r.songsCount, r.artistsCount,
    r.topArtists.map { (name, min, cover) -> YearTale.Star(name, min, all.last { it.song.thumbnailUrl == cover }.song) }, r.topSongs,
    r.months, r.hours, r.moment, YearRecap.parts[r.moment], r.bestDay, r.bestDayMinutes, r.days, r.playlist, all.map { Heard(it.song, it.at, it.listenedMs) }
)

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, what: String, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).bounceClick { onClick() }, contentAlignment = Alignment.Center) { Icon(icon, what, tint = Color.White, modifier = Modifier.size(20.dp)) }

@Composable
private fun Story(r: YearRecap, tale: YearTale, lengths: Map<String, Long>, first: Int) {
    val w = remember(tale) { YearWalk(tale, first) }
    val focus = remember { FocusRequester() }
    val covers = yearCovers(r)
    val sound = rememberYearSound(lengths)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val kit = remember(covers) { YearKit(true, Figtree, Green, es,
        cover = { url, m, shape ->
            // La grande no existe para todas: debajo, la de siempre
            BoxWithConstraints(m.clip(shape)) { Thumb(url, Modifier.fillMaxSize(), 0.dp); if (maxWidth > 200.dp && "hqdefault" in url) Sharper(url.replace("hqdefault", "sddefault")) }
        },
        moving = { url -> if (Settings.coverMode != CoverMode.OFF) Moving(url, !w.paused) },
        glow = { YearGlow(it) },
        click = { m, go -> m.bounceClick(0.96f, 1.03f, go) },
        end = { _, again -> Summary(r, covers, again) }) }
    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (e.key) {
                Key.DirectionRight, Key.Spacebar -> { w.next(); true }
                Key.DirectionLeft -> { w.back(); true }
                Key.Escape -> { Nav.back(); true }
                Key.P -> { w.paused = !w.paused; true }
                Key.M -> { sound?.let { it.mute(!it.muted) }; true }
                else -> false
            }
        }.pointerInput(w) {
            // Tocar a la izquierda = atrás, a la derecha = siguiente
            detectTapGestures { o -> if (w.now == YearPage.END) return@detectTapGestures; if (o.x < size.width / 3f) w.back() else w.next() }
        }
    ) {
        YearStage(w, covers, sound, kit)
        if (sound != null) RoundButton(if (sound.muted) Ico.VolumeOff else Ico.VolumeUp, if (sound.muted) tr("Activar la música") else tr("Quitar la música"), Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 76.dp)) { sound.mute(!sound.muted) }
        Text(if (w.paused) tr("En pausa · pulsa P para seguir") else tr("← →  para pasar · P para pausar"), color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 72.dp, bottom = 22.dp).clickable { w.paused = !w.paused })
    }
}

@Composable
internal fun Sharper(url: String) = coil3.compose.AsyncImage(url, null, Modifier.fillMaxSize().graphicsLayer { scaleX = 1.34f; scaleY = 1.34f }, contentScale = androidx.compose.ui.layout.ContentScale.Crop)

/** La música de la historia. Lo que estuviera sonando se para al empezar y sigue al salir. En un Jam o con un altavoz de casa no suena: se oiría en otro sitio. */
@Composable
internal fun rememberYearSound(lengths: Map<String, Long>): YearSound? {
    val scope = rememberCoroutineScope()
    val on = remember { !com.agomm.music.Jam.active && !com.agomm.music.Casting.active }
    if (!on) return null
    val held = remember { arrayOfNulls<String>(1) } // la canción que se ha parado para esto
    val sound = remember {
        YearSound(scope, Player.muted, lengths, ::fxDeck, { s, ms -> (if (ms > 0) com.agomm.music.LyricsRepository.lyricsFor(s, ms / 1000f)?.synced.orEmpty() else com.agomm.music.LyricsRepository.timed(s)).map { it.timeMs to it.text } }) {
            if (held[0] == null && Player.isPlaying) { held[0] = Player.current?.id; outside.launch { Player.fadeOutAndPause(450) } }
        }
    }
    DisposableEffect(Unit) {
        onDispose { sound.close(outside) { if (held[0] != null && !Player.isPlaying && Player.current?.id == held[0]) Player.toggle() } }
    }
    // Si se le da al play en la barra de abajo, manda eso
    LaunchedEffect(Unit) {
        var quiet = false
        snapshotFlow { Player.isPlaying }.collect { p -> if (!p) quiet = true else if (quiet) { held[0] = null; sound.mute(true) } }
    }
    return sound
}

private val outside = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

private suspend fun fxDeck(s: Song, start: (Long) -> Long): YearDeck? {
    val file = Player.audioFor(s)
    com.agomm.music.Loudness.fetch(s.id)
    val p = withContext(Dispatchers.IO) { MediaPlayer(Media(file.toURI().toString())) }
    p.volume = 0.0
    try {
        kotlinx.coroutines.suspendCancellableCoroutine<Unit> { c ->
            p.setOnReady { if (c.isActive) c.resumeWith(Result.success(Unit)) }
            p.setOnError { if (c.isActive) c.resumeWith(Result.failure(p.error ?: Exception("no suena"))) }
            if (p.status == MediaPlayer.Status.READY && c.isActive) c.resumeWith(Result.success(Unit))
        }
    } catch (e: Exception) { p.dispose(); throw e }
    p.seek(javafx.util.Duration.millis(start(p.totalDuration?.takeIf { !it.isUnknown }?.toMillis()?.toLong() ?: 0L).toDouble()))
    return object : YearDeck {
        override val durationMs get() = p.totalDuration?.takeIf { !it.isUnknown }?.toMillis()?.toLong() ?: 0L
        override val positionMs get() = p.currentTime.toMillis().toLong()
        override fun play() { p.play() }
        override fun pause() { p.pause() }
        override fun level(v: Float) { p.volume = v * (if (Player.muted) 0.7 * 0.7 else (Player.volume * Player.volume).toDouble()) * com.agomm.music.Loudness.gain(s.id) }
        override fun close() { p.dispose() }
    }
}

@Composable
internal fun Facts(r: YearRecap, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(44.dp)) {
    listOf(r.plays to tr("escuchas"), r.songsCount to tr("canciones"), r.artistsCount to tr("artistas")).forEach { (v, t) ->
        Column { Text(nice(v.toLong()), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black); Text(t, color = Soft, fontSize = 15.sp) }
    }
}

@Composable
private fun Summary(r: YearRecap, covers: List<ImageBitmap>, again: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(56.dp), Alignment.CenterVertically) {
    val scope = rememberCoroutineScope()
    val image by produceState<ImageBitmap?>(null, r) { value = ShareImages.year(r) }
    Column(Modifier.weight(1f)) {
        CoverText("${r.year}", covers, 150.sp, Figtree, Modifier.enter(0))
        YearBig(tr("Llévatelo contigo"), 52, Modifier.padding(top = 22.dp).enter(120))
        YearSub(tr("Guarda tu tarjeta para compartirla o escucha tus canciones del año."), Modifier.padding(top = 10.dp, bottom = 30.dp).enter(250))
        Row(Modifier.enter(400), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YearButton(tr("Escuchar mis canciones"), true) { Player.play(r.playlist, source = tr("Tus canciones de {0}", r.year)) }
            YearButton(tr("Guardar imagen"), false) {
                scope.launch {
                    val f = runCatching { saveCard(r) }.getOrNull()
                    if (f == null) Nav.toast(tr("No se pudo guardar la imagen"))
                    else {
                        Nav.toast(tr("Guardada en Imágenes: {0}", f.name))
                        runCatching { ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start() }
                    }
                }
            }
        }
        Text(tr("Volver a verlo"), color = Soft, fontSize = 15.sp, modifier = Modifier.padding(top = 18.dp).enter(500).clip(RoundedCornerShape(50)).clickable(onClick = again).padding(horizontal = 4.dp, vertical = 8.dp))
    }
    BoxWithConstraints(Modifier.enter(150)) {
        val h = minOf(maxHeight - 40.dp, 620.dp)
        Box(Modifier.size(h * 9 / 16, h).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f))) {
            image?.let { androidx.compose.foundation.Image(it, tr("Tu resumen de {0}", r.year), Modifier.fillMaxSize()) }
        }
    }
}

@Composable
private fun YearButton(text: String, primary: Boolean, onClick: () -> Unit) =
    Box(Modifier.bounceClick(0.96f, 1.02f, onClick).clip(RoundedCornerShape(50)).background(if (primary) Green else Color.White.copy(alpha = 0.14f)).padding(horizontal = 28.dp, vertical = 15.dp)) {
        Text(text, color = if (primary) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }

/** Pinta la tarjeta a 1080×1920 y la guarda en Imágenes. */
private suspend fun saveCard(r: YearRecap): File {
    val image = ShareImages.year(r) ?: error("sin imagen")
    return withContext(Dispatchers.IO) {
        val dir = File(System.getProperty("user.home"), "Pictures").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))
        File(dir, "AgommMusic-Mi-${r.year}.png").also { it.writeBytes(ShareImages.png(image)) }
    }
}
