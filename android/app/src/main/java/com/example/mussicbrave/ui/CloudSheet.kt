package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.CloudAccount
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.launch

private enum class Mode { Login, Register, Forgot, Reset }

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/** Copia en la nube: iniciar sesión / crear cuenta / recuperar contraseña, y luego subir y restaurar. */
@Composable
fun CloudSheet(onDismiss: () -> Unit, onRestored: (com.example.mussicbrave.Backup.Summary) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }

    /** Ejecuta una acción de red mostrando el «cargando» y el error, si lo hay. */
    fun act(action: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; note = null
        scope.launch {
            try { action() } catch (e: CloudAccount.CloudError) { error = e.message } catch (e: Exception) { error = tr("No se ha podido conectar. Revisa tu conexión") }
            busy = false
        }
    }

    SpotifySheet(onDismiss) { _ ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(SpotifyGreen.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(Ico.Cloud, null, tint = SpotifyGreen)
                }
                Spacer(Modifier.size(14.dp))
                Column {
                    Text(tr("Tu cuenta"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    Text(tr("Tu biblioteca, igual en todos tus dispositivos"), color = SpotifyTextSecondary, fontSize = 13.sp)
                }
            }
            val mail = CloudAccount.email
            if (mail != null) Account(mail, busy, ::act, { note = it }, onRestored)
            else Auth(busy, ::act, { note = it })
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 14.sp) }
            note?.let { Text(it, color = SpotifyGreen, fontSize = 14.sp) }
            if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen, modifier = Modifier.size(28.dp), strokeWidth = 3.dp) }
            Text(
                tr("Tu correo solo se usa para entrar y para mandarte el código si olvidas la contraseña. La copia se guarda cifrada en el servidor de AgommMusic."),
                color = SpotifyTextSecondary.copy(alpha = 0.8f), fontSize = 12.sp
            )
        }
    }
}

@Composable
internal fun field(value: String, onChange: (String) -> Unit, label: String, password: Boolean = false, keyboard: KeyboardType = KeyboardType.Text) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (password && !show) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = ImeAction.Next),
        trailingIcon = if (password) { { IconButton(onClick = { show = !show }, modifier = Modifier.focusProperties { canFocus = false }) { Icon(if (show) Ico.VisibilityOff else Ico.Visibility, tr("Ver contraseña"), tint = SpotifyTextSecondary) } } } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = SpotifyGreen,
            focusedBorderColor = SpotifyGreen, unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
            focusedLabelColor = SpotifyGreen, unfocusedLabelColor = SpotifyTextSecondary
        )
    )
}

@Composable
internal fun bigButton(text: String, enabled: Boolean = true, filled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp).clip(CircleShape)
            .background(if (filled) (if (enabled) SpotifyGreen else SpotifyGreen.copy(alpha = 0.4f)) else Color.White.copy(alpha = 0.1f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (filled) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
}

@Composable
internal fun link(text: String, onClick: () -> Unit) {
    Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp))
}

