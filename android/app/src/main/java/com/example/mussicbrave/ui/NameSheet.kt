package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Names
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Elegir o cambiar el nombre visible y el @usuario de tu cuenta. */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NameSheet(onDismiss: () -> Unit) {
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
    SpotifySheet(onDismiss) { dismiss ->
        Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(if (first) tr("Elige tu @usuario") else tr("Tu nombre"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
            Text(tr("Así te verán en tus Jam, en tus mezclas y en las playlists que compartas. Tu correo no lo ve nadie."), color = SpotifyTextSecondary, fontSize = 15.sp, lineHeight = 21.sp)
            NameField(name, { name = it.take(30); error = null; if (!typed) user = Names.from(name) }, tr("Nombre visible"), KeyboardCapitalization.Words)
            NameField(user, { user = Names.typed(it); typed = user.isNotEmpty(); error = null }, tr("@usuario"), KeyboardCapitalization.None, prefix = "@", enabled = !locked)
            val c = check
            when {
                locked -> Text(tr("Podrás cambiar tu @usuario el {0}", Names.day(Names.next)), color = SpotifyTextSecondary, fontSize = 13.sp)
                c?.problem != null -> Text(c.problem, color = Color(0xFFFF6B6B), fontSize = 14.sp)
                c != null -> Text(tr("@{0} está libre", user), color = SpotifyGreen, fontSize = 14.sp)
                else -> Text(tr("Letras, números, punto y _. Se puede cambiar cada 14 días."), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
            if (!c?.tips.isNullOrEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                c!!.tips.forEach { t ->
                    Text("@$t", color = Color.White, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).clickable { user = t; typed = true }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 14.sp) }
            val changed = user != Names.user || name.trim() != Names.name
            bigButton(if (busy) tr("Guardando…") else tr("Guardar"), enabled = !busy && changed && Names.valid(user) && c?.problem == null) {
                busy = true; error = null
                scope.launch {
                    error = withContext(Dispatchers.IO) { Names.save(user.takeIf { it != Names.user }, name.takeIf { it.trim() != Names.name }) }
                    busy = false
                    if (error == null) dismiss {}
                }
            }
            link(if (first) tr("Ahora no") else tr("Cancelar")) { dismiss {} }
            if (first) Text(tr("Puedes elegirlo más tarde en Ajustes → Tu cuenta."), color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, label: String, caps: KeyboardCapitalization, prefix: String? = null, enabled: Boolean = true) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, prefix = prefix?.let { { Text(it, color = SpotifyTextSecondary) } }, singleLine = true, enabled = enabled,
    keyboardOptions = KeyboardOptions(capitalization = caps, autoCorrectEnabled = false, keyboardType = if (prefix != null) KeyboardType.Ascii else KeyboardType.Text, imeAction = ImeAction.Next),
    colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White, unfocusedTextColor = Color.White, disabledTextColor = SpotifyTextSecondary, cursorColor = SpotifyGreen,
        focusedBorderColor = SpotifyGreen, unfocusedBorderColor = Color.White.copy(alpha = 0.25f), disabledBorderColor = Color.White.copy(alpha = 0.12f),
        focusedLabelColor = SpotifyGreen, unfocusedLabelColor = SpotifyTextSecondary, disabledLabelColor = SpotifyTextSecondary
    )
)
