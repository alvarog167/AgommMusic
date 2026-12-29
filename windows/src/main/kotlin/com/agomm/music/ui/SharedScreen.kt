package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Account
import com.agomm.music.Curated
import com.agomm.music.PlaylistShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Playlist abierta desde un enlace: verla, guardarla y (con la invitación) unirse para colaborar. */
@Composable
fun SharedPlaylistScreen(id: String, key: String?) {
    var data by remember(id) { mutableStateOf<PlaylistShare.Shared?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var joining by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        val r = withContext(Dispatchers.IO) { PlaylistShare.fetch(id) }
        if (r == null) failed = true else data = r
    }
    val d = data
    when {
        failed -> Text(tr("Esta playlist ya no está compartida o no hay conexión"), color = TextSub, modifier = Modifier.padding(32.dp))
        d == null -> Text(tr("Abriendo la playlist…"), color = TextSub, modifier = Modifier.padding(32.dp))
        else -> Column(Modifier.fillMaxSize()) {
            val name = d.name; val songs = d.songs
            if (key != null) Row(
                Modifier.fillMaxWidth().background(Color(0xFF2E77D0)).padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Te invitan a colaborar en «{0}»", name), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(tr("Se añadirá a tu biblioteca y podrás añadir y quitar canciones. Lo que cambie uno lo veis todos."), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                }
                Spacer(Modifier.width(16.dp))
                PillButton(if (joining) tr("Uniéndote…") else tr("Unirme")) {
                    if (joining) return@PillButton
                    if (Account.email == null) { Nav.toast(tr("Inicia sesión para colaborar")); return@PillButton }
                    joining = true
                    Thread {
                        val r = runCatching { PlaylistShare.join(id, key) }
                        javax.swing.SwingUtilities.invokeLater {
                            joining = false
                            r.onSuccess { pid -> Nav.go(Screen.PlaylistView(pid)); Nav.toast(tr("«{0}» ya está en tu biblioteca: añade lo que quieras", name)) }
                                .onFailure { Nav.toast(it.message ?: tr("No se ha podido unir")) }
                        }
                    }.start()
                }
            }
            Box(Modifier.weight(1f)) {
                CollectionScreen(
                    name, songs, liked = false, playlistId = null,
                    curated = Curated("share-$id", name, if (d.by.isBlank()) tr("Compartida contigo") else tr("De @{0}", d.by) + " · " + tr("Compartida contigo"), songs, tr("Compartida"), 0xFF2E77D0, songs.firstOrNull()?.thumbnailUrl)
                )
            }
        }
    }
}
