package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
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

/** Los bytes de una portada: de internet o, si va dentro de un archivo tuyo, del disco. */
internal fun coverBytes(url: String): ByteArray =
    if (url.startsWith("file:")) java.io.File(java.net.URI(url)).readBytes()
    else com.agomm.music.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body!!.bytes() }

private val colorCache = ConcurrentHashMap<String, Color>()

/** Color principal de una portada (como el fondo de la pantalla del reproductor del móvil). */
suspend fun dominantColor(url: String?): Color? {
    if (url.isNullOrBlank()) return null
    colorCache[url]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val bytes = coverBytes(url)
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

/** Cuatro colores vivos y distintos sacados de esas portadas, por orden. Las grises no cuentan y, si faltan, los pone la app. */
suspend fun livelyColors(urls: List<String>): List<Color> {
    val hsb = FloatArray(3); val hues = ArrayList<Float>()
    fun far(h: Float) = hues.all { o -> kotlin.math.abs(h - o).let { minOf(it, 360 - it) } > 28 }
    for (url in urls.distinct().take(12)) {
        if (hues.size == 4) break
        val c = dominantColor(url) ?: continue
        java.awt.Color.RGBtoHSB((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsb)
        if (hsb[1] > 0.3f && far(hsb[0] * 360)) hues += hsb[0] * 360
    }
    for (h in listOf(145f, 222f, 268f, 330f, 18f)) if (hues.size < 4 && far(h)) hues += h
    // Los amarillos y verdes, algo más oscuros: con el mismo brillo, el texto blanco no se leería
    return hues.map { Color.hsv(it, 0.72f, if (it in 40f..190f) 0.55f else 0.68f) }
}

@Composable
fun animatedCoverColor(url: String?, fallback: Color = Elevated): Color {
    val c by produceState<Color?>(null, url) { value = dominantColor(url) }
    val animated by animateColorAsState(c ?: fallback, tween(700))
    return animated
}

// ====================================================================== Temporizador

/** La velocidad de los pódcasts; con música no sale. */
@Composable
fun SpeedButton(tint: Color = TextSub) {
    if (!com.agomm.music.Podcasts.isEpisode(Player.current?.id) || com.agomm.music.Stations.isOne(Player.current?.id) || com.agomm.music.Casting.active) return
    var open by remember { mutableStateOf(false) }
    val now = com.agomm.music.Podcasts.speed
    Box {
        Text(
            com.agomm.music.speedLabel(now), color = if (now == 1f) tint else Green, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = tr("Velocidad")) { open = true }.padding(horizontal = 9.dp, vertical = 7.dp)
        )
        DropdownMenu(open, { open = false }, containerColor = MenuColor, border = MenuEdge) {
            Text(tr("Velocidad"), color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            com.agomm.music.Podcasts.speeds.sorted().forEach { v -> DropdownMenuItem({ Text(com.agomm.music.speedLabel(v), color = if (v == now) Green else TextMain) }, onClick = { Player.changeSpeed(v); open = false }) }
        }
    }
}

@Composable
fun SleepTimerButton(tint: Color = TextSub) {
    var open by remember { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) { while (true) { kotlinx.coroutines.delay(1000); value = System.currentTimeMillis() } }
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HoverIcon(Ico.Bedtime, tr("Temporizador"), tint = tint, size = 20.dp, active = SleepTimer.active) { open = true }
            if (SleepTimer.endsAt > 0) Text(formatTime(SleepTimer.endsAt - now), color = Green, fontSize = 11.sp)
            else if (SleepTimer.songsLeft > 0) Text("${SleepTimer.songsLeft} ♪", color = Green, fontSize = 11.sp)
        }
        DropdownMenu(open, { open = false }, containerColor = MenuColor, border = MenuEdge) {
            Text(tr("Temporizador"), color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            listOf(5, 15, 30, 45, 60, 90).forEach { m ->
                DropdownMenuItem({ Text(tr("{0} minutos", m), color = TextMain) }, onClick = { SleepTimer.start(m); open = false; Nav.toast(tr("La música se parará en {0} min", m)) })
            }
            val live = com.agomm.music.Stations.isOne(Player.current?.id) // la radio no acaba nunca
            if (com.agomm.music.Chapters.ready(Player.current?.id).isNotEmpty()) DropdownMenuItem({ Text(tr("Al acabar el capítulo"), color = if (SleepTimer.chapter) Green else TextMain) }, onClick = { SleepTimer.startChapter(); open = false; Nav.toast(if (SleepTimer.chapter) tr("Se parará al acabar este capítulo") else tr("Se parará al acabar el episodio")) })
            if (!live) DropdownMenuItem({ Text(tr("Al acabar la canción"), color = TextMain) }, onClick = { SleepTimer.startEndOfSong(); open = false; Nav.toast(tr("Se parará al acabar esta canción")) })
            // Por la hora: las próximas medias horas
            Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Text(tr("Hasta las"), color = TextMain, fontSize = 14.sp, modifier = Modifier.padding(end = 4.dp))
                remember { com.agomm.music.Until.choices() }.forEach { at ->
                    val on = SleepTimer.endsAt == at
                    Text(com.agomm.music.Until.label(at), color = if (on) Color.Black else TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Green else Color.White.copy(alpha = 0.1f))
                            .clickable { SleepTimer.startAt(at); open = false; Nav.toast(com.agomm.music.Until.told(at)) }.widthIn(min = 46.dp).padding(horizontal = 6.dp, vertical = 7.dp))
                }
            }
            // Por canciones, contando la que suena
            if (!live) Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Text(tr("Canciones"), color = TextMain, fontSize = 14.sp, modifier = Modifier.padding(end = 4.dp))
                listOf(2, 3, 5, 10).forEach { n ->
                    val on = SleepTimer.songsLeft == n
                    Text("$n", color = if (on) Color.Black else TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Green else Color.White.copy(alpha = 0.1f))
                            .clickable { SleepTimer.startSongs(n); open = false; Nav.toast(tr("La música se parará cuando acaben {0} canciones", n)) }.widthIn(min = 32.dp).padding(vertical = 7.dp))
                }
            }
            if (com.agomm.music.SleepPc.possible) DropdownMenuItem(
                { Text(tr("Y suspender el PC después"), color = if (com.agomm.music.SleepPc.wanted) Green else TextMain) },
                onClick = { com.agomm.music.SleepPc.run { wanted = !wanted } },
                trailingIcon = { if (com.agomm.music.SleepPc.wanted) Icon(Ico.Check, tr("Activado"), tint = Green, modifier = Modifier.size(18.dp)) }
            )
            if (SleepTimer.endsAt > 0) DropdownMenuItem({ Text(tr("10 minutos más"), color = Green) }, onClick = { SleepTimer.more(10); open = false })
            if (SleepTimer.active) DropdownMenuItem({ Text(tr("Desactivar"), color = Color(0xFFE35A5A)) }, onClick = { SleepTimer.cancel(); open = false })
        }
    }
}

