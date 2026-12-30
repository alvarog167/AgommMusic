package com.agomm.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Downloads
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.songsLabel
import com.agomm.music.tr

/** Redondel de «elegida» o «sin elegir» de una fila. */
@Composable
fun PickMark(on: Boolean) {
    if (on) Box(Modifier.size(20.dp).clip(CircleShape).background(Green), contentAlignment = Alignment.Center) {
        Icon(Ico.Check, tr("Elegida"), tint = Color.Black, modifier = Modifier.size(14.dp))
    } else Box(Modifier.size(20.dp).border(1.6.dp, TextSub, CircleShape))
}

/** Lo que se puede hacer con las canciones elegidas ([songs]). [shown]: las que se ven, para «Todas». */
@Composable
fun PickBar(list: String, songs: List<Song>, shown: List<String>, playlistId: Long?, title: String, modifier: Modifier = Modifier) {
    val pick = Nav.pick
    fun done(text: String, undo: (() -> Unit)? = null) { pick.clear(); Nav.toast(text, undo) }
    AnimatedVisibility(pick.list == list && songs.isNotEmpty(), modifier, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
        Row(
            Modifier.padding(16.dp).shadow(18.dp, RoundedCornerShape(50)).background(Elevated, RoundedCornerShape(50)).padding(start = 22.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(songsLabel(songs.size), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            if (songs.size < shown.size) PillButton(tr("Todas"), filled = false) { pick.all(list, shown) }
            Spacer(Modifier.width(8.dp))
            HoverIcon(Ico.SkipNext, tr("Reproducir a continuación"), size = 22.dp) { Player.playNext(songs); done(tr("Suenan a continuación: {0}", songsLabel(songs.size))) }
            HoverIcon(Ico.QueueMusic, tr("Añadir a la cola"), size = 22.dp) { Player.addToQueue(songs); done(tr("A la cola: {0}", songsLabel(songs.size))) }
            HoverIcon(Ico.Radio, tr("Escuchar algo parecido a estas"), size = 22.dp) { done(tr("Buscando canciones parecidas…")); Player.playLike(songs) }
            HoverIcon(Ico.PlaylistAdd, tr("Añadir a playlist"), size = 22.dp) { Nav.addToPlaylist = songs }
            val liked = songs.all { LibraryStore.isLiked(it.id) }
            HoverIcon(if (liked) Ico.Favorite else Ico.FavoriteBorder, if (liked) tr("Quitar de Tus me gusta") else tr("Guardar en Tus me gusta"), size = 21.dp, active = liked) {
                if (liked) {
                    songs.forEach { if (LibraryStore.isLiked(it.id)) LibraryStore.toggleLike(it) }
                    done(tr("Fuera de Tus me gusta: {0}", songsLabel(songs.size))) { LibraryStore.likeAll(songs) }
                } else done(tr("En Tus me gusta: {0}", songsLabel(LibraryStore.likeAll(songs))))
            }
            val saved = songs.all { Downloads.isDownloaded(it.id) }
            HoverIcon(if (saved) Ico.DownloadDone else Ico.Download, if (saved) tr("Quitar descarga") else tr("Descargar"), size = 22.dp, active = saved) {
                if (saved) { Downloads.remove(songs); done(tr("Quitada de Descargas")) }
                else { Downloads.download(songs.filter { !Downloads.isDownloaded(it.id) }); done(tr("Descargando ") + songsLabel(songs.size) + tr(" para escuchar sin conexión")) }
            }
            if (playlistId != null) HoverIcon(Ico.RemoveCircleOutline, tr("Quitar de esta playlist"), size = 22.dp) {
                val undo = LibraryStore.removeManyFromPlaylist(playlistId, songs.map { it.id }.toSet())
                done(tr("Fuera de {0}: {1}", title, songsLabel(songs.size)), undo)
            }
            HoverIcon(Ico.Close, tr("Dejar de elegir"), size = 18.dp) { pick.clear() }
        }
    }
}
