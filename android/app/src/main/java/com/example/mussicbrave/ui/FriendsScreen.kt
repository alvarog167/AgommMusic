package com.example.mussicbrave.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.repeatOnLifecycle
import com.example.mussicbrave.Friends
import com.example.mussicbrave.Names
import com.example.mussicbrave.Song
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.QrView
import com.example.mussicbrave.ui.components.bounceClick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Soft = Color.White.copy(alpha = 0.1f)
private val Bad = Color(0xFFFFB4A9)

/** El círculo de un amigo: su inicial en su color, con un aro si está escuchando algo. */
@Composable
fun FriendFace(p: Friends.Person, side: Dp, modifier: Modifier = Modifier, live: Boolean = false) =
    Box(modifier.size(side).then(if (live) Modifier.border(2.dp, JamAccent, CircleShape).padding(4.dp) else Modifier).clip(CircleShape).background(Color(Friends.tint(p.user))), contentAlignment = Alignment.Center) {
        Text(Friends.letter(p.user.ifBlank { p.shown }), color = Color.Black.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = (side.value * if (live) 0.36f else 0.42f).sp)
    }

/** Trae lo nuevo de tus amigos mientras la app está a la vista, y lo avisa. */
@Composable
fun FriendsNews(tell: (String) -> Unit) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val email = com.example.mussicbrave.CloudAccount.email
    LaunchedEffect(owner, email) {
        if (email == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            withContext(Dispatchers.IO) { Friends.refresh() }
            // Sin amigos ni solicitudes no hace falta seguir preguntando
            while (true) { delay(90_000); if (Friends.list.isNotEmpty() || Friends.sent.isNotEmpty()) withContext(Dispatchers.IO) { Friends.look() } }
        }
    }
    LaunchedEffect(Friends.news) { Friends.news?.let { Friends.news = null; tell(it) } }
}

