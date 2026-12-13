package com.example.mussicbrave.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Blend
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.launch

private val BlendPink = Color(0xFFFF4FA3)
private val BlendOrange = Color(0xFFFF9F43)
private val BlendBlue = Color(0xFF4F7BFF)

/** Pantalla de Blend: tus mezclas con amigos, invitar y unirse con un código. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BlendSheet(
    initialCode: String?,
    onPlay: (songs: List<Song>, index: Int, source: String) -> Unit,
    onSave: (title: String, songs: List<Song>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var blends by remember { mutableStateOf<List<Blend.Info>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Blend.Info?>(null) }
    var askName by remember { mutableStateOf<(() -> Unit)?>(null) }
    var joinCode by remember { mutableStateOf(initialCode) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        error = null
        blends = runCatching { Blend.list(context) }.onFailure { error = it.message }.getOrNull() ?: blends.orEmpty()
    }

    /** Antes de invitar o unirse hace falta un nombre (es lo único que ve tu amigo de ti). */
    fun withName(action: () -> Unit) { if (Blend.myName(context).isBlank()) askName = action else action() }

    val invite: () -> Unit = {
        withName {
            busy = true
            scope.launch {
                runCatching { Blend.invite(context) }
                    .onSuccess { (code, url) ->
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Blend.shareText(code, url))
                        context.startActivity(Intent.createChooser(send, "Invitar a un Blend"))
                    }
                    .onFailure { error = it.message }
                busy = false
            }
        }
    }
    val join: (String) -> Unit = { code ->
        withName {
            busy = true
            scope.launch {
                runCatching { Blend.join(context, code) }
                    .onSuccess { joinCode = null; reload++ }
                    .onFailure { error = it.message }
                busy = false
            }
        }
    }

    SpotifySheet(onDismiss) { dismiss ->
        Column(Modifier.fillMaxWidth().heightIn(min = 420.dp).verticalScroll(rememberScrollState())) {
            val current = open
            if (current != null) {
                BlendDetail(current, onBack = { open = null }, onPlay = { songs, i -> dismiss { onPlay(songs, i, "Blend · ${current.friend}") } },
                    onSave = { songs -> onSave("Blend · Tú y ${current.friend}", songs) },
                    onLeave = {
                        scope.launch {
                            runCatching { Blend.leave(current.id) }.onSuccess { open = null; reload++ }.onFailure { error = it.message }
                        }
                    })
                return@Column
            }
            Text("Blend", color = Color.White, fontWeight = FontWeight.Black, fontSize = 28.sp, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Una playlist con tus gustos y los de un amigo. Cambia cada día.", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Invitar a un amigo", filled = true, enabled = !busy, onClick = invite)
                PillButton("Tengo un código", filled = false, enabled = !busy) { joinCode = joinCode ?: "" }
            }
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
            Spacer(Modifier.height(12.dp))
            val list = blends
            when {
                list == null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
                list.isEmpty() -> Text(
                    "Aún no tienes ningún Blend. Invita a un amigo: cuando acepte, os aparecerá a los dos.",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, modifier = Modifier.padding(20.dp)
                )
                else -> list.forEach { b -> BlendCard(b, onOpen = { open = b }, onPlay = {
                    val m = Blend.mix(b)
                    if (m.songs.isNotEmpty()) dismiss { onPlay(m.songs, 0, "Blend · ${b.friend}") }
                }) }
            }
        }
    }

    joinCode?.let { initial ->
        var text by remember(initial) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { joinCode = null },
            title = { Text("Unirme a un Blend") },
            text = {
                Column {
                    Text("Escribe el código que te ha mandado tu amigo.", fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        text, { text = Blend.normalizeCode(it).take(8) }, singleLine = true, placeholder = { Text("ABCD1234") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen)
                    )
                }
            },
            confirmButton = { TextButton(onClick = { join(text) }, enabled = text.length == 8 && !busy) { Text("Unirme", color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { joinCode = null }) { Text("Cancelar", color = Color.White) } }
        )
    }

    askName?.let { then ->
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askName = null },
            title = { Text("¿Cómo te llamas?") },
            text = {
                Column {
                    Text("Es el nombre que verá tu amigo en el Blend (no se comparte tu correo).", fontSize = 14.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(name, { name = it.take(40) }, singleLine = true, placeholder = { Text("Tu nombre") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = SpotifyGreen))
                }
            },
            confirmButton = {
                TextButton(onClick = { Blend.setMyName(context, name); askName = null; then() }, enabled = name.isNotBlank()) {
                    Text("Seguir", color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { askName = null }) { Text("Cancelar", color = Color.White) } }
        )
    }
}

