package com.agomm.music.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Downloads
import com.agomm.music.Equalizer
import com.agomm.music.LibraryStore
import com.agomm.music.Lyrics
import com.agomm.music.LyricsRepository
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.ui.draw.blur
import com.agomm.music.PlayLog
import com.agomm.music.Player
import com.agomm.music.PlaylistImportResult
import com.agomm.music.Importer
import com.agomm.music.SharedPlaylist
import com.agomm.music.SleepTimer
import com.agomm.music.Song
import com.agomm.music.formatTime
import com.agomm.music.primaryArtist
import com.agomm.music.songsLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

// ====================================================================== Color de la portada

private val colorCache = ConcurrentHashMap<String, Color>()

/** Color principal de una portada (como el fondo de la pantalla del reproductor del móvil). */
suspend fun dominantColor(url: String?): Color? {
    if (url.isNullOrBlank()) return null
    colorCache[url]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val bytes = com.agomm.music.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body!!.bytes() }
            val img = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(bytes)) ?: return@runCatching null
            // Agrupamos los píxeles por tono (12 grupos) y nos quedamos con el que más pesa:
            // así una portada turquesa y rosa da turquesa (o rosa), no un gris de mezclarlos
            val bins = 12
            val wSum = DoubleArray(bins); val rS = DoubleArray(bins); val gS = DoubleArray(bins); val bS = DoubleArray(bins)
            var grayW = 0.0; var grayR = 0.0; var grayG = 0.0; var grayB = 0.0
            val stepX = (img.width / 48).coerceAtLeast(1)
            val stepY = (img.height / 48).coerceAtLeast(1)
            val y0 = img.height / 8
            val hsb = FloatArray(3)
            for (y in y0 until img.height - y0 step stepY) for (x in 0 until img.width step stepX) {
                val p = img.getRGB(x, y)
                val pr = p shr 16 and 255; val pg = p shr 8 and 255; val pb = p and 255
                java.awt.Color.RGBtoHSB(pr, pg, pb, hsb)
                val sat = hsb[1].toDouble(); val bri = hsb[2].toDouble()
                if (sat < 0.22 || bri < 0.15) { grayW += 1; grayR += pr; grayG += pg; grayB += pb; continue }
                val bin = ((hsb[0] * bins).toInt()).coerceIn(0, bins - 1)
                val weight = sat * sat * (0.4 + bri)
                wSum[bin] += weight; rS[bin] += pr * weight; gS[bin] += pg * weight; bS[bin] += pb * weight
            }
            val best = wSum.indices.maxByOrNull { wSum[it] } ?: 0
            val (cr, cg, cb) = if (wSum[best] > 0.5) Triple(rS[best] / wSum[best], gS[best] / wSum[best], bS[best] / wSum[best])
                else if (grayW > 0) Triple(grayR / grayW, grayG / grayW, grayB / grayW) else return@runCatching null
            // Algo oscuro para que el texto blanco se lea bien
            val k = 0.55 / 255.0
            Color((cr * k).toFloat().coerceIn(0f, 1f), (cg * k).toFloat().coerceIn(0f, 1f), (cb * k).toFloat().coerceIn(0f, 1f))
        }.getOrNull()?.also { colorCache[url] = it }
    }
}

@Composable
fun animatedCoverColor(url: String?, fallback: Color = Elevated): Color {
    val c by produceState<Color?>(null, url) { value = dominantColor(url) }
    val animated by animateColorAsState(c ?: fallback, tween(700))
    return animated
}

// ====================================================================== Reproduciendo (pantalla completa)