/** Tus amigos a pantalla completa, con el mismo aire que Jam: quién escucha qué, lo que os mandáis y añadir a alguien. */
@Composable
fun FriendsScreen(
    initialUser: String?, openId: Long?, now: Song?,
    onPlay: (Song, source: String) -> Unit,
    onGift: (Friends.Gift) -> Unit,
    onJam: (Friends.Person) -> Unit,
    onBlend: (Friends.Person) -> Unit,
    onDismiss: () -> Unit
) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(initialUser != null) }
    var typed by remember { mutableStateOf(initialUser.orEmpty()) }
    var open by remember { mutableStateOf(openId) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(said) { if (said != null) { delay(4_000); said = null } }
    LaunchedEffect(Unit) {
        while (true) { error = withContext(Dispatchers.IO) { Friends.refresh() }.takeIf { !Friends.loaded || it == null }; delay(30_000) }
    }
    LaunchedEffect(Friends.box) { delay(1_500); withContext(Dispatchers.IO) { Friends.saw() } }
    fun run(ok: String? = null, work: () -> String?) {
        busy = true; error = null
        scope.launch { val e = withContext(Dispatchers.IO) { work() }; error = e; if (e == null && ok != null) said = ok; busy = false }
    }
    fun add() {
        var friends = false
        busy = true; error = null
        scope.launch {
            error = withContext(Dispatchers.IO) { Friends.add(typed) { friends = it } }; busy = false
            if (error == null) { said = if (friends) tr("Ya sois amigos") else tr("Solicitud mandada"); typed = ""; adding = false }
        }
    }
    val friend = open?.let { id -> Friends.list.firstOrNull { it.id == id } }
    fun back() { error = null; if (adding) adding = false else open = null }
    val inside = adding || friend != null
    BackHandler(inside) { back() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Glow((friend?.song ?: Friends.list.firstOrNull { it.live }?.song ?: now)?.thumbnailUrl)
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(if (inside) Ico.ArrowBack else Ico.KeyboardArrowDown, if (inside) tr("Atrás") else tr("Cerrar")) { if (inside) back() else onDismiss() }
                Spacer(Modifier.weight(1f))
                if (!inside && Names.user.isNotEmpty()) RoundIcon(Ico.GroupAdd, tr("Añadir a un amigo")) { error = null; adding = true }
            }
            when {
                Names.user.isEmpty() -> Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
                    Text(tr("Primero,\ntu @usuario"), color = Color.White, fontSize = 38.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Es como te encuentran tus amigos. Tu correo no lo ve nadie."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 12.dp, bottom = 26.dp))
                    BigButton(tr("Elegir @usuario")) { Names.open = true }
                }
                adding -> Add(context, typed, busy, error, { typed = it; error = null }, ::add)
                friend != null -> Detail(friend, now, busy, error, onPlay, onJam, onBlend, ::run) { open = null }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(tr("Tus amigos"), color = Color.White, fontSize = 42.sp, lineHeight = 45.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 18.dp))
                    error?.let { Text(it, color = Bad, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp)) }
                    Friends.asks.forEach { p -> AskCard(p, busy) { yes, block -> run(if (yes) tr("Ya sois amigos") else null) { Friends.answer(p, yes, block) } } }
                    if (Friends.box.isNotEmpty()) {
                        Title(tr("Para ti"))
                        Friends.box.take(20).forEach { g -> GiftRow(g, onOpen = { onGift(g) }) { scope.launch(Dispatchers.IO) { Friends.done(g) } } }
                    }
                    when {
                        Friends.list.isNotEmpty() -> {
                            if (Friends.asks.isNotEmpty() || Friends.box.isNotEmpty()) Title(tr("Amigos"))
                            Friends.list.forEach { f -> FriendRow(f) { error = null; open = f.id } }
                        }
                        !Friends.loaded && error == null -> Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(32.dp)) }
                        Friends.asks.isEmpty() -> Column(Modifier.padding(horizontal = 4.dp)) {
                            Text(tr("Mira qué escuchan, mandaos canciones y playlists, y montad una Jam sin andar pasando códigos."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(bottom = 22.dp))
                        }
                    }
                    if (Friends.loaded) Box(Modifier.padding(start = 4.dp, top = if (Friends.list.isEmpty()) 0.dp else 18.dp)) { BigButton(tr("Añadir a un amigo")) { error = null; adding = true } }
                    if (Friends.sent.isNotEmpty()) {
                        Title(tr("Esperando respuesta"))
                        Friends.sent.forEach { p -> PersonRow(p, tr("Cancelar")) { run { Friends.remove(p) } } }
                    }
                    if (Friends.loaded) Row(Modifier.fillMaxWidth().padding(top = 30.dp).clip(RoundedCornerShape(20.dp)).background(Soft).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 14.dp)) {
                            Text(tr("Enseñar lo que escucho"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(tr("Solo lo ven tus amigos, y solo lo último. En sesión privada, nada."), color = JamDim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        Switch(Friends.share, { on -> run { Friends.setShare(on) } }, enabled = !busy, colors = SwitchDefaults.colors(checkedTrackColor = JamAccent, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.15f), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent, disabledCheckedTrackColor = JamAccent.copy(alpha = 0.5f), disabledUncheckedBorderColor = Color.Transparent))
                    }
                    if (Friends.blocked.isNotEmpty()) {
                        var show by remember { mutableStateOf(false) }
                        Text(tr("Bloqueados ({0})", Friends.blocked.size), color = JamDim, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp).clip(RoundedCornerShape(50)).clickable { show = !show }.padding(10.dp))
                        AnimatedVisibility(show) { Column { Friends.blocked.forEach { p -> PersonRow(p, tr("Desbloquear")) { run { Friends.unblock(p) } } } } }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
        AnimatedVisibility(said != null, Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(24.dp)) {
            var keep by remember { mutableStateOf("") }; said?.let { keep = it }
            Text(keep, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp))
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp))

