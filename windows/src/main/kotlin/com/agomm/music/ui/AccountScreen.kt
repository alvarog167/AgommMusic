package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Account
import com.agomm.music.AccountSync
import com.agomm.music.LibraryStore

/** Hace [action] fuera de la pantalla y enseña el error si falla. */
private class Busy {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var note by mutableStateOf<String?>(null)

    fun run(action: () -> Unit, done: () -> Unit = {}) {
        if (busy) return
        busy = true; error = null; note = null
        Thread({
            val problem = try { action(); null } catch (e: Account.Problem) { e.message } catch (e: Exception) { tr("No se ha podido conectar. Revisa tu conexión") }
            javax.swing.SwingUtilities.invokeLater { busy = false; error = problem; if (problem == null) done() }
        }, "account").apply { isDaemon = true }.start()
    }
}

/**
 * Pantalla de entrada: sale al abrir la app hasta que entras o creas tu cuenta (no se puede saltar).
 * También pide cambiar la contraseña si el administrador puso una temporal.
 */
@Composable
fun AccountGate() {
    val b = remember { Busy() }
    Box(Modifier.fillMaxSize().background(Color(0xFF0E0E0E)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(460.dp).smoothVerticalScroll().padding(vertical = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(painterResource("logo.png"), "AgommMusic", Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)))
            if (Account.mustChange) {
                Text(tr("Pon una contraseña nueva"), color = TextMain, fontWeight = FontWeight.Black, fontSize = 30.sp)
                Text(tr("Has entrado con una contraseña temporal. Elige ahora la tuya para seguir."), color = TextSub, fontSize = 15.sp)
                NewPassword(b)
            } else {
                Text(tr("Tu música, en todos tus dispositivos"), color = TextMain, fontWeight = FontWeight.Black, fontSize = 30.sp, lineHeight = 36.sp)
                Text(
                    tr("AgommMusic ahora funciona con tu cuenta. Entra o crea una para tener tus playlists, me gusta, artistas y estadísticas ") +
                        tr("iguales en el PC, el móvil y el iPhone. Lo que ya tienes en este PC se guarda en tu cuenta: no se pierde nada."),
                    color = TextSub, fontSize = 15.sp, lineHeight = 21.sp
                )
                Spacer(Modifier.height(4.dp))
                AuthForms(b)
            }
            b.error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 14.sp) }
            b.note?.let { Text(it, color = Green, fontSize = 14.sp) }
            if (b.busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green, modifier = Modifier.size(28.dp), strokeWidth = 3.dp) }
            Text(tr("Tu correo solo se usa para entrar y para mandarte un código si olvidas la contraseña. La contraseña no sale de tu PC."), color = TextSub.copy(alpha = 0.8f), fontSize = 12.sp)
        }
    }
}

@Composable
private fun AuthForms(b: Busy) {
    var mode by remember { mutableStateOf(0) } // 0 entrar · 1 crear · 2 olvidada (pedir código) · 3 código + nueva
    var mail by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    fun go() {
        when (mode) {
            0 -> b.run({ Account.login(mail, pw) }) { AccountSync.afterLogin() }
            1 -> if (pw != pw2) b.error = tr("Las contraseñas no coinciden") else b.run({ Account.register(mail, pw) }) { AccountSync.afterLogin() }
            2 -> b.run({ Account.forgot(mail) }) { mode = 3; b.note = tr("Si ese correo tiene cuenta, te hemos mandado un código (mira también en spam)") }
            3 -> if (pw != pw2) b.error = tr("Las contraseñas no coinciden") else b.run({ Account.reset(mail, code, pw) }) { AccountSync.afterLogin() }
        }
    }
    Text(listOf(tr("Inicia sesión"), tr("Crea tu cuenta"), tr("Recupera tu contraseña"), tr("Pon una contraseña nueva"))[mode], color = TextMain, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    Field(mail, { mail = it }, if (mode == 0) tr("Correo o @usuario") else tr("Correo"), keyboard = KeyboardType.Email, onDone = ::go)
    if (mode == 3) Field(code, { code = it.filter(Char::isDigit).take(6) }, tr("Código de 6 cifras del correo"), keyboard = KeyboardType.Number, onDone = ::go)
    if (mode != 2) Field(pw, { pw = it }, if (mode == 0) tr("Contraseña") else tr("Contraseña (mínimo 8)"), password = true, onDone = ::go, last = mode == 0)
    if (mode == 1 || mode == 3) Field(pw2, { pw2 = it }, tr("Repite la contraseña"), password = true, onDone = ::go, last = true)
    BigButton(listOf(tr("Iniciar sesión"), tr("Crear cuenta"), tr("Mandarme el código"), tr("Cambiar contraseña"))[mode], enabled = !b.busy) { go() }
    when (mode) {
        0 -> { LinkText(tr("¿Has olvidado la contraseña?")) { mode = 2; b.error = null }; LinkText(tr("¿No tienes cuenta? Crear una")) { mode = 1; b.error = null } }
        1 -> {
            Text(tr("Al crear la cuenta aceptas las condiciones de uso y la política de privacidad. Hay que tener al menos 14 años."), color = TextSub, fontSize = 12.sp)
            LinkText(tr("Condiciones de uso")) { Legal.open(Legal.TERMS) }
            LinkText(tr("Política de privacidad")) { Legal.open(Legal.PRIVACY) }
            LinkText(tr("Ya tengo cuenta: iniciar sesión")) { mode = 0; b.error = null }
        }
        else -> LinkText(tr("Volver a iniciar sesión")) { mode = 0; b.error = null; b.note = null }
    }
}

@Composable
private fun NewPassword(b: Busy) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    fun go() { if (pw != pw2) b.error = tr("Las contraseñas no coinciden") else b.run({ Account.changePassword(pw) }) { AccountSync.background() } }
    Field(pw, { pw = it }, tr("Contraseña nueva (mínimo 8)"), password = true, onDone = ::go)
    Field(pw2, { pw2 = it }, tr("Repite la contraseña"), password = true, onDone = ::go, last = true)
    BigButton(tr("Guardar contraseña"), enabled = !b.busy) { go() }
    LinkText(tr("Salir de la cuenta")) { b.run({ Account.expired() }) }
}

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: String, password: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text, onDone: () -> Unit = {}, last: Boolean = false
) {
    var show by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().onFocusChanged { Nav.textFocused = it.isFocused },
        visualTransformation = if (password && !show) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }, onDone = { onDone() }),
        trailingIcon = if (password) { {
            IconButton(onClick = { show = !show }, modifier = Modifier.focusProperties { canFocus = false }) {
                Icon(if (show) Ico.VisibilityOff else Ico.Visibility, tr("Ver contraseña"), tint = TextSub)
            }
        } } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Green,
            focusedBorderColor = Green, unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
            focusedLabelColor = Green, unfocusedLabelColor = TextSub
        )
    )
}