@Composable
fun NowPlayingScreen(onClose: () -> Unit) {
    val song = Player.current ?: run { onClose(); return }
    val color = animatedCoverColor(song.thumbnailUrl)
    val playing = Player.isPlaying
    val coverScale by animateFloatAsState(if (playing) 1f else 0.92f, tween(450, easing = FastOutSlowInEasing))
    Box(Modifier.fillMaxSize().background(Color(0xFF101010))) {
        // Fondo: resplandor suave del color de la portada (abajo a la izquierda y arriba a la derecha)
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(0f, Float.POSITIVE_INFINITY), radius = 1400f)))
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f), radius = 1200f)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.35f)))))

        Row(Modifier.fillMaxSize().padding(start = 48.dp, end = 24.dp, top = 64.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(if (Nav.videoMode) 1.35f else 0.9f), horizontalAlignment = Alignment.Start) {
                val mediaWidth = if (Nav.videoMode) 820.dp else 440.dp
                androidx.compose.animation.AnimatedContent(Nav.videoMode, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }) { video ->
                    if (video) {
                        // Modo vídeo: el videoclip en lugar de la portada
                        VideoSurface(
                            song,
                            Modifier.widthIn(max = mediaWidth).fillMaxWidth().aspectRatio(16f / 9f)
                                .shadow(40.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp))
                        )
                    } else {
                        Box(Modifier.size(440.dp).scale(coverScale).shadow(48.dp, RoundedCornerShape(14.dp))) {
                            androidx.compose.animation.Crossfade(song.thumbnailUrl, animationSpec = tween(500)) { url ->
                                Thumb(url, Modifier.fillMaxSize(), 14.dp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(26.dp))
                Row(Modifier.widthIn(max = mediaWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, color = TextMain, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ArtistLink(song.artist, TextMain.copy(alpha = 0.7f), 18.sp) { Nav.nowPlaying = false }
                    }
                    val liked = LibraryStore.isLiked(song.id)
                    LikeButton(liked, 28.dp, TextMain) { toggleLike(song) }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.widthIn(max = mediaWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    var preview by remember { mutableStateOf<Float?>(null) }
                    val dur = Player.durationMs
                    Text(formatTime(preview?.let { (it * dur).toLong() } ?: Player.positionMs), color = TextMain.copy(alpha = 0.6f), fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    WaveSeekBar(if (dur > 0) Player.positionMs.toFloat() / dur else 0f, dur, playing, Modifier.weight(1f), height = 26.dp,
                        onPreview = { preview = it }, onSeek = { if (dur > 0) Player.seek((it * dur).toLong()) })
                    Spacer(Modifier.width(10.dp))
                    Text(formatTime(dur), color = TextMain.copy(alpha = 0.6f), fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.widthIn(max = mediaWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally)) {
                    ShuffleButton(Player.shuffle, 24.dp, inactive = TextMain.copy(alpha = 0.75f), smart = Player.smartShuffle) { Player.cycleShuffle() }
                    ControlIcon(Icons.Default.SkipPrevious, "Anterior", 40.dp) { Player.previous() }
                    PlayCircleButton(playing, 62.dp) { Player.toggle() }
                    ControlIcon(Icons.Default.SkipNext, "Siguiente", 40.dp) { Player.next() }
                    SleepTimerButton(TextMain)
                }
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val tab = Nav.nowPlayingTab
                // Pestañas discretas arriba a la derecha; la letra ocupa todo lo demás, sin recuadro
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), modifier = Modifier.fillMaxWidth().padding(end = 32.dp, bottom = 4.dp)) {
                    listOf("Letra", "A continuación", "Artista").forEachIndexed { i, label ->
                        val sel = tab == i
                        val bgc by animateColorAsState(if (sel) Color.White.copy(alpha = 0.16f) else Color.Transparent, tween(200))
                        Text(label, color = if (sel) TextMain else TextMain.copy(alpha = 0.55f), fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(bgc).clickable { Nav.nowPlayingTab = i }.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
                Box(Modifier.fillMaxSize()) {
                    androidx.compose.animation.AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) }) { t ->
                        when (t) {
                            0 -> BigLyrics(song)
                            1 -> Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.18f))) { UpNext() }
                            else -> Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.18f))) { ArtistPanel(song) }
                        }
                    }
                }
            }
        }
        // Arriba en el centro: Canción | Vídeo
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = 12.dp).clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Canción" to false, "Vídeo" to true).forEach { (label, video) ->
                val sel = Nav.videoMode == video
                val bgc by animateColorAsState(if (sel) Color.White else Color.Transparent, tween(200))
                Text(label, color = if (sel) Color.Black else TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(bgc).clickable { Nav.videoMode = video }.padding(horizontal = 20.dp, vertical = 8.dp))
            }
        }
        HoverIcon(Icons.Default.KeyboardArrowDown, "Cerrar", tint = TextMain, size = 34.dp, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) { onClose() }
    }
}

