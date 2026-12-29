package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Account
import com.agomm.music.Names
import com.agomm.music.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Trae tus nombres al abrir y, si la cuenta no tiene @usuario, lo ofrece una vez cuando no hay nada más en pantalla. */
@Composable
fun NamesHost() {
    LaunchedEffect(Account.email) { withContext(Dispatchers.IO) { Names.refresh() } }
    val free = !whatsNewOpen && !Nav.showSpotifyAccount && !Nav.showYtAccount && !Nav.showEqualizer && !Nav.showShortcuts && !Nav.showSwitcher
    LaunchedEffect(Names.offer, free) { if (Names.offer && free) { delay(1200); Names.open = true } }
    if (Names.open) NamesDialog { Names.answered(); Names.open = false }
}

/** Elegir o cambiar el nombre visible y el @usuario de tu cuenta. */
@Composable
private fun NamesDialog(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val first = remember { Names.user.isEmpty() }
    val locked = remember { Names.next > System.currentTimeMillis() }
    var name by remember { mutableStateOf(Names.name) }
    var user by remember { mutableStateOf(Names.user) }
    var typed by remember { mutableStateOf(!first) } // lo has escrito tú: ya no sigue al nombre
    var check by remember { mutableStateOf<Names.Check?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Se mira si está libre cuando paras de escribir
    LaunchedEffect(user) {
        check = null
        if (user.isEmpty() || user == Names.user) return@LaunchedEffect
        delay(if (Names.valid(user)) 600 else 900)
        check = withContext(Dispatchers.IO) { Names.check(user) }
    }
    val c = check
    val ready = !busy && Names.valid(user) && c?.problem == null && (user != Names.user || name.trim() != Names.name)
    fun save() {
        if (!ready) return
        busy = true; error = null
        scope.launch {
            error = withContext(Dispatchers.IO) { Names.save(user.takeIf { it != Names.user }, name.takeIf { it.trim() != Names.name }) }
            busy = false
            if (error == null) onClose()
        }
    }
    AlertDialog(
        onDismissRequest = onClose, containerColor = MenuColor,
        title = { Text(if (first) tr("Elige tu @usuario") else tr("Tu nombre"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.width(420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Así te verán en tus Jam, en tus mezclas y en las playlists que compartas. Tu correo no lo ve nadie."), color = TextSub, fontSize = 14.sp, lineHeight = 20.sp)
                NameField(name, { name = it.take(30); error = null; if (!typed) user = Names.from(name) }, tr("Nombre visible"), ::save)
                NameField(user, { user = Names.typed(it); typed = user.isNotEmpty(); error = null }, tr("@usuario"), ::save, prefix = "@", enabled = !locked)
                when {
                    locked -> Text(tr("Podrás cambiar tu @usuario el {0}", Names.day(Names.next)), color = TextSub, fontSize = 13.sp)
                    c?.problem != null -> Text(c.problem, color = Color(0xFFFF6B6B), fontSize = 13.sp)
                    c != null -> Text(tr("@{0} está libre", user), color = Green, fontSize = 13.sp)
                    else -> Text(tr("Letras, números, punto y _. Se puede cambiar cada 14 días."), color = TextSub, fontSize = 13.sp)
                }
                if (!c?.tips.isNullOrEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    c!!.tips.forEach { t ->
                        Text("@$t", color = TextMain, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.1f)).clickable { user = t; typed = true }.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
                error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp) }
                if (first) Text(tr("Puedes elegirlo más tarde en Ajustes → Tu cuenta."), color = TextSub, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = ::save, enabled = ready) { Text(if (busy) tr("Guardando…") else tr("Guardar"), color = if (ready) Green else TextSub, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onClose) { Text(if (first) tr("Ahora no") else tr("Cancelar"), color = TextMain) } }
    )
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, label: String, onDone: () -> Unit, prefix: String? = null, enabled: Boolean = true) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth().onFocusChanged { Nav.textFocused = it.isFocused }, label = { Text(label) }, prefix = prefix?.let { { Text(it, color = TextSub) } }, singleLine = true, enabled = enabled,
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
    colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextMain, unfocusedTextColor = TextMain, disabledTextColor = TextSub, cursorColor = Green,
        focusedBorderColor = Green, unfocusedBorderColor = Color.White.copy(alpha = 0.22f), disabledBorderColor = Color.White.copy(alpha = 0.1f),
        focusedLabelColor = Green, unfocusedLabelColor = TextSub, disabledLabelColor = TextSub
    )
)
