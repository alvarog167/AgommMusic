package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.KeepNew
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Smart
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.Taste
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Las canciones de una playlist inteligente, ahora. Lee toda la biblioteca: fuera del hilo principal. */
internal fun smartSongs(r: Smart.Rule, db: PlaylistDatabaseHelper): List<Song> = Smart.songs(r, smartStock(db), Taste::trackKey)
private fun smartStock(db: PlaylistDatabaseHelper): Smart.Stock { val all = db.getAllPlaylists(); val uids = db.uids(all.map { it.id }); return Smart.Stock(db.getLikedSongs(), all.mapNotNull { p -> uids[p.id]?.let { it to db.getSongsForPlaylist(p.id) } }.toMap(), db.heard()) }

@Composable
internal fun SmartCover(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp), iconSize: Dp = 24.dp) =
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(Color(0xFF5B3FD6), Color(0xFF2BA6A0)))), Alignment.Center) { Icon(Ico.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(iconSize)) }

/** Crear una playlist inteligente o cambiar sus reglas. Abajo se ve cuántas canciones saldrían. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SmartSheet(first: Smart.Rule, library: LibraryState, onDismiss: () -> Unit, notify: (String, (() -> Unit)?) -> Unit, onSaved: (Smart.Rule) -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    val isNew = remember { Smart.get(first.id) == null }
    var rule by remember { mutableStateOf(first) }
    val list = Smart.keep(first.id)
    val stock by produceState<Smart.Stock?>(null) { value = withContext(Dispatchers.IO) { smartStock(library.db) } }
    val count by produceState<Int?>(null, stock, rule.copy(name = "")) { val s = stock ?: return@produceState; delay(120); value = withContext(Dispatchers.Default) { Smart.songs(rule, s, Taste::trackKey).size } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(if (isNew) tr("Playlist inteligente") else tr("Cambiar las reglas"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(tr("Se llena sola con tu música y cambia con lo que escuchas."), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            SmartForm(rule, isNew, library.playlists.mapNotNull { p -> library.uids[p.id]?.let { it to p.name } }, SpotifyGreen, Modifier) { rule = it }
            // Al azar trae otras cada día: el móvil se llenaría solo
            if (!isNew && rule.by != Smart.By.RANDOM) Box(Modifier.padding(top = 20.dp)) { KeepLine(list in KeepNew.on) { on -> val s = stock ?: return@KeepLine; keepList(list, Smart.songs(rule, s, Taste::trackKey), on) { notify(it, null) } } }
            if (!isNew) Line(Ico.Delete, tr("Borrar playlist"), Color(0xFFE35A5A)) { dismiss { Smart.remove(first.id); notify(tr("«{0}» borrada", first.name)) { Smart.save(first) } } }
            Spacer(Modifier.height(16.dp))
        }
        val ready = rule.name.isNotBlank()
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(count?.let { if (it == 0) tr("Ahora no saldría ninguna") else tr("Ahora mismo: {0}", songsLabel(it)) }.orEmpty(), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
            Text(
                if (isNew) tr("Crear") else tr("Guardar"), color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.alpha(if (ready) 1f else .4f).clip(RoundedCornerShape(50)).background(SpotifyGreen).then(if (ready) Modifier.bounceClick(0.95f) { dismiss { if (rule.by == Smart.By.RANDOM) KeepNew.stop(list); Smart.save(rule); onSaved(rule) } } else Modifier).padding(horizontal = 28.dp, vertical = 12.dp)
            )
        }
    }
}

