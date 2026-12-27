package com.example.mussicbrave.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.LibraryCleaner
import com.example.mussicbrave.LibraryCleaner.Gone
import com.example.mussicbrave.LibraryCleaner.Repeated
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.OfflineDownloads
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Limpiar la biblioteca: mira, enseña lo que ha encontrado y cambia solo lo que se deje marcado. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanLibrarySheet(library: LibraryState, onDone: (String) -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    var seen by remember { mutableStateOf(0 to 0) }
    val report by produceState<LibraryCleaner.Report?>(null) {
        val shelves = library.playlists.map { LibraryCleaner.Shelf(it.id, it.name, library.songsOf(it.id)) } + LibraryCleaner.Shelf(null, tr("Tus me gusta"), library.liked)
        value = LibraryCleaner.look(shelves, OfflineDownloads::isDownloaded, library::isLiked, { q -> YouTubeMusic.searchSongs(q).map { it.song } }) { a, b -> seen = a to b }
    }
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    Column(Modifier.fillMaxSize()) {
        Text(tr("Limpiar la biblioteca"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        val r = report
        if (r == null) Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            LinearProgressIndicator({ if (seen.second == 0) 0f else seen.first.toFloat() / seen.second }, Modifier.fillMaxWidth(), color = SpotifyGreen, trackColor = Color.White.copy(alpha = 0.12f))
            Text(if (seen.first < seen.second || seen.second == 0) tr("Mirando tus canciones… {0} de {1}", seen.first, seen.second) else tr("Buscando con qué cambiarlas…"), color = SpotifyTextSecondary, fontSize = 14.sp)
        } else {
            // Marcado de primeras, menos lo que se perdería sin nada a cambio
            val chosen = remember(r) { mutableStateListOf<Any>().apply { addAll(r.repeated); addAll(r.gone.filter { it.other != null }) } }
            val flip = { x: Any -> if (!chosen.remove(x)) chosen.add(x); Unit }
            LazyColumn(Modifier.weight(1f)) {
                if (r.repeated.isEmpty() && r.gone.isEmpty()) item {
                    Column(Modifier.fillParentMaxSize().padding(32.dp), Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        Icon(Ico.CheckCircle, null, tint = SpotifyGreen, modifier = Modifier.size(56.dp))
                        Text(if (r.unchecked == 0) tr("Todo en orden") else tr("No hay repetidas"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (r.unchecked > 0) item { Note(tr("{0} canciones no se han podido mirar: YouTube no contesta. Prueba más tarde.", r.unchecked)) }
                if (r.gone.isNotEmpty()) item { Head(tr("Ya no se pueden escuchar ({0})", r.gone.size)) }
                items(r.gone) { g: Gone -> Line(g.song, if (g.other != null) tr("Se cambia por otra versión que sí suena") else tr("No hay otra versión: si la marcas, se quita"), g in chosen) { flip(g) } }
                if (r.repeated.isNotEmpty()) item { Head(tr("Repetidas ({0})", r.repeated.size)) }
                items(r.repeated) { x: Repeated -> Line(x.extra, tr("Está dos veces en {0}", x.shelf.name), x in chosen) { flip(x) } }
            }
            if (r.repeated.isNotEmpty() || r.gone.isNotEmpty()) Button(
                onClick = {
                    val n = chosen.size
                    library.clean(chosen.filterIsInstance<Repeated>(), chosen.filterIsInstance<Gone>())
                    dismiss { onDone(if (n == 1) tr("1 canción arreglada") else tr("{0} canciones arregladas", n)) }
                },
                enabled = chosen.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).height(50.dp)
            ) { Text(tr("Limpiar ({0})", chosen.size), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun Head(text: String) = Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp))

@Composable
private fun Note(text: String) = Text(text, color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))

@Composable
private fun Line(song: Song, what: String, on: Boolean, onFlip: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onFlip).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Artwork(song.thumbnailUrl, Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Text(song.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(song.artist, color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(what, color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Checkbox(on, { onFlip() }, colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = Color.Black, uncheckedColor = SpotifyTextSecondary))
}
