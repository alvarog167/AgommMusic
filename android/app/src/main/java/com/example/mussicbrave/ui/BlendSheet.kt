package com.example.mussicbrave.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.example.mussicbrave.Blend
import com.example.mussicbrave.Song
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.Ico
import kotlinx.coroutines.launch

private val Warn = Color(0xFFFFB4A9)

/** Blend a pantalla completa, con el mismo aire que Jam: tus mezclas con amigos, invitar (QR o enlace) y entrar con un código. */
@Composable
fun BlendSheet(
    initialCode: String?,
    /** Lo que suena: sus colores tiñen el fondo mientras no hay ningún Blend. */
    now: Song?,
    /** El amigo a quien mandar la invitación nada más abrir. */
    invite: com.example.mussicbrave.Friends.Person?,
    onPlay: (songs: List<Song>, index: Int, source: String) -> Unit,
    onSave: (title: String, songs: List<Song>) -> Unit,
    onDismiss: () -> Unit
) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var blends by remember { mutableStateOf<List<Blend.Info>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Blend.Info?>(null) }
    var naming by remember { mutableStateOf<(() -> Unit)?>(null) }
    var typed by remember { mutableStateOf(initialCode.orEmpty()) }
    var invited by remember { mutableStateOf(initialCode != null) }
    var invitation by remember { mutableStateOf<Pair<String, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var told by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        blends = runCatching { Blend.list(context) }.onFailure { error = it.message }.getOrNull() ?: blends.orEmpty()
    }

    fun run(work: suspend () -> Unit) {
        busy = true; error = null
        scope.launch { runCatching { work() }.onFailure { error = it.message }; busy = false }
    }
    /** Antes de invitar o unirse hace falta un nombre (es lo único que ve tu amigo de ti). */
    fun withName(action: () -> Unit) { if (Blend.myName(context).isBlank()) naming = action else action() }
    LaunchedEffect(invite) {
        if (invite == null) return@LaunchedEffect
        withName { run {
            val i = Blend.invite(context); invitation = i
            told = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mussicbrave.Friends.sendBlend(listOf(invite), i.first) } ?: tr("Invitación mandada a {0}", invite.shown)
        } }
    }
    fun join() = withName { run { Blend.join(context, typed); typed = ""; invited = false; reload++ } }
    fun play(b: Blend.Info, songs: List<Song>, i: Int) { onPlay(songs, i, "Blend · ${b.friend}"); onDismiss() }

    val inside = naming != null || invitation != null || open != null || invited
    fun back() { when { naming != null -> naming = null; invitation != null -> { invitation = null; reload++ }; open != null -> open = null; else -> invited = false } }
    BackHandler(inside) { back() }

    val current = open
    val list = blends
    val mixes = remember(list) { list.orEmpty().associate { it.id to Blend.mix(it) } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Glow(((current?.let { mixes[it.id] } ?: mixes.values.firstOrNull { it.songs.isNotEmpty() })?.songs?.firstOrNull() ?: now)?.thumbnailUrl)
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(if (inside) Ico.ArrowBack else Ico.KeyboardArrowDown, if (inside) tr("Atrás") else tr("Cerrar")) { if (inside) back() else onDismiss() }
            }
            when {
                naming != null -> NameStep(Blend.myName(context)) { Blend.setMyName(context, it); val go = naming; naming = null; go?.invoke() }
                invitation != null -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    val (code, url) = invitation ?: return@Column
                    val logo = remember { BitmapPainter(context.packageManager.getApplicationIcon(context.packageName).toBitmap(192, 192).asImageBitmap()) }
                    Text(tr("Invita a un amigo"), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(tr("La invitación es para una persona y vale una semana."), color = JamDim, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                    told?.let { Text(it, color = JamAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 20.dp)) }
                        ?: SendRow(tr("Mandar a un amigo"), Modifier.padding(bottom = 16.dp), 0.dp) { f -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mussicbrave.Friends.sendBlend(listOf(f), code) } }
                    Invite(logo, 260.dp, tr("Compartir el enlace"), url, code) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Blend.shareText(code, url))
                        context.startActivity(Intent.createChooser(send, tr("Invitar a un Blend")))
                    }
                }
                current != null -> Detail(current, error, onPlay = { songs, i -> play(current, songs, i) }, onSave = { onSave(tr("Blend · Tú y {0}", current.friend), it) },
                    onLeave = { run { Blend.leave(current.id); open = null; reload++ } })
                invited -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
                    Text(tr("Te han invitado\na un Blend"), color = Color.White, fontSize = 38.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Mezcla lo que más escuchas y tus Me gusta con los de tu amigo. Los dos veréis esas canciones, tu nombre y nada más."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 12.dp, bottom = 28.dp))
                    Join(typed, busy, error, { typed = it; error = null }, ::join)
                }
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(36.dp)) }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Text(tr("Tu música\ny la suya"), color = Color.White, fontSize = 42.sp, lineHeight = 45.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Una playlist con tus gustos y los de un amigo. Cambia cada día."), color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
                    list.forEach { b -> val m = mixes.getValue(b.id); Card(b, m, onOpen = { error = null; open = b }) { play(b, m.songs, 0) } }
                    Box(Modifier.padding(top = if (list.isEmpty()) 4.dp else 20.dp)) { BigButton(tr("Invitar a un amigo"), enabled = !busy) { withName { run { invitation = Blend.invite(context) } } } }
                    Text(tr("¿Te han invitado?"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 44.dp, bottom = 14.dp))
                    Join(typed, busy, error, { typed = it; error = null }, ::join)
                }
            }
        }
    }
}