@Composable
private fun AskCard(p: Friends.Person, busy: Boolean, onAnswer: (yes: Boolean, block: Boolean) -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(20.dp)).background(Soft).padding(16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FriendFace(p, 52.dp)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(p.shown, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr("@{0} quiere que seáis amigos", p.user), color = JamDim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill(tr("Aceptar"), Modifier.weight(1f), JamAccent, Color.Black, !busy) { onAnswer(true, false) }
        Pill(tr("Rechazar"), Modifier.weight(1f), enabled = !busy) { onAnswer(false, false) }
        Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(enabled = !busy) { onAnswer(false, true) }, contentAlignment = Alignment.Center) { Icon(Ico.Block, tr("Bloquear"), tint = Color.White, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, back: Color = Color.White.copy(alpha = 0.12f), color: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.height(44.dp).clip(RoundedCornerShape(50)).background(back).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }

/** Algo que te han mandado. */
@Composable
private fun GiftRow(g: Friends.Gift, onOpen: () -> Unit, onDone: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Soft).clickable(onClick = onOpen).padding(10.dp), verticalAlignment = Alignment.CenterVertically
) {
    Box {
        if (g.song != null) Artwork(g.song.thumbnailUrl, Modifier.size(56.dp), RoundedCornerShape(10.dp))
        else Box(Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(when (g.kind) { Friends.Kind.JAM -> Ico.Group; Friends.Kind.BLEND -> Ico.Shuffle; else -> Ico.QueueMusic }, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        if (g.kind == Friends.Kind.LIKE) Icon(Ico.Favorite, null, tint = JamAccent, modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(18.dp))
    }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(when (g.kind) {
            Friends.Kind.SONG, Friends.Kind.LIKE -> g.song?.title.orEmpty()
            Friends.Kind.LIST -> g.title.ifBlank { tr("Playlist compartida") }
            Friends.Kind.JAM -> tr("Únete a su Jam"); Friends.Kind.BLEND -> tr("Mezclad vuestros gustos")
        }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(Friends.what(g) + (if (g.kind == Friends.Kind.LIST && g.count > 0) " · " + songsLabel(g.count) else ""), color = JamDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Text(Friends.ago(g.at), color = JamDim, fontSize = 12.sp, maxLines = 1)
    }
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onDone), contentAlignment = Alignment.Center) { Icon(Ico.Close, tr("Quitar"), tint = JamDim, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun FriendRow(f: Friends.Friend, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen).padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically
) {
    FriendFace(f, 54.dp, live = f.live)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(f.shown, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(f.song?.let { it.title + " · " + it.artist } ?: "@${f.user}", color = if (f.live) JamAccent else JamDim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
        if (f.song != null && !f.live) Text(Friends.ago(f.heard), color = JamDim, fontSize = 12.sp)
    }
    if (f.song != null) Artwork(f.song.thumbnailUrl, Modifier.size(46.dp), RoundedCornerShape(8.dp))
}

@Composable
private fun PersonRow(p: Friends.Person, button: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    FriendFace(p, 44.dp)
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
        Text(p.shown, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("@${p.user}", color = JamDim, fontSize = 13.sp, maxLines = 1)
    }
    Pill(button, onClick = onClick)
}

/** Un amigo: qué escucha y qué podéis hacer juntos. */
@Composable
private fun ColumnScope.Detail(
    f: Friends.Friend, now: Song?, busy: Boolean, error: String?, onPlay: (Song, String) -> Unit, onJam: (Friends.Person) -> Unit, onBlend: (Friends.Person) -> Unit,
    run: (String?, () -> String?) -> Unit, onGone: () -> Unit
) = Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    var leaving by remember { mutableStateOf(false) }
    FriendFace(f, 116.dp, Modifier.padding(top = 4.dp), live = f.live)
    Text(f.shown, color = Color.White, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp))
    Text("@${f.user}", color = JamDim, fontSize = 15.sp)
    f.song?.let { s ->
        Column(Modifier.fillMaxWidth().padding(top = 24.dp).clip(RoundedCornerShape(20.dp)).background(Soft).padding(16.dp)) {
            Text(if (f.live) tr("Escuchando ahora") else tr("Lo último, {0}", Friends.ago(f.heard)), color = if (f.live) JamAccent else JamDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(s.thumbnailUrl, Modifier.size(64.dp), RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(s.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, color = JamDim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                var liked by remember(s.id) { mutableStateOf(false) }
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = !liked && !busy) { liked = true; run(tr("Se lo hemos dicho")) { Friends.sendLike(f, s) } }, contentAlignment = Alignment.Center) {
                    Icon(if (liked) Ico.Favorite else Ico.FavoriteBorder, tr("Decirle que te gusta"), tint = if (liked) JamAccent else Color.White, modifier = Modifier.size(24.dp))
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(JamAccent).clickable { onPlay(s, tr("De {0}", f.shown)) }, contentAlignment = Alignment.Center) { Icon(Ico.PlayArrow, tr("Reproducir"), tint = Color.Black) }
            }
        }
    }
    error?.let { Text(it, color = Bad, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp)) }
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(20.dp)).background(Soft)) {
        Do(Ico.Group, tr("Escuchar juntos"), tr("Le invitas a una Jam: la cola entre los dos")) { onJam(f) }
        Do(Ico.Shuffle, tr("Mezclar vuestros gustos"), tr("Un Blend: una playlist de los dos que cambia cada día")) { onBlend(f) }
        if (now != null) Do(Ico.Share, tr("Mandarle lo que suena"), now.title, !busy) { run(tr("Mandada a {0}", f.shown)) { Friends.sendSong(listOf(f), now) } }
    }
    Text(tr("Dejar de ser amigos"), color = JamDim, fontSize = 15.sp, modifier = Modifier.padding(top = 16.dp).clip(RoundedCornerShape(50)).clickable { leaving = !leaving }.padding(14.dp))
    AnimatedVisibility(leaving) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(tr("Quitar"), back = Color(0xFFFFB4A9), color = Color.Black, enabled = !busy) { run(null) { Friends.remove(f) }; onGone() }
            Pill(tr("Quitar y bloquear"), enabled = !busy) { run(null) { Friends.remove(f, block = true) }; onGone() }
        }
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
private fun Do(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, enabled: Boolean = true, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically
) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(text, color = JamDim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Icon(Ico.ChevronRight, null, tint = JamDim, modifier = Modifier.size(20.dp))
}

