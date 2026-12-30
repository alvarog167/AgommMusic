package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.example.mussicbrave.Blend
import com.example.mussicbrave.CloudAccount
import com.example.mussicbrave.Jam
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.CoverBackdrop
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.QrView
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val JamAccent: Color get() = SpotifyGreen
internal val JamDim = Color.White.copy(alpha = 0.62f)

@Composable
private fun Cover(url: String, side: Dp, corner: Dp) = Artwork(url, Modifier.size(side), RoundedCornerShape(corner))

internal const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
internal fun needsLocalNetwork(c: Context) = runCatching { c.packageManager.getPermissionInfo(LOCAL_NETWORK, 0) }.isSuccess &&
    ContextCompat.checkSelfPermission(c, LOCAL_NETWORK) != android.content.pm.PackageManager.PERMISSION_GRANTED

/** Jam a pantalla completa: crear uno, entrar con un código (o desde el QR / enlace) y la cola entre todos. */
@Composable
fun JamScreen(initialCode: String?, now: Song?, invite: com.example.mussicbrave.Friends.Person? = null, onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var outside by remember { mutableStateOf(true) }
    var typed by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showInvite by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf("") }
    LaunchedEffect(said) { if (said.isNotEmpty()) { delay(4_000); said = "" } }

    // Android 17+ pide permiso para hablar con los aparatos de la Wi-Fi. Si dice que no, queda la vía de internet
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { after?.invoke(); after = null }
    fun ready(action: () -> Unit) {
        val go = { if (needsLocalNetwork(context)) { after = action; permission.launch(LOCAL_NETWORK) } else action() }
        if (Blend.myName(context).isBlank()) naming = go else go()
    }
    fun join(code: String) = ready { busy = true; scope.launch { if (Jam.join(code, Blend.myName(context))) typed = ""; busy = false } }
    LaunchedEffect(initialCode) {
        if (initialCode == null || Jam.code == initialCode) return@LaunchedEffect
        Jam.notice = null
        if (CloudAccount.email == null) Jam.notice = tr("Inicia sesión para entrar en un Jam") else join(initialCode)
    }
    // Desde la pantalla de un amigo: se crea el Jam (o se usa el que ya hay) y se le manda la invitación
    LaunchedEffect(invite) {
        if (invite == null) return@LaunchedEffect
        val send: () -> Unit = { scope.launch { said = withContext(Dispatchers.IO) { com.example.mussicbrave.Friends.sendJam(listOf(invite), Jam.code) } ?: tr("Invitación mandada a {0}", invite.shown) } }
        if (Jam.room != null) send()
        else ready { busy = true; scope.launch { Jam.create(Blend.myName(context), true); Jam.playing(now, true); busy = false; if (Jam.room != null) send() } }
    }
    BackHandler(showInvite || picking) { if (picking) picking = false else showInvite = false }

    val room = Jam.room
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Glow((room?.now ?: now)?.thumbnailUrl)
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(if (showInvite || picking) Ico.ArrowBack else Ico.KeyboardArrowDown, tr("Cerrar")) { if (picking) picking = false else if (showInvite) showInvite = false else onDismiss() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (room != null) {
                        Text(if (Jam.hosting) tr("Tu Jam") else tr("Jam de {0}", room.host), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                        Text(linkText(), color = if (Jam.link == Jam.Link.LOST) Color(0xFFFFC46B) else JamDim, fontSize = 12.sp)
                    }
                }
                if (room != null && !showInvite && !picking) RoundIcon(Ico.GroupAdd, tr("Invitar")) { showInvite = true } else Spacer(Modifier.size(48.dp))
            }
            when {
                naming != null -> NameStep(Blend.myName(context)) { Blend.setMyName(context, it); val go = naming; naming = null; go?.invoke() }
                room != null && picking -> PickPlaylist { said = Jam.load(it); picking = false; showInvite = false }
                room != null && (showInvite || (Jam.hosting && room.members.size == 1 && room.items.isEmpty())) -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    val logo = remember { BitmapPainter(context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap()) }
                    Text(tr("Que se unan"), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 24.dp))
                    SendRow(tr("Invitar a tus amigos"), Modifier.padding(bottom = 16.dp), 0.dp) { f -> withContext(Dispatchers.IO) { com.example.mussicbrave.Friends.sendJam(listOf(f), Jam.code) } }
                    Invite(logo, 270.dp, tr("Compartir el enlace")) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tr("🎶 Únete a mi Jam en AgommMusic: añade canciones y vota la siguiente.\n{0}", Jam.link()))
                        context.startActivity(Intent.createChooser(send, tr("Invitar al Jam")))
                    }
                    if (said.isNotEmpty()) Text(said, color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
                    if (!showInvite) Box(Modifier.padding(top = 12.dp)) { BigButton(tr("Cargar una playlist"), filled = false) { picking = true } }
                    if (!showInvite) Text(tr("Terminar el Jam"), color = JamDim, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(50)).clickable { Jam.leave() }.padding(14.dp))
                }
                room != null -> Room(room, said) { picking = true }
                busy || Jam.active -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp))
                    Text(tr("Entrando en el Jam…"), color = JamDim, fontSize = 15.sp, modifier = Modifier.padding(top = 18.dp))
                }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Text(tr("Una cola\nentre todos"), color = Color.White, fontSize = 42.sp, lineHeight = 45.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Tus amigos añaden canciones y votáis cuál suena después. La música sale de quien crea el Jam."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 12.dp, bottom = 28.dp))
                    BigButton(tr("Crear un Jam")) { Jam.notice = null; ready { busy = true; scope.launch { Jam.create(Blend.myName(context), outside); Jam.playing(now, true); busy = false } } }
                    Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(tr("Amigos fuera de esta Wi-Fi"), color = Color.White, fontSize = 16.sp)
                            Text(if (outside) tr("También pueden entrar, por internet") else tr("Solo entra quien esté en tu Wi-Fi"), color = JamDim, fontSize = 13.sp)
                        }
                        Switch(outside, { outside = it }, colors = SwitchDefaults.colors(checkedTrackColor = JamAccent, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.15f), uncheckedBorderColor = Color.Transparent))
                    }
                    Text(tr("¿Te han invitado?"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 44.dp, bottom = 14.dp))
                    CodeField(typed, { typed = it; Jam.notice = null })
                    Jam.notice?.let { Text(it, color = Color(0xFFFFB4A9), fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp)) }
                    Box(Modifier.padding(top = 18.dp)) { BigButton(tr("Unirme"), filled = false, enabled = typed.length == 8) { join(typed) } }
                }
            }
        }
    }
}

