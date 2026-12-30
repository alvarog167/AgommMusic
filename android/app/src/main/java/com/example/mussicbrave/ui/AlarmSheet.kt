package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.playback.MusicAlarm
import com.example.mussicbrave.playback.toMediaItem
import com.example.mussicbrave.playback.MusicAlarm.Alarm
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.ui.components.MosaicCover
import com.example.mussicbrave.ui.components.staggeredEnter
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.delay
import java.util.Calendar

/** Abrir las alarmas: [preset] = crear una nueva ya con esa playlist/canción elegida. */
class AlarmSheetRequest(val preset: Alarm? = null)

private val CardColor = com.example.mussicbrave.ui.theme.SheetCard

/** Pantalla de alarmas: lista agrupada (con interruptores por alarma y por grupo) y editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmSheet(
    library: LibraryState,
    request: AlarmSheetRequest,
    onDismiss: () -> Unit,
    onUseInClock: (com.example.mussicbrave.playback.NativeAlarmMix.Source) -> Unit = {}
) {
    var showClock by remember { mutableStateOf(false) }
    if (showClock) ClockDialog(library, onDismiss = { showClock = false }) { src -> showClock = false; onUseInClock(src) }
    val context = LocalContext.current
    var alarms by remember { mutableStateOf(MusicAlarm.all(context)) }
    val refresh = { alarms = MusicAlarm.all(context) }
    // null = lista; una alarma = editándola (id 0 = nueva)
    var editing by remember { mutableStateOf(request.preset?.copy(id = 0, enabled = true)) }

    SpotifySheet(onDismiss) { _ ->
        AnimatedContent(
            targetState = editing,
            transitionSpec = {
                if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            },
            contentKey = { it?.id ?: -1 },
            label = "alarmPages"
        ) { current ->
            if (current == null) {
                AlarmList(
                    alarms = alarms,
                    onToggle = { a, on -> MusicAlarm.setEnabled(context, a.id, on); refresh() },
                    onToggleGroup = { g, on -> MusicAlarm.setGroupEnabled(context, g, on); refresh() },
                    onSaveGroup = { old, new, ids -> MusicAlarm.setGroup(context, old, new, ids); refresh() },
                    groupVolumes = alarms.map { it.group }.filter { it.isNotBlank() }.distinct()
                        .associateWith { MusicAlarm.groupVolume(context, it) },
                    onGroupVolume = { g, v -> MusicAlarm.setGroupVolume(context, g, v); refresh() },
                    onOpen = { editing = it },
                    onNew = { editing = Alarm(id = 0) },
                    onUseClock = { showClock = true },
                    onDelete = { a ->
                        MusicAlarm.delete(context, a.id); refresh()
                        Toast.makeText(context, tr("Alarma eliminada"), Toast.LENGTH_SHORT).show()
                    }
                )
            } else {
                AlarmEditor(
                    initial = current,
                    library = library,
                    groups = alarms.map { it.group }.filter { it.isNotBlank() }.distinct().sorted(),
                    onCancel = { editing = null },
                    onSave = { a ->
                        val saved = MusicAlarm.upsert(context, a)
                        refresh()
                        editing = null
                        MusicAlarm.nextTrigger(saved)?.let {
                            Toast.makeText(context, tr("Sonará en ") + untilText(it - System.currentTimeMillis()), Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDelete = { a -> MusicAlarm.delete(context, a.id); refresh(); editing = null },
                    onTest = { a ->
                        val saved = MusicAlarm.upsert(context, a)
                        refresh()
                        editing = saved
                        MusicAlarm.testIn(context, saved.id, 10)
                        Toast.makeText(context, tr("La alarma sonará en 10 segundos"), Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

// ====================================================================== Lista

@Composable
private fun AlarmList(
    alarms: List<Alarm>,
    onToggle: (Alarm, Boolean) -> Unit,
    onToggleGroup: (String, Boolean) -> Unit,
    onSaveGroup: (oldName: String?, newName: String, ids: Set<Int>) -> Unit,
    groupVolumes: Map<String, Int>,
    onGroupVolume: (String, Int) -> Unit,
    onOpen: (Alarm) -> Unit,
    onNew: () -> Unit,
    onDelete: (Alarm) -> Unit,
    onUseClock: () -> Unit = {}
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    var groupDialog by remember { mutableStateOf<GroupDialogState?>(null) }

    AnimatedContent(
        targetState = groupDialog,
        transitionSpec = {
            if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
            else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
        label = "groupPage"
    ) { gd ->
    if (gd != null) {
        GroupEditor(
            existingName = gd.name,
            alarms = alarms,
            initialVolume = gd.name?.let { groupVolumes[it] } ?: -1,
            onBack = { groupDialog = null },
            onSave = { name, ids, vol -> onSaveGroup(gd.name, name, ids); onGroupVolume(name, vol); groupDialog = null },
            onUngroup = gd.name?.let { n -> { onSaveGroup(n, "", emptySet()); groupDialog = null } }
        )
    } else
    Column(Modifier.verticalScroll(rememberScrollState())) {
        // Cabecera grande (como el Reloj de Samsung): cuánto falta para la próxima
        val next = remember(alarms, tick) { MusicAlarm.next(context) }
        val glow = androidx.compose.animation.core.rememberInfiniteTransition(label = "hdr").animateFloat(
            0.18f, 0.32f,
            androidx.compose.animation.core.infiniteRepeatable(tween(2200), androidx.compose.animation.core.RepeatMode.Reverse),
            label = "hdrGlow"
        )
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(SpotifyGreen.copy(alpha = if (next == null) 0.06f else glow.value), Color.Transparent)
                    )
                )
                .padding(vertical = 22.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Ico.Alarm, contentDescription = null, tint = if (next == null) SpotifyTextSecondary else SpotifyGreen, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(6.dp))
            AnimatedContent(
                targetState = next?.let { tr("Alarma en ") + untilText(it.second - System.currentTimeMillis()) } ?: tr("Todas las alarmas apagadas"),
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                label = "hdrText"
            ) { t ->
                Text(t, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            if (next != null) {
                Text(
                    java.text.SimpleDateFormat(tr("EEEE d 'de' MMMM, HH:mm"), com.example.mussicbrave.Lang.locale).format(java.util.Date(next.second))
                        .replaceFirstChar { it.uppercase() } + " · " + next.first.label.ifBlank { next.first.title },
                    color = SpotifyTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        PermissionWarnings()
        Spacer(Modifier.height(8.dp))

        if (alarms.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Ico.Alarm, contentDescription = null, tint = SpotifyTextSecondary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text(tr("Aún no tienes alarmas"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(tr("Despierta con tu playlist favorita, con el volumen subiendo poco a poco."), color = SpotifyTextSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }

        val grouped = alarms.groupBy { it.group }
        val groupNames = grouped.keys.filter { it.isNotBlank() }.sorted()
        groupNames.forEach { name ->
            val items = grouped[name].orEmpty()
            androidx.compose.runtime.key("group-" + name) {
                GroupCard(
                    name = name, items = items,
                    volume = groupVolumes[name] ?: -1,
                    onVolume = { v -> onGroupVolume(name, v) },
                    onToggleAll = { onToggleGroup(name, it) },
                    onEdit = { groupDialog = GroupDialogState(name) }
                ) {
                    items.forEach { a ->
                        androidx.compose.runtime.key(a.id) {
                            AlarmCard(a, onToggle = { onToggle(a, it) }, onClick = { onOpen(a) }, onDelete = { onDelete(a) }, horizontalPadding = 8.dp, enterIndex = alarms.indexOf(a) + 1)
                        }
                    }
                }
            }
        }
        grouped[""]?.let { loose ->
            if (groupNames.isNotEmpty()) {
                Text(
                    tr("Sin grupo"), color = SpotifyTextSecondary, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp)
                )
            }
            loose.forEach { a -> androidx.compose.runtime.key(a.id) { AlarmCard(a, onToggle = { onToggle(a, it) }, onClick = { onOpen(a) }, onDelete = { onDelete(a) }, enterIndex = alarms.indexOf(a) + 1) } }
        }
        if (alarms.isNotEmpty()) {
            Text(
                tr("Desliza una alarma a la izquierda para borrarla"),
                color = SpotifyTextSecondary, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )
        }

        // Nueva alarma · Nuevo grupo
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                    .background(SpotifyGreen).clickable(onClick = onNew),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.Add, contentDescription = null, tint = Color.Black)
                Spacer(Modifier.width(6.dp))
                Text(tr("Nueva alarma"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(enabled = alarms.isNotEmpty()) { groupDialog = GroupDialogState(null) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Ico.CreateNewFolder, contentDescription = null, tint = Color.White.copy(alpha = if (alarms.isEmpty()) 0.4f else 1f))
                Spacer(Modifier.width(6.dp))
                Text(tr("Nuevo grupo"), color = Color.White.copy(alpha = if (alarms.isEmpty()) 0.4f else 1f), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        // Para quien prefiere el reloj del móvil (Samsung…)
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .clickable(onClick = onUseClock)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Ico.Alarm, contentDescription = null, tint = Color(0xFF4A9BE8), modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Usar mi música en el Reloj de Samsung"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(tr("Convierte una playlist en una melodía de alarma del reloj del móvil que cambia cada día"), color = SpotifyTextSecondary, fontSize = 12.sp)
            }
        }
    }

    }
}

private class GroupDialogState(val name: String?)

/** Tarjeta de un grupo (como en el Reloj de Samsung): interruptor general y sus alarmas dentro. Se puede plegar. */
@Composable
private fun GroupCard(
    name: String,
    items: List<Alarm>,
    volume: Int,
    onVolume: (Int) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onEdit: () -> Unit,
    content: @Composable () -> Unit
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(name) { mutableStateOf(true) }
    val anyOn = items.any { it.enabled }
    val onCount = items.count { it.enabled }
    val arrow by androidx.compose.animation.core.animateFloatAsState(if (expanded) 0f else -90f, label = "groupArrow")
    Column(
        Modifier
            .staggeredEnter(1)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .animateContentSize()
            .padding(vertical = 6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Ico.ExpandMore, contentDescription = if (expanded) tr("Plegar grupo") else tr("Desplegar grupo"),
                tint = SpotifyTextSecondary, modifier = Modifier.graphicsLayer { rotationZ = arrow }
            )
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (items.size == 1) tr("1 alarma") else tr("{0} alarmas", items.size)) + " · " +
                        (if (onCount == 0) tr("todas apagadas") else if (onCount == items.size) tr("todas activadas") else tr("{0} activadas", onCount)),
                    color = SpotifyTextSecondary, fontSize = 12.sp
                )
            }
            IconButton(onClick = onEdit) { Icon(Ico.Edit, contentDescription = tr("Editar grupo {0}", name), tint = SpotifyTextSecondary) }
            Switch(
                checked = anyOn, onCheckedChange = onToggleAll,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SpotifyGreen),
                modifier = Modifier.semantics { contentDescription = tr("Activar o desactivar todo el grupo {0}", name) }
            )
        }
        if (expanded) {
            GroupVolumeRow(volume, onVolume)
            content()
        }
    }
}

