package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.AccountSync
import com.example.mussicbrave.CloudAccount
import com.example.mussicbrave.SharedPlaylist
import com.example.mussicbrave.Song
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.launch

/** Compartir una playlist: se ve la imagen que se va a mandar, y se manda con su enlace. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
    val image by produceState<ImageBitmap?>(null, name, songs) { value = ShareCard.playlist(context, name, songs) }
    var links by remember { mutableStateOf<AccountSync.ShareLinks?>(null) }
    var loading by remember { mutableStateOf(CloudAccount.email != null) }
    LaunchedEffect(playlistId) {
        if (!loading) return@LaunchedEffect
        links = if (playlistId != null) AccountSync.shareLinks(context, playlistId) else AccountSync.shareList(name, songs)
        loading = false
        // La imagen que saldrá en WhatsApp al mandar el enlace
        links?.let { l -> ShareCard.playlistPreview(context, name, songs)?.let { AccountSync.sharePreview(l.url, it) } }
    }
    // Sin conexión con la cuenta queda el enlace de YouTube de siempre
    val text = links?.let { tr("🎵 Escucha «{0}» en AgommMusic ({1}):\n{2}", name, songsLabel(songs.size), it.url) } ?: SharedPlaylist.shareText(name, songs)
    val collabText = links?.collabUrl?.let { tr("🤝 Te invito a mi playlist «{0}» en AgommMusic: añade las canciones que quieras.\n{1}", name, it) }
    var copied by remember { mutableStateOf(false) }

    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        links?.let { l -> SendRow(tr("Mandar a un amigo"), Modifier.padding(bottom = 14.dp)) { f -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mussicbrave.Friends.sendList(listOf(f), name, songs.size, l.url) } } }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 4.dp, bottom = 22.dp).width(214.dp).height(380.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                Crossfade(image) { i ->
                    if (i != null) Image(i, tr("La imagen que se comparte"), Modifier.fillMaxSize())
                    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(28.dp)) }
                }
            }
            ShareButton(Ico.Share, if (loading) tr("Preparando…") else tr("Compartir"), main = true, Modifier.fillMaxWidth()) {
                if (!loading) scope.launch { ShareCard.send(context, image, text, tr("Compartir playlist")); dismiss {} }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShareButton(if (copied) Ico.Check else Ico.Link, if (copied) tr("Copiado") else tr("Copiar enlace"), main = false, Modifier.weight(1f)) {
                    if (loading) return@ShareButton
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(tr("Playlist de AgommMusic"), text))
                    onCopied(text)
                    copied = true
                }
                // Colaborar: quien lo abra (con cuenta) podrá añadir y quitar canciones
                if (collabText != null) ShareButton(Ico.GroupAdd, tr("Colaborar"), main = false, Modifier.weight(1f)) {
                    onCopied(collabText)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, collabText), tr("Invitar a colaborar")))
                }
            }
            Text(
                if (loading || links != null) tr("Con la app se abre directamente en ella. Sin la app, se ve en una página web.") else tr("Ahora no hay conexión con tu cuenta: el enlace se abre en YouTube."),
                color = SpotifyTextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 20.dp)
            )
        }
    }
}

@Composable
internal fun ShareButton(icon: ImageVector, label: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(52.dp).clip(RoundedCornerShape(50)).background(if (main) SpotifyGreen else Color.White.copy(alpha = 0.1f)).bounceClick(0.96f, onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (main) Color.Black else Color.White, modifier = Modifier.size(20.dp))
        Text(label, color = if (main) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, modifier = Modifier.padding(start = 9.dp))
    }
}