/** Añadir a alguien por su @usuario, y tu enlace y tu QR para que te añadan a ti. */
@Composable
private fun Add(context: Context, typed: String, busy: Boolean, error: String?, onChange: (String) -> Unit, onAdd: () -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
    val user = Friends.codeFrom(typed) ?: Names.login(typed)
    Text(tr("Añade a\nun amigo"), color = Color.White, fontSize = 42.sp, lineHeight = 45.sp, fontWeight = FontWeight.Bold)
    BasicTextField(typed, { onChange(Friends.codeFrom(it) ?: Names.typed(it)) }, Modifier.fillMaxWidth().padding(top = 22.dp), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(JamAccent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (user != null && !busy) onAdd() }),
        decorationBox = { inner -> Row(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)).padding(18.dp)) { Text("@", color = JamDim, fontSize = 22.sp, fontWeight = FontWeight.SemiBold); Box(Modifier.weight(1f)) { if (typed.isEmpty()) Text(tr("su.usuario"), color = JamDim, fontSize = 22.sp); inner() } } })
    error?.let { Text(it, color = Bad, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp)) }
    Box(Modifier.padding(top = 18.dp)) { BigButton(tr("Mandar solicitud"), enabled = user != null && !busy, onClick = onAdd) }
    Column(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 24.dp).clip(RoundedCornerShape(24.dp)).background(Soft).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val logo = remember { BitmapPainter(context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap()) }
        Text(tr("O que te añadan a ti"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("@" + Names.user, color = JamDim, fontSize = 16.sp, modifier = Modifier.padding(top = 2.dp, bottom = 18.dp))
        QrView(Friends.link(), logo, 200.dp, colors = listOf(Color(0xFF111111), Color(0xFF111111)))
        Box(Modifier.padding(top = 20.dp)) { BigButton(tr("Compartir mi enlace"), filled = false) {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Friends.shareText()), tr("Compartir mi enlace")))
        } }
    }
}

/** Los amigos en fila en Inicio: quién está escuchando y qué, y el botón de añadir. */
@Composable
fun FriendsStrip(onOpen: (Friends.Friend?) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
    @Composable fun One(name: String, sub: String, subColor: Color, onClick: () -> Unit, face: @Composable () -> Unit) =
        Column(Modifier.width(84.dp).bounceClick(0.94f, onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            face()
            Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
            if (sub.isNotEmpty()) Text(sub, color = subColor, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        }
    val n = Friends.fresh
    One(tr("Amigos"), if (n > 0) (if (n == 1) tr("1 novedad") else tr("{0} novedades", n)) else tr("Ver todos"), if (n > 0) JamAccent else JamDim, { onOpen(null) }) {
        Box {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) { Icon(Ico.Group, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
            if (n > 0) Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(JamAccent), contentAlignment = Alignment.Center) { Text(if (n > 9) "9+" else "$n", color = Color.Black, fontSize = 11.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold) }
        }
    }
    Friends.list.take(20).forEach { f -> One(f.shown, f.song?.title.orEmpty(), if (f.live) JamAccent else JamDim, { onOpen(f) }) { FriendFace(f, 64.dp, live = f.live) } }
}

/** Una fila de amigos para mandarles algo: al tocar uno se le manda y queda marcado. Sin amigos no sale nada. */
@Composable
fun SendRow(title: String, modifier: Modifier = Modifier, side: Dp = 24.dp, send: suspend (Friends.Friend) -> String?) {
    val scope = rememberCoroutineScope()
    var done by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var going by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    if (Friends.list.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = side))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = (side - 8.dp).coerceAtLeast(0.dp), vertical = 10.dp)) {
            Friends.list.sortedBy { it.shown.lowercase() }.forEach { f ->
                val sent = f.id in done
                Column(Modifier.width(76.dp).bounceClick(0.94f) {
                    if (going != null || sent) return@bounceClick
                    going = f.id; error = null
                    scope.launch { error = send(f); if (error == null) done = done + f.id; going = null }
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        FriendFace(f, 54.dp)
                        if (sent || going == f.id) Box(Modifier.size(54.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) {
                            if (sent) Icon(Ico.Check, tr("Enviado"), tint = JamAccent, modifier = Modifier.size(26.dp)) else CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        }
                    }
                    Text(if (sent) tr("Enviado") else f.shown, color = if (sent) JamAccent else Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp))
                }
            }
        }
        error?.let { Text(it, color = Bad, fontSize = 13.sp, modifier = Modifier.padding(horizontal = side)) }
    }
}

/** Mandar una canción a tus amigos. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SendSongSheet(song: Song, onDismiss: () -> Unit) = SpotifySheet(onDismiss) { _ ->
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(song.thumbnailUrl, Modifier.size(54.dp), RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(song.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, color = JamDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    SendRow(tr("Mandar a un amigo")) { f -> withContext(Dispatchers.IO) { Friends.sendSong(listOf(f), song) } }
    Spacer(Modifier.height(12.dp))
}