@Composable
private fun BigLyrics(song: Song) {
    val lyrics by rememberLyrics(song)
    val l = lyrics
    if (l == null) {
        Text("Buscando la letra…", color = TextMain.copy(alpha = 0.6f), fontSize = 24.sp, fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.fillMaxWidth().padding(32.dp))
        return
    }
    if (!l.isSynced) {
        Column(Modifier.smoothVerticalScroll().padding(32.dp)) {
            Text(l.plain, color = TextMain, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 42.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.fillMaxWidth())
        }
        return
    }
    val position = rememberSmoothPositionMs()
    val current = l.currentIndex(position + 300)
    val state = rememberLazyListState()
    // La línea que suena queda hacia el primer tercio, con aire arriba (como en la imagen de referencia)
    LaunchedEffect(current) { state.animateScrollToItem((current - 1).coerceAtLeast(0)) }
    LazyColumn(Modifier.smoothWheel(state).padding(horizontal = 32.dp), state = state) {
        item { Spacer(Modifier.height(48.dp)) }
        itemsIndexed(l.synced) { i, line ->
            val distance = kotlin.math.abs(i - current)
            val c by animateColorAsState(
                when {
                    i == current -> Color.White.copy(alpha = 0.38f)
                    i < current -> Color.White.copy(alpha = 0.42f)
                    else -> Color.White.copy(alpha = 0.30f)
                }, tween(300)
            )
            val sc by animateFloatAsState(if (i == current) 1.03f else 1f, tween(300))
            // Las líneas lejanas se difuminan un poco: la vista va a la que suena
            val blurDp by animateFloatAsState(if (distance <= 1) 0f else ((distance - 1) * 1.5f).coerceAtMost(5f), tween(400))
            KaraokeText(
                line.text.ifBlank { "♪" },
                progress = if (i == current) lineProgress(l, i, position) else 0f,
                dimColor = c, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 48.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.fillMaxWidth()
                    .graphicsLayer { scaleX = sc; scaleY = sc; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f) }
                    .then(if (blurDp > 0.1f) Modifier.blur(blurDp.dp) else Modifier)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { Player.seek(line.timeMs) }.padding(vertical = 14.dp)
            )
        }
        item { Spacer(Modifier.height(320.dp)) }
    }
}

// ====================================================================== Temporizador

@Composable
fun SleepTimerButton(tint: Color = TextSub) {
    var open by remember { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) { while (true) { kotlinx.coroutines.delay(1000); value = System.currentTimeMillis() } }
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HoverIcon(Icons.Default.Bedtime, "Temporizador", tint = tint, size = 20.dp, active = SleepTimer.active) { open = true }
            if (SleepTimer.endsAt > 0) Text(formatTime(SleepTimer.endsAt - now), color = Green, fontSize = 11.sp)
        }
        DropdownMenu(open, { open = false }, containerColor = Elevated) {
            Text("Temporizador", color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            listOf(5, 15, 30, 45, 60, 90).forEach { m ->
                DropdownMenuItem({ Text("$m minutos", color = TextMain) }, onClick = { SleepTimer.start(m); open = false; Nav.toast("La música se parará en $m min") })
            }
            DropdownMenuItem({ Text("Al acabar la canción", color = TextMain) }, onClick = { SleepTimer.startEndOfSong(); open = false; Nav.toast("Se parará al acabar esta canción") })
            if (SleepTimer.active) DropdownMenuItem({ Text("Desactivar", color = Color(0xFFE35A5A)) }, onClick = { SleepTimer.cancel(); open = false })
        }
    }
}

// ====================================================================== Ecualizador

