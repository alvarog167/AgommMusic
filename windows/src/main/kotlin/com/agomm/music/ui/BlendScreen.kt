package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Account
import com.agomm.music.Blend
import com.agomm.music.Friends
import com.agomm.music.JamPc
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.SharedPlaylist
import com.agomm.music.Song
import com.agomm.music.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Warn = Color(0xFFFFB4A9)
private val White80 = Color.White.copy(alpha = 0.8f)

/** Blend, como en el móvil: tus mezclas con amigos, invitar (QR, enlace o a un amigo) y entrar con un código. */
@Composable
fun BlendScreen() {
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<List<Blend.Info>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Blend.Info?>(null) }
    var naming by remember { mutableStateOf<(() -> Unit)?>(null) }
    var typed by remember { mutableStateOf("") }
    var invited by remember { mutableStateOf(false) }
    var invitation by remember { mutableStateOf<Pair<String, String>?>(null) }
    var told by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(reload, Account.email) {
        list = if (Account.email == null) emptyList() else runCatching { Blend.list() }.onFailure { error = it.message }.getOrNull() ?: list.orEmpty()
    }
    fun run(work: suspend () -> Unit) {
        busy = true; error = null
        scope.launch { runCatching { work() }.onFailure { error = it.message }; busy = false }
    }
    /** Tu amigo ve un nombre: si no hay ninguno, se pide. */
    fun ready(action: () -> Unit) {
        if (Account.email == null) { error = tr("Inicia sesión para usar Blend"); return }
        if (JamPc.name.isBlank()) naming = action else action()
    }
    fun join() = ready { run { Blend.join(typed); typed = ""; invited = false; reload++ } }
    LaunchedEffect(Nav.blendCode) { Nav.blendCode?.let { typed = it; invited = true; open = null; invitation = null; Nav.blendCode = null } }
    LaunchedEffect(Nav.blendWith) {
        val p = Nav.blendWith ?: return@LaunchedEffect
        Nav.blendWith = null
        ready { run {
            val i = Blend.invite(); told = withContext(Dispatchers.IO) { Friends.sendBlend(listOf(p), i.first) } ?: tr("Invitación mandada a {0}", p.shown); invitation = i
        } }
    }

    val current = open
    val mixes = remember(list) { list.orEmpty().associate { it.id to Blend.mix(it) } }
    fun play(b: Blend.Info, songs: List<Song>, i: Int) = Player.play(songs, i, source = "Blend · ${b.friend}")
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Glow(((current?.let { mixes[it.id] } ?: mixes.values.firstOrNull { it.songs.isNotEmpty() })?.songs?.firstOrNull() ?: Player.current)?.thumbnailUrl)
        when {
            current != null -> Detail(current, busy, error, { songs, i -> play(current, songs, i) }) { run { Blend.leave(current.id); open = null; reload++ } }
            invitation != null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val (code, url) = invitation ?: return@Column
                Text(tr("Invita a un amigo"), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(tr("La invitación es para una persona y vale una semana."), color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp, bottom = 24.dp))
                told?.let { Text(it, color = Green, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 22.dp)) }
                Invite(painterResource("icon.png"), 250.dp, tr("Copiar el enlace"), url, code) { SharedPlaylist.copyToClipboard(Blend.shareText(code, url)); Nav.toast(tr("Enlace copiado: mándaselo a quien quieras")) }
                if (told == null) SendRow(tr("Mandar a un amigo"), Modifier.width(290.dp).padding(top = 22.dp)) { f -> Friends.sendBlend(listOf(f), code) }
            }
            list == null -> CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(34.dp))
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { Column(Modifier.widthIn(max = 540.dp)) {
                if (invited) {
                    Text(tr("Te han invitado\na un Blend"), color = Color.White, fontSize = 50.sp, lineHeight = 53.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Mezcla lo que más escuchas y tus Me gusta con los de tu amigo. Los dos veréis esas canciones, tu nombre y nada más."), color = White80, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 14.dp, bottom = 28.dp))
                } else {
                    Text(tr("Tu música\ny la suya"), color = Color.White, fontSize = 56.sp, lineHeight = 58.sp, fontWeight = FontWeight.Bold)
                    Text(tr("Una playlist con tus gustos y los de un amigo. Cambia cada día."), color = White80, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 14.dp, bottom = 24.dp))
                    list.orEmpty().forEach { b -> val m = mixes.getValue(b.id); BlendCard(b, m, { error = null; open = b }) { play(b, m.songs, 0) } }
                    Box(Modifier.padding(top = if (list.isNullOrEmpty()) 4.dp else 18.dp)) { JamButton(tr("Invitar a un amigo"), enabled = !busy) { ready { run { told = null; invitation = Blend.invite() } } } }
                    Text(tr("¿Te han invitado?"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 42.dp, bottom = 14.dp))
                }
                CodeField(typed, { typed = it; error = null }, Modifier.fillMaxWidth().typing()) { Blend.codeFromLink(it) ?: Blend.normalizeCode(it) }
                Text(error ?: tr("Escribe el código o pega el enlace"), color = if (error != null) Warn else Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 18.dp))
                JamButton(tr("Unirme"), filled = invited, enabled = typed.length == 8 && !busy, onClick = ::join)
            } }
        }
        if (current != null || invitation != null || invited) Box(Modifier.padding(16.dp)) {
            HoverIcon(Ico.ArrowBack, tr("Atrás"), tint = Color.White, size = 24.dp) { error = null; if (invitation != null) { invitation = null; told = null; reload++ } else if (open != null) open = null else invited = false }
        }
    }
    naming?.let { then -> NameDialog(tr("¿Cómo te llamas? (lo verán los demás)"), "", onDismiss = { naming = null }) { JamPc.name = it; naming = null; then() } }
}

