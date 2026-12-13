package com.agomm.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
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
import com.agomm.music.songsLabel

private sealed class Jump(val title: String, val subtitle: String, val image: String?) {
    class ToPlaylist(val p: Playlist) : Jump(p.name, "Playlist · " + songsLabel(p.songs.size), p.songs.firstOrNull()?.thumbnailUrl)
    class ToSong(val s: Song, val list: List<Song>, val source: String) : Jump(s.title, "Canción · " + s.artist, s.thumbnailUrl)
    class ToArtist(val a: RelatedArtist) : Jump(a.name, "Artista", a.thumbnailUrl)
    class Search(val q: String) : Jump("Buscar «$q»", "En YouTube Music", null)
}

/** Ctrl+K: saltar a cualquier cosa de tu biblioteca escribiendo unas letras. */
@Composable
fun QuickSwitcher(onDismiss: () -> Unit) {
    var q by remember { mutableStateOf(Nav.switcherQuery) }
    var sel by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val results = remember(q, LibraryStore.playlists, LibraryStore.liked, Followed.artists) {
        val t = q.trim().lowercase()
        if (t.isEmpty()) {
            LibraryStore.playlists.take(6).map { Jump.ToPlaylist(it) }
        } else {
            val pls = LibraryStore.playlists.filter { it.name.lowercase().contains(t) }.take(4).map { Jump.ToPlaylist(it) }
            val arts = Followed.artists.filter { it.name.lowercase().contains(t) }.take(3).map { Jump.ToArtist(it) }
            val pool = (LibraryStore.liked.map { it to "Tus me gusta" } + LibraryStore.playlists.flatMap { p -> p.songs.map { it to p.name } })
                .distinctBy { it.first.id }
            val matching = pool.filter { (s, _) -> s.title.lowercase().contains(t) || s.artist.lowercase().contains(t) }
            val songs = matching.take(6).map { (s, src) -> Jump.ToSong(s, matching.map { it.first }, src) }
            pls + arts + songs + Jump.Search(q.trim())
        }
    }
    fun open(j: Jump) {
        onDismiss()
        when (j) {
            is Jump.ToPlaylist -> Nav.go(Screen.PlaylistView(j.p.id))
            is Jump.ToSong -> Player.play(j.list, j.list.indexOf(j.s).coerceAtLeast(0), source = j.source)
            is Jump.ToArtist -> Nav.go(Screen.ArtistView(j.a.channelId, j.a.name))
            is Jump.Search -> { Nav.searchQuery = j.q; Nav.go(Screen.Search) }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(620.dp).clip(RoundedCornerShape(14.dp)).background(Elevated).padding(14.dp)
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
                Icon(Icons.Default.Search, null, tint = TextSub)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text("Ir a una playlist, canción o artista…", color = TextSub)
                    BasicTextField(
                        q, { q = it; sel = 0 }, singleLine = true,
                        textStyle = TextStyle(color = TextMain, fontSize = 16.sp),
                        cursorBrush = SolidColor(Green),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { Nav.textFocused = it.isFocused }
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
                                Icon(Icons.Default.Search, null, tint = Green)
                            }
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
