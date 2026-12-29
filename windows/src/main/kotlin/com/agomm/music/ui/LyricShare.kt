package com.agomm.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.agomm.music.Lyrics
import com.agomm.music.Player
import com.agomm.music.SharedPlaylist
import com.agomm.music.Song
import com.agomm.music.SongLink
import com.agomm.music.tr

/** Un trozo de letra para compartir: las frases que quedan desde la elegida. */
class LyricBit(val song: Song, val lines: List<String>)

/** Desde esa frase de la letra (sin contar las vacías). */
fun shareLyric(song: Song, l: Lyrics, from: Int) {
    val lines = l.synced.drop(from.coerceAtLeast(0)).map { it.text }.filter { it.isNotBlank() }.take(MOST)
    if (lines.isNotEmpty()) Nav.lyric = LyricBit(song, lines)
}

/** La que se está cantando. */
fun shareLyricNow(song: Song, l: Lyrics) = shareLyric(song, l, l.currentIndex(Player.positionMs))

/** Clic derecho, para lo que en el móvil es mantener pulsado. */
fun Modifier.onSecondary(f: (() -> Unit)?): Modifier = if (f == null) this else pointerInput(f) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Main)
            if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) { e.changes.forEach { it.consume() }; f() }
        }
    }
}

private const val MOST = 6

/** Compartir la letra: se elige cuántas frases y se copia la imagen o el texto. */
@Composable
fun LyricShareDialog(what: LyricBit, onDismiss: () -> Unit) = Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
    var count by remember(what) { mutableIntStateOf(minOf(2, what.lines.size)) }
    val lines = what.lines.take(count)
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(what, count) { image = ShareImages.lyrics(what.song, lines) }
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(234.dp, 416.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f))) { Crossfade(image) { i -> if (i != null) Image(i, null, Modifier.fillMaxSize()) } }
        Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(what.song.title, color = Color.White, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(what.song.artist, color = TextSub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (what.lines.size > 1) {
                Text(tr("Cuántas frases"), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (n in 1..what.lines.size) Box(
                        Modifier.size(34.dp).clip(CircleShape).background(if (n == count) Color.White else Color.White.copy(alpha = 0.1f)).clickable { count = n }, Alignment.Center
                    ) { Text("$n", color = if (n == count) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            ShareButton(Ico.Image, tr("Copiar imagen"), true) { image?.let { ShareImages.copy(it); Nav.toast(tr("Imagen copiada: pégala en el chat")); onDismiss() } }
            ShareButton(Ico.Lyrics, tr("Copiar texto"), false) {
                SharedPlaylist.copyToClipboard("«${lines.joinToString("\n")}»\n${what.song.title} · ${what.song.artist}\n${SongLink.of(what.song)}")
                Nav.toast(tr("Letra copiada: pégala donde quieras")); onDismiss()
            }
        }
    }
}