/** Portada de la mezcla: cuatro discos vuestros. */
@Composable
private fun Mosaic(songs: List<Song>, side: Dp, corner: Dp) {
    val covers = songs.map { it.thumbnailUrl }.distinct().take(4)
    Box(Modifier.size(side).clip(RoundedCornerShape(corner)).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        when {
            covers.isEmpty() -> Icon(Ico.Group, null, tint = Dim, modifier = Modifier.size(side * 0.4f))
            covers.size < 4 -> Thumb(covers[0], Modifier.fillMaxSize(), 0.dp)
            else -> Column { covers.chunked(2).forEach { two -> Row { two.forEach { Thumb(it, Modifier.size(side / 2), 0.dp) } } } }
        }
    }
}

@Composable
private fun BlendCard(b: Blend.Info, m: Blend.Mix, onOpen: () -> Unit, onPlay: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.1f)).clickable(onClick = onOpen).padding(12.dp), verticalAlignment = Alignment.CenterVertically
) {
    Mosaic(m.songs, 80.dp, 12.dp)
    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
        Text(tr("Tú y {0}", b.friend), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(m.match?.let { tr("{0} % en común", it) } ?: tr("Aún faltan escuchas para mezclar"), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
    }
    if (m.songs.isNotEmpty()) Box(Modifier.size(46.dp).clip(CircleShape).background(Green).clickable(onClick = onPlay), contentAlignment = Alignment.Center) { Icon(Ico.PlayArrow, tr("Reproducir"), tint = Color.Black, modifier = Modifier.size(26.dp)) }
}

/** Un Blend: a la izquierda cuánto coincidís; a la derecha la mezcla de hoy y de quién es cada canción. */
@Composable
private fun Detail(b: Blend.Info, busy: Boolean, error: String?, onPlay: (List<Song>, Int) -> Unit, onLeave: () -> Unit) {
    var extra by remember(b.id) { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(b.id) { extra = runCatching { Blend.discovery(b) }.getOrDefault(emptyList()) }
    val mix = remember(b, extra) { Blend.mix(b, extra) }
    val news = remember(extra) { extra.mapTo(HashSet()) { it.id } }
    var leaving by remember { mutableStateOf(false) }
    val about: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Mosaic(mix.songs, 220.dp, 18.dp)
            Text(tr("Tú y {0}", b.friend), color = Color.White, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 20.dp))
            if (b.user.isNotBlank() && b.user != b.friend) Text("@" + b.user, color = Dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            mix.match?.let { n ->
                Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.Bottom) {
                    Text("$n %", color = Color.White, fontSize = 40.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                    Text(tr("de coincidencia en gustos"), color = White80, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp, bottom = 4.dp))
                }
                Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f))) { Box(Modifier.fillMaxWidth(n / 100f).fillMaxHeight().clip(CircleShape).background(Green)) }
            }
            if (mix.sharedArtists.isNotEmpty()) Text(tr("Os une: ") + mix.sharedArtists.joinToString(", "), color = White80, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 14.dp))
            when {
                b.mine.isEmpty -> Text(tr("Escucha algo de música para que tu parte aparezca en la mezcla."), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
                b.theirs.isEmpty -> Text(tr("{0} aún no tiene escuchas: su parte aparecerá cuando escuche música.", b.friend), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp))
            }
            if (mix.songs.isNotEmpty()) Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                JamButton(tr("Reproducir")) { onPlay(mix.songs, 0) }
                JamButton(tr("Guardar"), filled = false) {
                    val name = tr("Blend · Tú y {0}", b.friend)
                    LibraryStore.addManyToPlaylist(LibraryStore.createPlaylist(name), mix.songs)
                    Nav.toast(tr("Guardada «") + name + tr("» (también en el móvil)"))
                }
            }
            Text(if (leaving) tr("Desaparecerá para ti y para {0}. Podéis crear otro cuando queráis.", b.friend) else tr("Salir de este Blend"), color = Dim, fontSize = 14.sp, lineHeight = 19.sp,
                modifier = Modifier.padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).clickable { leaving = !leaving }.padding(vertical = 8.dp))
            if (leaving) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { PillButton(tr("Salir"), filled = false) { if (!busy) onLeave() }; PillButton(tr("Cancelar"), filled = false) { leaving = false } }
            error?.let { Text(it, color = Warn, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 820.dp
        Row(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            if (wide) about(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 64.dp, bottom = 28.dp))
            ScrollColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(top = if (wide) 28.dp else 64.dp, end = 20.dp, bottom = 28.dp)) {
                if (!wide) item(key = "about") { about(Modifier.padding(bottom = 18.dp)) }
                itemsIndexed(mix.songs, key = { _, s -> s.id }) { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SongRow(s, i + 1, { onPlay(mix.songs, i) }) }
                        val from = mix.from[s.id]
                        Text(
                            when { s.id in news -> tr("Nuevo"); from == Blend.From.ME -> tr("Tú"); from == Blend.From.FRIEND -> b.friend.split(" ").first(); else -> tr("Los dos") },
                            color = if (from == Blend.From.BOTH && s.id !in news) Green else Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.width(78.dp).padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