@Composable
fun EqualizerDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Elevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ecualizador", color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Switch(Equalizer.enabled, { Equalizer.changeEnabled(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
            }
        },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Equalizer.presets.keys.forEach { name ->
                        val sel = Equalizer.preset == name
                        Text(
                            name, color = if (sel) Color.Black else TextMain, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Green else Color.White.copy(alpha = 0.1f))
                                .clickable { Equalizer.choose(name); if (!Equalizer.enabled) Equalizer.changeEnabled(true) }.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth().height(220.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Equalizer.frequencies.forEachIndexed { i, f ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val g by animateFloatAsState(Equalizer.gains[i], tween(300))
                            VerticalSlider((g + 12f) / 24f, Modifier.weight(1f).width(28.dp)) { Equalizer.setBand(i, it * 24f - 12f) }
                            Text(if (f >= 1000) "${f / 1000}k" else "$f", color = TextSub, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo", color = Green, fontWeight = FontWeight.Bold) } }
    )
}

@Composable
private fun VerticalSlider(value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull() ?: continue
                    if (c.pressed) {
                        onChange((1f - c.position.y / size.height).coerceIn(0f, 1f))
                        c.consume()
                    }
                }
            }
        },
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(Modifier.width(6.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.15f)))
        Box(Modifier.width(6.dp).fillMaxHeight(value.coerceIn(0.02f, 1f)).clip(RoundedCornerShape(3.dp)).background(if (Equalizer.enabled) Green else TextSub))
        Box(Modifier.padding(bottom = maxHeight * value.coerceIn(0f, 1f) - 8.dp).size(16.dp).clip(CircleShape).background(Color.White))
    }
}


// ====================================================================== Importar

