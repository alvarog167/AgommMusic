package com.agomm.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.agomm.music.PlaylistImportResult
import com.agomm.music.Song
import com.agomm.music.SpotifyAccount
import com.agomm.music.SpotifyImporter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val Surface = Color(0xFF181818)
private val Background = Color(0xFF121212)
private val LikedGradient = Brush.linearGradient(listOf(Color(0xFF450AF5), Color(0xFF8E8EE5)))

/** Cómo va cada lista al importar. */
private sealed class ImportStep {
    data object Waiting : ImportStep()
    data class Reading(val done: Int, val total: Int) : ImportStep()
    data class Searching(val done: Int, val total: Int) : ImportStep()
    data class Done(val songs: Int, val note: String?) : ImportStep()
    data class Failed(val message: String) : ImportStep()
}

private fun entryKey(entry: SpotifyAccount.Entry) = entry.id ?: "liked"

/**
 * Importar desde la cuenta de Spotify: se inicia sesión en la web de Spotify (pantalla propia),
 * se listan «Me gusta», tus listas y las que sigues, y se importan las que se marquen.
 * [importedNames]: nombres de las listas que ya hay en la biblioteca (se marcan como importadas).
 */
@Composable
fun SpotifyAccountSheet(
    importedNames: Set<String>,
    onDismiss: () -> Unit,
    onImported: (title: String, songs: List<Song>) -> Unit,
    onLiked: (songs: List<Song>) -> Int,
    onFinished: (lists: Int, songs: Int, failed: Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    var signedIn by remember { mutableStateOf(SpotifyAccount.isSignedIn()) }
    var account by remember { mutableStateOf<SpotifyAccount.Account?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val selected = remember { mutableStateListOf<SpotifyAccount.Entry>() }
    val counts = remember { mutableStateMapOf<String, Int>() }
    var query by remember { mutableStateOf("") }
    // «Me gusta» de Spotify: a los Me gusta de la app (true) o a una playlist nueva (false)
    var likedToApp by remember { mutableStateOf(true) }
    // Al importar: el paso de cada lista; null = aún eligiendo
    var steps by remember { mutableStateOf<List<Pair<SpotifyAccount.Entry, ImportStep>>?>(null) }
    var finished by remember { mutableStateOf(false) }
    val importing = steps != null && !finished

    LaunchedEffect(signedIn, reloadKey) {
        if (!signedIn) return@LaunchedEffect
        account = null
        error = null
        runCatching { SpotifyAccount.account() }
            .onSuccess { acc ->
                account = acc
                acc.library.forEach { e -> e.count?.let { counts[entryKey(e)] = it } }
            }
            .onFailure { e ->
                if (e is SpotifyAccount.SignedOut) {
                    SpotifyAccount.signOut()
                    signedIn = false
                } else error = e.message ?: "No se ha podido leer tu cuenta de Spotify"
            }
    }

    // Cuántas canciones tiene cada lista: Spotify no lo da en la biblioteca, se pregunta poco a poco
    LaunchedEffect(account) {
        val acc = account ?: return@LaunchedEffect
        val limiter = Semaphore(4)
        acc.library.filter { it.id != null && entryKey(it) !in counts }.forEach { entry ->
            launch {
                limiter.withPermit { SpotifyAccount.playlistCount(entry.id!!) }?.let { counts[entryKey(entry)] = it }
            }
        }
    }

    fun updateStep(entry: SpotifyAccount.Entry, step: ImportStep) {
        steps = steps?.map { if (it.first == entry) entry to step else it }
    }

    fun startImport() {
        val lists = selected.toList()
        if (lists.isEmpty() || steps != null) return
        steps = lists.map { it to ImportStep.Waiting }
        scope.launch {
            for (entry in lists) {
                updateStep(entry, ImportStep.Reading(0, counts[entryKey(entry)] ?: 0))
                val result = runCatching {
                    val tracks = SpotifyAccount.tracks(entry) { done, total ->
                        scope.launch { updateStep(entry, ImportStep.Reading(done, total)) }
                    }
                    SpotifyImporter.importTracks(entry.name, tracks) { done, total, _ ->
                        scope.launch { updateStep(entry, ImportStep.Searching(done, total)) }
                    }
                }.getOrElse { PlaylistImportResult.Failure(it.message ?: "Error") }
                when (result) {
                    is PlaylistImportResult.Success -> if (entry.id == null && likedToApp) {
                        val added = onLiked(result.songs)
                        val already = result.songs.size - added
                        val note = listOfNotNull(
                            "a tus Me gusta",
                            already.takeIf { it > 0 }?.let { "$it ya estaban" },
                            result.note
                        ).joinToString(" · ")
                        updateStep(entry, ImportStep.Done(added, note))
                    } else {
                        onImported(result.title, result.songs)
                        updateStep(entry, ImportStep.Done(result.songs.size, result.note))
                    }
                    is PlaylistImportResult.Failure -> updateStep(entry, ImportStep.Failed(result.message))
                }
            }
            finished = true
        }
    }

    fun close() {
        if (importing) return
        val done = steps
        if (done != null) {
            onFinished(
                done.count { it.second is ImportStep.Done },
                done.sumOf { (it.second as? ImportStep.Done)?.songs ?: 0 },
                done.count { it.second is ImportStep.Failed }
            )
        } else onDismiss()
    }

    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.widthIn(max = 760.dp).fillMaxWidth(0.92f).fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(16.dp)).background(Background)
        ) {
            // Degradado verde arriba, como las cabeceras de Spotify
            Box(
                Modifier.fillMaxWidth().height(260.dp)
                    .background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(Green, Color.Black, 0.5f), Background)))
            )
            Column(Modifier.fillMaxSize()) {
                val name = account?.name.orEmpty()
                val subtitle = when {
                        steps != null && finished -> "Importación terminada"
                        steps != null -> "Importando tus listas…"
                        !signedIn -> "Conecta tu cuenta"
                        else -> "Elige qué traer de Spotify"
                    }
                val greeting: @Composable () -> Unit = { Greeting(name, subtitle) }
                TopBar(
                    showSignOut = signedIn && steps == null,
                    onClose = { close() },
                    onSignOut = {
                        SpotifyAccount.signOut()
                        selected.clear()
                        counts.clear()
                        account = null
                        signedIn = false
                    }
                )
                val acc = account
                when {
                    !signedIn -> { greeting(); SpotifyLoginWebView(Modifier.weight(1f)) { signedIn = true } }
                    error != null -> Message(Modifier.weight(1f), error.orEmpty(), "Reintentar") { reloadKey++ }
                    acc == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Green)
                            Spacer(Modifier.height(12.dp))
                            Text("Leyendo tu biblioteca…", color = TextSub)
                        }
                    }
                    steps != null -> ProgressList(Modifier.weight(1f), steps.orEmpty(), greeting)
                    else -> Picker(
                        modifier = Modifier.weight(1f),
                        account = acc,
                        query = query,
                        onQuery = { query = it },
                        selected = selected,
                        counts = counts,
                        importedNames = importedNames,
                        greeting = greeting,
                        likedToApp = likedToApp,
                        onLikedToApp = { likedToApp = it }
                    )
                }
                if (acc != null && signedIn && error == null) {
                    BottomBar(
                        steps = steps,
                        finished = finished,
                        selectedCount = selected.size,
                        selectedSongs = selected.sumOf { counts[entryKey(it)] ?: 0 },
                        countsKnown = selected.all { entryKey(it) in counts },
                        onImport = { startImport() },
                        onDone = { close() }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(showSignOut: Boolean, onClose: () -> Unit, onSignOut: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Cerrar", tint = Color.White) }
        Spacer(Modifier.weight(1f))
        if (showSignOut) {
            Text(
                "Cerrar sesión", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                    .clickable(onClick = onSignOut).padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

/** Saludo con la inicial del usuario; va dentro de la lista para que se desplace con ella. */
@Composable
private fun Greeting(name: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(Green),
                contentAlignment = Alignment.Center
            ) {
                Text(name.firstOrNull()?.uppercase() ?: "♪", color = Color.Black, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    if (name.isNotBlank()) "Hola, $name" else "Tu cuenta de Spotify",
                    color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(subtitle, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun Message(modifier: Modifier, text: String, action: String, onAction: () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text, color = Color.White, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(
            action, color = Color.Black, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Green).clickable(onClick = onAction)
                .padding(horizontal = 24.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun Picker(
    modifier: Modifier,
    account: SpotifyAccount.Account,
    query: String,
    onQuery: (String) -> Unit,
    selected: MutableList<SpotifyAccount.Entry>,
    counts: Map<String, Int>,
    importedNames: Set<String>,
    greeting: @Composable () -> Unit,
    likedToApp: Boolean,
    onLikedToApp: (Boolean) -> Unit
) {
    val liked = account.library.firstOrNull { it.id == null }
    val q = query.trim().lowercase()
    fun matches(e: SpotifyAccount.Entry) = q.isEmpty() || e.name.lowercase().contains(q) || e.owner.lowercase().contains(q)
    val playlists = account.library.filter { it.id != null }
    val mine = playlists.filter { it.owner.equals(account.name, ignoreCase = true) && matches(it) }
    val followed = playlists.filter { !it.owner.equals(account.name, ignoreCase = true) && matches(it) }
    fun toggle(e: SpotifyAccount.Entry) { if (e in selected) selected.remove(e) else selected.add(e) }

    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "greeting") { greeting() }
        if (playlists.size > 5) item(key = "search") {
            SearchField(query, onQuery)
        }
        if (liked != null && matches(liked)) item(key = "liked") {
            LikedCard(liked, counts[entryKey(liked)], liked in selected, "Me gusta" in importedNames, likedToApp, onLikedToApp) { toggle(liked) }
        }
        listOf("Tus listas" to mine, "Listas que sigues" to followed).forEach { (title, list) ->
            if (list.isNotEmpty()) {
                item(key = "h_$title") {
                    SectionHeader(title, list.size, allSelected = list.all { it in selected }) {
                        if (list.all { it in selected }) selected.removeAll(list) else list.filter { it !in selected }.forEach(selected::add)
                    }
                }
                items(list, key = { entryKey(it) }) { e ->
                    PlaylistRow(e, counts[entryKey(e)], e in selected, e.name in importedNames) { toggle(e) }
                }
            }
        }
        if (q.isNotEmpty() && mine.isEmpty() && followed.isEmpty() && (liked == null || !matches(liked))) item(key = "empty") {
            Text("Ninguna lista coincide con «$query»", color = TextSub, modifier = Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Search, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Buscar en tus listas", color = Color.White.copy(alpha = 0.5f), fontSize = 15.sp)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Green),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(Icons.Default.Close, "Borrar", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp).clickable { onQuery("") })
        }
    }
}

@Composable
private fun LikedCard(
    entry: SpotifyAccount.Entry,
    count: Int?,
    checked: Boolean,
    imported: Boolean,
    toApp: Boolean,
    onToApp: (Boolean) -> Unit,
    onToggle: () -> Unit
) {
    Column {
    val scale by animateFloatAsState(if (checked) 0.98f else 1f, spring(dampingRatio = 0.6f), label = "likedScale")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(12.dp)).background(LikedGradient)
            .clickable(onClick = onToggle).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text(count?.let { "$it canciones" } ?: "Tus canciones guardadas", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            if (imported && !toApp) ImportedBadge(onDark = true)
        }
        SelectCircle(checked, onLight = false)
    }
        // Al marcarla: dónde van esas canciones
        AnimatedVisibility(checked) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Text("¿Dónde las guardo?", color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DestinationChip(Modifier.weight(1f), Icons.Default.Favorite, "En mis Me gusta", "Sin repetir las que ya tienes", toApp) { onToApp(true) }
                    DestinationChip(Modifier.weight(1f), Icons.Default.QueueMusic, "Playlist nueva", "Una lista «Me gusta» aparte", !toApp) { onToApp(false) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun DestinationChip(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val border by animateColorAsState(if (active) Green else Color.White.copy(alpha = 0.15f), tween(200), label = "chipBorder")
    val bg by animateColorAsState(if (active) Green.copy(alpha = 0.15f) else Surface, tween(200), label = "chipBg")
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(bg).border(1.5.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (active) Green else Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = TextSub, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
private fun SectionHeader(title: String, size: Int, allSelected: Boolean, onToggleAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("  $size", color = TextSub, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(
            if (allSelected) "Quitar todas" else "Marcar todas",
            color = Green, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggleAll).padding(8.dp)
        )
    }
}

@Composable
private fun PlaylistRow(entry: SpotifyAccount.Entry, count: Int?, checked: Boolean, imported: Boolean, onToggle: () -> Unit) {
    val bg by animateColorAsState(if (checked) Color.White.copy(alpha = 0.08f) else Color.Transparent, tween(200), label = "rowBg")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(8.dp)).background(bg)
            .clickable(onClick = onToggle).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(Surface), contentAlignment = Alignment.Center) {
            if (entry.art != null) AsyncImage(entry.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Default.QueueMusic, null, tint = TextSub)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, color = if (checked) Green else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(entry.owner.takeIf { it.isNotBlank() }, count?.let { "$it canciones" } ?: "…").joinToString(" · ")
            Text(sub, color = TextSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (imported) ImportedBadge(onDark = false)
        }
        Spacer(Modifier.width(8.dp))
        SelectCircle(checked, onLight = false)
    }
}

@Composable
private fun ImportedBadge(onDark: Boolean) {
    Text(
        "✓ Importada",
        color = if (onDark) Color.White else Green, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(4.dp))
            .background(if (onDark) Color.Black.copy(alpha = 0.25f) else Green.copy(alpha = 0.15f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/** Círculo de selección: vacío o verde con ✓, con un pequeño rebote. */
@Composable
private fun SelectCircle(checked: Boolean, onLight: Boolean) {
    Box(
        Modifier.size(26.dp).clip(CircleShape)
            .background(if (checked) Green else Color.Transparent)
            .border(2.dp, if (checked) Green else Color.White.copy(alpha = if (onLight) 0.6f else 0.45f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(checked, enter = scaleIn(spring(dampingRatio = 0.5f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun ProgressList(modifier: Modifier, steps: List<Pair<SpotifyAccount.Entry, ImportStep>>, greeting: @Composable () -> Unit) {
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 8.dp)) {
        item(key = "greeting") { greeting() }
        items(steps, key = { entryKey(it.first) }) { (entry, step) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(if (entry.id == null) LikedGradient else SolidColor(Surface)), contentAlignment = Alignment.Center) {
                    if (entry.art != null) AsyncImage(entry.art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(if (entry.id == null) Icons.Default.Favorite else Icons.Default.QueueMusic, null, tint = Color.White)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val (label, fraction) = when (step) {
                        ImportStep.Waiting -> "En espera" to null
                        is ImportStep.Reading -> (if (step.total > 0) "Leyendo de Spotify ${step.done}/${step.total}" else "Leyendo de Spotify…") to null
                        is ImportStep.Searching -> "Buscando ${step.done}/${step.total}" to (if (step.total > 0) step.done.toFloat() / step.total else 0f)
                        is ImportStep.Done -> ("${step.songs} canciones" + (step.note?.let { " · $it" } ?: "")) to null
                        is ImportStep.Failed -> step.message to null
                    }
                    Text(
                        label,
                        color = when (step) { is ImportStep.Failed -> Color(0xFFFF6B6B); is ImportStep.Done -> Green; else -> TextSub },
                        fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    if (fraction != null) {
                        val animated by animateFloatAsState(fraction, tween(300), label = "listProgress")
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { animated }, color = Green, trackColor = Color.White.copy(alpha = 0.12f),
                            gapSize = 0.dp, drawStopIndicator = {},
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    when (step) {
                        ImportStep.Waiting -> Icon(Icons.Default.Schedule, null, tint = TextSub, modifier = Modifier.size(22.dp))
                        is ImportStep.Reading, is ImportStep.Searching -> CircularProgressIndicator(color = Green, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                        is ImportStep.Done -> Box(Modifier.size(24.dp).clip(CircleShape).background(Green), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        }
                        is ImportStep.Failed -> Icon(Icons.Default.ErrorOutline, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBar(
    steps: List<Pair<SpotifyAccount.Entry, ImportStep>>?,
    finished: Boolean,
    selectedCount: Int,
    selectedSongs: Int,
    countsKnown: Boolean,
    onImport: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().background(Surface).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            steps != null -> {
                val done = steps.count { it.second is ImportStep.Done || it.second is ImportStep.Failed }
                val songs = steps.sumOf { (it.second as? ImportStep.Done)?.songs ?: 0 }
                val failed = steps.count { it.second is ImportStep.Failed }
                Text(
                    if (finished) "Listo: ${steps.size - failed} de ${steps.size} listas · $songs canciones" else "Lista ${minOf(done + 1, steps.size)} de ${steps.size}",
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
                if (!finished) {
                    Text("Puedes dejar la app abierta; no cierres esta pantalla", color = TextSub, fontSize = 12.sp)
                } else {
                    Spacer(Modifier.height(10.dp))
                    PillButton("Ver en mi biblioteca", enabled = true, onClick = onDone)
                }
            }
            else -> {
                Text(
                    if (selectedCount == 0) "Marca las listas que quieras traer"
                    else "$selectedCount ${if (selectedCount == 1) "lista" else "listas"}" +
                        (if (selectedSongs > 0) " · ${if (countsKnown) "" else "más de "}$selectedSongs canciones" else ""),
                    color = if (selectedCount == 0) TextSub else Color.White, fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                PillButton(if (selectedCount == 0) "Importar" else "Importar $selectedCount", enabled = selectedCount > 0, onClick = onImport)
            }
        }
    }
}

@Composable
private fun PillButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (enabled) Green else Color.White.copy(alpha = 0.12f), tween(200), label = "pillBg")
    Text(
        text,
        color = if (enabled) Color.Black else Color.White.copy(alpha = 0.4f),
        fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(bg)
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 14.dp)
    )
}

/** Abre una ventana de Edge con el inicio de sesión de Spotify; al entrar se cierra sola. */
@Composable
private fun SpotifyLoginWebView(modifier: Modifier, onSignedIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun open() {
        if (waiting) return
        waiting = true
        problem = null
        scope.launch {
            val spDc = runCatching { com.agomm.music.SpotifyBrowserLogin.signIn() }
                .onFailure { problem = it.message }.getOrNull()
            waiting = false
            if (spDc != null) {
                SpotifyAccount.saveSignIn(spDc)
                onSignedIn()
            }
        }
    }
    LaunchedEffect(Unit) { open() }
    if (waiting) {
        Column(modifier.fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Green)
            Spacer(Modifier.height(16.dp))
            Text("Entra con tu cuenta en la ventana de Spotify que se ha abierto", color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text("Puedes usar tu correo o «Continuar con Google». La ventana se cierra sola al terminar.", color = TextSub, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    } else {
        Message(
            modifier,
            problem ?: "Inicia sesión en Spotify para ver tus listas. Solo se leen para importarlas; la contraseña la escribes en la web de Spotify, no pasa por AgommMusic.",
            "Iniciar sesión en Spotify"
        ) { open() }
    }
}
