package com.example.mussicbrave.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Song
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Redondel de «elegida» o «sin elegir» de una fila. */
@Composable
fun PickMark(on: Boolean) {
    if (on) Box(Modifier.size(22.dp).clip(CircleShape).background(SpotifyGreen), contentAlignment = Alignment.Center) {
        Icon(Ico.Check, tr("Elegida"), tint = Color.Black, modifier = Modifier.size(15.dp))
    } else Box(Modifier.size(22.dp).border(1.6.dp, SpotifyTextSecondary, CircleShape))
}

/** Lo que se puede hacer con las canciones elegidas ([songs]). [shown]: las que se ven, para «Todas». */
@Composable
fun PickBar(collection: MusicCollection, songs: List<Song>, shown: List<String>, library: LibraryState, actions: AppActions, modifier: Modifier = Modifier) {
    val pick = library.pick
    val downloaded = LocalDownloadedIds.current
    val count = songsLabel(songs.size)
    AnimatedVisibility(
        pick.list == collection.key && songs.isNotEmpty(), modifier,
        enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }
    ) {
        Column(
            Modifier
                .padding(12.dp)
                .fillMaxWidth()
                .shadow(18.dp, RoundedCornerShape(24.dp))
                .background(Color(0xFF2A2A2A), RoundedCornerShape(24.dp))
                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(count, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (songs.size < shown.size) Text(
                    tr("Todas"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable { pick.all(collection.key, shown) }.padding(horizontal = 14.dp, vertical = 10.dp)
                )
                IconButton(onClick = { pick.clear() }) { Icon(Ico.Close, tr("Dejar de elegir"), tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Act(Ico.PlaylistPlay, tr("Reproducir a continuación")) { actions.queueSongs(songs, true); pick.clear() }
                Act(Ico.QueueMusic, tr("Añadir a la cola")) { actions.queueSongs(songs, false); pick.clear() }
                Act(Ico.Radio, tr("Escuchar algo parecido a estas")) { actions.playLike(songs); pick.clear() }
                Act(Ico.PlaylistAdd, tr("Añadir a playlist")) { actions.saveSongs(collection.title, songs); pick.clear() }
                val liked = songs.all { library.isLiked(it.id) }
                Act(if (liked) Ico.Favorite else Ico.FavoriteBorder, if (liked) tr("Quitar de Tus me gusta") else tr("Añadir a Tus me gusta"), liked) {
                    if (liked) {
                        library.unlikeAll(songs)
                        actions.notify(tr("Fuera de Tus me gusta: {0}", count)) { library.likeAll(songs) }
                    } else actions.notify(tr("En Tus me gusta: {0}", songsLabel(library.likeAll(songs))), null)
                    pick.clear()
                }
                val saved = songs.all { it.id in downloaded }
                Act(if (saved) AppIcons.Downloaded else AppIcons.Download, if (saved) tr("Quitar descarga") else tr("Descargar"), saved) {
                    if (saved) actions.removeDownload(songs) else actions.download(songs.filter { it.id !in downloaded })
                    pick.clear()
                }
                if (collection is MusicCollection.UserPlaylist) Act(Ico.RemoveCircleOutline, tr("Quitar de esta playlist")) {
                    val undo = library.removeManyFromPlaylist(collection.id, songs.map { it.id }.toSet())
                    actions.notify(tr("Fuera de {0}: {1}", collection.name, count), undo)
                    pick.clear()
                }
            }
        }
    }
}

@Composable
private fun Act(icon: ImageVector, text: String, on: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, text, tint = if (on) SpotifyGreen else Color.White, modifier = Modifier.size(25.dp)) }
}