/**
 * Volumen del grupo = el volumen de alarma del sistema (el mismo que en los ajustes de sonido).
 * Las alarmas del grupo suenan con él; al soltar la barra suena un pitido de muestra.
 */
@Composable
private fun GroupVolumeRow(@Suppress("UNUSED_PARAMETER") volume: Int = -1, @Suppress("UNUSED_PARAMETER") onVolume: (Int) -> Unit = {}) {
    val context = LocalContext.current
    var level by remember { mutableStateOf(MusicAlarm.systemAlarmVolume(context).toFloat()) }
    // Si lo cambias con los botones del móvil, la barra se pone al día
    LaunchedEffect(Unit) {
        while (true) { delay(1500); level = MusicAlarm.systemAlarmVolume(context).toFloat() }
    }
    Column(
        Modifier.padding(horizontal = 8.dp, vertical = 2.dp).fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(tr("Volumen de alarma del móvil"), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (level < 1f) Ico.VolumeOff else Ico.VolumeUp,
                contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp)
            )
            SpotifySlider(
                value = level,
                onValueChange = { level = it; MusicAlarm.setSystemAlarmVolume(context, it.toInt()) },
                onValueChangeFinished = {
                    MusicAlarm.setSystemAlarmVolume(context, level.toInt())
                    systemBeep(context)
                },
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).semantics { contentDescription = tr("Volumen de alarma del móvil") }
            )
            Text(level.toInt().toString() + " %", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.widthIn(min = 44.dp))
        }
        Text(tr("Es el volumen de alarma del sistema: con él suenan las alarmas de este grupo"), color = SpotifyTextSecondary, fontSize = 11.sp)
    }
}

