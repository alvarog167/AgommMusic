package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.PcLink
import com.example.mussicbrave.playback.Casting
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.theme.SpotifyGreen

/** «Escuchar en…»: este móvil, el PC enlazado y los Chromecast, teles y altavoces de la Wi-Fi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesSheet(onPc: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val devices by Casting.devices.collectAsState()
    val current by Casting.current.collectAsState()
    val connecting by Casting.connecting.collectAsState()
    val volume by Casting.volume.collectAsState()
    // Android 17+ pide permiso para hablar con los aparatos de la Wi-Fi; sin él no saldría ninguno
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { Casting.stopFinding(context); Casting.find(context) } }
    DisposableEffect(Unit) { if (needsLocalNetwork(context)) permission.launch(LOCAL_NETWORK) else Casting.find(context); onDispose { Casting.stopFinding(context) } }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(8_000); waited = true }
    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp), Arrangement.spacedBy(8.dp)) {
            Text(tr("Escuchar en"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            Device(Ico.PhoneAndroid, tr("Este móvil"), if (current == null) tr("Sonando aquí") else "", current == null, false) { if (current != null) Casting.disconnect() }
            PcLink.linkedName?.let { Device(Ico.Computer, it, tr("Pasa la música al PC"), false, false) { dismiss(onPc) } }
            devices.forEach { d ->
                val on = current?.id == d.id
                Device(Ico.Cast, d.name, if (on) tr("Sonando aquí") else if (connecting == d.id) tr("Conectando…") else d.model, on, connecting == d.id) { if (!on) Casting.connect(d) }
            }
            if (current != null) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Ico.VolumeUp, tr("Volumen"), tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
                Slider(volume, { Casting.changeVolume(it) }, Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.18f)))
            }
            // Los Echo no entienden Google Cast: su única puerta es el Bluetooth
            Device(Ico.Bluetooth, tr("Alexa y altavoces Bluetooth"), tr("Se conectan en los ajustes del móvil"), false, false) { runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
            if (devices.isEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                if (!waited) CircularProgressIndicator(color = Color.White.copy(alpha = 0.6f), strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Text(if (waited) tr("No hay ningún Chromecast ni tele con Google Cast en tu Wi-Fi") else tr("Buscando Chromecast, teles y altavoces en tu Wi-Fi"), color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun Device(icon: ImageVector, name: String, detail: String, on: Boolean, busy: Boolean, onClick: () -> Unit) {
    val back by animateColorAsState(if (on) SpotifyGreen.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f), label = "back")
    Row(
        Modifier.fillMaxWidth().bounceClick(0.97f, onClick).clip(RoundedCornerShape(20.dp)).background(back).padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(if (on) SpotifyGreen else Color.White.copy(alpha = 0.10f)), Alignment.Center) {
            if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            else Icon(icon, null, tint = if (on) Color.Black else Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, color = if (on) SpotifyGreen else Color.White.copy(alpha = 0.55f), fontSize = 13.sp, maxLines = 1)
        }
    }
}