@Composable
internal fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp)) }

@Composable
internal fun NameStep(initial: String, onDone: (String) -> Unit) = Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
    var name by remember { mutableStateOf(initial) }
    Text(tr("¿Cómo te llamas?"), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
    Text(tr("Es lo único que verán los demás."), color = JamDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
    BasicTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(JamAccent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        decorationBox = { inner -> Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)).padding(20.dp)) { if (name.isEmpty()) Text(tr("Tu nombre"), color = JamDim, fontSize = 24.sp); inner() } })
    Box(Modifier.padding(top = 22.dp)) { BigButton(tr("Continuar"), enabled = name.isNotBlank()) { onDone(name) } }
}

@Composable
private fun Room(room: Jam.Room, said: String, onPick: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(query) {
        if (query.isBlank()) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        results = withContext(Dispatchers.IO) { YouTubeMusic.init(context); runCatching { YouTubeMusic.searchSongs(query.trim()).map { it.song }.take(12) }.getOrDefault(emptyList()) }
    }
    BackHandler(query.isNotEmpty()) { query = "" }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)) {
            if (query.isNotBlank()) {
                itemsIndexed(results, key = { _, s -> "r" + s.id }) { _, s -> Found(s, room.items.any { it.song.id == s.id }) }
                return@LazyColumn
            }
            item(key = "now") { Column { NowPlaying(room); Spacer(Modifier.height(20.dp)); People(room) } }
            item(key = "title") {
                Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Siguientes"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onPick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ico.QueueMusic, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(tr("Cargar una playlist"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            if (room.items.isEmpty()) item(key = "empty") { Text(tr("Aún no hay ninguna. Añade la primera aquí abajo."), color = JamDim, fontSize = 15.sp, modifier = Modifier.padding(vertical = 10.dp)) }
            itemsIndexed(room.items, key = { _, i -> i.song.id }) { n, i -> QueueItem(i, n == 0, Modifier.animateItem()) }
            item(key = "leave") {
                Text(if (Jam.hosting) tr("Terminar el Jam") else tr("Salir del Jam"), color = JamDim, fontSize = 15.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp).clip(RoundedCornerShape(50)).clickable { Jam.leave() }.padding(14.dp))
            }
        }
        if (said.isNotEmpty()) Text(said, color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        SearchField(query, Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { query = it }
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
internal fun CodeField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, read: (String) -> String = { Jam.codeFrom(it) ?: Jam.normalize(it) }) = BasicTextField(
    value, { onChange(read(it).take(8)) }, modifier, singleLine = true,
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
                            .border(1.5.dp, if (here) JamAccent else Color.Transparent, RoundedCornerShape(12.dp)),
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
internal fun Invite(logo: Painter, side: Dp, button: String, url: String = Jam.link(), code: String = Jam.code, onSend: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    QrView(url, logo, side, colors = listOf(Color(0xFF111111), Color(0xFF111111)))
    Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        listOf(code.take(4), code.drop(4)).forEach { Text(it, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 5.sp) }
    }
    Text(tr("Apunta con la cámara del móvil o escribe el código"), color = JamDim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
    BigButton(button, onClick = onSend)
}

@Composable
internal fun BigButton(text: String, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(50)).background(if (filled) JamAccent.copy(alpha = if (enabled) 1f else 0.35f) else Color.White.copy(alpha = 0.12f))
        .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 30.dp, vertical = 15.dp), contentAlignment = Alignment.Center
) { Text(text, color = if (filled) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1) }

