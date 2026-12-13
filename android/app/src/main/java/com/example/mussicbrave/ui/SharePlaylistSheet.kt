package com.example.mussicbrave.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.SharedPlaylist
import com.example.mussicbrave.Song
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.rememberDominantColor
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.launch

/**
 * Compartir una playlist (como la hoja de compartir de Spotify): vista previa de la tarjeta,
 * "Copiar enlace", "Compartir" (imagen + enlace + instrucciones) y una mini guía para quien la recibe.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePlaylistSheet(
    name: String,
    songs: List<Song>,
    playlistId: Long? = null,
    onCopied: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val covers = remember(songs) { songs.map { it.thumbnailUrl }.distinct().take(4) }
    val accent = rememberDominantColor(covers.firstOrNull(), Color(0xFF3A2A6E))
    // Playlist de tu cuenta: enlace de AgommMusic (y otro para colaborar). Si no, el de YouTube de siempre.
    var links by remember { mutableStateOf<com.example.mussicbrave.AccountSync.ShareLinks?>(null) }
    var loadingLinks by remember { mutableStateOf(playlistId != null && com.example.mussicbrave.CloudAccount.email != null) }
    androidx.compose.runtime.LaunchedEffect(playlistId) {
        if (loadingLinks && playlistId != null) {
            links = com.example.mussicbrave.AccountSync.shareLinks(context, playlistId)
            loadingLinks = false
        }
    }
    val oldText = remember(name, songs) { SharedPlaylist.shareText(name, songs) }
    val oldLink = remember(name, songs) { SharedPlaylist.buildLink(name, songs) }
    val text = links?.let { "🎵 Escucha mi playlist «$name» en AgommMusic (${songsLabel(songs.size)}):\n${it.url}" } ?: oldText
    val link = links?.url ?: oldLink
    val collabText = links?.collabUrl?.let { "🤝 Te invito a mi playlist «$name» en AgommMusic: añade las canciones que quieras.\n$it" }
    var copied by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }

    SpotifySheet(onDismiss) { dismiss ->
        Text(
            "Compartir playlist",
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )

        // Vista previa de la tarjeta que se envía
        Column(
            Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(accent, Color(0xFF121212))))
                .padding(vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MosaicCover(covers, Modifier.size(150.dp), RoundedCornerShape(8.dp))
            Spacer(Modifier.height(14.dp))
            Text(name, color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp))
            Text("${songsLabel(songs.size)} · Playlist", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(SpotifyGreen))
                Spacer(Modifier.width(6.dp))
                Text("AgommMusic", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Acciones
        Row(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShareButton(
                icon = if (copied) Icons.Default.Check else Icons.Default.Link,
                label = if (loadingLinks) "Preparando…" else if (copied) "¡Copiado!" else "Copiar enlace",
                highlighted = copied,
                modifier = Modifier.weight(1f)
            ) {
                if (loadingLinks) return@ShareButton
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("Playlist de AgommMusic", text))
                onCopied(text)
                copied = true
            }
            ShareButton(
                icon = Icons.Default.Share,
                label = if (preparing) "Preparando…" else "Compartir",
                highlighted = true,
                modifier = Modifier.weight(1f)
            ) {
                if (preparing || loadingLinks) return@ShareButton
                preparing = true
                scope.launch {
                    val uri = ShareCard.playlistCardUri(context, name, songs)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        putExtra(Intent.EXTRA_TEXT, text)
                        if (uri != null) {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } else {
                            type = "text/plain"
                        }
                    }
                    preparing = false
                    dismiss { context.startActivity(Intent.createChooser(intent, "Compartir playlist")) }
                }
            }
        }

        // Colaborar: quien lo abra (con cuenta) podrá añadir y quitar canciones
        if (collabText != null) {
            ShareButton(
                icon = Icons.Default.GroupAdd,
                label = "Invitar a colaborar",
                highlighted = false,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).fillMaxWidth()
            ) {
                onCopied(collabText)
                val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, collabText) }
                context.startActivity(Intent.createChooser(intent, "Invitar a colaborar"))
            }
        }

        // Mini guía para quien la recibe
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .padding(16.dp)
        ) {
            Text("¿Cómo la abre tu amigo?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            if (links != null) {
                Step(1, "Toca el enlace: se abre en AgommMusic y puede escucharla o guardarla.")
                Step(2, "Si no tiene la app, ve la playlist en una página web.")
                if (collabText != null) Step(3, "Con «Invitar a colaborar», además puede añadir y quitar canciones (necesita cuenta). Lo que cambie uno lo veis todos.")
            } else {
            Step(1, "Necesita tener AgommMusic instalada.")
            Step(2, "En WhatsApp, que mantenga pulsado tu mensaje → Copiar y abra AgommMusic: le saldrá «Playlist copiada · Abrir».")
            Step(3, "O desde WhatsApp: Compartir → AgommMusic, y se abre directamente.")
            }
            Spacer(Modifier.height(6.dp))
            if (links == null) Text(
                "Sin la app, el enlace se abre en YouTube con las canciones.",
                color = SpotifyTextSecondary,
                fontSize = 12.sp
            )
        }
        Text(
            link.take(70) + if (link.length > 70) "…" else "",
            color = SpotifyTextSecondary.copy(alpha = 0.6f),
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
    }
}

@Composable
private fun ShareButton(icon: ImageVector, label: String, highlighted: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(50))
            .background(if (highlighted) SpotifyGreen else Color.White.copy(alpha = 0.1f))
            .bounceClick(0.95f, onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (highlighted) Color.Black else Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (highlighted) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(SpotifyGreen),
            contentAlignment = Alignment.Center
        ) {
            Text("$number", color = Color.Black, fontWeight = FontWeight.Black, fontSize = 12.sp)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
    }
}