@Composable
fun ImportDialog(onDismiss: () -> Unit) {
    var link by remember { mutableStateOf(Nav.importLink ?: SharedPlaylist.readClipboard()?.takeIf { Importer.canImport(it) } ?: "") }
    var progress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Archivo CSV de Exportify (en vez de un enlace)
    var csv by remember { mutableStateOf<java.io.File?>(null) }
    val start: () -> Unit = {
        busy = true
        progress = 0 to 0
        scope.launch {
            val file = csv
            val r = if (file != null) {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { file.readText() }.getOrNull() }
                if (text == null) PlaylistImportResult.Failure("No se ha podido leer el archivo")
                else com.agomm.music.SpotifyImporter.importCsv(text, file.name) { d, t, _ -> scope.launch { progress = d to t } }
            } else Importer.import(link) { d, t -> scope.launch { progress = d to t } }
            busy = false
            when (r) {
                is PlaylistImportResult.Success -> {
                    val id = LibraryStore.createPlaylist(r.title)
                    LibraryStore.addManyToPlaylist(id, r.songs)
                    Nav.toast("Importada «${r.title}» · ${songsLabel(r.songs.size)}" + (r.note?.let { " · $it" } ?: ""))
                    onDismiss()
                    Nav.go(Screen.PlaylistView(id))
                }
                is PlaylistImportResult.Failure -> { error = r.message; progress = null }
            }
        }
    }
    // Si llega con un enlace ya puesto (desde el móvil), empieza solo
    LaunchedEffect(Unit) { if (Nav.importLink != null && link.isNotBlank()) { Nav.importLink = null; start() } }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Elevated,
        title = { Text("Importar playlist", color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(520.dp)) {
                Text("Pega el enlace de una playlist o disco de Spotify, una playlist de YouTube / YouTube Music o una playlist compartida desde AgommMusic.", color = TextSub, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        link, { link = it; csv = null; error = null }, singleLine = true, enabled = !busy,
                        placeholder = { Text("https://open.spotify.com/playlist/…") },
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = Green, cursorColor = Green),
                        modifier = Modifier.weight(1f).onFocusChanged { Nav.textFocused = it.isFocused }
                    )
                    HoverIcon(Icons.Default.ContentPaste, "Pegar") { SharedPlaylist.readClipboard()?.let { link = it.trim(); csv = null } }
                }
                Text(com.agomm.music.SpotifyImporter.FULL_IMPORT_HINT, color = TextSub, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                // Desde la cuenta de Spotify: Me gusta y listas privadas, eligiendo cuáles
                if (!busy) Row(
                    Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Green)
                        .clickable { onDismiss(); Nav.showSpotifyAccount = true }.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.GraphicEq, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Importar desde mi cuenta de Spotify", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                if (!busy) Text(
                    "¿Tienes el archivo de Exportify (.csv)? Elígelo aquí", color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(6.dp)).clickable {
                        javax.swing.SwingUtilities.invokeLater {
                            val chooser = javax.swing.JFileChooser(java.io.File(System.getProperty("user.home"), "Downloads")).apply {
                                dialogTitle = "Elige el archivo de Exportify"
                                fileFilter = javax.swing.filechooser.FileNameExtensionFilter("Archivo de Exportify (.csv)", "csv")
                            }
                            if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                                csv = chooser.selectedFile
                                link = chooser.selectedFile.name
                                error = null
                                start()
                            }
                        }
                    }.padding(4.dp)
                )
                progress?.let { (d, t) ->
                    Spacer(Modifier.height(14.dp))
                    val f by animateFloatAsState(if (t > 0) d.toFloat() / t else 0f, tween(300))
                    LinearProgressIndicator({ f }, Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = Green, trackColor = Color.White.copy(alpha = 0.15f))
                    Text("Buscando canciones… $d de $t", color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
                error?.let { Text(it, color = Color(0xFFE35A5A), fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && link.isNotBlank(), onClick = start) { Text(if (busy) "Importando…" else "Importar", color = Green, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { if (!busy) TextButton(onClick = onDismiss) { Text("Cancelar", color = TextMain) } }
    )
}

// ====================================================================== Tu resumen

@Composable
fun StatsScreen() {
    // Los mismos periodos que en el móvil
    var period by remember { mutableStateOf(0) }
    val since = remember(period) { if (period == 2) 0L else System.currentTimeMillis() - (if (period == 0) 28L else 182L) * 24 * 3600_000 }
    var fromPhone by remember { mutableStateOf(false) }
    val entries by produceState<List<PlayLog.Entry>?>(null, PlayLog.version, period) {
        val pc = withContext(Dispatchers.IO) { PlayLog.entries(since) }
        // Si en el PC aún hay poco, contamos también lo último escuchado en el móvil (unos 3 min por canción)
        value = if (pc.size >= 15 || PlayLog.phoneKnown() > 0) pc.also { fromPhone = false } else {
            fromPhone = LibraryStore.history.isNotEmpty()
            pc + LibraryStore.history.map { PlayLog.Entry(it, 0L, 180_000L) }
        }
    }
    val list = entries
    val periodName = listOf("las últimas 4 semanas", "los últimos 6 meses", "desde siempre")[period]
    Column(Modifier.fillMaxSize().smoothVerticalScroll()) {
        Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF1ED760), Color(0xFF1E3264)))).padding(32.dp)) {
            Column {
                Text("Tu resumen", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black)
                Text(if (fromPhone) "Lo que has escuchado últimamente en el PC y en el móvil" else if (PlayLog.phoneKnown() > 0) "Lo que has escuchado en el PC y en el móvil " + periodName else "Lo que has escuchado en este PC " + periodName, color = Color.White.copy(alpha = 0.85f))
            }
        }
        Row(Modifier.padding(start = 32.dp, top = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("4 semanas", "6 meses", "Siempre").forEachIndexed { i, label ->
                val sel = period == i
                Text(label, color = if (sel) Color.Black else TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Color.White else Color.White.copy(alpha = 0.1f)).clickable { period = i }.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        YearBanner(Modifier.padding(start = 32.dp, end = 32.dp, top = 20.dp))
        if (list == null) return@Column
        if (list.isEmpty()) {
            Text("Todavía no hay escuchas. Pon música y vuelve en un rato.", color = TextSub, modifier = Modifier.padding(32.dp))
            return@Column
        }
        val minutes = list.sumOf { it.listenedMs } / 60_000
        val animMin by animateFloatAsState(minutes.toFloat(), tween(1200, easing = FastOutSlowInEasing))
        Row(Modifier.padding(32.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            StatBox("${animMin.toInt()}", "minutos")
            StatBox("${list.map { it.song.id }.distinct().size}", "canciones distintas")
            StatBox("${list.map { primaryArtist(it.song.artist) }.distinct().size}", "artistas")
        }
        val topArtists = list.filter { it.song.artist.isNotBlank() && it.song.artist != "Desconocido" }
            .groupBy { primaryArtist(it.song.artist).split(" y ", " & ").first().lowercase().filter { c -> c.isLetterOrDigit() } }
            .values.associate { l -> primaryArtist(l.last().song.artist).split(" y ", " & ").first() to l.sumOf { it.listenedMs } }
            .entries.sortedByDescending { it.value }.take(5)
        val topSongs = list.groupBy { it.song.id }.map { (_, v) -> v.first().song to v.size }.sortedByDescending { it.second }.take(10)
        Text("Tus artistas top", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 32.dp))
        val maxA = topArtists.firstOrNull()?.value ?: 1
        topArtists.forEachIndexed { i, (name, ms) ->
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { kotlinx.coroutines.delay(120L * i); shown = true }
            val w by animateFloatAsState(if (shown) ms.toFloat() / maxA else 0f, tween(900, easing = FastOutSlowInEasing))
            Row(Modifier.padding(horizontal = 32.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Green, fontWeight = FontWeight.Black, fontSize = 22.sp, modifier = Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = TextMain, fontWeight = FontWeight.SemiBold)
                    Box(Modifier.fillMaxWidth(w.coerceAtLeast(0.02f)).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Brush.horizontalGradient(listOf(Green, Color(0xFF1E90FF)))))
                }
                Text("${ms / 60_000} min", color = TextSub, modifier = Modifier.padding(start = 12.dp))
            }
        }
        Text("Tus canciones top", color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 32.dp, top = 28.dp, bottom = 8.dp))
        val songs = topSongs.map { it.first }
        topSongs.forEachIndexed { i, (s, n) ->
            Box(Modifier.padding(horizontal = 20.dp)) { SongRow(s, i + 1, onPlay = { Player.play(songs, i, source = "Tu resumen") }) }
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun StatBox(value: String, label: String) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(PanelHover).padding(horizontal = 28.dp, vertical = 20.dp)) {
        Text(value, color = Green, fontSize = 40.sp, fontWeight = FontWeight.Black)
        Text(label, color = TextSub)
    }
}


