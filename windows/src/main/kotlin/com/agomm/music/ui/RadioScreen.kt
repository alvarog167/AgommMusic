package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.agomm.music.Extras
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.Station
import com.agomm.music.Stations
import com.agomm.music.radioTopics
import com.agomm.music.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** El logotipo de una emisora: entero (muchos son apaisados) y, si no tiene o no se puede cargar, el icono de la radio. */
@Composable
fun StationLogo(url: String?, modifier: Modifier, corner: Dp = 10.dp) {
    var ready by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(corner)).background(if (ready) Color.White else Color(0xFF17404F)), Alignment.Center) {
        if (!ready) Icon(Ico.Radio, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.fillMaxSize(0.42f))
        if (!url.isNullOrEmpty()) AsyncImage(url, null, contentScale = ContentScale.Fit, onSuccess = { ready = true }, modifier = Modifier.fillMaxSize())
    }
}

/** La radio en directo: tus emisoras, las más oídas del país, por temas y por nombre. Y las canciones que han ido sonando. */
@Composable
fun RadioScreen() {
    var query by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val list by produceState<List<Station>?>(null, query.trim(), topic, retry, Stations.country) {
        value = null; failed = false
        val q = query.trim()
        if (q.isNotEmpty()) delay(400)
        val r = if (q.isNotEmpty()) Stations.search(q) else if (topic.isNotEmpty()) Stations.topic(topic) else Stations.top()
        failed = r == null; value = r.orEmpty()
    }
    LaunchedEffect(Unit) { Extras.refresh() }
    var every by remember { mutableStateOf(false) }; var finding by remember { mutableStateOf(0) }; val scope = rememberCoroutineScope()
    val play = { all: List<Station>, s: Station -> if (Player.current?.id == s.song.id) Player.toggle() else Player.playStation(all, s) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Radio en directo"), color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(16.dp))
            var choosing by remember { mutableStateOf(false) }
            Row(Modifier.clip(RoundedCornerShape(50)).pointerHoverIcon(PointerIcon.Hand).clickable(onClickLabel = tr("Cambiar de país")) { choosing = true }.padding(horizontal = 12.dp, vertical = 7.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                Icon(Ico.Globe, null, tint = TextSub, modifier = Modifier.size(19.dp))
                Text(Stations.countryName(Stations.country), color = TextSub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            if (choosing) Countries { choosing = false }
        }
        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 8.dp).width(480.dp).height(46.dp).clip(RoundedCornerShape(50)).background(Elevated).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ico.Search, null, tint = TextSub)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(tr("Busca una emisora"), color = TextSub, fontSize = 15.sp)
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth().typing(), singleLine = true, textStyle = TextStyle(color = TextMain, fontSize = 15.sp), cursorBrush = SolidColor(Green))
            }
            if (query.isNotEmpty()) HoverIcon(Ico.Close, tr("Borrar"), size = 18.dp) { query = "" }
        }
        val mine = Stations.mine; val aired = Stations.aired; val all = list
        val others = Stations.recent.filter { r -> mine.none { it.id == r.id } }
        val state = rememberLazyListState()
        WithScrollbar(state, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().smoothWheel(state), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
                if (query.isBlank()) {
                    if (mine.isNotEmpty()) item { Head(tr("Tus emisoras")); Shelf(mine) { play(mine, it) } }
                    if (others.isNotEmpty()) item { Head(tr("Escuchadas hace poco")); Shelf(others) { play(others, it) } }
                    if (aired.isNotEmpty()) item {
                        Row(Modifier.fillMaxWidth().padding(end = 24.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            Head(tr("Lo que ha sonado")); Spacer(Modifier.weight(1f))
                            if (aired.size > 4) PillButton(if (every) tr("Ver menos") else tr("Ver todas"), filled = false) { every = !every }
                            if (finding > 0) Text("$finding/${aired.size}", color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            else if (aired.size > 1) HoverIcon(Ico.LibraryAdd, tr("Guardarlas todas"), size = 21.dp) {
                                scope.launch {
                                    finding = 1
                                    val found = try { Stations.tracks(aired) { finding = it } } finally { finding = 0 }
                                    if (found.isEmpty()) Nav.toast(tr("No las encuentro ahora. Prueba más tarde.")) else Nav.addToPlaylist = found
                                }
                            }
                        }
                        Aired(if (every) 40 else 4, Modifier.padding(horizontal = 16.dp))
                    }
                    item {
                        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 10.dp).smoothHorizontalScroll(), Arrangement.spacedBy(8.dp)) {
                            (listOf(tr("Las más oídas") to "") + radioTopics()).forEach { (name, tag) ->
                                val on = tag == topic
                                Text(name, color = if (on) Color.Black else TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Elevated).pointerHoverIcon(PointerIcon.Hand).clickable { topic = tag }.padding(horizontal = 14.dp, vertical = 8.dp))
                            }
                        }
                    }
                }
                when {
                    all == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = Green) } }
                    all.isEmpty() -> item {
                        Column(Modifier.padding(24.dp), Arrangement.spacedBy(12.dp)) {
                            Text(if (failed) tr("Sin conexión. Prueba otra vez.") else tr("No hemos encontrado nada para «{0}»", query.trim()), color = TextSub)
                            if (failed) SmallButton(tr("Reintentar")) { retry++ }
                        }
                    }
                    else -> items(all, { it.id }) { s -> StationRow(s) { play(all, s) } }
                }
                item { Text(tr("Emisoras del directorio abierto Radio Browser"), color = TextSub.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(24.dp)) }
            }
        }
    }
}

