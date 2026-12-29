package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Account
import com.agomm.music.Jam
import com.agomm.music.JamPc
import com.agomm.music.Player
import com.agomm.music.SharedPlaylist
import com.agomm.music.Song
import com.agomm.music.YouTubeMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val JAccent: Color get() = Green
internal val Dim = Color.White.copy(alpha = 0.62f)

@Composable
private fun Cover(url: String, side: Dp, corner: Dp) = Thumb(url, Modifier.size(side), corner)

/** Jam: crear uno, entrar con un código (o desde el enlace) y la cola entre todos. */
@Composable
fun JamScreen() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var outside by remember { mutableStateOf(true) }
    var typed by remember { mutableStateOf("") }
    var askName by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun ready(action: () -> Unit) {
        if (Account.email == null) { Jam.notice = tr("Inicia sesión para usar el Jam"); return }
        if (JamPc.name.isBlank()) askName = action else action()
    }
    fun join(code: String) = ready { busy = true; scope.launch { if (Jam.join(code, JamPc.name)) typed = ""; busy = false } }
    LaunchedEffect(Nav.jamCode) {
        val c = Nav.jamCode ?: return@LaunchedEffect
        Nav.jamCode = null
        if (Jam.code != c) { Jam.notice = null; join(c) }
    }
    val room = Jam.room
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Glow((room?.now ?: Player.current)?.thumbnailUrl)
        when {
            room != null -> Room(room)
            busy || Jam.active -> Text(tr("Entrando en el Jam…"), color = Dim, fontSize = 17.sp, modifier = Modifier.align(Alignment.Center))
            else -> Column(Modifier.align(Alignment.Center).width(520.dp).padding(24.dp)) {
                Text(tr("Una cola\nentre todos"), color = Color.White, fontSize = 56.sp, lineHeight = 58.sp, fontWeight = FontWeight.Bold)
                Text(tr("Tus amigos añaden canciones y votáis cuál suena después. La música sale de quien crea el Jam."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 14.dp, bottom = 28.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    JamButton(tr("Crear un Jam")) { Jam.notice = null; ready { busy = true; scope.launch { Jam.create(JamPc.name, outside); Jam.playing(Player.current, Player.isPlaying); busy = false } } }
                    Spacer(Modifier.width(26.dp))
                    Switch(outside, { outside = it }, colors = SwitchDefaults.colors(checkedTrackColor = JAccent, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.15f), uncheckedBorderColor = Color.Transparent))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(tr("Amigos fuera de esta Wi-Fi"), color = Color.White, fontSize = 15.sp)
                        Text(if (outside) tr("También pueden entrar, por internet") else tr("Solo entra quien esté en tu Wi-Fi"), color = Dim, fontSize = 13.sp)
                    }
                }
                Text(tr("¿Te han invitado?"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 46.dp, bottom = 14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CodeField(typed, { typed = it; Jam.notice = null; if (it.length == 8) join(it) }, Modifier.weight(1f).onFocusChanged { Nav.textFocused = it.isFocused })
                }
                Text(Jam.notice ?: tr("Escribe el código o pega el enlace"), color = if (Jam.notice != null) Color(0xFFFFB4A9) else Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
    askName?.let { then -> NameDialog(tr("¿Cómo te llamas? (lo verán los demás)"), "", onDismiss = { askName = null }) { JamPc.name = it; askName = null; then() } }
}

@Composable
private fun Room(room: Jam.Room) {
    var picking by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(query) {
        if (query.isBlank()) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        results = withContext(Dispatchers.IO) { runCatching { YouTubeMusic.searchSongs(query.trim(), 12).map { it.song }.take(12) }.getOrDefault(emptyList()) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 860.dp
        Row(Modifier.fillMaxSize().padding(horizontal = 40.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 34.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (Jam.hosting) tr("Tu Jam") else tr("Jam de {0}", room.host), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(linkText(), color = if (Jam.link == Jam.Link.LOST) Color(0xFFFFC46B) else Dim, fontSize = 14.sp)
                    }
                    Text(if (Jam.hosting) tr("Terminar") else tr("Salir"), color = Color.White, fontSize = 15.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable { Jam.leave() }.padding(horizontal = 20.dp, vertical = 10.dp))
                }
                Spacer(Modifier.height(24.dp))
                NowPlaying(room)
                Spacer(Modifier.height(18.dp))
                People(room)
                Spacer(Modifier.height(24.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchField(query, Modifier.weight(1f).onFocusChanged { Nav.textFocused = it.isFocused }) { query = it; picking = false }
                    Row(Modifier.clip(RoundedCornerShape(50)).background(if (picking) Color.White else Color.White.copy(alpha = 0.12f)).clickable { picking = !picking; query = "" }.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ico.QueueMusic, null, tint = if (picking) Color.Black else Color.White, modifier = Modifier.size(20.dp))
                        Text(tr("Cargar una playlist"), color = if (picking) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 28.dp)) {
                    if (query.isNotBlank()) itemsIndexed(results, key = { _, s -> "r" + s.id }) { _, s -> Found(s, room.items.any { it.song.id == s.id }) }
                    else if (picking) {
                        item(key = "pick") { Text(tr("Sus canciones entran de fondo: lo que añadáis o votéis suena antes."), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp)) }
                        val store = com.agomm.music.LibraryStore
                        val lists = (listOf(tr("Me gusta") to store.liked) + store.playlists.map { it.name to it.songs }).filter { it.second.isNotEmpty() }
                        if (lists.isEmpty()) item(key = "none") { Text(tr("Aún no tienes ninguna playlist con canciones"), color = Dim, fontSize = 15.sp, modifier = Modifier.padding(8.dp)) }
                        itemsIndexed(lists, key = { n, _ -> "p$n" }) { n, (name, songs) -> PickRow(name, songs, n == 0 && songs === store.liked) { Nav.toast(Jam.load(songs)); picking = false } }
                    }
                    else {
                        if (room.items.isEmpty()) item(key = "empty") { Text(tr("Aún no hay ninguna canción. Añade la primera con el buscador."), color = Dim, fontSize = 15.sp, modifier = Modifier.padding(12.dp)) }
                        itemsIndexed(room.items, key = { _, i -> i.song.id }) { n, i -> QueueItem(i, n == 0, Modifier.animateItem()) }
                    }
                }
            }
            if (wide) Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Invite(painterResource("icon.png"), 290.dp, tr("Copiar el enlace")) { SharedPlaylist.copyToClipboard(Jam.link()); Nav.toast(tr("Enlace copiado: mándaselo a quien quieras")) }
                SendRow(tr("Invitar a tus amigos"), Modifier.width(290.dp).padding(top = 22.dp)) { f -> com.agomm.music.Friends.sendJam(listOf(f), Jam.code) }
            }
        }
    }
}