/** Banner que lleva a "Tu año" (con brillo que se mueve). */
@Composable
fun YearBanner(modifier: Modifier = Modifier) {
    val inf = androidx.compose.animation.core.rememberInfiniteTransition()
    val shine by inf.animateFloat(-0.3f, 1.3f, androidx.compose.animation.core.infiniteRepeatable(tween(2600, easing = androidx.compose.animation.core.LinearEasing)))
    Box(
        modifier.width(640.dp).height(110.dp).bounceClick(0.97f, 1.02f) { Nav.go(Screen.Year) }.clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFF4632), Color(0xFFAF2896), Color(0xFF1E3264))))
            .then(Modifier.drawWithContent {
                drawContent()
                val x = size.width * shine
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent),
                    androidx.compose.ui.geometry.Offset(x - 120f, 0f), androidx.compose.ui.geometry.Offset(x + 120f, size.height)))
            })
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column {
            Text("Tu ${recapYear()} ya está aquí", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
            Text("Tu artista y tu canción del año, tus minutos y mucho más →", color = Color.White.copy(alpha = 0.9f))
        }
    }
}

// ====================================================================== Ajustes extra

@Composable
fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.width(640.dp).clip(RoundedCornerShape(12.dp)).background(PanelHover).clickable { onChange(!checked) }.padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextSub, fontSize = 13.sp)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Green, checkedThumbColor = Color.White))
    }
}

@Suppress("unused") private val keepAlign = TextAlign.Center
@Suppress("unused") private val keepHeight = Modifier.heightIn(max = 1.dp)
@Suppress("unused") private fun keepDownloads() = Downloads.ids