/** Pitido corto por el canal de alarma, al volumen que tenga ahora el sistema. */
private fun systemBeep(context: android.content.Context) {
    runCatching {
        val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_ALARM, 100)
        tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 400)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.release() }, 600)
    }
}

/** Crear o editar un grupo (pantalla completa): nombre, volumen y qué alarmas van dentro. */
@Composable
private fun GroupEditor(
    existingName: String?,
    alarms: List<Alarm>,
    initialVolume: Int,
    onBack: () -> Unit,
    onSave: (name: String, ids: Set<Int>, volume: Int) -> Unit,
    onUngroup: (() -> Unit)?
) {
    var name by remember { mutableStateOf(existingName.orEmpty()) }
    var selected by remember { mutableStateOf(alarms.filter { existingName != null && it.group == existingName }.map { it.id }.toSet()) }
    var volume by remember { mutableIntStateOf(initialVolume) }
    val valid = name.isNotBlank() && selected.isNotEmpty()

    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Ico.ArrowBack, contentDescription = tr("Volver"), tint = Color.White) }
            Text(if (existingName == null) tr("Nuevo grupo") else tr("Editar grupo"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            if (onUngroup != null) {
                TextButton(onClick = onUngroup) { Text(tr("Deshacer grupo"), color = Color(0xFFE35A5A), fontWeight = FontWeight.SemiBold) }
            }
        }

        // Icono + nombre grande
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val pulse by androidx.compose.animation.core.animateFloatAsState(if (valid) 1.06f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f), label = "gIcon")
            Box(
                Modifier.size(84.dp).graphicsLayer { scaleX = pulse; scaleY = pulse }.clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(SpotifyGreen, Color(0xFF0F7A3A)))),
                contentAlignment = Alignment.Center
            ) { Icon(Ico.Alarm, contentDescription = null, tint = Color.Black, modifier = Modifier.size(42.dp)) }
            Spacer(Modifier.height(14.dp))
            BasicTextField(
                value = name,
                onValueChange = { name = it.take(24) },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                cursorBrush = SolidColor(SpotifyGreen),
                decorationBox = { inner ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (name.isEmpty()) Text(tr("Nombre del grupo"), color = Color.White.copy(alpha = 0.3f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            inner()
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.width(180.dp).height(2.dp).background(if (name.isBlank()) Color.White.copy(alpha = 0.2f) else SpotifyGreen))
                    }
                }
            )
        }
        ChipRow {
            listOf(tr("Trabajo"), tr("Clase"), tr("Finde"), tr("Gimnasio"), tr("Siesta"), tr("Vacaciones")).forEach { suggestion ->
                Chip(suggestion, name == suggestion) { name = suggestion }
            }
        }

        Spacer(Modifier.height(12.dp))
        Box(Modifier.padding(horizontal = 12.dp)) { GroupVolumeRow(volume) { volume = it } }

        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Alarmas del grupo"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { selected = if (selected.size == alarms.size) emptySet() else alarms.map { it.id }.toSet() }) {
                Text(if (selected.size == alarms.size) tr("Quitar todas") else tr("Seleccionar todas"), color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
            }
        }
        alarms.forEach { a ->
            val checked = a.id in selected
            val bg by animateColorAsState(if (checked) SpotifyGreen.copy(alpha = 0.14f) else CardColor, tween(200), label = "gSel")
            val border by animateColorAsState(if (checked) SpotifyGreen else Color.Transparent, tween(200), label = "gBorder")
            val checkScale by androidx.compose.animation.core.animateFloatAsState(if (checked) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 500f), label = "gCheck")
            Row(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg)
                    .border(1.5.dp, border, RoundedCornerShape(16.dp))
                    .semantics { role = Role.Checkbox; this.selected = checked }
                    .clickable { selected = if (checked) selected - a.id else selected + a.id }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("%02d:%02d".format(a.hour, a.minute), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 28.sp)
                    Text(
                        listOf(a.label.takeIf { it.isNotBlank() }, MusicAlarm.daysSummary(a.days), a.title,
                            a.group.takeIf { it.isNotBlank() && it != existingName }?.let { tr("ahora en «{0}»", it) })
                            .filterNotNull().joinToString(" · "),
                        color = SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(if (checked) Color.Transparent else Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Ico.CheckCircle, contentDescription = null, tint = SpotifyGreen,
                        modifier = Modifier.size(30.dp).graphicsLayer { scaleX = checkScale; scaleY = checkScale; alpha = checkScale }
                    )
                }
            }
        }

        // Guardar
        val btn by animateColorAsState(if (valid) SpotifyGreen else Color.White.copy(alpha = 0.12f), tween(200), label = "gBtn")
        Box(
            Modifier
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(50))
                .background(btn)
                .clickable(enabled = valid) { onSave(name.trim(), selected, volume) },
            contentAlignment = Alignment.Center
        ) {
            Text(
                when {
                    name.isBlank() -> tr("Ponle un nombre")
                    selected.isEmpty() -> tr("Elige al menos una alarma")
                    existingName == null -> tr("Crear grupo (") + selected.size + ")"
                    else -> tr("Guardar grupo (") + selected.size + ")"
                },
                color = if (valid) Color.Black else SpotifyTextSecondary, fontWeight = FontWeight.Bold, fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun AlarmCard(
    a: Alarm,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    enterIndex: Int = 0
) {
    val text by animateColorAsState(if (a.enabled) Color.White else Color.White.copy(alpha = 0.45f), tween(200), label = "alarmText")
    // Deslizar a la izquierda para borrar (con fondo rojo que aparece debajo)
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val threshold = with(density) { 120.dp.toPx() }
    Box(
        Modifier
            .staggeredEnter(enterIndex)
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFB3261E).copy(alpha = (-offset.value / threshold).coerceIn(0f, 1f))),
        contentAlignment = Alignment.CenterEnd
    ) {
    Icon(Ico.Delete, contentDescription = null, tint = Color.White, modifier = Modifier.padding(end = 24.dp).size(26.dp))
    Row(
        Modifier
            .graphicsLayer { translationX = offset.value }
            .pointerInput(a.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (offset.value < -threshold) {
                                offset.animateTo(-size.width.toFloat(), tween(180))
                                onDelete()
                            } else offset.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.7f))
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } }
                ) { change, drag ->
                    change.consume()
                    scope.launch { offset.snapTo((offset.value + drag).coerceAtMost(0f)) }
                }
            }
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardColor)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("%02d:%02d".format(a.hour, a.minute), color = text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(
                listOf(a.label.takeIf { it.isNotBlank() }, MusicAlarm.daysSummary(a.days)).filterNotNull().joinToString(" · "),
                color = text.copy(alpha = text.alpha * 0.8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val ctx = LocalContext.current
            val vol = remember(a, a.group) { MusicAlarm.effectiveVolume(ctx, a) }
            Text(
                if (vol < 0) tr("Volumen de alarma del móvil") else tr("Volumen propio: {0} %", vol),
                color = text.copy(alpha = text.alpha * 0.6f), fontSize = 12.sp
            )
            if (a.enabled && a.skipUntil > System.currentTimeMillis()) {
                Text(tr("Se salta la próxima vez"), color = Color(0xFFFFB74D), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ico.MusicNote, contentDescription = null, tint = if (a.enabled) SpotifyGreen else SpotifyTextSecondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(a.title, color = if (a.enabled) SpotifyGreen else SpotifyTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Switch(
            checked = a.enabled, onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SpotifyGreen),
            modifier = Modifier.semantics { contentDescription = tr("Activar alarma de las %02d:%02d").format(a.hour, a.minute) }
        )
    }
    }
}

// ====================================================================== Editor

@Composable
private fun AlarmEditor(
    initial: Alarm,
    library: LibraryState,
    groups: List<String>,
    onCancel: () -> Unit,
    onSave: (Alarm) -> Unit,
    onDelete: (Alarm) -> Unit,
    onTest: (Alarm) -> Unit
) {
    val context = LocalContext.current
    var a by remember(initial.id) { mutableStateOf(initial) }
    var showTime by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    var newGroup by remember { mutableStateOf<String?>(null) }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        // Barra superior: volver · título · eliminar
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Icon(Ico.ArrowBack, contentDescription = tr("Volver sin guardar"), tint = Color.White) }
            Text(
                if (initial.id == 0) tr("Nueva alarma") else tr("Editar alarma"),
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f)
            )
            if (initial.id != 0) {
                IconButton(onClick = { onDelete(a) }) { Icon(Ico.Delete, contentDescription = tr("Eliminar alarma"), tint = Color(0xFFE35A5A)) }
            }
        }

        // Hora (las cifras cambian con animación)
        AnimatedContent(
            targetState = "%02d:%02d".format(a.hour, a.minute),
            transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn(tween(220))) togetherWith (slideOutVertically { -it / 2 } + fadeOut(tween(150)))
            },
            label = "alarmTime",
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = tr("Cambiar la hora")) { showTime = true }
                .padding(horizontal = 4.dp)
        ) { time -> Text(time, color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold) }
        Text(tr("Toca la hora para cambiarla"), color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))

        // Días
        SectionTitle(tr("Repetir"))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            WEEK.forEach { (day, letter, name) ->
                val on = day in a.days
                val bg by animateColorAsState(if (on) SpotifyGreen else Color.White.copy(alpha = 0.1f), tween(200), label = "day")
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(bg)
                        .semantics { role = Role.Checkbox; selected = on; contentDescription = name }
                        .clickable { a = a.copy(days = if (on) a.days - day else a.days + day, dateMs = 0L) },
                    contentAlignment = Alignment.Center
                ) { Text(letter, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            }
        }
        val weekdays = setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY)
        val weekend = setOf(Calendar.SATURDAY, Calendar.SUNDAY)
        ChipRow {
            Chip(
                if (a.dateMs > 0 && a.days.isEmpty()) java.text.SimpleDateFormat("EEE d MMM", com.example.mussicbrave.Lang.locale).format(java.util.Date(a.dateMs)) else tr("Elegir fecha"),
                a.dateMs > 0 && a.days.isEmpty()
            ) { showDate = true }
            Chip(tr("Una vez"), a.days.isEmpty() && a.dateMs == 0L) { a = a.copy(days = emptySet(), dateMs = 0L) }
            Chip(tr("Entre semana"), a.days == weekdays) { a = a.copy(days = weekdays, dateMs = 0L) }
            Chip(tr("Fin de semana"), a.days == weekend) { a = a.copy(days = weekend, dateMs = 0L) }
            Chip(tr("Todos los días"), a.days.size == 7) { a = a.copy(days = weekdays + weekend, dateMs = 0L) }
        }
        // Como en el Reloj de Samsung: saltar solo la próxima (un festivo) sin desactivarla
        if (initial.id != 0 && a.days.isNotEmpty()) {
            val skipping = a.skipUntil > System.currentTimeMillis()
            val nextAt = MusicAlarm.nextTrigger(a.copy(skipUntil = 0L))
            SwitchRow(
                tr("Saltar la próxima"),
                if (skipping) tr("No sonará la próxima vez; después, como siempre")
                else nextAt?.let { tr("No sonar el ") + java.text.SimpleDateFormat("EEEE d", com.example.mussicbrave.Lang.locale).format(java.util.Date(it)) } ?: "",
                skipping
            ) { on -> a = if (on && nextAt != null) a.copy(skipUntil = nextAt + 60_000L) else a.copy(skipUntil = 0L) }
        }

        // Etiqueta
        SectionTitle(tr("Nombre (opcional)"))
        Box(Modifier.padding(horizontal = 20.dp)) { InlineField(a.label, tr("Ej.: Trabajo, Gimnasio…")) { a = a.copy(label = it.take(30)) } }

        // Grupo
        SectionTitle(tr("Grupo"))
        ChipRow {
            Chip(tr("Sin grupo"), a.group.isBlank() && newGroup == null) { a = a.copy(group = ""); newGroup = null }
            groups.forEach { g -> Chip(g, a.group == g && newGroup == null) { a = a.copy(group = g); newGroup = null } }
            Chip(tr("+ Nuevo grupo"), newGroup != null) { newGroup = "" }
        }
        newGroup?.let { text ->
            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                InlineField(text, tr("Nombre del grupo nuevo")) { newGroup = it.take(24); a = a.copy(group = it.take(24).trim()) }
            }
        }

        // Qué suena
        SectionTitle(tr("Qué suena"))
        val stations = remember { (com.example.mussicbrave.Stations.mine + com.example.mussicbrave.Stations.recent).distinctBy { it.id }.take(6) }
        val radio = a.songs.singleOrNull()?.takeIf { a.kind == "songs" && com.example.mussicbrave.Stations.isOne(it.id) }
        if (a.kind == "songs" && a.songs.isNotEmpty() && stations.none { it.song.id == radio?.id }) {
            SourceRow(a.title, if (radio != null) tr("Radio en directo") else if (a.songs.size == 1) tr("Canción") else songsLabel(a.songs.size), a.songs.map { it.thumbnailUrl }.distinct().take(4), true) {}
        }
        SourceRow(tr("Tus me gusta"), songsLabel(library.liked.size), emptyList(), a.kind == "liked", likedStyle = true) {
            a = a.copy(kind = "liked", title = tr("Tus me gusta"), songs = emptyList())
        }
        library.playlists.forEach { p ->
            SourceRow(p.name, songsLabel(p.songsCount), library.covers[p.id].orEmpty(), a.kind == "playlist" && a.playlistId == p.id) {
                a = a.copy(kind = "playlist", playlistId = p.id, title = p.name, songs = emptyList())
            }
        }
        stations.forEach { s ->
            SourceRow(s.name, tr("Radio en directo"), emptyList(), radio?.id == s.song.id, station = s) { a = a.copy(kind = "songs", title = s.name, songs = listOf(s.song)) }
        }
        if (radio != null) Text(tr("Si ese día la emisora no se oye, suenan tus me gusta."), color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        else SwitchRow(tr("Orden aleatorio"), tr("Cada día empieza con una canción distinta"), a.shuffle) { a = a.copy(shuffle = it) }

        // Posponer y sonido
        SectionTitle(tr("Posponer"))
        NumberOptions(
            subtitle = tr("Cuánto se pospone"),
            options = listOf(5 to "5 min", 10 to "10 min", 15 to "15 min", 20 to "20 min", 30 to "30 min"),
            value = a.snoozeMinutes, unit = "min", range = 1..120, default = MusicAlarm.DEFAULT_SNOOZE_MINUTES
        ) { a = a.copy(snoozeMinutes = it) }
        NumberOptions(
            subtitle = tr("Cuántas veces se puede posponer"),
            options = listOf(0 to tr("Ninguna"), 1 to "1", 3 to "3", 5 to "5", -1 to tr("Sin límite")),
            value = a.maxSnoozes, unit = tr("veces"), range = 1..20, default = MusicAlarm.DEFAULT_MAX_SNOOZES
        ) { a = a.copy(maxSnoozes = it) }

        SectionTitle(tr("Sonido"))
        val inGroup = a.group.isNotBlank()
        if (inGroup) {
            Text(
                tr("Está en el grupo «") + a.group + tr("»: suena con el volumen de alarma del móvil (lo ajustas en el grupo)."),
                color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Box(Modifier.padding(horizontal = 12.dp)) { GroupVolumeRow() }
        } else {
            AlarmVolume(a.volume) { a = a.copy(volume = it) }
        }
        // Escuchar unos segundos de la música elegida al volumen con el que sonará
        val previewSongs = remember(a.kind, a.playlistId, a.songs, library.version) {
            when (a.kind) {
                "playlist" -> library.songsOf(a.playlistId)
                "songs" -> a.songs
                else -> library.liked
            }
        }
        if (radio == null) PreviewButton(previewSongs, if (inGroup) -1 else a.volume)
        NumberOptions(
            subtitle = tr("Subida de volumen (de suave a fuerte)"),
            options = listOf(0 to tr("No"), 15 to "15 s", 30 to "30 s", 40 to "40 s", 60 to "1 min"),
            value = a.rampSeconds, unit = "s", range = 1..300, default = MusicAlarm.DEFAULT_RAMP_SECONDS
        ) { a = a.copy(rampSeconds = it) }
        NumberOptions(
            subtitle = tr("Se apaga sola si no la paras"),
            options = listOf(5 to "5 min", 10 to "10 min", 20 to "20 min", 30 to "30 min", 60 to "1 h"),
            value = a.ringMinutes, unit = "min", range = 1..180, default = MusicAlarm.DEFAULT_RING_MINUTES
        ) { a = a.copy(ringMinutes = it) }
        SwitchRow(tr("Vibrar"), tr("Además de la música"), a.vibrate) { a = a.copy(vibrate = it) }
        TextButton(
            onClick = {
                a = a.copy(
                    snoozeMinutes = MusicAlarm.DEFAULT_SNOOZE_MINUTES, maxSnoozes = MusicAlarm.DEFAULT_MAX_SNOOZES,
                    rampSeconds = MusicAlarm.DEFAULT_RAMP_SECONDS, ringMinutes = MusicAlarm.DEFAULT_RING_MINUTES, vibrate = true,
                    volume = MusicAlarm.DEFAULT_VOLUME
                )
            },
            modifier = Modifier.padding(horizontal = 8.dp)
        ) { Text(tr("Restablecer valores por defecto"), color = SpotifyTextSecondary) }

        // Probar · Guardar
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f)).clickable { onTest(a.copy(enabled = true)) },
                contentAlignment = Alignment.Center
            ) { Text(tr("Probar"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
            Box(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(50))
                    .background(SpotifyGreen).clickable { onSave(a.copy(enabled = true)) },
                contentAlignment = Alignment.Center
            ) { Text(tr("Guardar"), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        }
        if (showTime) {
            SpotifyTimePicker(a.hour, a.minute, onDismiss = { showTime = false }) { h, m -> a = a.copy(hour = h, minute = m); showTime = false }
        }
        if (showDate) {
            SpotifyDatePicker(a.dateMs, onDismiss = { showDate = false }) { day -> a = a.copy(days = emptySet(), dateMs = day); showDate = false }
        }
        Text(
            tr("Suena por el volumen de alarma (aunque el móvil esté en silencio). Sin internet suenan tus descargas o el tono del móvil."),
            color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)
        )
    }
}