/** De qué país se enseñan las emisoras. */
@Composable
private fun Countries(onDismiss: () -> Unit) {
    val all by produceState<List<Pair<String, String>>?>(null) { value = Stations.countries() }
    var name by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss, containerColor = MenuColor, confirmButton = {},
        title = { Text(tr("Emisoras de…"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(360.dp)) {
                Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(50)).background(Elevated).padding(horizontal = 16.dp), Alignment.CenterStart) {
                    if (name.isEmpty()) Text(tr("Busca un país"), color = TextSub, fontSize = 14.sp)
                    BasicTextField(name, { name = it }, Modifier.fillMaxWidth().typing(), singleLine = true, textStyle = TextStyle(color = TextMain, fontSize = 14.sp), cursorBrush = SolidColor(Green))
                }
                val list = all
                if (list == null) Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = Green) }
                else {
                    val state = rememberLazyListState()
                    LazyColumn(Modifier.padding(top = 8.dp).height(360.dp).smoothWheel(state), state = state) {
                        items(list.filter { com.agomm.music.SongList.plain(name.trim()) in com.agomm.music.SongList.plain(it.second) }, { it.first }) { (code, label) ->
                            val on = code == Stations.country
                            HoverRow(Modifier.fillMaxWidth(), onClick = { Stations.move(code); onDismiss() }) {
                                Text(label, color = if (on) Green else TextMain, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun Head(text: String) = Text(text, color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 18.dp, bottom = 12.dp))

@Composable
internal fun StationShelf(list: List<Station>) = Shelf(list) { s -> if (Player.current?.id == s.song.id) Player.toggle() else Player.playStation(list, s) }

@Composable
private fun Shelf(list: List<Station>, onPlay: (Station) -> Unit) = Row(Modifier.padding(horizontal = 24.dp).smoothHorizontalScroll(), Arrangement.spacedBy(16.dp)) {
    list.forEach { s ->
        var menu by remember(s.id) { mutableStateOf(false) }
        Column(Modifier.onSecondary { menu = true }.width(130.dp).bounceClick(0.98f, 1.02f) { onPlay(s) }) {
            Box { StationLogo(s.icon, Modifier.size(130.dp), 16.dp); StationMenu(menu, s, { menu = false }) { onPlay(s) } }
            Text(s.name, color = if (Player.current?.id == s.song.id) Green else TextMain, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Clic derecho en una emisora. */
@Composable
private fun StationMenu(open: Boolean, s: Station, onDismiss: () -> Unit, onPlay: () -> Unit) = androidx.compose.material3.DropdownMenu(open, onDismiss, containerColor = MenuColor, border = MenuEdge) {
    val on = Player.current?.id == s.song.id && Player.isPlaying; val mine = Stations.isMine(s.song.id)
    MenuLine(if (on) Ico.Pause else Ico.PlayArrow, if (on) tr("Pausar") else tr("Reproducir")) { onDismiss(); onPlay() }
    MenuLine(if (mine) Ico.Favorite else Ico.FavoriteBorder, if (mine) tr("Quitar de tus emisoras") else tr("Guardar la emisora")) { onDismiss(); Stations.know(listOf(s)); toggleLike(s.song) }
    if (!mine && Stations.recent.any { it.id == s.id }) MenuLine(Ico.History, tr("Quitar de las que has oído")) { onDismiss(); Stations.forget(s.song.id) }
}

@Composable
internal fun StationRow(s: Station, onPlay: () -> Unit) {
    val on = Player.current?.id == s.song.id
    var menu by remember(s.id) { mutableStateOf(false) }
    HoverRow(Modifier.onSecondary { menu = true }.fillMaxWidth().padding(horizontal = 16.dp), onClick = onPlay) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Box { StationLogo(s.icon, Modifier.size(48.dp), 10.dp); StationMenu(menu, s, { menu = false }, onPlay) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(s.name, color = if (on) Green else TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Stations.now?.takeIf { on }?.text ?: listOf(s.place, s.tags).filter { it.isNotEmpty() }.joinToString(" · "), color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LikeButton(Stations.isMine(s.song.id), 18.dp) { Stations.know(listOf(s)); toggleLike(s.song) }
        }
    }
}

/** Busca la canción que ha dicho la emisora y abre su menú, para guardarla, ponerla o llevarla a una playlist. */
@Composable
private fun Findable(a: Stations.Aired, content: @Composable (busy: Boolean, find: () -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember(a) { mutableStateOf(false) }
    var found by remember(a) { mutableStateOf<Song?>(null) }
    Box {
        content(busy) {
            if (!busy) scope.launch { busy = true; val s = Stations.track(a); busy = false; if (s == null) Nav.toast(tr("No encuentro esa canción")) else found = s }
        }
        found?.let { SongMenu(it, true, null) { found = null } }
    }
}

/** Las últimas canciones que han dicho las emisoras. */
@Composable
fun Aired(count: Int, modifier: Modifier = Modifier) = Column(modifier) {
    Stations.aired.take(count).forEach { a ->
        Findable(a) { busy, find ->
            HoverRow(Modifier.fillMaxWidth(), onClick = find) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.title, color = TextMain, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${a.artist} · ${a.station}", color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (busy) CircularProgressIndicator(color = TextMain, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)) else Icon(Ico.MoreHoriz, null, tint = TextSub, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** En el sitio de la barra de tiempo, con la radio: que es en directo y qué canción dice la emisora que suena. Tocarla la busca, para guardarla. */
@Composable
fun OnAir(modifier: Modifier = Modifier, small: Boolean = false) {
    val now = Stations.now; val wait = Player.isLoading && Player.isPlaying
    val line: @Composable (Boolean, (() -> Unit)?) -> Unit = { busy, find ->
        Row(
            modifier.height(if (small) 24.dp else 34.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).then(if (find == null) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = find)).padding(horizontal = 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically
        ) {
            Text(if (wait) tr("Conectando…") else tr("EN DIRECTO"), color = if (Player.isPlaying && !wait) Green else TextSub, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            Text(now?.text.orEmpty(), color = TextMain, fontSize = if (small) 12.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (busy) CircularProgressIndicator(color = TextMain, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            else if (find != null) Icon(Ico.LibraryAdd, tr("Guardar esta canción"), tint = TextMain, modifier = Modifier.size(if (small) 14.dp else 16.dp))
        }
    }
    if (now == null) line(false, null) else Findable(now) { busy, find -> line(busy, find) }
}