@Composable
private fun Join(code: String, busy: Boolean, error: String?, onChange: (String) -> Unit, onJoin: () -> Unit) {
    CodeField(code, onChange, read = { Blend.codeFromLink(it) ?: Blend.normalizeCode(it) })
    error?.let { Text(it, color = Warn, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp)) }
    Box(Modifier.padding(top = 18.dp, bottom = 24.dp)) { BigButton(tr("Unirme"), filled = false, enabled = code.length == 8 && !busy, onClick = onJoin) }
}

/** Portada de la mezcla: cuatro discos vuestros. */
@Composable
private fun MixCover(songs: List<Song>, side: Dp, corner: Dp) {
    val covers = songs.map { it.thumbnailUrl }.distinct().take(4)
    Box(Modifier.size(side).clip(RoundedCornerShape(corner)).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        when {
            covers.isEmpty() -> Icon(Ico.Group, null, tint = JamDim, modifier = Modifier.size(side * 0.4f))
            covers.size < 4 -> Artwork(covers[0], Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            else -> Column { covers.chunked(2).forEach { two -> Row { two.forEach { Artwork(it, Modifier.size(side / 2), RoundedCornerShape(0.dp)) } } } }
        }
    }
}

/** Las iniciales de los dos, una montada sobre la otra. */
@Composable
private fun Faces(b: Blend.Info, side: Dp) = Row {
    listOf(b.me.ifBlank { tr("Tú") }, b.friend).forEachIndexed { i, n ->
        Box(Modifier.offset(x = -side * 0.28f * i.toFloat()).size(side).clip(CircleShape).background(Color(0xFF101010)).padding(2.dp).clip(CircleShape).background(if (i == 0) JamAccent else Color.White), contentAlignment = Alignment.Center) {
            Text(n.take(1).uppercase(), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = (side.value * 0.42f).sp)
        }
    }
}

@Composable
private fun Card(b: Blend.Info, m: Blend.Mix, onOpen: () -> Unit, onPlay: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.1f)).clickable(onClick = onOpen).padding(12.dp), verticalAlignment = Alignment.CenterVertically
) {
    MixCover(m.songs, 84.dp, 12.dp)
    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
        Text(tr("Tú y {0}", b.friend), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(m.match?.let { tr("{0} % en común", it) } ?: tr("Aún faltan escuchas para mezclar"), color = JamDim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
    }
    if (m.songs.isNotEmpty()) Box(Modifier.size(46.dp).clip(CircleShape).background(JamAccent).clickable(onClick = onPlay), contentAlignment = Alignment.Center) { Icon(Ico.PlayArrow, tr("Reproducir"), tint = Color.Black) }
}

@Composable
private fun Detail(b: Blend.Info, error: String?, onPlay: (List<Song>, Int) -> Unit, onSave: (List<Song>) -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    var extra by remember(b.id) { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(b.id) { extra = runCatching { Blend.discovery(context, b) }.getOrDefault(emptyList()) }
    val mix = remember(b, extra) { Blend.mix(b, extra) }
    val news = remember(extra) { extra.map { it.id }.toSet() }
    var leaving by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
        item(key = "head") {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MixCover(mix.songs, 132.dp, 18.dp)
                    Column(Modifier.weight(1f).padding(start = 20.dp)) {
                        Faces(b, 40.dp)
                        Text(tr("Tú y {0}", b.friend), color = Color.White, fontSize = 27.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                        if (b.user.isNotBlank() && b.user != b.friend) Text("@" + b.user, color = JamDim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                mix.match?.let { n ->
                    Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.Bottom) {
                        Text("$n %", color = Color.White, fontSize = 44.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold)
                        Text(tr("de coincidencia en gustos"), color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp, bottom = 5.dp))
                    }
                    Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))) {
                        Box(Modifier.fillMaxWidth(n / 100f).fillMaxHeight().clip(CircleShape).background(JamAccent))
                    }
                }
                if (mix.sharedArtists.isNotEmpty()) Text(tr("Os une: ") + mix.sharedArtists.joinToString(", "), color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 16.dp))
                when {
                    b.mine.isEmpty -> Text(tr("Escucha algo de música para que tu parte aparezca en la mezcla."), color = JamDim, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                    b.theirs.isEmpty -> Text(tr("{0} aún no tiene escuchas: su parte aparecerá cuando escuche música.", b.friend), color = JamDim, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                }
                if (mix.songs.isNotEmpty()) Row(Modifier.padding(top = 22.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton(tr("Reproducir")) { onPlay(mix.songs, 0) }
                    BigButton(tr("Guardar"), filled = false) { onSave(mix.songs) }
                }
            }
        }
        itemsIndexed(mix.songs, key = { _, s -> s.id }) { i, s ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPlay(mix.songs, i) }.padding(horizontal = 4.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(s.thumbnailUrl, Modifier.size(52.dp), RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                    Text(s.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, color = JamDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val from = mix.from[s.id]
                Text(
                    when { s.id in news -> tr("Nuevo"); from == Blend.From.ME -> tr("Tú"); from == Blend.From.FRIEND -> b.friend.split(" ").first(); else -> tr("Los dos") },
                    color = if (from == Blend.From.BOTH && s.id !in news) JamAccent else JamDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
        }
        item(key = "leave") {
            Text(tr("Salir de este Blend"), color = JamDim, fontSize = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp).clip(RoundedCornerShape(50)).clickable { leaving = true }.padding(14.dp))
            error?.let { Text(it, color = Warn, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        }
    }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(tr("¿Salir del Blend?")) },
        text = { Text(tr("Desaparecerá para ti y para {0}. Podéis crear otro cuando queráis.", b.friend)) },
        confirmButton = { TextButton(onClick = { leaving = false; onLeave() }) { Text(tr("Salir"), color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text(tr("Cancelar"), color = Color.White) } }
    )
}