@Composable
internal fun Auth(busy: Boolean, run: (suspend () -> Unit) -> Unit, note: (String) -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(Mode.Login) }
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    when (mode) {
        Mode.Login, Mode.Register -> {
            Text(if (mode == Mode.Login) tr("Inicia sesión") else tr("Crea tu cuenta"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            field(email, { email = it }, if (mode == Mode.Login) tr("Correo o @usuario") else tr("Correo"), keyboard = KeyboardType.Email)
            field(pw, { pw = it }, tr("Contraseña") + if (mode == Mode.Register) tr(" (mínimo 8)") else "", password = true)
            if (mode == Mode.Register) field(pw2, { pw2 = it }, tr("Repite la contraseña"), password = true)
            bigButton(if (mode == Mode.Login) tr("Iniciar sesión") else tr("Crear cuenta"), enabled = !busy && email.isNotBlank() && pw.isNotBlank()) {
                run {
                    if (mode == Mode.Register) {
                        if (pw != pw2) throw CloudAccount.CloudError(tr("Las contraseñas no coinciden"))
                        CloudAccount.register(context, email, pw)
                    } else CloudAccount.login(context, email, pw)
                    // Lo de este móvil se suma a la cuenta y llega lo de tus otros dispositivos
                    note(tr("Preparando tu biblioteca…"))
                    com.example.mussicbrave.AccountSync.firstSync(context)
                    note(if (mode == Mode.Register) tr("Cuenta creada. Tu biblioteca ya está en tu cuenta") else tr("Has entrado. Tu biblioteca está al día"))
                }
            }
            if (mode == Mode.Login) {
                link(tr("¿Has olvidado la contraseña?")) { mode = Mode.Forgot }
                link(tr("¿No tienes cuenta? Crear una")) { mode = Mode.Register }
            } else {
                Text(tr("Al crear la cuenta aceptas las condiciones de uso y la política de privacidad. Hay que tener al menos 14 años."), color = SpotifyTextSecondary, fontSize = 12.sp)
                link(tr("Condiciones de uso")) { Legal.open(context, Legal.TERMS) }
                link(tr("Política de privacidad")) { Legal.open(context, Legal.PRIVACY) }
                link(tr("Ya tengo cuenta: iniciar sesión")) { mode = Mode.Login }
            }
        }
        Mode.Forgot -> {
            Text(tr("Recuperar contraseña"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(tr("Te mandaremos un código de 6 cifras a tu correo."), color = SpotifyTextSecondary, fontSize = 14.sp)
            field(email, { email = it }, tr("Correo"), keyboard = KeyboardType.Email)
            bigButton(tr("Enviar código"), enabled = !busy && email.isNotBlank()) {
                run { CloudAccount.forgot(email); mode = Mode.Reset; note(tr("Si ese correo tiene cuenta, te llegará el código en un momento (mira también en spam)")) }
            }
            link(tr("Volver")) { mode = Mode.Login }
        }
        Mode.Reset -> {
            Text(tr("Nueva contraseña"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            field(code, { code = it.filter(Char::isDigit).take(6) }, tr("Código del correo"), keyboard = KeyboardType.Number)
            field(pw, { pw = it }, tr("Contraseña nueva (mínimo 8)"), password = true)
            field(pw2, { pw2 = it }, tr("Repítela"), password = true)
            bigButton(tr("Cambiar contraseña"), enabled = !busy && code.length == 6 && pw.isNotBlank()) {
                run {
                    if (pw != pw2) throw CloudAccount.CloudError(tr("Las contraseñas no coinciden"))
                    CloudAccount.reset(context, email, code, pw)
                    note(tr("Contraseña cambiada. Preparando tu biblioteca…"))
                    com.example.mussicbrave.AccountSync.firstSync(context)
                    note(tr("Contraseña cambiada. Ya has entrado"))
                }
            }
            link(tr("Reenviar código")) { run { CloudAccount.forgot(email); note(tr("Código reenviado")) } }
            link(tr("Volver")) { mode = Mode.Login }
        }
    }
}

@Composable
private fun Account(mail: String, busy: Boolean, run: (suspend () -> Unit) -> Unit, note: (String) -> Unit, onRestored: (com.example.mussicbrave.Backup.Summary) -> Unit) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<CloudAccount.Info?>(null) }
    var askRestore by remember { mutableStateOf(false) }
    var askLogout by remember { mutableStateOf(false) }
    fun logout() = run {
        // Antes se manda lo pendiente; la biblioteca de este móvil se vacía (está en tu cuenta)
        if (!com.example.mussicbrave.AccountSync.beforeLogout(context))
            throw CloudAccount.CloudError(tr("No se ha podido sincronizar. Conéctate a internet antes de cerrar sesión para no perder cambios"))
        CloudAccount.logout(context)
    }
    var askDelete by remember { mutableStateOf(false) }
    var delPw by remember { mutableStateOf("") }
    LaunchedEffect(mail) { runCatching { info = CloudAccount.info(context) } }

    val names = com.example.mussicbrave.Names
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (names.user.isEmpty()) Text(tr("Has entrado como"), color = SpotifyTextSecondary, fontSize = 13.sp)
            else Text(names.shown + if (names.name.isNotBlank()) "  @" + names.user else "", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(mail, color = if (names.user.isEmpty()) Color.White else SpotifyTextSecondary, fontWeight = if (names.user.isEmpty()) FontWeight.Bold else FontWeight.Normal, fontSize = if (names.user.isEmpty()) 17.sp else 14.sp)
        }
        Text(if (names.user.isEmpty()) tr("Elegir @usuario") else tr("Cambiar"), color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(CircleShape).clickable { names.open = true }.padding(horizontal = 12.dp, vertical = 10.dp))
    }
    if (names.user.isNotEmpty() && !names.direct) Text(tr("Para entrar también con tu @usuario, inicia sesión una vez más con tu correo."), color = SpotifyTextSecondary, fontSize = 13.sp)
    val last = info?.backups?.firstOrNull()
    Text(
        if (last == null) (if (info == null) tr("Mirando tus copias…") else tr("Aún no hay ninguna copia en la nube"))
        else tr("Última copia: ") + ago(last.at) + (if (last.device.isNotBlank()) tr(" · desde ") + last.device else ""),
        color = SpotifyTextSecondary, fontSize = 14.sp
    )
    // Biblioteca de la cuenta: la misma en todos tus dispositivos
    val sync = com.example.mussicbrave.AccountSync
    Text(
        (if (sync.lastSync == 0L) tr("Biblioteca aún sin sincronizar") else tr("Biblioteca sincronizada ") + ago(sync.lastSync)) +
            (if (sync.pendingCount > 0) " · " + (if (sync.pendingCount == 1) tr("1 cambio por mandar") else tr("{0} cambios por mandar", sync.pendingCount)) else ""),
        color = Color.White, fontSize = 14.sp
    )
    Text(tr("Se sincroniza sola una vez al día con tus otros dispositivos (PC, iPhone…)."), color = SpotifyTextSecondary, fontSize = 13.sp)
    bigButton(if (sync.syncing) tr("Sincronizando…") else tr("Sincronizar ahora"), enabled = !busy && !sync.syncing) {
        run {
            val r = sync.sync(context)
            if (r != tr("Sincronizado")) throw CloudAccount.CloudError(r)
            note(tr("Biblioteca sincronizada"))
        }
    }
    Text(tr("Copia de seguridad: se guarda sola una vez al día cuando cambia algo (solo la última)."), color = SpotifyTextSecondary, fontSize = 13.sp)
    bigButton(tr("Guardar copia ahora"), enabled = !busy) {
        run { CloudAccount.upload(context); info = CloudAccount.info(context); note(tr("Biblioteca guardada en la nube")) }
    }
    bigButton(tr("Restaurar desde la nube"), enabled = !busy && last != null, filled = false) { askRestore = true }
    link(tr("Cerrar sesión")) { askLogout = true }
    if (askLogout) AlertDialog(
        onDismissRequest = { askLogout = false }, containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("¿Cerrar sesión?"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = { Text(tr("Tu biblioteca queda guardada en tu cuenta y se quita de este móvil. Las canciones descargadas no se tocan. Para volver a usar la app tendrás que iniciar sesión."), color = SpotifyTextSecondary) },
        confirmButton = { TextButton(onClick = { askLogout = false; logout() }) { Text(tr("Cerrar sesión"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { askLogout = false }) { Text(tr("Cancelar"), color = Color.White) } }
    )
    Text(tr("Borrar mi cuenta"), color = Color(0xFFFF6B6B), fontSize = 14.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable { askDelete = true }.padding(vertical = 6.dp))

    if (askRestore) AlertDialog(
        onDismissRequest = { askRestore = false }, containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("¿Restaurar desde la nube?"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = { Text(tr("Tu biblioteca de este móvil se sustituirá por la copia de ") + (last?.let { ago(it.at) } ?: tr("la nube")) + tr(". Las canciones descargadas no se tocan."), color = SpotifyTextSecondary) },
        confirmButton = { TextButton(onClick = { askRestore = false; run { onRestored(CloudAccount.restore(context)) } }) { Text(tr("Restaurar"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { askRestore = false }) { Text(tr("Cancelar"), color = Color.White) } }
    )
    if (askDelete) AlertDialog(
        onDismissRequest = { askDelete = false }, containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("¿Borrar tu cuenta?"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Se borran tu cuenta y tus copias de la nube para siempre. Lo que tienes en este móvil no se toca."), color = SpotifyTextSecondary)
                field(delPw, { delPw = it }, tr("Tu contraseña"), password = true)
            }
        },
        confirmButton = { TextButton(enabled = delPw.isNotBlank(), onClick = { askDelete = false; run { CloudAccount.deleteAccount(context, delPw); note(tr("Cuenta borrada")) } }) { Text(tr("Borrar"), color = Color(0xFFFF6B6B), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text(tr("Cancelar"), color = Color.White) } }
    )
}

private fun ago(at: Long): String {
    val m = (System.currentTimeMillis() - at) / 60000
    return when {
        m < 1 -> tr("ahora mismo")
        m < 60 -> tr("hace {0} min", m)
        m < 24 * 60 -> tr("hace {0} h", m / 60)
        m < 2 * 24 * 60 -> tr("ayer")
        else -> tr("hace {0} días", m / (24 * 60))
    }
}

/**
 * Pantalla de entrada obligatoria (desde la versión 2.5): sin cuenta no se puede usar la app.
 * Lo que ya había en este móvil se suma a la cuenta al entrar.
 */
@Composable
fun AccountGate() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    fun act(action: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null; note = null
        scope.launch {
            try { action() } catch (e: CloudAccount.CloudError) { error = e.message } catch (e: Exception) { error = tr("No se ha podido conectar. Revisa tu conexión") }
            busy = false
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF121212)).imePadding()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 72.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painterResource(com.example.mussicbrave.R.mipmap.ic_launcher_foreground), "AgommMusic",
                Modifier.size(76.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
            )
            if (CloudAccount.mustChange) {
                Text(tr("Pon una contraseña nueva"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 31.sp)
                Text(tr("Has entrado con una contraseña temporal. Elige ahora la tuya para seguir."), color = SpotifyTextSecondary, fontSize = 15.sp, lineHeight = 21.sp)
                NewPassword(busy, ::act)
            } else {
            Text(tr("Tu música, en todos tus dispositivos"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 31.sp)
            Text(
                tr("AgommMusic ahora funciona con tu cuenta. Entra o crea una para guardar tus playlists, me gusta, artistas y estadísticas, ") +
                    tr("y tenerlos iguales en el móvil, el PC y el iPhone. Lo que ya tienes en este móvil se guarda en tu cuenta: no se pierde nada."),
                color = SpotifyTextSecondary, fontSize = 15.sp, lineHeight = 21.sp
            )
            Spacer(Modifier.height(4.dp))
            Auth(busy, ::act) { note = it }
            }
            error?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 14.sp) }
            note?.let { Text(it, color = SpotifyGreen, fontSize = 14.sp) }
            if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = SpotifyGreen, modifier = Modifier.size(28.dp), strokeWidth = 3.dp) }
            Text(
                tr("Tu correo solo se usa para entrar y para mandarte un código si olvidas la contraseña. La contraseña no sale de tu móvil."),
                color = SpotifyTextSecondary.copy(alpha = 0.8f), fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun NewPassword(busy: Boolean, run: (suspend () -> Unit) -> Unit) {
    val context = LocalContext.current
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    field(pw, { pw = it }, tr("Contraseña nueva (mínimo 8)"), password = true)
    field(pw2, { pw2 = it }, tr("Repite la contraseña"), password = true)
    bigButton(tr("Guardar contraseña"), enabled = !busy) {
        run {
            if (pw != pw2) throw CloudAccount.CloudError(tr("Las contraseñas no coinciden"))
            CloudAccount.changePassword(context, pw)
        }
    }
    link(tr("Salir de la cuenta")) { run { CloudAccount.logout(context) } }
}