/** Lo que suena: portada grande y el título al lado. */
@Composable
private fun NowPlaying(room: Jam.Room) {
    val s = room.now ?: return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Cover(s.thumbnailUrl, 104.dp, 14.dp)
        Column(Modifier.weight(1f).padding(start = 18.dp)) {
            Text(if (room.playing) tr("Sonando ahora") else tr("En pausa"), color = JamDim, fontSize = 13.sp)
            Text(s.title, color = Color.White, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Text(s.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Una canción de la cola, con sus votos. La primera es la que va a sonar. */
@Composable
private fun QueueItem(i: Jam.Item, first: Boolean, modifier: Modifier) {
    val voted = Jam.me in i.votes
    val pill by animateColorAsState(if (voted) JamAccent else Color.White.copy(alpha = 0.12f))
    val ink = if (voted) Color.Black else Color.White
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = if (first) 0.13f else 0.06f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(i.song.thumbnailUrl, 52.dp, 10.dp)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(i.song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (first) tr("La próxima · ") else "") + i.song.artist + " · " + if (i.by == Jam.me) tr("la has puesto tú") else i.byName, color = JamDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (Jam.canRemove(i)) Box(Modifier.size(36.dp).clip(CircleShape).clickable { Jam.remove(i.song.id) }, contentAlignment = Alignment.Center) { Icon(Ico.Close, tr("Quitar"), tint = JamDim, modifier = Modifier.size(16.dp)) }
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
        Text(s.artist, color = JamDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Box(Modifier.size(38.dp).clip(CircleShape).background(if (there) Color.Transparent else Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(if (there) Ico.Check else Ico.Add, if (there) tr("Ya está en el Jam") else tr("Añadir"), tint = if (there) JamAccent else Color.White, modifier = Modifier.size(20.dp))
    }
}

/** Tus playlists, para cargar una entera en el Jam. */
@Composable
private fun PickPlaylist(onPick: (List<Song>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { com.example.mussicbrave.PlaylistDatabaseHelper(context.applicationContext) }
    val data by androidx.compose.runtime.produceState<Triple<List<com.example.mussicbrave.Playlist>, Map<Long, List<String>>, List<Song>>?>(null) {
        value = withContext(Dispatchers.IO) { Triple(db.getAllPlaylists().filter { it.songsCount > 0 }, db.getPlaylistCovers(), db.getLikedSongs()) }
    }
    val d = data ?: return
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "title") {
            Text(tr("Elige una playlist"), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text(tr("Sus canciones entran de fondo: lo que añadáis o votéis suena antes."), color = JamDim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
            if (d.first.isEmpty() && d.third.isEmpty()) Text(tr("Aún no tienes ninguna playlist con canciones"), color = Color.White, fontSize = 15.sp)
        }
        if (d.third.isNotEmpty()) item(key = "liked") {
            PickRow(tr("Me gusta"), d.third.size, { Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(0xFF450AF5), Color(0xFF8E8EE5)))), contentAlignment = Alignment.Center) { Icon(Ico.Favorite, null, tint = Color.White, modifier = Modifier.size(24.dp)) } }) { onPick(d.third) }
        }
        itemsIndexed(d.first, key = { _, p -> p.id }) { _, p ->
            PickRow(p.name, p.songsCount, { com.example.mussicbrave.ui.components.MosaicCover(d.second[p.id].orEmpty(), Modifier.size(56.dp), RoundedCornerShape(10.dp)) }) {
                scope.launch { onPick(withContext(Dispatchers.IO) { db.getSongsForPlaylist(p.id) }) }
            }
        }
    }
}

@Composable
private fun PickRow(name: String, count: Int, cover: @Composable () -> Unit, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically
) {
    cover()
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(com.example.mussicbrave.songsLabel(count), color = JamDim, fontSize = 14.sp)
    }
    Icon(Ico.Add, null, tint = Color.White, modifier = Modifier.padding(end = 6.dp).size(22.dp))
}

@Composable
private fun SearchField(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) = BasicTextField(
    value, onChange, modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(JamAccent),
    decorationBox = { inner ->
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ico.Search, null, tint = JamDim, modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                if (value.isEmpty()) Text(tr("Añade una canción"), color = JamDim, fontSize = 16.sp)
                inner()
            }
            if (value.isNotEmpty()) Icon(Ico.Close, tr("Borrar"), tint = JamDim, modifier = Modifier.size(18.dp).clickable { onChange("") })
        }
    }
)

private fun linkText() = when (Jam.link) {
    Jam.Link.LOST -> tr("Reconectando…")
    Jam.Link.INTERNET -> tr("Conectado por internet")
    else -> if (Jam.hosting) tr("La música suena aquí") else tr("Conectado por la Wi-Fi")
}
