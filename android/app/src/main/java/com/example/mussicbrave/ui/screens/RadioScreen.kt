package com.example.mussicbrave.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Extras
import com.example.mussicbrave.Station
import com.example.mussicbrave.Stations
import com.example.mussicbrave.radioTopics
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.AppActions
import com.example.mussicbrave.ui.LibraryState
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.LikeButton
import com.example.mussicbrave.ui.components.StationLogo
import com.example.mussicbrave.ui.components.bounceCombinedClick
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** La radio en directo: tus emisoras, las más oídas del país, por temas y por nombre. Y las canciones que han ido sonando. */
@Composable
fun RadioScreen(controller: PlayerController, library: LibraryState, actions: AppActions, bottomPadding: Dp) {
    var query by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by produceState<List<Station>?>(null, query.trim(), topic, retry, Stations.country) {
        value = null; failed = false
        val q = query.trim()
        if (q.isNotEmpty()) delay(450)
        val r = if (q.isNotEmpty()) Stations.search(q) else if (topic.isNotEmpty()) Stations.topic(topic) else Stations.top()
        failed = r == null; value = r.orEmpty()
    }
    LaunchedEffect(Unit) { Extras.refresh() }
    var every by rememberSaveable { mutableStateOf(false) }; var finding by remember { mutableIntStateOf(0) } // por cuál va, al guardarlas todas
    val more = { s: Station -> Stations.know(listOf(s)); actions.showSongOptions(s.song, null) }
    val play = { all: List<Station>, s: Station ->
        keyboard?.hide()
        if (controller.currentSong?.id == s.song.id) controller.togglePlayPause()
        else if (!controller.playStation(all, s)) android.widget.Toast.makeText(context, tr("En un Jam no se puede poner la radio"), android.widget.Toast.LENGTH_SHORT).show()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(actions.back) { Icon(Ico.ArrowBack, tr("Atrás"), tint = Color.White) }
            Text(tr("Radio en directo"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            var choosing by remember { mutableStateOf(false) }
            val change = tr("Cambiar de país")
            Row(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = change) { choosing = true }.heightIn(min = 48.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Icon(Ico.Globe, null, tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp))
                Text(Stations.countryName(Stations.country), color = SpotifyTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 130.dp))
            }
            if (choosing) Countries { choosing = false }
        }
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(Color(0xFF1F1F1F)).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (query.isEmpty()) Text(tr("Busca una emisora"), color = SpotifyTextSecondary, fontSize = 15.sp)
                BasicTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(SpotifyGreen),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
                )
            }
            if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Ico.Close, tr("Borrar"), tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp)) }
        }
        val mine = Stations.mine; val recent = Stations.recent; val aired = Stations.aired; val all = list
        LazyColumn(Modifier.fillMaxSize(), com.example.mussicbrave.ui.rememberPlace(), contentPadding = PaddingValues(bottom = bottomPadding)) {
            if (query.isBlank()) {
                if (mine.isNotEmpty()) {
                    item { Title(tr("Tus emisoras")) }
                    item { Shelf(mine, controller, more) { play(mine, it) } }
                }
                val others = recent.filter { r -> mine.none { it.id == r.id } }
                if (others.isNotEmpty()) {
                    item { Title(tr("Escuchadas hace poco")) }
                    item { Shelf(others, controller, more) { play(others, it) } }
                }
                if (aired.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Title(tr("Lo que ha sonado")) }
                            if (aired.size > 4) Text(if (every) tr("Ver menos") else tr("Ver todas"), color = SpotifyTextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { every = !every }.padding(horizontal = 10.dp, vertical = 12.dp))
                            if (finding > 0) Text("$finding/${aired.size}", color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp))
                            else if (aired.size > 1) IconButton({
                                scope.launch {
                                    finding = 1
                                    val found = try { Stations.tracks(aired) { finding = it } } finally { finding = 0 }
                                    if (found.isEmpty()) android.widget.Toast.makeText(context, tr("No las encuentro ahora. Prueba más tarde."), android.widget.Toast.LENGTH_SHORT).show() else actions.saveSongs(tr("Lo que ha sonado"), found)
                                }
                            }) { Icon(Ico.LibraryAdd, tr("Guardarlas todas"), tint = Color.White, modifier = Modifier.size(22.dp)) }
                        }
                    }
                    items(aired.take(if (every) aired.size else 4), { "a" + it.at }) { a -> AiredRow(a) { actions.showSongOptions(it, null) } }
                }
                item {
                    LazyRow(Modifier.padding(top = 18.dp, bottom = 6.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf(tr("Las más oídas") to "") + radioTopics(), { it.second }) { (name, tag) ->
                            val on = tag == topic
                            Text(
                                name, color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color(0xFF2A2A2A)).clickable(role = Role.Tab) { topic = tag }.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
            when {
                all == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 3.dp, modifier = Modifier.size(28.dp)) } }
                all.isEmpty() -> item {
                    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (failed) tr("Sin conexión. Prueba otra vez.") else tr("No hemos encontrado nada para «{0}»", query.trim()), color = SpotifyTextSecondary, fontSize = 15.sp, textAlign = TextAlign.Center)
                        if (failed) Text(tr("Reintentar"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(50)).clickable { retry++ }.padding(12.dp))
                    }
                }
                else -> items(all, { it.id }) { s -> StationRow(s, controller, library, { more(s) }) { play(all, s) } }
            }
            item { Text(tr("Emisoras del directorio abierto Radio Browser"), color = SpotifyTextSecondary.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(16.dp)) }
        }
    }
}

