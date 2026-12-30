package com.agomm.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Account
import com.agomm.music.Friends
import com.agomm.music.Jam
import com.agomm.music.JamPc
import com.agomm.music.Names
import com.agomm.music.Player
import com.agomm.music.PlaylistShare
import com.agomm.music.SharedPlaylist
import com.agomm.music.songsLabel
import com.agomm.music.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.08f)
private val Bad = Color(0xFFFFB4A9)
private val work = CoroutineScope(SupervisorJob() + Dispatchers.Swing) // lo que se manda no se corta por cambiar de pantalla

/** El círculo de un amigo: su inicial en su color, con un aro si está escuchando algo. */
@Composable
fun FriendFace(p: Friends.Person, side: Dp, modifier: Modifier = Modifier, live: Boolean = false) =
    Box(modifier.size(side).then(if (live) Modifier.border(2.dp, Green, CircleShape).padding(4.dp) else Modifier).clip(CircleShape).background(Color(Friends.tint(p.user))), contentAlignment = Alignment.Center) {
        Text(Friends.letter(p.user.ifBlank { p.shown }), color = Color.Black.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = (side.value * if (live) 0.36f else 0.42f).sp)
    }

/** Trae lo nuevo de tus amigos mientras la app está abierta, y lo avisa. */
@Composable
fun FriendsHost() {
    val looking = com.agomm.music.windowShown && com.agomm.music.windowFocused
    LaunchedEffect(Account.email, looking) { if (Account.email != null && looking) Friends.watch(false) }
    LaunchedEffect(Friends.news) { Friends.news?.let { Friends.news = null; if (Nav.screen != Screen.Friends) Nav.offer(it, tr("Ver")) { Nav.go(Screen.Friends) } } }
}

/** Crea un Jam (o usa el que ya hay) y le manda la invitación. */
private fun inviteToJam(p: Friends.Person) {
    if (JamPc.name.isBlank()) return
    Nav.go(Screen.Jam)
    work.launch {
        if (Jam.room == null) { Jam.create(JamPc.name, true); Jam.playing(Player.current, Player.isPlaying) }
        if (Jam.room == null) return@launch
        Nav.toast(withContext(Dispatchers.IO) { Friends.sendJam(listOf(p), Jam.code) } ?: tr("Invitación mandada a {0}", p.shown))
    }
}

private fun openGift(g: Friends.Gift) {
    when (g.kind) {
        Friends.Kind.SONG, Friends.Kind.LIKE -> g.song?.let { Player.play(listOf(it), source = tr("De {0}", g.shown)) }
        Friends.Kind.LIST -> PlaylistShare.open("https://music.gomezcloud.es/p/${g.code}" + if (g.key.isEmpty()) "" else "?c=${g.key}")
        Friends.Kind.JAM -> { Nav.jamCode = g.code; Nav.go(Screen.Jam); work.launch(Dispatchers.IO) { Friends.done(g) } }
        Friends.Kind.BLEND -> { Nav.blendCode = g.code; Nav.go(Screen.Blend); work.launch(Dispatchers.IO) { Friends.done(g) } }
    }
}