/** Atajos de teclado (F1). */
@Composable
fun ShortcutsDialog(onDismiss: () -> Unit) {
    val list = listOf(
        "Espacio" to "Reproducir / pausa",
        "Ctrl + → / ←" to "Siguiente / anterior",
        "Ctrl + ↑ / ↓" to "Subir / bajar volumen",
        "Ctrl + S" to "Aleatorio",
        "Ctrl + L" to "Buscar",
        "Ctrl + K" to "Ir rápido a playlist, canción o artista",
        "Ctrl + F" to "Pantalla completa",
        "Esc" to "Salir de pantalla completa",
        "Alt + ←" to "Atrás",
        "F1" to "Ver estos atajos"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Elevated,
        title = { Text("Atajos de teclado", color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(420.dp)) {
                list.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(v, color = TextMain, modifier = Modifier.weight(1f))
                        Text(k, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar", color = Green, fontWeight = FontWeight.Bold) } }
    )
}


/** Barras que se mueven con la música (el espectro real que da el reproductor). */
@Composable
fun Visualizer(modifier: Modifier, playing: Boolean) {
    val bands = Player.spectrum
    // Suavizado: cada barra sube rápido y baja despacio
    val shown = remember { FloatArray(32) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(bands, playing) {
        for (i in shown.indices) {
            val target = if (playing) bands.getOrElse(i) { 0f } else 0f
            shown[i] = if (target > shown[i]) target else shown[i] * 0.82f + target * 0.18f
        }
        tick++
    }
    androidx.compose.foundation.Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION") tick
        // Solo las bandas con música de verdad (las más altas casi nunca suenan)
        val used = 32
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (used - 1)) / used
        for (i in 0 until used) {
            val v = shown.getOrElse(i) { 0f }
            val h = (size.height * (0.06f + v * 0.94f))
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f + v * 0.6f),
                topLeft = androidx.compose.ui.geometry.Offset(i * (w + gap), size.height - h),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2)
            )
        }
    }
}


/** "A continuación" dentro de la pantalla completa. */
@Composable
private fun UpNext() {
    val q = Player.queue
    val idx = Player.index
    val upcoming = q.drop(idx + 1).take(60)
    if (upcoming.isEmpty()) {
        Text("No hay más canciones en la cola. Al acabar seguirán otras parecidas.", color = TextMain.copy(alpha = 0.7f), fontSize = 18.sp, modifier = Modifier.padding(32.dp))
        return
    }
    val qState = androidx.compose.foundation.lazy.rememberLazyListState()
    LazyColumn(Modifier.smoothWheel(qState).padding(16.dp), state = qState) {
        itemsIndexed(upcoming) { i, s ->
            HoverRow(Modifier.fillMaxWidth(), onClick = { Player.jumpTo(idx + 1 + i) }) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(s.thumbnailUrl, Modifier.size(52.dp), 6.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Añadida por el aleatorio inteligente
                            if (s.id in Player.smartIds) {
                                Icon(androidx.compose.material.icons.Icons.Default.AutoAwesome, "Recomendada", tint = Green, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(s.artist, color = TextMain.copy(alpha = 0.7f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Artista de la canción: foto grande, populares y botón a su página. */
@Composable
private fun ArtistPanel(song: Song) {
    val name = primaryArtist(song.artist)
    val artist by produceState<com.agomm.music.RelatedArtist?>(null, name) { value = com.agomm.music.YouTubeMusic.searchArtists(name).firstOrNull() }
    val page by produceState<com.agomm.music.YouTubeMusic.ArtistPage?>(null, artist?.channelId) {
        artist?.channelId?.let { value = com.agomm.music.YouTubeMusic.artistPage(it) }
    }
    Column(Modifier.fillMaxSize().smoothVerticalScroll()) {
        Box(Modifier.fillMaxWidth().height(260.dp)) {
            Thumb(page?.image ?: artist?.thumbnailUrl, Modifier.fillMaxSize(), 0.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
            Column(Modifier.align(Alignment.BottomStart).padding(24.dp)) {
                Text(page?.name?.ifBlank { null } ?: name, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
                artist?.subtitle?.substringAfter("•")?.trim()?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White.copy(alpha = 0.8f)) }
            }
        }
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            artist?.let { a ->
                PillButton("Ver artista") { Nav.nowPlaying = false; Nav.go(Screen.ArtistView(a.channelId, a.name)) }
                Spacer(Modifier.width(10.dp))
                val following = com.agomm.music.Followed.isFollowing(a.channelId)
                PillButton(if (following) "Siguiendo" else "Seguir", filled = false) { com.agomm.music.Followed.toggle(a) }
            }
        }
        val top = page?.topSongs.orEmpty().take(5)
        if (top.isNotEmpty()) {
            Text("Populares", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
            top.forEachIndexed { i, s ->
                Box(Modifier.padding(horizontal = 8.dp)) { SongRow(s, i + 1, onPlay = { Player.play(top, i, source = name) }) }
            }
        }
    }
}