/** Una canción que ha dicho la radio. Al tocarla se busca, para guardarla o ponerla. */
@Composable
internal fun AiredRow(a: Stations.Aired, onFound: (com.example.mussicbrave.Song) -> Unit) {
    val scope = rememberCoroutineScope(); val context = androidx.compose.ui.platform.LocalContext.current
    var busy by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !busy, role = Role.Button) {
            busy = true
            scope.launch {
                val s = Stations.track(a); busy = false
                if (s != null) onFound(s) else android.widget.Toast.makeText(context, tr("No encuentro esa canción"), android.widget.Toast.LENGTH_SHORT).show()
            }
        }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(a.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${a.artist} · ${a.station}", color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)) else Icon(Ico.MoreHoriz, null, tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp))
    }
}

/** De qué país se enseñan las emisoras. */
@Composable
private fun Countries(onDismiss: () -> Unit) {
    val all by produceState<List<Pair<String, String>>?>(null) { value = Stations.countries() }
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF121212), confirmButton = {},
        title = { Text(tr("Emisoras de…"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).background(Color(0xFF242424)).padding(horizontal = 16.dp), Alignment.CenterStart) {
                    if (name.isEmpty()) Text(tr("Busca un país"), color = SpotifyTextSecondary, fontSize = 15.sp)
                    BasicTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(SpotifyGreen))
                }
                val list = all
                if (list == null) Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 3.dp, modifier = Modifier.size(28.dp)) }
                else LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 380.dp)) {
                    items(list.filter { com.example.mussicbrave.SongList.plain(name.trim()) in com.example.mussicbrave.SongList.plain(it.second) }, { it.first }) { (code, label) ->
                        val on = code == Stations.country
                        Text(label, color = if (on) SpotifyGreen else Color.White, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.RadioButton) { Stations.move(code); onDismiss() }.padding(horizontal = 12.dp, vertical = 13.dp))
                    }
                }
            }
        }
    )
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp))

@Composable
internal fun StationShelf(list: List<Station>, controller: PlayerController, onMore: (Station) -> Unit) {
    val context = LocalContext.current
    Shelf(list, controller, onMore) { s ->
        if (controller.currentSong?.id == s.song.id) controller.togglePlayPause()
        else if (!controller.playStation(list, s)) android.widget.Toast.makeText(context, tr("En un Jam no se puede poner la radio"), android.widget.Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Shelf(list: List<Station>, controller: PlayerController, onMore: (Station) -> Unit, onPlay: (Station) -> Unit) = LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    items(list, { it.id }) { s ->
        Column(Modifier.width(104.dp).bounceCombinedClick(0.95f, { onMore(s) }) { onPlay(s) }) {
            StationLogo(s.icon, Modifier.size(104.dp), RoundedCornerShape(16.dp))
            Text(s.name, color = if (controller.currentSong?.id == s.song.id) SpotifyGreen else Color.White, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
internal fun StationRow(s: Station, controller: PlayerController, library: LibraryState, onMore: () -> Unit, onPlay: () -> Unit) = Row(
    Modifier.fillMaxWidth().combinedClickable(role = Role.Button, onLongClickLabel = tr("Opciones"), onLongClick = onMore, onClick = onPlay).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically
) {
    val on = controller.currentSong?.id == s.song.id
    StationLogo(s.icon, Modifier.size(54.dp), RoundedCornerShape(10.dp))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Text(s.name, color = if (on) SpotifyGreen else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val now = Stations.now?.takeIf { on }?.text
        Text(now ?: listOf(s.place, s.tags).filter { it.isNotEmpty() }.joinToString(" · "), color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    LikeButton(library.isLiked(s.song.id), { Stations.know(listOf(s)); library.toggleLike(s.song) }, size = 22.dp)
}