// ====================================================================== Chromecast

/** «Escuchar en»: el PC y los Chromecast, teles y altavoces de la red. */
@Composable
fun CastButton(tint: Color = TextSub) {
    val cast = com.agomm.music.Casting
    var open by remember { mutableStateOf(false) }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(open) { waited = false; var n = 0; while (open) { cast.find(); if (++n == 2) waited = true; kotlinx.coroutines.delay(1500) } }
    Box {
        HoverIcon(Ico.Cast, cast.current?.let { tr("Sonando en ") + it.name } ?: tr("Escuchar en otro aparato"), tint = tint, size = 19.dp, active = cast.active) { open = true }
        DropdownMenu(open, { open = false }, containerColor = MenuColor, border = MenuEdge) {
            Text(tr("Escuchar en"), color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            CastRow(Ico.Computer, tr("Este PC"), !cast.active, "") { cast.disconnect(); open = false }
            cast.devices.forEach { d -> CastRow(Ico.Cast, d.name, cast.current?.id == d.id, if (cast.connecting == d.id) tr("Conectando…") else d.model) { cast.connect(d) } }
            // Los Echo no entienden Google Cast: su única puerta es el Bluetooth
            CastRow(Ico.Bluetooth, tr("Alexa y altavoces Bluetooth"), false, tr("Se conectan en los ajustes de Windows")) { open = false; runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("ms-settings:bluetooth")) } }
            if (cast.devices.isEmpty()) Text(if (waited) tr("No hay ningún Chromecast ni tele con Google Cast en tu red") else tr("Buscando Chromecast, teles y altavoces en tu red…"), color = TextSub, fontSize = 13.sp, modifier = Modifier.width(280.dp).padding(horizontal = 16.dp, vertical = 10.dp))
        }
    }
}