@Composable
private fun PillButton(text: String, filled: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .then(if (filled) Modifier.background(Color.White) else Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(50)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) { Text(text, color = if (filled) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
}

/** Portada del Blend: dos círculos que se cruzan, con las iniciales. */
@Composable
private fun BlendCover(me: String, friend: String, size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(BlendPink, BlendOrange, BlendBlue))),
        contentAlignment = Alignment.Center
    ) {
        val c = (size * 0.42f).dp
        Box(Modifier.offset(x = -(size * 0.13f).dp).size(c).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Text(me.take(1).uppercase().ifBlank { "T" }, color = Color.White, fontWeight = FontWeight.Black, fontSize = (size * 0.18f).sp)
        }
        Box(Modifier.offset(x = (size * 0.13f).dp).size(c).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
            Text(friend.take(1).uppercase(), color = Color.Black, fontWeight = FontWeight.Black, fontSize = (size * 0.18f).sp)
        }
    }
}

@Composable
private fun BlendCard(b: Blend.Info, onOpen: () -> Unit, onPlay: () -> Unit) {
    val mix = remember(b) { Blend.mix(b) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BlendCover(b.me, b.friend, 64)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Tú y ${b.friend}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                mix.match?.let { "$it % de coincidencia · ${mix.songs.size} canciones" } ?: "Aún faltan escuchas para mezclar",
                color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp
            )
        }
        if (mix.songs.isNotEmpty()) IconButton(onClick = onPlay) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(SpotifyGreen), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayArrow, "Reproducir", tint = Color.Black)
            }
        }
    }
}

@Composable
private fun BlendDetail(b: Blend.Info, onBack: () -> Unit, onPlay: (List<Song>, Int) -> Unit, onSave: (List<Song>) -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    var extra by remember(b.id) { mutableStateOf<List<Song>>(emptyList()) }
    LaunchedEffect(b.id) { extra = runCatching { Blend.discovery(context, b) }.getOrDefault(emptyList()) }
    val mix = remember(b, extra) { Blend.mix(b, extra) }
    var confirmLeave by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás", tint = Color.White) }
    }
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        BlendCover(b.me, b.friend, 112)
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Tú y ${b.friend}", color = Color.White, fontWeight = FontWeight.Black, fontSize = 24.sp)
            mix.match?.let {
                Text("$it %", color = BlendPink, fontWeight = FontWeight.Black, fontSize = 30.sp)
                Text("de coincidencia en gustos", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
        }
    }
    if (mix.sharedArtists.isNotEmpty()) {
        Text("Os une: " + mix.sharedArtists.joinToString(", "), color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
    }
    when {
        b.mine.isEmpty -> Note("Escucha algo de música para que tu parte aparezca en la mezcla.")
        b.theirs.isEmpty -> Note("${b.friend} aún no tiene escuchas: su parte aparecerá cuando escuche música.")
    }
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (mix.songs.isNotEmpty()) {
            PillButton("Reproducir", filled = true) { onPlay(mix.songs, 0) }
            PillButton("Guardar como playlist", filled = false) { onSave(mix.songs) }
        }
    }
    mix.songs.forEachIndexed { i, s ->
        Row(
            Modifier.fillMaxWidth().clickable { onPlay(mix.songs, i) }.padding(horizontal = 20.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(s.thumbnailUrl, Modifier.size(46.dp), RoundedCornerShape(4.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val (label, color) = when (mix.from[s.id]) {
                Blend.From.ME -> "Tú" to BlendOrange
                Blend.From.FRIEND -> b.friend.split(" ").first() to BlendBlue
                else -> (if (s.id in extra.map { it.id }) "Nuevo" else "Los dos") to BlendPink
            }
            Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }
    TextButton(onClick = { confirmLeave = true }, modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
        Text("Salir de este Blend", color = Color(0xFFFF6B6B))
    }
    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text("¿Salir del Blend?") },
        text = { Text("Desaparecerá para ti y para ${b.friend}. Podéis crear otro cuando queráis.") },
        confirmButton = { TextButton(onClick = { confirmLeave = false; onLeave() }) { Text("Salir", color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Cancelar", color = Color.White) } }
    )
}

@Composable
private fun Note(text: String) =
    Text(text, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
