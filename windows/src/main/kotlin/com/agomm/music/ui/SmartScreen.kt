package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.Curated
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.Smart
import com.agomm.music.Song
import com.agomm.music.Taste
import com.agomm.music.songsLabel
import com.agomm.music.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun smartStock() = Smart.Stock(LibraryStore.liked.toList(), LibraryStore.playlists.mapNotNull { p -> LibraryStore.cloudId(p.id)?.let { it to p.songs } }.toMap(), heard())
/** Las canciones de una playlist inteligente, ahora. */
internal fun smartSongs(r: Smart.Rule): List<Song> = Smart.songs(r, smartStock(), Taste::trackKey)
private fun listName(uid: String) = LibraryStore.localIdOf(uid)?.let(LibraryStore::playlist)?.name

@Composable
internal fun SmartCover(modifier: Modifier = Modifier, iconSize: Dp = 24.dp) =
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF5B3FD6), Color(0xFF2BA6A0)))), Alignment.Center) { Icon(Ico.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(iconSize)) }

/** Una playlist que se llena sola: lo de siempre, con sus reglas en la cabecera. */
@Composable
internal fun SmartScreen(id: String) {
    val rule = Smart.get(id)?.takeIf { com.agomm.music.Extras.version >= 0 }
    if (rule == null) { LaunchedEffect(Unit) { Nav.go(Screen.Home) }; return } // la acabas de borrar, aquí o en otro aparato
    // No cambia mientras se mira, aunque suene algo de ella: al volver a entrar, al día
    val songs by produceState<List<Song>?>(null, rule, LibraryStore.liked.size, LibraryStore.playlists.toList()) { value = withContext(Dispatchers.IO) { smartSongs(rule) } }
    CollectionScreen(rule.name, songs.orEmpty(), liked = false, playlistId = null, curated = Curated("smart-$id", rule.name, Smart.about(rule, ::listName), songs.orEmpty(), "", 0xFF4B3FA8, null))
}

/** Borrarla, con «Deshacer». */
internal fun removeSmart(r: Smart.Rule) { Smart.remove(r.id); if (Nav.screen == Screen.SmartView(r.id)) Nav.go(Screen.Home); Nav.toast(tr("«{0}» borrada", r.name)) { Smart.save(r) } }

@Composable
internal fun SmartMenu(r: Smart.Rule, open: Boolean, onClose: () -> Unit) = DropdownMenu(open, onClose, containerColor = MenuColor, border = MenuEdge) {
    @Composable fun Line(text: String, action: () -> Unit) = DropdownMenuItem({ Text(text, color = TextMain) }, onClick = { onClose(); action() })
    Line(tr("Reproducir")) { smartSongs(r).let { if (it.isEmpty()) Nav.toast(tr("Ahora mismo no hay ninguna")) else Player.play(it, source = r.name) } }
    Line(tr("Cambiar las reglas")) { Nav.smart = r }
    // Al azar trae otras cada día: el disco se llenaría solo
    if (r.by != Smart.By.RANDOM) KeepLine(Smart.keep(r.id), if (open) remember(r) { smartSongs(r) } else emptyList(), onClose)
    Line(tr("Borrar playlist")) { removeSmart(r) }
}

/** Crear una playlist inteligente o cambiar sus reglas. Abajo se ve cuántas canciones saldrían. */
@Composable
internal fun SmartDialog(first: Smart.Rule, onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { SmartPanel(first, onDismiss) }

@Composable
internal fun SmartPanel(first: Smart.Rule, onDismiss: () -> Unit) {
    val isNew = remember { Smart.get(first.id) == null }
    var rule by remember { mutableStateOf(first) }
    val stock by produceState<Smart.Stock?>(null) { value = withContext(Dispatchers.IO) { smartStock() } }
    val count by produceState<Int?>(null, stock, rule.copy(name = "")) { val s = stock ?: return@produceState; delay(120); value = withContext(Dispatchers.Default) { Smart.songs(rule, s, Taste::trackKey).size } }
    Column(Modifier.width(560.dp).heightIn(max = 720.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(24.dp)) {
        Text(if (isNew) tr("Playlist inteligente") else tr("Cambiar las reglas"), color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(tr("Se llena sola con tu música y cambia con lo que escuchas."), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        Column(Modifier.weight(1f, fill = false).smoothVerticalScroll()) {
            SmartForm(rule, isNew, LibraryStore.playlists.mapNotNull { p -> LibraryStore.cloudId(p.id)?.let { it to p.name } }, Green, Modifier.typing()) { rule = it }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(count?.let { if (it == 0) tr("Ahora no saldría ninguna") else tr("Ahora mismo: {0}", songsLabel(it)) }.orEmpty(), color = TextSub, fontSize = 13.sp, modifier = Modifier.weight(1f))
            SmallButton(tr("Cancelar"), onClick = onDismiss)
            SmallButton(if (isNew) tr("Crear") else tr("Guardar"), filled = true) { if (rule.name.isBlank()) Nav.toast(tr("Ponle nombre")) else { if (rule.by == Smart.By.RANDOM) com.agomm.music.KeepNew.stop(Smart.keep(rule.id)); Smart.save(rule); onDismiss(); Nav.go(Screen.SmartView(rule.id)) } }
        }
    }
}