// ====================================================================== Piezas

/** Elegir qué lista convertir en melodía del Reloj del móvil (y ver las que ya se renuevan solas). */
@Composable
private fun ClockDialog(library: LibraryState, onDismiss: () -> Unit, onPick: (com.example.mussicbrave.playback.NativeAlarmMix.Source) -> Unit) {
    val context = LocalContext.current
    var active by remember { mutableStateOf(com.example.mussicbrave.playback.NativeAlarmMix.sources(context)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("Tu música en el Reloj"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(
                    tr("Se crea una melodía de ~30 min con canciones de la lista. En el Reloj, al elegir el sonido de la alarma, busca «AgommMusic · …». Cada noche con Wi-Fi cambia de canciones."),
                    color = SpotifyTextSecondary, fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                SourceRow(tr("Tus me gusta"), songsLabel(library.liked.size), emptyList(), false, likedStyle = true) {
                    onPick(com.example.mussicbrave.playback.NativeAlarmMix.Source("liked", tr("Tus me gusta")))
                }
                library.playlists.forEach { p ->
                    SourceRow(p.name, songsLabel(p.songsCount), library.covers[p.id].orEmpty(), false) {
                        onPick(com.example.mussicbrave.playback.NativeAlarmMix.Source("playlist:" + p.id, p.name))
                    }
                }
                if (active.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Se renuevan cada día"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    active.forEach { src ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("AgommMusic · " + src.title, color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                com.example.mussicbrave.playback.NativeAlarmMix.forget(context, src.key)
                                active = com.example.mussicbrave.playback.NativeAlarmMix.sources(context)
                            }) { Text(tr("No renovar"), color = Color(0xFFE35A5A)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Cerrar"), color = Color.White) } }
    )
}

/** Barra fina estilo Spotify (verde, con bolita blanca) en vez del deslizador grueso de Material. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpotifySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = androidx.compose.material3.SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = if (enabled) SpotifyGreen else SpotifyTextSecondary,
        inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        disabledThumbColor = SpotifyTextSecondary,
        disabledActiveTrackColor = SpotifyTextSecondary,
        disabledInactiveTrackColor = Color.White.copy(alpha = 0.12f)
    )
    androidx.compose.material3.Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = 0f..100f,
        enabled = enabled,
        colors = colors,
        modifier = modifier,
        thumb = {
            Box(Modifier.size(18.dp).clip(CircleShape).background(if (enabled) Color.White else SpotifyTextSecondary))
        },
        track = { state ->
            androidx.compose.material3.SliderDefaults.Track(
                sliderState = state,
                colors = colors,
                enabled = enabled,
                drawStopIndicator = null,
                thumbTrackGapSize = 0.dp,
                modifier = Modifier.height(5.dp)
            )
        }
    )
}

/** Botón pequeño para oír cómo sonará la alarma (canción de la lista elegida, a su volumen). */
@Composable
private fun PreviewButton(songs: List<com.example.mussicbrave.Song>, volume: Int) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { AlarmPreview.stop(context) } }
    val bg by animateColorAsState(if (playing) SpotifyGreen else Color.White.copy(alpha = 0.1f), tween(200), label = "prevBg")
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = songs.isNotEmpty()) {
                if (playing) { AlarmPreview.stop(context); playing = false }
                else {
                    playing = true
                    AlarmPreview.play(context, songs.random(), volume) { playing = false }
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (playing) Ico.Stop else Ico.PlayArrow,
            contentDescription = null, tint = if (playing) Color.Black else Color.White, modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            when {
                songs.isEmpty() -> tr("Elige una lista con canciones")
                playing -> tr("Sonando… toca para parar")
                else -> tr("Escuchar cómo suena")
            },
            color = if (playing) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp
        )
    }
}

/**
 * Reproductor de prueba: suena por el canal de alarma, al volumen indicado, ~10 s desde el
 * medio de la canción (el estribillo suele estar ahí). Después deja el volumen del móvil como estaba.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private object AlarmPreview {
    private var player: androidx.media3.exoplayer.ExoPlayer? = null
    private var before = -1
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var onEnd: (() -> Unit)? = null

    fun play(context: android.content.Context, song: com.example.mussicbrave.Song, volume: Int, onFinished: () -> Unit) {
        stop(context)
        val app = context.applicationContext
        val am = app.getSystemService(android.media.AudioManager::class.java)
        val stream = android.media.AudioManager.STREAM_ALARM
        if (volume >= 0) {
            before = am.getStreamVolume(stream)
            val max = am.getStreamMaxVolume(stream)
            am.setStreamVolume(stream, (max * volume / 100f).toInt().coerceIn(if (volume == 0) 0 else 1, max), 0)
        }
        onEnd = onFinished
        player = androidx.media3.exoplayer.ExoPlayer.Builder(app)
            .setMediaSourceFactory(
                androidx.media3.exoplayer.source.DefaultMediaSourceFactory(app)
                    .setDataSourceFactory(com.example.mussicbrave.playback.AudioCache.playbackFactory(app))
            )
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_ALARM)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                false
            )
            .build().apply {
                setMediaItem(song.toMediaItem())
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == androidx.media3.common.Player.STATE_READY && currentPosition < 1000 && duration > 60_000) {
                            seekTo(duration / 2) // al estribillo, más o menos
                        }
                    }
                })
                prepare()
                play()
            }
        handler.postDelayed({ stop(app) }, 12_000)
    }

    fun stop(context: android.content.Context) {
        handler.removeCallbacksAndMessages(null)
        player?.let { runCatching { it.stop(); it.release() } }
        player = null
        if (before >= 0) {
            runCatching {
                context.applicationContext.getSystemService(android.media.AudioManager::class.java)
                    .setStreamVolume(android.media.AudioManager.STREAM_ALARM, before, 0)
            }
            before = -1
        }
        onEnd?.invoke()
        onEnd = null
    }
}

/** Reloj circular de Material 3 con los colores de la app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpotifyTimePicker(hour: Int, minute: Int, onDismiss: () -> Unit, onConfirm: (Int, Int) -> Unit) {
    val state = androidx.compose.material3.rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E),
        title = { Text(tr("Hora de la alarma"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            androidx.compose.material3.TimePicker(
                state = state,
                colors = androidx.compose.material3.TimePickerDefaults.colors(
                    clockDialColor = Color(0xFF2A2A2A),
                    clockDialSelectedContentColor = Color.Black,
                    clockDialUnselectedContentColor = Color.White,
                    selectorColor = SpotifyGreen,
                    timeSelectorSelectedContainerColor = SpotifyGreen.copy(alpha = 0.25f),
                    timeSelectorUnselectedContainerColor = Color(0xFF2A2A2A),
                    timeSelectorSelectedContentColor = SpotifyGreen,
                    timeSelectorUnselectedContentColor = Color.White,
                    containerColor = Color(0xFF1E1E1E)
                )
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour, state.minute) }) { Text(tr("Aceptar"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar"), color = Color.White) } }
    )
}

/** Calendario de Material 3 (oscuro, en verde) para una alarma de un día concreto. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpotifyDatePicker(currentMs: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    // El DatePicker trabaja en UTC: convertimos ida y vuelta para no saltar un día
    val offset = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())
    val state = androidx.compose.material3.rememberDatePickerState(
        initialSelectedDateMillis = (if (currentMs > 0) currentMs else today) + offset,
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today + offset - 1
        }
    )
    val colors = androidx.compose.material3.DatePickerDefaults.colors(
        containerColor = Color(0xFF1E1E1E),
        titleContentColor = Color.White,
        headlineContentColor = Color.White,
        weekdayContentColor = SpotifyTextSecondary,
        dayContentColor = Color.White,
        disabledDayContentColor = Color.White.copy(alpha = 0.25f),
        selectedDayContainerColor = SpotifyGreen,
        selectedDayContentColor = Color.Black,
        todayContentColor = SpotifyGreen,
        todayDateBorderColor = SpotifyGreen,
        navigationContentColor = Color.White,
        yearContentColor = Color.White,
        selectedYearContainerColor = SpotifyGreen,
        selectedYearContentColor = Color.Black,
        subheadContentColor = SpotifyTextSecondary
    )
    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        colors = colors,
        confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { onConfirm(it - offset) } ?: onDismiss() }) {
                Text(tr("Aceptar"), color = SpotifyGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar"), color = Color.White) } }
    ) {
        androidx.compose.material3.DatePicker(state = state, colors = colors, showModeToggle = false)
    }
}

private val WEEK: List<Triple<Int, String, String>> get() = listOf(
    Triple(Calendar.MONDAY, "L", tr("Lunes")),
    Triple(Calendar.TUESDAY, "M", tr("Martes")),
    Triple(Calendar.WEDNESDAY, "X", tr("Miércoles")),
    Triple(Calendar.THURSDAY, "J", tr("Jueves")),
    Triple(Calendar.FRIDAY, "V", tr("Viernes")),
    Triple(Calendar.SATURDAY, "S", tr("Sábado")),
    Triple(Calendar.SUNDAY, "D", tr("Domingo"))
)

internal fun untilText(ms: Long): String {
    val totalMin = ((ms + 59_999) / 60_000).coerceAtLeast(1)
    val days = totalMin / (24 * 60)
    val hours = (totalMin % (24 * 60)) / 60
    val minutes = totalMin % 60
    return buildList {
        if (days > 0) add("$days d")
        if (hours > 0) add("$hours h")
        if (minutes > 0 && days == 0L) add("$minutes min")
    }.joinToString(" ")
}

/**
 * Volumen de la alarma (como en el Reloj de Samsung): al soltar el deslizador suena un pitido a
 * ese nivel para que lo oigas. Opción de dejar el volumen de alarma que tenga el móvil.
 */
@Composable
private fun AlarmVolume(volume: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    val usePhone = volume < 0
    var level by remember(volume) { mutableStateOf(if (volume < 0) MusicAlarm.DEFAULT_OWN_VOLUME.toFloat() else volume.toFloat()) }
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (level < 1f) Ico.VolumeOff else Ico.VolumeUp,
            contentDescription = null, tint = if (usePhone) SpotifyTextSecondary else Color.White
        )
        Spacer(Modifier.width(8.dp))
        SpotifySlider(
            value = level,
            onValueChange = { level = it },
            onValueChangeFinished = {
                onChange(level.toInt())
                previewAlarmVolume(context, level.toInt())
            },
            enabled = !usePhone,
            modifier = Modifier.weight(1f).semantics { contentDescription = tr("Volumen de la alarma") }
        )
        Spacer(Modifier.width(8.dp))
        Text(if (usePhone) tr("Móvil") else level.toInt().toString() + " %", color = Color.White, fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.widthIn(min = 52.dp))
    }
    SwitchRow(tr("Usar el volumen de alarma del móvil"), tr("El que tengas puesto en los ajustes de sonido"), usePhone) { on ->
        onChange(if (on) -1 else level.toInt())
    }
}