/** Los colores de la portada que suena, quietos, y perdiéndose hacia el negro. */
@Composable
internal fun Glow(url: String?) {
    val still = remember { mutableStateOf(24_000L) }
    CoverBackdrop(url, still, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.15f), 0.5f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f))))
}

/** El código en ocho casillas. Admite pegar el enlace entero. */
@Composable
private fun CodeField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = BasicTextField(
    value, { onChange((Jam.codeFrom(it) ?: Jam.normalize(it)).take(8)) }, modifier, singleLine = true,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
    decorationBox = { inner ->
        Box {
            Box(Modifier.size(1.dp).alpha(0f)) { inner() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(8) { i ->
                    if (i == 4) Spacer(Modifier.width(6.dp))
                    val here = i == value.length
                    Box(
                        Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (i < value.length) 0.16f else 0.08f))
                            .border(1.5.dp, if (here) JAccent else Color.Transparent, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) { Text(value.getOrNull(i)?.toString() ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
)

/** Las caras de los que están, un poco montadas unas sobre otras, y quiénes son. */
@Composable
private fun People(room: Jam.Room) {
    val names = room.members.sortedByDescending { it.id == Jam.me }.map { if (it.id == Jam.me) tr("Tú") else it.name }
    Row(verticalAlignment = Alignment.CenterVertically) {
        names.take(5).forEachIndexed { i, n ->
            Box(Modifier.offset(x = (-9 * i).dp).size(34.dp).clip(CircleShape).background(Color(0xFF101010)).padding(2.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Text(n.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        val text = if (names.size == 1) tr("Solo tú, de momento") else names.take(3).joinToString(", ").let { t ->
            if (names.size > 3) tr("{0} y {1} más", t, names.size - 3) else names.dropLast(1).joinToString(", ") + tr(" y ") + names.last()
        }
        Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp).offset(x = (-9 * (minOf(names.size, 5) - 1)).dp))
    }
}

/** El QR con su código debajo y el botón para mandar el enlace. */
@Composable
private fun Invite(logo: Painter, side: Dp, button: String, onSend: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    QrView(Jam.link(), logo, side, colors = listOf(Color(0xFF111111), Color(0xFF111111)))
    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        listOf(Jam.code.take(4), Jam.code.drop(4)).forEach { Text(it, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 5.sp) }
    }
    Text(tr("Apunta con la cámara del móvil o escribe el código"), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
    JamButton(button, onClick = onSend)
}

@Composable
internal fun JamButton(text: String, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(50)).background(if (filled) JAccent.copy(alpha = if (enabled) 1f else 0.35f) else Color.White.copy(alpha = 0.12f))
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 30.dp, vertical = 15.dp), contentAlignment = Alignment.Center
) { Text(text, color = if (filled) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1) }

/** Lo que suena: portada grande y el título al lado. */
@Composable
private fun NowPlaying(room: Jam.Room) {
    val s = room.now ?: return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Cover(s.thumbnailUrl, 104.dp, 14.dp)
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Text(if (room.playing) tr("Sonando ahora") else tr("En pausa"), color = Dim, fontSize = 13.sp)
            Text(s.title, color = Color.White, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Text(s.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Una canción de la cola, con sus votos. La primera es la que va a sonar. */
@Composable
private fun QueueItem(i: Jam.Item, first: Boolean, modifier: Modifier) {
    val voted = Jam.me in i.votes
    val pill by animateColorAsState(if (voted) JAccent else Color.White.copy(alpha = 0.12f))
    val ink = if (voted) Color.Black else Color.White
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = if (first) 0.13f else 0.06f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(i.song.thumbnailUrl, 52.dp, 10.dp)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(i.song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (first) tr("La próxima · ") else "") + i.song.artist + " · " + if (i.by == Jam.me) tr("la has puesto tú") else i.byName, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (Jam.canRemove(i)) Box(Modifier.size(36.dp).clip(CircleShape).clickable { Jam.remove(i.song.id) }, contentAlignment = Alignment.Center) { Icon(Ico.Close, tr("Quitar"), tint = Dim, modifier = Modifier.size(16.dp)) }
        Row(Modifier.padding(start = 4.dp).clip(RoundedCornerShape(50)).background(pill).clickable { Jam.vote(i.song.id, !voted) }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ico.ArrowDownward, if (voted) tr("Quitar mi voto") else tr("Votar"), tint = ink, modifier = Modifier.size(16.dp).rotate(180f))
            Text("${i.votes.size}", color = ink, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun Found(s: Song, there: Boolean) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(enabled = !there) { Jam.add(s) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically
) {
    Cover(s.thumbnailUrl, 52.dp, 10.dp)
    Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
        Text(s.title, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Box(Modifier.size(38.dp).clip(CircleShape).background(if (there) Color.Transparent else Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(if (there) Ico.Check else Ico.Add, if (there) tr("Ya está en el Jam") else tr("Añadir"), tint = if (there) JAccent else Color.White, modifier = Modifier.size(20.dp))
    }
}

/** Una playlist tuya, para cargarla entera. */
@Composable
private fun PickRow(name: String, songs: List<Song>, liked: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(8.dp), verticalAlignment = Alignment.CenterVertically
) {
    PlaylistCover(songs, Modifier.size(52.dp), 10.dp, liked)
    Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
        Text(name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(com.agomm.music.songsLabel(songs.size), color = Dim, fontSize = 13.sp)
    }
    Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Icon(Ico.Add, tr("Añadir"), tint = Color.White, modifier = Modifier.size(20.dp)) }
}

@Composable
private fun SearchField(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = BasicTextField(
    value, onChange, modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(JAccent),
    decorationBox = { inner ->
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ico.Search, null, tint = Dim, modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (value.isEmpty()) Text(tr("Añade una canción"), color = Dim, fontSize = 16.sp)
                inner()
            }
            if (value.isNotEmpty()) Icon(Ico.Close, tr("Borrar"), tint = Dim, modifier = Modifier.size(18.dp).clickable { onChange("") })
        }
    }
)

private fun linkText() = when (Jam.link) {
    Jam.Link.LOST -> tr("Reconectando…")
    Jam.Link.INTERNET -> tr("Conectado por internet")
    else -> if (Jam.hosting) tr("La música suena aquí") else tr("Conectado por la Wi-Fi")
}