@Composable
private fun CastRow(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, on: Boolean, detail: String, onClick: () -> Unit) = DropdownMenuItem(
    {
        Column(Modifier.width(230.dp)) {
            Text(name, color = if (on) Green else TextMain, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (on || detail.isNotEmpty()) Text(if (on) tr("Sonando aquí") else detail, color = if (on) Green else TextSub, fontSize = 12.sp, maxLines = 1)
        }
    }, onClick, leadingIcon = { Icon(icon, null, tint = if (on) Green else TextSub, modifier = Modifier.size(22.dp)) }
)

// ====================================================================== Ecualizador

@Composable
fun EqualizerDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MenuColor,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Ecualizador"), color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Switch(Equalizer.enabled, { Equalizer.changeEnabled(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
            }
        },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Equalizer.presets.keys.forEach { name ->
                        val sel = Equalizer.preset == name
                        Text(
                            tr(name), color = if (sel) Color.Black else TextMain, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Green else Color.White.copy(alpha = 0.1f))
                                .clickable { Equalizer.choose(name); if (!Equalizer.enabled) Equalizer.changeEnabled(true) }.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).clickable { Equalizer.changePerDevice(!Equalizer.perDevice) }.padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Uno para cada altavoz"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        val name = Equalizer.output?.name.orEmpty()
                        Text(if (Equalizer.perDevice && name.isNotEmpty()) tr("Este es el de: {0}", name) else tr("Los altavoces y los cascos, cada uno con el suyo"), color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    Switch(Equalizer.perDevice, { Equalizer.changePerDevice(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
                }
                Spacer(Modifier.height(16.dp))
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Listo"), color = Green, fontWeight = FontWeight.Bold) } }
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
    var link by remember { mutableStateOf(Nav.importLink ?: Nav.pastedLink?.also { Nav.pastedLink = null } ?: SharedPlaylist.readClipboard()?.takeIf { Importer.canImport(it) } ?: "") }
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
                if (text == null) PlaylistImportResult.Failure(tr("No se ha podido leer el archivo"))
                else com.agomm.music.SpotifyImporter.importCsv(text, file.name) { d, t, _ -> scope.launch { progress = d to t } }
            } else Importer.import(link) { d, t -> scope.launch { progress = d to t } }
            busy = false
            when (r) {
                is PlaylistImportResult.Success -> {
                    val had = LibraryStore.alreadyImported(r.title, r.songs, if (file == null) link else "")
                    val id = had?.id ?: LibraryStore.createPlaylist(r.title)
                    val new = LibraryStore.addManyToPlaylist(id, r.songs)
                    if (file == null) com.agomm.music.Origins.set(LibraryStore.cloudId(id), link)
                    Nav.toast(when {
                        had == null -> tr("Importada «{0}» · {1}", r.title, songsLabel(r.songs.size)) + (r.note?.let { " · $it" } ?: "")
                        new == 0 -> tr("Ya tenías «{0}» y está al día", had.name)
                        else -> tr("Ya tenías «{0}»: añadidas {1}", had.name, songsLabel(new))
                    })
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
        containerColor = MenuColor,
        title = { Text(tr("Importar playlist"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(520.dp)) {
                Text(tr("Pega el enlace de una playlist o disco de Spotify, Deezer o Apple Music, una playlist de YouTube / YouTube Music o una playlist compartida desde AgommMusic."), color = TextSub, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        link, { link = it; csv = null; error = null }, singleLine = true, enabled = !busy,
                        placeholder = { Text("https://open.spotify.com/playlist/…") },
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, focusedBorderColor = Green, cursorColor = Green),
                        modifier = Modifier.weight(1f).typing()
                    )
                    HoverIcon(Ico.ContentPaste, tr("Pegar")) { SharedPlaylist.readClipboard()?.let { link = it.trim(); csv = null } }
                }
                Text(com.agomm.music.SpotifyImporter.FULL_IMPORT_HINT, color = TextSub, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                // Desde la cuenta de Spotify: Me gusta y listas privadas, eligiendo cuáles
                if (!busy) Row(
                    Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Green)
                        .clickable { onDismiss(); Nav.showSpotifyAccount = true }.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ico.GraphicEq, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Importar desde mi cuenta de Spotify"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                if (!busy) Row(
                    Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f))
                        .clickable { onDismiss(); Nav.showYtAccount = true }.padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ico.QueueMusic, null, tint = Color(0xFFFF6B62), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Importar desde YouTube Music"), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                if (!busy) Text(
                    tr("¿Tienes un archivo .csv de AgommMusic o de Exportify? Elígelo aquí"), color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(6.dp)).clickable {
                        javax.swing.SwingUtilities.invokeLater {
                            val chooser = javax.swing.JFileChooser(java.io.File(System.getProperty("user.home"), "Downloads")).apply {
                                dialogTitle = tr("Elige el archivo")
                                fileFilter = javax.swing.filechooser.FileNameExtensionFilter(tr("Archivo de una playlist (.csv)"), "csv")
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
                    Text(tr("Buscando canciones… {0} de {1}", d, t), color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
                error?.let { Text(it, color = Color(0xFFE35A5A), fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && link.isNotBlank(), onClick = start) { Text(if (busy) tr("Importando…") else tr("Importar"), color = Green, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { if (!busy) TextButton(onClick = onDismiss) { Text(tr("Cancelar"), color = TextMain) } }
    )
}

// ====================================================================== Tu resumen

@Suppress("unused") private val keepAlign = TextAlign.Center
@Suppress("unused") private val keepHeight = Modifier.heightIn(max = 1.dp)
@Suppress("unused") private fun keepDownloads() = Downloads.ids


/** Atajos de teclado (F1). */
@Composable
fun ShortcutsDialog(onDismiss: () -> Unit) {
    val list = listOf(
        tr("Espacio") to tr("Reproducir / pausa"),
        "Ctrl + → / ←" to tr("Siguiente / anterior"),
        tr("Ctrl + ↑ / ↓") to tr("Subir / bajar volumen"),
        tr("Mayús + → / ←") to tr("Adelantar / atrasar 10 segundos"),
        "Ctrl + M" to tr("Silenciar"),
        "Ctrl + S" to tr("Aleatorio"),
        "Ctrl + R" to tr("Repetir"),
        "Ctrl + G" to tr("Me gusta"),
        "Ctrl + L" to tr("Buscar"),
        "Ctrl + K" to tr("Ir rápido a lo que sea: música o secciones"),
        "Ctrl + J" to tr("Hablar con el asistente"),
        "Ctrl + Alt + J" to tr("Lo mismo, desde cualquier programa"),
        "Ctrl + F" to tr("Pantalla completa"),
        "Ctrl + D" to tr("Letra en el escritorio, encima de cualquier programa"),
        "Ctrl + Z" to tr("Deshacer, mientras se ve el aviso"),
        tr("Ctrl + clic / Mayús + clic") to tr("Elegir varias canciones de una lista"),
        "Ctrl + A" to tr("Elegir todas las de la lista"),
        "Esc" to tr("Salir de pantalla completa o dejar de elegir"),
        "Alt + ← / →" to tr("Atrás / adelante"),
        "F1" to tr("Ver estos atajos")
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MenuColor,
        title = { Text(tr("Atajos de teclado"), color = TextMain, fontWeight = FontWeight.Bold) },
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Cerrar"), color = Green, fontWeight = FontWeight.Bold) } }
    )
}


/** "A continuación" dentro de la pantalla completa. */
@Composable
internal fun UpNext() {
    val q = Player.queue
    val idx = Player.index
    val upcoming = q.drop(idx + 1).take(60)
    if (upcoming.isEmpty()) {
        Text(tr("No hay más canciones en la cola. Al acabar seguirán otras parecidas."), color = TextMain.copy(alpha = 0.7f), fontSize = 18.sp, modifier = Modifier.padding(32.dp))
        return
    }
    val qState = androidx.compose.foundation.lazy.rememberLazyListState()
    WithScrollbar(qState, Modifier.fillMaxSize()) {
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
                                    Icon(Ico.AutoAwesome, tr("Recomendada"), tint = Green, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                ArtistLink(s.artist, TextMain.copy(alpha = 0.7f), 14.sp, s.id) { Nav.nowPlaying = false }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Artista de la canción: foto grande, populares y botón a su página. */
@Composable
internal fun ArtistPanel(song: Song) {
    val name = primaryArtist(song.artist)
    val artist by produceState<com.agomm.music.RelatedArtist?>(null, name) { value = com.agomm.music.YouTubeMusic.searchArtists(name).firstOrNull() }
    val page by produceState<com.agomm.music.YouTubeMusic.ArtistPage?>(null, artist?.channelId) {
        artist?.channelId?.let { value = com.agomm.music.YouTubeMusic.artistPage(it) }
    }
    val artistScroll = androidx.compose.foundation.rememberScrollState()
    WithScrollbar(artistScroll, Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().smoothVerticalScroll(artistScroll)) {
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
                    PillButton(tr("Ver artista")) { Nav.nowPlaying = false; Nav.go(Screen.ArtistView(a.channelId, a.name)) }
                    Spacer(Modifier.width(10.dp))
                    val following = com.agomm.music.Followed.isFollowing(a.channelId)
                    PillButton(if (following) tr("Siguiendo") else tr("Seguir"), filled = false) { com.agomm.music.Followed.toggle(a) }
                }
            }
            val top = page?.topSongs.orEmpty().take(5)
            if (top.isNotEmpty()) {
                Text(tr("Populares"), color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                top.forEachIndexed { i, s ->
                    Box(Modifier.padding(horizontal = 8.dp)) { SongRow(s, i + 1, onPlay = { Player.play(top, i, source = name) }) }
                }
            }
        }
    }
}
