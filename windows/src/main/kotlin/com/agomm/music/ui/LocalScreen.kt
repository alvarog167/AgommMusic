package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Curated
import com.agomm.music.LocalMusic
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.SpotifyImporter
import com.agomm.music.YouTubeMusic
import com.agomm.music.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser

@Composable
internal fun LocalCover(modifier: Modifier = Modifier, iconSize: Dp = 24.dp) =
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFFB3541E), Color(0xFF6A3BA8)))), Alignment.Center) { Icon(Ico.MusicNote, null, tint = Color.White, modifier = Modifier.size(iconSize)) }

/** Tus archivos de música: los de la carpeta elegida. */
@Composable
internal fun LocalScreen() {
    LaunchedEffect(LocalMusic.folder) { withContext(Dispatchers.IO) { LocalMusic.load() } }
    val songs = LocalMusic.songs
    if (LocalMusic.folder != null && songs?.isEmpty() != true) CollectionScreen(
        tr("Música de este PC"), songs.orEmpty(), liked = false, playlistId = null,
        curated = Curated("files-", tr("Música de este PC"), tr("Archivos que solo están aquí"), songs.orEmpty(), "", 0xFF7A4A1E, null)
    )
    else Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Icon(Ico.FolderOpen, null, tint = TextSub, modifier = Modifier.size(56.dp))
        BigTitle(tr("Música de este PC"), 32, 1)
        Text(
            if (LocalMusic.folder == null) tr("Elige la carpeta donde tienes tu música y sonará aquí con todo lo demás. Los archivos no se mueven ni se cambian.")
            else tr("En esa carpeta no hay música que podamos abrir. Valen MP3, M4A, WAV y AIFF."), color = TextSub, fontSize = 15.sp
        )
        PillButton(tr("Elegir carpeta"), filled = true) { chooseMusic() }
    }
}

internal fun chooseMusic() = javax.swing.SwingUtilities.invokeLater {
    val chooser = JFileChooser(LocalMusic.folder ?: File(System.getProperty("user.home"), "Music")).apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = tr("Elige la carpeta de tu música")
    }
    if (chooser.showDialog(null, tr("Usar esta carpeta")) == JFileChooser.APPROVE_OPTION) { LocalMusic.choose(chooser.selectedFile); Nav.go(Screen.Files) }
}

/** Dejar de mirar la carpeta, con «Deshacer». Los archivos siguen donde estaban. */
internal fun forgetMusic() { val was = LocalMusic.folder; LocalMusic.choose(null); if (Nav.screen == Screen.Files) Nav.go(Screen.Home); Nav.toast(tr("Quitada de la aplicación. Los archivos siguen en su carpeta.")) { LocalMusic.choose(was) } }

internal fun localToast() = Nav.toast(tr("Es un archivo de este PC: búscala en internet para guardarla"))

/** Qué se puede hacer con una canción que es un archivo. */
@Composable
internal fun LocalMenu(song: Song, expanded: Boolean, scope: CoroutineScope, onDismiss: () -> Unit) = DropdownMenu(expanded, onDismiss, containerColor = MenuColor, border = MenuEdge) {
    MenuItem(Ico.SkipNext, tr("Reproducir a continuación")) { Player.playNext(song); Nav.toast(tr("Sonará a continuación")); onDismiss() }
    MenuItem(Ico.QueueMusic, tr("Añadir a la cola")) { Player.addToQueue(song); Nav.toast(tr("Añadida a la cola")); onDismiss() }
    MenuItem(Ico.Search, tr("Buscarla en internet")) {
        onDismiss(); Nav.toast(tr("Buscando «{0}»…", song.title))
        scope.launch {
            val who = song.artist.takeIf { it != tr("Artista desconocido") }.orEmpty()
            val found = runCatching { SpotifyImporter.findSure(song.title, who) ?: YouTubeMusic.searchSongs("${song.title} $who".trim()).firstOrNull()?.song }.getOrNull()
            if (found == null) Nav.toast(tr("No la encontramos en internet")) else Nav.addToPlaylist = listOf(found)
        }
    }
    LocalMusic.file(song.id)?.let { f -> MenuItem(Ico.FolderOpen, tr("Mostrar en la carpeta")) { runCatching { ProcessBuilder("explorer.exe", "/select,", f.path).start() }; onDismiss() } }
}

/** Quitar un disco guardado, con «Deshacer». */
internal fun removeDisc(d: com.agomm.music.Discs.Disc) { com.agomm.music.Discs.remove(d); Nav.toast(tr("Quitado de Tu biblioteca")) { com.agomm.music.Discs.save(d) } }