/** Tus amigos: a la izquierda quién escucha qué y lo que os mandáis; a la derecha, uno de ellos o cómo añadir. */
@Composable
fun FriendsScreen() {
    var open by remember { mutableStateOf(Nav.friendOpen.also { Nav.friendOpen = null }) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var addError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Nav.friendLink) { Nav.friendLink?.let { typed = it; open = null; Nav.friendLink = null } }
    val looking = com.agomm.music.windowShown && com.agomm.music.windowFocused
    LaunchedEffect(looking) { if (looking) Friends.watch(true) { error = it } }
    LaunchedEffect(Friends.box) { delay(1_500); withContext(Dispatchers.IO) { Friends.saw() } }
    fun run(ok: String? = null, job: () -> String?) {
        busy = true; error = null
        work.launch { val e = withContext(Dispatchers.IO) { job() }; error = e; if (e == null && ok != null) Nav.toast(ok); busy = false }
    }
    fun add() {
        var friends = false
        busy = true; addError = null
        work.launch {
            addError = withContext(Dispatchers.IO) { Friends.add(typed) { friends = it } }; busy = false
            if (addError == null) { Nav.toast(if (friends) tr("Ya sois amigos") else tr("Solicitud mandada")); typed = "" }
        }
    }
    val friend = open?.let { id -> Friends.list.firstOrNull { it.id == id } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Glow((friend?.song ?: Friends.list.firstOrNull { it.live }?.song ?: Player.current)?.thumbnailUrl)
        if (Names.user.isEmpty()) Column(Modifier.align(Alignment.Center).width(520.dp).padding(24.dp)) {
            Text(tr("Primero,\ntu @usuario"), color = Color.White, fontSize = 56.sp, lineHeight = 58.sp, fontWeight = FontWeight.Bold)
            Text(tr("Es como te encuentran tus amigos. Tu correo no lo ve nadie."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 14.dp, bottom = 28.dp))
            JamButton(tr("Elegir @usuario")) { if (Account.email != null) Names.open = true else Nav.go(Screen.Settings) }
        } else BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > 760.dp
            Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                if (wide || friend == null) Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 28.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Tus amigos"), color = Color.White, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        HoverIcon(Ico.Autorenew, tr("Poner al día"), tint = Color.White.copy(alpha = if (busy) 0.4f else 0.85f), size = 22.dp) { if (!busy) run { Friends.again() } }
                    }
                    error?.let { Text(it, color = Bad, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp)) }
                    Friends.asks.forEach { p -> AskCard(p, busy) { yes, block -> run(if (yes) tr("Ya sois amigos") else null) { Friends.answer(p, yes, block) } } }
                    if (Friends.box.isNotEmpty()) {
                        Title(tr("Para ti"))
                        Friends.box.take(20).forEach { g -> GiftRow(g, { openGift(g) }) { work.launch(Dispatchers.IO) { Friends.done(g) } } }
                    }
                    when {
                        Friends.list.isNotEmpty() -> {
                            if (Friends.asks.isNotEmpty() || Friends.box.isNotEmpty()) Title(tr("Amigos"))
                            Friends.list.forEach { f -> FriendRow(f, f.id == friend?.id) { error = null; open = if (open == f.id) null else f.id } }
                        }
                        !Friends.loaded && error == null -> Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(32.dp)) }
                        Friends.asks.isEmpty() -> Text(tr("Mira qué escuchan, mandaos canciones y playlists, y montad una Jam sin andar pasando códigos."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                    if (Friends.sent.isNotEmpty()) {
                        Title(tr("Esperando respuesta"))
                        Friends.sent.forEach { p -> PersonRow(p, tr("Cancelar")) { run { Friends.remove(p) } } }
                    }
                    if (Friends.loaded) Row(Modifier.fillMaxWidth().padding(top = 26.dp).clip(RoundedCornerShape(18.dp)).background(Soft).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 14.dp)) {
                            Text(tr("Enseñar lo que escucho"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(tr("Solo lo ven tus amigos, y solo lo último. En sesión privada, nada."), color = Dim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        Switch(Friends.share, { on -> run { Friends.setShare(on) } }, enabled = !busy, colors = SwitchDefaults.colors(checkedTrackColor = Green, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.15f), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent, disabledCheckedTrackColor = Green.copy(alpha = 0.5f), disabledUncheckedBorderColor = Color.Transparent))
                    }
                    if (Friends.blocked.isNotEmpty()) {
                        var show by remember { mutableStateOf(false) }
                        Text(tr("Bloqueados ({0})", Friends.blocked.size), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(50)).clickable { show = !show }.padding(10.dp))
                        AnimatedVisibility(show) { Column { Friends.blocked.forEach { p -> PersonRow(p, tr("Desbloquear")) { run { Friends.unblock(p) } } } } }
                    }
                    if (!wide) { Spacer(Modifier.height(28.dp)); AddCard(typed, busy, addError, { typed = it; addError = null }, ::add) }
                }
                if (wide || friend != null) Column((if (wide) Modifier.width(340.dp) else Modifier.weight(1f)).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (friend != null) Detail(friend, busy, ::run) { open = null }
                    else AddCard(typed, busy, addError, { typed = it; addError = null }, ::add)
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp))

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, back: Color = Color.White.copy(alpha = 0.12f), color: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.height(40.dp).clip(RoundedCornerShape(50)).background(back).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }

@Composable
private fun AskCard(p: Friends.Person, busy: Boolean, onAnswer: (yes: Boolean, block: Boolean) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(18.dp)).background(Soft).padding(16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FriendFace(p, 48.dp)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(p.shown, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr("@{0} quiere que seáis amigos", p.user), color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill(tr("Aceptar"), Modifier.weight(1f), Green, Color.Black, !busy) { onAnswer(true, false) }
        Pill(tr("Rechazar"), Modifier.weight(1f), enabled = !busy) { onAnswer(false, false) }
        HoverIcon(Ico.Block, tr("Bloquear"), size = 18.dp) { if (!busy) onAnswer(false, true) }
    }
}

/** Algo que te han mandado. */
@Composable
private fun GiftRow(g: Friends.Gift, onOpen: () -> Unit, onDone: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Soft).clickable(onClick = onOpen).padding(10.dp), verticalAlignment = Alignment.CenterVertically
) {
    Box {
        if (g.song != null) Thumb(g.song.thumbnailUrl, Modifier.size(52.dp), 8.dp)
        else Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(when (g.kind) { Friends.Kind.JAM -> Ico.Group; Friends.Kind.BLEND -> Ico.Shuffle; else -> Ico.QueueMusic }, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        if (g.kind == Friends.Kind.LIKE) Icon(Ico.Favorite, null, tint = Green, modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(17.dp))
    }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(when (g.kind) {
            Friends.Kind.SONG, Friends.Kind.LIKE -> g.song?.title.orEmpty()
            Friends.Kind.LIST -> g.title.ifBlank { tr("Playlist compartida") }
            Friends.Kind.JAM -> tr("Únete a su Jam"); Friends.Kind.BLEND -> tr("Mezclad vuestros gustos")
        }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(Friends.what(g) + (if (g.kind == Friends.Kind.LIST && g.count > 0) " · " + songsLabel(g.count) else "") + " · " + Friends.ago(g.at), color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
    HoverIcon(Ico.Close, tr("Quitar"), size = 16.dp, onClick = onDone)
}

@Composable
private fun FriendRow(f: Friends.Friend, selected: Boolean, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent).clickable(onClick = onOpen).padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically
) {
    FriendFace(f, 50.dp, live = f.live)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(f.shown, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(f.song?.let { it.title + " · " + it.artist + if (f.live) "" else " · " + Friends.ago(f.heard) } ?: "@${f.user}", color = if (f.live) Green else Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
    }
    if (f.song != null) Thumb(f.song.thumbnailUrl, Modifier.size(42.dp), 6.dp)
}

@Composable
private fun PersonRow(p: Friends.Person, button: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
    FriendFace(p, 42.dp)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(p.shown, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("@${p.user}", color = Dim, fontSize = 13.sp, maxLines = 1)
    }
    Pill(button, onClick = onClick)
}

/** Un amigo: qué escucha y qué podéis hacer juntos. */
@Composable
private fun Detail(f: Friends.Friend, busy: Boolean, run: (String?, () -> String?) -> Unit, onClose: () -> Unit) {
    var leaving by remember(f.id) { mutableStateOf(false) }
    val now = Player.current
    Box(Modifier.fillMaxWidth()) {
        FriendFace(f, 104.dp, Modifier.align(Alignment.TopCenter), live = f.live)
        Box(Modifier.align(Alignment.TopEnd)) { HoverIcon(Ico.Close, tr("Cerrar"), size = 18.dp, onClick = onClose) }
    }
    Text(f.shown, color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
    Text("@${f.user}", color = Dim, fontSize = 14.sp)
    f.song?.let { s ->
        Column(Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(18.dp)).background(Soft).padding(14.dp)) {
            Text(if (f.live) tr("Escuchando ahora") else tr("Lo último, {0}", Friends.ago(f.heard)), color = if (f.live) Green else Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(s.thumbnailUrl, Modifier.size(56.dp), 8.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.title, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                var liked by remember(s.id) { mutableStateOf(false) }
                HoverIcon(if (liked) Ico.Favorite else Ico.FavoriteBorder, tr("Decirle que te gusta"), size = 22.dp, active = liked) { if (!liked && !busy) { liked = true; run(tr("Se lo hemos dicho")) { Friends.sendLike(f, s) } } }
                Box(Modifier.padding(start = 4.dp).size(40.dp).clip(CircleShape).background(Green).clickable { Player.play(listOf(s), source = tr("De {0}", f.shown)) }, contentAlignment = Alignment.Center) { Icon(Ico.PlayArrow, tr("Reproducir"), tint = Color.Black, modifier = Modifier.size(22.dp)) }
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(18.dp)).background(Soft)) {
        Do(Ico.Group, tr("Escuchar juntos"), tr("Le invitas a una Jam: la cola entre los dos")) { inviteToJam(f) }
        Do(Ico.Shuffle, tr("Mezclar vuestros gustos"), tr("Un Blend: una playlist de los dos que cambia cada día")) { Nav.blendWith = f; Nav.go(Screen.Blend) }
        if (now != null) Do(Ico.Share, tr("Mandarle lo que suena"), now.title, !busy) { run(tr("Mandada a {0}", f.shown)) { Friends.sendSong(listOf(f), now) } }
    }
    Text(tr("Dejar de ser amigos"), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(50)).clickable { leaving = !leaving }.padding(12.dp))
    AnimatedVisibility(leaving) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(tr("Quitar"), back = Bad, color = Color.Black, enabled = !busy) { run(null) { Friends.remove(f) }; onClose() }
            Pill(tr("Quitar y bloquear"), enabled = !busy) { run(null) { Friends.remove(f, block = true) }; onClose() }
        }
    }
}

@Composable
private fun Do(icon: ImageVector, title: String, text: String, enabled: Boolean = true, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically
) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(text, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Añadir a alguien por su @usuario, y tu enlace y tu QR para que te añadan a ti. */
@Composable
private fun AddCard(typed: String, busy: Boolean, error: String?, onChange: (String) -> Unit, onAdd: () -> Unit) = Column(Modifier.width(340.dp).clip(RoundedCornerShape(24.dp)).background(Soft).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val user = Friends.codeFrom(typed) ?: Names.login(typed)
    DisposableEffect(Unit) { onDispose { Nav.textFocused = false } }
    Text(tr("Añadir a un amigo"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    BasicTextField(typed, { onChange(Friends.codeFrom(it) ?: Names.typed(it)) }, Modifier.fillMaxWidth().padding(top = 16.dp).typing(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = Figtree), cursorBrush = SolidColor(Green),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (user != null && !busy) onAdd() }),
        decorationBox = { inner -> Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.12f)).padding(14.dp)) { Text("@", color = Dim, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Box(Modifier.weight(1f)) { if (typed.isEmpty()) Text(tr("su.usuario"), color = Dim, fontSize = 17.sp); inner() } } })
    error?.let { Text(it, color = Bad, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
    Box(Modifier.padding(top = 14.dp)) { JamButton(tr("Mandar solicitud"), enabled = user != null && !busy, onClick = onAdd) }
    Text(tr("O que te añadan a ti"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp))
    Text("@" + Names.user, color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp))
    QrView(Friends.link(), painterResource("icon.png"), 170.dp, colors = listOf(Color(0xFF111111), Color(0xFF111111)))
    Box(Modifier.padding(top = 16.dp)) { JamButton(tr("Copiar mi enlace"), filled = false) { SharedPlaylist.copyToClipboard(Friends.shareText()); Nav.toast(tr("Enlace copiado: mándaselo a quien quieras")) } }
}

/** Una fila de amigos para mandarles algo: al tocar uno se le manda y queda marcado. Sin amigos no sale nada. */
@Composable
fun SendRow(title: String, modifier: Modifier = Modifier, send: (Friends.Friend) -> String?) {
    var done by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var going by remember { mutableStateOf<Long?>(null) }
    if (Friends.list.isEmpty()) return
    Column(modifier) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp)) {
            Friends.list.sortedBy { it.shown.lowercase() }.forEach { f ->
                val sent = f.id in done
                Column(Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = going == null && !sent) {
                    going = f.id
                    work.launch { val e = withContext(Dispatchers.IO) { send(f) }; if (e == null) done = done + f.id else Nav.toast(e); going = null }
                }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        FriendFace(f, 44.dp)
                        if (sent || going == f.id) Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                            if (sent) Icon(Ico.Check, tr("Enviado"), tint = Green, modifier = Modifier.size(22.dp)) else CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(if (sent) tr("Enviado") else f.shown, color = if (sent) Green else Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp, start = 3.dp, end = 3.dp))
                }
            }
        }
    }
}