@Composable
private fun BigButton(text: String, enabled: Boolean = true, filled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50))
            .background(if (filled) (if (enabled) Green else Green.copy(alpha = 0.4f)) else Color.White.copy(alpha = 0.1f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (filled) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(text, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp))
}

/** Tarjeta de Ajustes: tu cuenta, «Sincronizar ahora», cerrar sesión y borrar la cuenta. */
@Composable
fun AccountCard() {
    val b = remember { Busy() }
    var askLogout by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var delPw by remember { mutableStateOf("") }
    val last = AccountSync.lastSync
    val names = com.agomm.music.Names
    SettingsCard {
        SettingRow(
            Ico.Person, if (names.user.isEmpty()) tr("Elige tu @usuario") else if (names.name.isNotBlank()) names.name + "  @" + names.user else "@" + names.user,
            if (names.user.isNotEmpty() && !names.direct) tr("Para entrar también con tu @usuario, inicia sesión una vez más con tu correo.") else tr("Así te ven en las Jam, las mezclas y las playlists que compartes")
        ) { SmallButton(if (names.user.isEmpty()) tr("Elegir") else tr("Cambiar"), filled = names.user.isEmpty()) { names.open = true } }
        RowLine()
        SettingRow(
            Ico.AccountCircle, Account.email ?: tr("Tu cuenta"),
            when {
                AccountSync.syncing -> tr("Sincronizando…")
                last == 0L -> tr("Aún sin sincronizar")
                else -> tr("Biblioteca sincronizada hace {0}", ago(System.currentTimeMillis() - last))
            } + (if (LibraryStore.pendingCount > 0) tr(" · {0} cambios por enviar", LibraryStore.pendingCount) else "") +
                tr("\nSe sincroniza sola una vez al día con tus otros dispositivos (móvil, iPhone…).")
        ) {
            SmallButton(if (AccountSync.syncing) tr("Sincronizando…") else tr("Sincronizar ahora"), filled = true) {
                if (!AccountSync.syncing) AccountSync.background { r -> if (r == AccountSync.OK) Nav.toast(tr("Biblioteca sincronizada")) else b.error = r }
            }
        }
        RowLine()
        SettingRow(Ico.Lock, tr("Cerrar sesión"), tr("Tu biblioteca se queda guardada en tu cuenta")) { SmallButton(tr("Cerrar sesión")) { askLogout = true } }
        RowLine()
        SettingRow(Ico.Delete, tr("Borrar mi cuenta"), tr("Para siempre, con la biblioteca que guarda"), danger = true) { SmallButton(tr("Borrar"), danger = true) { askDelete = true; delPw = "" } }
        b.error?.let { Text(it, color = DangerColor, fontSize = 13.sp, modifier = Modifier.padding(start = 56.dp, end = 18.dp, bottom = 14.dp)) }
    }
    if (askLogout) AlertDialog(
        onDismissRequest = { askLogout = false }, containerColor = MenuColor,
        title = { Text(tr("¿Cerrar sesión?"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = { Text(tr("Tu biblioteca queda guardada en tu cuenta y se quita de este PC. Para volver a usar la app tendrás que iniciar sesión."), color = TextSub) },
        confirmButton = { TextButton(onClick = { askLogout = false; b.run({ Account.logout() }) }) { Text(tr("Cerrar sesión"), color = Green, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { askLogout = false }) { Text(tr("Cancelar"), color = TextMain) } }
    )
    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false }, containerColor = MenuColor,
        title = { Text(tr("¿Borrar tu cuenta?"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Se borran para siempre tu cuenta y la biblioteca guardada en ella (playlists, me gusta, artistas y estadísticas), y se quita de este PC. No se puede deshacer."), color = TextSub)
                Field(delPw, { delPw = it }, tr("Tu contraseña"), password = true, last = true)
            }
        },
        confirmButton = { TextButton(onClick = { askDelete = false; val p = delPw; b.run({ Account.deleteAccount(p) }) }) { Text(tr("Borrar"), color = Color(0xFFE35A5A), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text(tr("Cancelar"), color = TextMain) } }
    )
}
