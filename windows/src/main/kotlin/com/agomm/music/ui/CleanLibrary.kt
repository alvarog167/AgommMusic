package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.*
import com.agomm.music.LibraryCleaner.Gone
import com.agomm.music.LibraryCleaner.Repeated

/** Limpiar la biblioteca: mira, enseña lo que ha encontrado y cambia solo lo que se deje marcado. */
@Composable
fun CleanLibraryDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties()) {
    var seen by remember { mutableStateOf(0 to 0) }
    val report by produceState<LibraryCleaner.Report?>(null) {
        val shelves = LibraryStore.playlists.map { LibraryCleaner.Shelf(it.id, it.name, it.songs) } + LibraryCleaner.Shelf(null, tr("Tus me gusta"), LibraryStore.liked)
        value = LibraryCleaner.look(shelves, { it in Downloads.ids }, LibraryStore::isLiked, { q -> YouTubeMusic.searchSongs(q, 6).map { it.song } }) { a, b -> seen = a to b }
    }
    val r = report
    Column(Modifier.width(560.dp).then(if (r == null || r.gone.isEmpty() && r.repeated.isEmpty()) Modifier else Modifier.height(600.dp)).clip(RoundedCornerShape(20.dp)).background(MenuColor).padding(vertical = 22.dp)) {
        Text(tr("Limpiar la biblioteca"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 24.dp))
        if (r == null) {
            Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(14.dp)) {
                LinearProgressIndicator({ if (seen.second == 0) 0f else seen.first.toFloat() / seen.second }, Modifier.fillMaxWidth(), color = Green, trackColor = Color.White.copy(alpha = 0.12f))
                Text(if (seen.first < seen.second || seen.second == 0) tr("Mirando tus canciones… {0} de {1}", seen.first, seen.second) else tr("Buscando con qué cambiarlas…"), color = TextSub, fontSize = 14.sp)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.End) { SmallButton(tr("Cancelar"), onClick = onDismiss) }
            return@Column
        }
        // Marcado de primeras, menos lo que se perdería sin nada a cambio
        val chosen = remember(r) { mutableStateListOf<Any>().apply { addAll(r.repeated); addAll(r.gone.filter { it.other != null }) } }
        val flip = { x: Any -> if (!chosen.remove(x)) chosen.add(x); Unit }
        val nothing = r.gone.isEmpty() && r.repeated.isEmpty()
        if (nothing) Text(if (r.unchecked == 0) tr("Todo en orden") else tr("No hay repetidas"), color = TextMain, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp))
        if (r.unchecked > 0) Text(tr("{0} canciones no se han podido mirar: YouTube no contesta. Prueba más tarde.", r.unchecked), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        if (!nothing) {
            val list = rememberLazyListState()
            WithScrollbar(list, Modifier.weight(1f).padding(vertical = 8.dp)) {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp), list) {
                    if (r.gone.isNotEmpty()) item { Head(tr("Ya no se pueden escuchar ({0})", r.gone.size)) }
                    items(r.gone) { g: Gone -> Line(g.song, if (g.other != null) tr("Se cambia por otra versión que sí suena") else tr("No hay otra versión: si la marcas, se quita"), g in chosen) { flip(g) } }
                    if (r.repeated.isNotEmpty()) item { Head(tr("Repetidas ({0})", r.repeated.size)) }
                    items(r.repeated) { x: Repeated -> Line(x.extra, tr("Está dos veces en {0}", x.shelf.name), x in chosen) { flip(x) } }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(10.dp, Alignment.End)) {
            SmallButton(if (nothing) tr("Cerrar") else tr("Cancelar"), onClick = onDismiss)
            if (!nothing) SmallButton(tr("Limpiar ({0})", chosen.size), filled = true) {
                val n = chosen.size
                if (n > 0) {
                    LibraryStore.clean(chosen.filterIsInstance<Repeated>(), chosen.filterIsInstance<Gone>())
                    Nav.toast(if (n == 1) tr("1 canción arreglada") else tr("{0} canciones arregladas", n))
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun Head(text: String) = Text(text, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 6.dp))

@Composable
private fun Line(song: Song, what: String, on: Boolean, onFlip: () -> Unit) = HoverRow(Modifier.fillMaxWidth(), onClick = onFlip) {
    Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(song.thumbnailUrl, Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title + " · " + song.artist, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(what, color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Checkbox(on, { onFlip() }, colors = CheckboxDefaults.colors(checkedColor = Green, checkmarkColor = Color.Black, uncheckedColor = TextSub))
    }
}