/** Pitido corto al volumen elegido (y se deja el volumen del móvil como estaba). */
private fun previewAlarmVolume(context: android.content.Context, percent: Int) {
    runCatching {
        val am = context.getSystemService(android.media.AudioManager::class.java)
        val stream = android.media.AudioManager.STREAM_ALARM
        val before = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream)
        am.setStreamVolume(stream, (max * percent / 100f).toInt().coerceIn(if (percent == 0) 0 else 1, max), 0)
        val tone = android.media.ToneGenerator(stream, 100)
        tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 450)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            tone.release()
            runCatching { am.setStreamVolume(stream, before, 0) }
        }, 600)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp))
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    com.example.mussicbrave.ui.components.SpotifyChip(text, selected, onClick)
}

/** Opciones rápidas + "Otro" para escribir el número que quieras. */
@Composable
private fun NumberOptions(
    subtitle: String,
    options: List<Pair<Int, String>>,
    value: Int,
    unit: String,
    range: IntRange,
    default: Int,
    onChange: (Int) -> Unit
) {
    val isPreset = options.any { it.first == value }
    var custom by remember { mutableStateOf(!isPreset) }
    var text by remember { mutableStateOf(if (!isPreset) value.toString() else "") }
    Text(
        subtitle + if (value == default) tr(" · por defecto") else "",
        color = SpotifyTextSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp)
    )
    ChipRow {
        options.forEach { (v, label) -> Chip(label, !custom && value == v) { custom = false; onChange(v) } }
        Chip(if (custom && text.isNotBlank()) "$text $unit" else tr("Otro…"), custom) { custom = true }
    }
    if (custom) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.widthIn(max = 120.dp)) {
                InlineField(text, tr("Número"), numeric = true) { t ->
                    text = t.filter(Char::isDigit).take(3)
                    text.toIntOrNull()?.let { onChange(it.coerceIn(range)) }
                }
            }
            Spacer(Modifier.width(8.dp))
            Text("$unit (de ${range.first} a ${range.last})", color = SpotifyTextSecondary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun InlineField(value: String, hint: String, numeric: Boolean = false, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
        cursorBrush = SolidColor(SpotifyGreen),
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                if (value.isEmpty()) Text(hint, color = SpotifyTextSecondary, fontSize = 16.sp)
                inner()
            }
        }
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = SpotifyTextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = SpotifyGreen))
    }
}

