package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.agomm.music.Followed
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.Playlist
import com.agomm.music.RelatedArtist
import com.agomm.music.Song
import com.agomm.music.SongList
import com.agomm.music.songsLabel

private sealed class Jump(val title: String, val subtitle: String, val image: String?) {
    class ToPlaylist(val p: Playlist) : Jump(p.name, tr("Playlist · ") + songsLabel(p.songs.size), p.songs.firstOrNull()?.thumbnailUrl)
    class ToSong(val s: Song, val source: String) : Jump(s.title, tr("Canción · ") + s.artist, s.thumbnailUrl)
    class ToArtist(val a: RelatedArtist) : Jump(a.name, tr("Artista"), a.thumbnailUrl)
    /** Un álbum, una emisora, un pódcast, una sección…: [icon] si no tiene portada. */
    class To(title: String, subtitle: String, image: String?, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val go: () -> Unit) : Jump(title, subtitle, image)
    class Search(val q: String) : Jump(tr("Buscar «{0}»", q), tr("En YouTube Music"), null)
}

/** Lo demás a lo que se puede saltar: lo guardado que no son canciones y las secciones. */
private fun others(t: String): List<Jump> {
    fun <T> List<T>.fit(n: Int, name: (T) -> String) = filter { SongList.matches(t, name(it)) }.take(n)
    val sections = listOf(
        Triple(tr("Tus me gusta"), Ico.Favorite, Screen.Liked), Triple(tr("Descargas"), Ico.DownloadForOffline, Screen.Downloads), Triple(tr("Escuchado recientemente"), Ico.History, Screen.History),
        Triple(tr("Pódcasts"), Ico.Mic, Screen.Podcasts), Triple(tr("Radio en directo"), Ico.Radio, Screen.Radio), Triple(tr("Amigos"), Ico.Person, Screen.Friends), Triple("Jam", Ico.Group, Screen.Jam),
        Triple(tr("Tu resumen"), Ico.Insights, Screen.Stats), Triple(tr("Música de este PC"), Ico.MusicNote, Screen.Files), Triple(tr("Ajustes"), Ico.Settings, Screen.Settings)
    )
    return com.agomm.music.Discs.all.filter { SongList.matches(t, it.name, it.artist) }.take(3).map { d -> Jump.To(d.name, d.about, d.cover, Ico.Album) { Nav.go(Screen.AlbumView(d.src, d.name, d.cover, d.artist)) } } +
        com.agomm.music.Smart.all.fit(3) { it.name }.map { r -> Jump.To(r.name, tr("Playlist inteligente"), null, Ico.AutoAwesome) { Nav.go(Screen.SmartView(r.id)) } } +
        com.agomm.music.Stations.mine.fit(3) { it.song.title }.map { s -> Jump.To(s.song.title, tr("Radio en directo"), s.song.thumbnailUrl, Ico.Radio) { Player.playStation(com.agomm.music.Stations.mine, s) } } +
        com.agomm.music.Podcasts.followed.fit(3) { it.name }.map { p -> Jump.To(p.name, tr("Pódcast"), p.cover, Ico.Mic) { Nav.go(Screen.Show(p)) } } +
        sections.fit(3) { it.first }.map { (name, icon, to) -> Jump.To(name, tr("Ir a esta sección"), null, icon) { Nav.go(to) } }
}

/** Ctrl+K: saltar a cualquier cosa de tu biblioteca escribiendo unas letras. */
@Composable
fun QuickSwitcher(onDismiss: () -> Unit) {
    var q by remember { mutableStateOf(Nav.switcherQuery) }
    var sel by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val results = remember(q, LibraryStore.playlists, LibraryStore.liked, Followed.artists) {
        val t = q.trim()
        if (t.isEmpty()) {
            LibraryStore.playlists.take(6).map { Jump.ToPlaylist(it) }
        } else {
            val pls = LibraryStore.playlists.filter { SongList.matches(t, it.name) }.take(4).map { Jump.ToPlaylist(it) }
            val arts = Followed.artists.filter { SongList.matches(t, it.name) }.take(3).map { Jump.ToArtist(it) }
            val pool = (LibraryStore.liked.map { it to tr("Tus me gusta") } + LibraryStore.playlists.flatMap { p -> p.songs.map { it to p.name } })
                .distinctBy { it.first.id }
            val matching = pool.filter { (s, _) -> SongList.matches(t, s.title, s.artist) }
            val songs = matching.take(6).map { (s, src) -> Jump.ToSong(s, src) }
            pls + arts + others(t) + songs + Jump.Search(q.trim())
        }
    }
    fun open(j: Jump) {
        onDismiss()
        when (j) {
            is Jump.ToPlaylist -> Nav.go(Screen.PlaylistView(j.p.id))
            is Jump.ToSong -> Player.play(listOf(j.s), source = j.source) // solo la elegida; después sigue su radio
            is Jump.ToArtist -> Nav.go(Screen.ArtistView(j.a.channelId, j.a.name))
            is Jump.To -> j.go()
            is Jump.Search -> { Nav.searchQuery = j.q; Nav.go(Screen.Search) }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(620.dp).clip(RoundedCornerShape(14.dp)).background(MenuColor).border(MenuEdge, RoundedCornerShape(14.dp)).padding(14.dp)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown -> { sel = (sel + 1).coerceAtMost(results.lastIndex); true }
                        Key.DirectionUp -> { sel = (sel - 1).coerceAtLeast(0); true }
                        Key.Enter -> { results.getOrNull(sel)?.let { open(it) }; true }
                        Key.Escape -> { onDismiss(); true }
                        else -> false
                    }
                }
        ) {
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp)).background(PanelHover).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.Search, null, tint = TextSub)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text(tr("Ir a una playlist, álbum, artista, emisora…"), color = TextSub)
                    BasicTextField(
                        q, { q = it; sel = 0 }, singleLine = true,
                        textStyle = TextStyle(color = TextMain, fontSize = 16.sp),
                        cursorBrush = SolidColor(Green),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).typing()
                    )
                }
                Text("Esc", color = TextSub, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.heightIn(max = 460.dp).smoothVerticalScroll()) {
                results.forEachIndexed { i, j ->
                    val bg by animateColorAsState(if (i == sel) Color.White.copy(alpha = 0.1f) else Color.Transparent, tween(120))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).clickable { open(j) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (j is Jump.Search) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Green.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                                Icon(Ico.Search, null, tint = Green)
                            }
                        } else if (j is Jump.To && j.image.isNullOrEmpty()) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.09f)), contentAlignment = Alignment.Center) { j.icon?.let { Icon(it, null, tint = TextMain, modifier = Modifier.size(22.dp)) } }
                        } else Thumb(j.image, Modifier.size(44.dp), if (j is Jump.ToArtist) 22.dp else 6.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(j.title, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(j.subtitle, color = TextSub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (i == sel) Text("↵", color = TextSub)
                    }
                }
            }
        }
    }
}
