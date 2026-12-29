package com.example.mussicbrave.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Song
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.launch

/** Cuántas frases seguidas caben en la imagen. */
internal const val MOST_LINES = 6

/** Compartir la letra: desde la frase elegida ([all]), se dice cuántas y se ve la imagen antes de mandarla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricShareSheet(song: Song, all: List<String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var count by remember(all) { mutableIntStateOf(minOf(2, all.size)) }
    val lines = all.take(count)
    // La imagen y las frases que lleva: así no se manda la anterior con el texto nuevo
    var ready by remember { mutableStateOf<Pair<Int, ImageBitmap?>?>(null) }
    LaunchedEffect(all, count) { ready = count to ShareCard.lyrics(context, song, lines) }
    var copied by remember(count) { mutableStateOf(false) }

    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 4.dp, bottom = 18.dp).width(214.dp).height(380.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.06f))) {
                Crossfade(ready?.second, label = "letra") { i -> if (i != null) Image(i, tr("La imagen que se comparte"), Modifier.fillMaxSize()) }
            }
            if (all.size > 1) {
                Text(tr("Cuántas frases"), color = SpotifyTextSecondary, fontSize = 13.sp)
                Row(Modifier.padding(top = 8.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..all.size) Box(
                        Modifier.size(44.dp).clip(CircleShape).background(if (n == count) Color.White else Color.White.copy(alpha = 0.1f)).selectable(n == count) { count = n }, Alignment.Center
                    ) { Text("$n", color = if (n == count) Color.Black else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                }
            }
            val done = ready?.first == count
            ShareButton(Ico.Share, if (done) tr("Compartir") else tr("Preparando…"), main = true, Modifier.fillMaxWidth()) {
                if (done) scope.launch { ShareCard.send(context, ready?.second, ShareCard.lyricsText(song, lines), tr("Compartir letra")); dismiss {} }
            }
            ShareButton(if (copied) Ico.Check else Ico.Lyrics, if (copied) tr("Copiado") else tr("Copiar texto"), main = false, Modifier.padding(top = 12.dp, bottom = 16.dp).fillMaxWidth()) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(tr("Compartir letra"), ShareCard.lyricsText(song, lines)))
                copied = true
            }
        }
    }
}