/** Avisos de permisos (si el móvil los tiene desactivados, la alarma podría no saltar). */
@Composable
private fun PermissionWarnings() {
    val context = LocalContext.current
    val nm = context.getSystemService(NotificationManager::class.java)
    if (!MusicAlarm.canScheduleExact(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PermissionRow(tr("Permite las alarmas exactas para que suenen a su hora")) {
            context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)))
        }
    }
    if (Build.VERSION.SDK_INT >= 34 && nm?.canUseFullScreenIntent() == false) {
        PermissionRow(tr("Permite mostrar la alarma a pantalla completa")) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + context.packageName)))
        }
    }
    // Samsung y otros "duermen" las apps para ahorrar batería: la alarma podría no sonar
    val pm = context.getSystemService(android.os.PowerManager::class.java)
    if (pm?.isIgnoringBatteryOptimizations(context.packageName) == false) {
        PermissionRow(tr("Quita el ahorro de batería a AgommMusic para que las alarmas suenen siempre")) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName)))
            }.onFailure { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }
    if (nm?.areNotificationsEnabled() == false) {
        PermissionRow(tr("Activa las notificaciones de AgommMusic para ver la alarma")) {
            // Antes de Android 8 no hay página de avisos de cada app: la ficha de la app, que lleva a ellos
            context.startActivity(
                if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
            )
        }
    }
}

@Composable
private fun PermissionRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF3A2A10)).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ico.Warning, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(tr("Permitir"), color = Color(0xFFFFB74D), fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun SourceRow(
    title: String,
    subtitle: String,
    covers: List<String>,
    selected: Boolean,
    likedStyle: Boolean = false,
    station: com.example.mussicbrave.Station? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().semantics { this.selected = selected; role = Role.RadioButton }
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            station != null -> com.example.mussicbrave.ui.components.StationLogo(station.icon, Modifier.size(48.dp), RoundedCornerShape(8.dp))
            likedStyle -> Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(4.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF450AF5), Color(0xFFC4EFD9)))),
                contentAlignment = Alignment.Center
            ) { Icon(Ico.Favorite, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp)) }
            covers.isEmpty() -> Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) { Icon(Ico.MusicNote, contentDescription = null, tint = SpotifyTextSecondary) }
            else -> MosaicCover(covers, Modifier.size(48.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (selected) SpotifyGreen else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = SpotifyTextSecondary, fontSize = 12.sp)
        }
        if (selected) Icon(Ico.CheckCircle, contentDescription = tr("Elegida"), tint = SpotifyGreen, modifier = Modifier.size(24.dp))
    }
}
