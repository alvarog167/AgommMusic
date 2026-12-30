package com.agomm.music.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.agomm.music.*

/** Los apartados de Ajustes, en el orden del menú de la izquierda. */
enum class SettingsPage(val title: String, val icon: ImageVector) {
    ACCOUNT(es("Cuenta y móvil"), Ico.AccountCircle),
    LOOK(es("Apariencia"), Ico.Palette),
    SOUND(es("Reproducción y sonido"), Ico.GraphicEq),
    VOICE(es("Asistente"), Ico.Mic),
    STORAGE(es("Descargas y espacio"), Ico.Download),
    IMPORT(es("Trae tu música"), Ico.LibraryAdd),
    WINDOWS("Windows", Ico.Computer),
    LIBRARY(es("Biblioteca"), Ico.LibraryMusic),
    ABOUT(es("Acerca de"), Ico.Policy),
    /** Solo en el PC del autor. */
    DEVICES(es("Dispositivos"), Ico.Insights)
}

@Composable
fun SettingsScreen() {
    // Vuelve a mirar si están los archivos del administrador (para enseñar el panel de dispositivos)
    LaunchedEffect(Unit) { Stats.refresh() }
    val page = Nav.settingsPage
    val find = Nav.settingsFind
    DisposableEffect(Unit) { onDispose { Nav.settingsFind = "" } }
    val pages = SettingsPage.entries.filter { (it != SettingsPage.DEVICES || Stats.available) && (it != SettingsPage.VOICE || Assistant.available) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
      // Con la ventana pequeña, el menú se queda en los iconos
      val narrow = maxWidth < 760.dp
      Row(Modifier.fillMaxSize().padding(top = 28.dp)) {
        Column(Modifier.width(if (narrow) 72.dp else 262.dp).padding(start = if (narrow) 14.dp else 20.dp, end = if (narrow) 14.dp else 12.dp)) {
            if (narrow) Spacer(Modifier.height(52.dp))
            else Text(tr("Ajustes"), color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, bottom = 18.dp))
            if (!narrow) SettingsFinder(find) { Nav.settingsFind = it }
            pages.forEach { p ->
                HoverRow(Modifier.fillMaxWidth().padding(vertical = 1.dp), selected = p == page && find.isBlank(), onClick = { Nav.settingsFind = ""; Nav.settingsPage = p }) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(p.icon, tr(p.title), tint = if (p == page) Green else TextSub, modifier = Modifier.size(20.dp))
                        if (!narrow) Spacer(Modifier.width(14.dp))
                        if (!narrow) Text(tr(p.title), color = if (p == page) TextMain else TextSub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (!narrow && p == SettingsPage.ABOUT && Updater.ready != null) Box(Modifier.size(8.dp).clip(CircleShape).background(Green))
                    }
                }
            }
        }
        key(page, find.isBlank()) {
            val scroll = rememberScrollState()
            WithScrollbar(scroll, Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().smoothVerticalScroll(scroll).padding(start = 16.dp, end = 28.dp, bottom = 32.dp)) {
                    Column(Modifier.widthIn(max = 760.dp)) {
                        Text(if (find.isBlank()) tr(page.title) else tr("Resultados"), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp, bottom = 19.dp))
                        if (find.isBlank()) Page(page) else FoundSettings(find) { pages.forEach { if (it != SettingsPage.DEVICES) Page(it) } }
                    }
                }
            }
        }
      }
    }
    LicensesDialog()
}

// ---------------------------------------------------------------------- Apartados

@Composable
private fun Page(page: SettingsPage) = when (page) {
    SettingsPage.ACCOUNT -> AccountSettings()
    SettingsPage.LOOK -> LookSettings()
    SettingsPage.SOUND -> SoundSettings()
    SettingsPage.VOICE -> VoiceSettings()
    SettingsPage.STORAGE -> StorageSettings()
    SettingsPage.IMPORT -> ImportSettings()
    SettingsPage.WINDOWS -> WindowsSettings()
    SettingsPage.LIBRARY -> LibrarySettings()
    SettingsPage.ABOUT -> AboutSettings()
    SettingsPage.DEVICES -> StatsCard()
}

@Composable
private fun AccountSettings() {
    if (Account.available && LocalFind.current == null) AccountCard()
    SettingsLabel(tr("Tu móvil"))
    SettingsCard {
        SettingRow(Ico.PhoneAndroid, tr("Móvil"), if (LinkServer.isLinked) tr("Vinculado con ") + LinkServer.deviceName else tr("Sin vincular")) {
            SmallButton(if (LinkServer.isLinked) tr("Ver") else tr("Vincular"), filled = !LinkServer.isLinked) { Nav.go(Screen.Link) }
        }
    }
}

@Composable
private fun LookSettings() = SettingsCard {
    SettingRow(Ico.Palette, tr("Color de la app"), tr("Botones, barras y detalles")) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Accent.options.forEach { (name, c) ->
                val ring by animateFloatAsState(if (Accent.name == name) 1f else 0f, tween(200))
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = ring)).pointerHoverIcon(PointerIcon.Hand).clickable { Accent.choose(name) }.semantics { contentDescription = tr(name); selected = Accent.name == name }.padding(3.dp)) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                        if (Accent.name == name) Icon(Ico.Check, tr(name), tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    RowLine()
    SettingRow(
        Ico.Image, tr("Portada en movimiento"),
        when (Settings.coverMode) {
            CoverMode.CANVAS -> tr("El vídeo oficial del disco o, si no tiene, el dibujo de la portada animado")
            CoverMode.ANIMATION -> tr("Se anima siempre el dibujo de la portada, sin descargar vídeos")
            CoverMode.OFF -> tr("La portada se queda quieta")
        }
    ) { Choice(listOf("Canvas", tr("Animación"), tr("Desactivada")), Settings.coverMode.ordinal, small = true) { Settings.changeCoverMode(CoverMode.entries[it]) } }
    RowLine()
    var rows by remember { mutableStateOf(false) }; val out = com.agomm.music.HomeRows.run { count(desktop) }
    SettingRow(Ico.Home, tr("Qué sale en Inicio"), if (out == 0) tr("Quita las filas que no uses") else if (out == 1) tr("1 fila quitada") else tr("{0} filas quitadas", out)) { SmallButton(tr("Elegir")) { rows = true } }
    if (rows) HomeRowsDialog { rows = false }
    RowLine()
    SettingRow(Ico.Translate, tr("Idioma de la app"), tr("En automático, el de Windows")) {
        val langs = listOf("", "es", "en")
        Choice(listOf(tr("Automático"), "Español", "English"), langs.indexOf(Lang.chosen).coerceAtLeast(0), small = true) { Lang.choose(langs[it]) }
    }
}

@Composable
private fun SoundSettings() {
    SettingsLabel(tr("Sonido"), first = true)
    SettingsCard {
        SettingRow(Ico.HighQuality, tr("Calidad de audio"), if (Settings.quality == 1) tr("Alta · el mejor sonido") else tr("Ahorro · gasta menos datos")) {
            Choice(listOf(tr("Ahorro"), tr("Alta")), Settings.quality.coerceIn(0, 1), small = true) { if (it != Settings.quality) Settings.changeQuality(it) }
        }
        RowLine()
        SettingRow(Ico.Equalizer, tr("Ecualizador"), if (Equalizer.enabled) tr("Activado · ") + Equalizer.preset else tr("Desactivado")) {
            SmallButton(tr("Abrir")) { Nav.showEqualizer = true }
        }
        RowLine()
        SettingSwitch(Ico.VolumeUp, tr("Igualar volumen"), tr("Todas las canciones suenan a un volumen parecido, sin saltos de una a otra"), Settings.normalize) { Settings.changeNormalize(it) }
        RowLine()
        SettingSwitch(Ico.SkipNext, tr("Saltar silencios"), tr("Quita el silencio del principio y del final de las canciones"), Settings.skipSilence) { Settings.changeSkipSilence(it) }
        RowLine()
        SettingRow(Ico.Headphones, tr("Sonido en mono"), tr("Lo mismo por los dos lados, para oír con un solo auricular. Lo pone Windows, y vale para todo el PC")) {
            SmallButton(tr("Abrir")) { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("ms-settings:easeofaccess-audio")) } }
        }
    }
    SettingsLabel(tr("Reproducción"))
    SettingsCard {
        SettingRow(Ico.Tune, tr("Fundido entre canciones"), tr("Mezcla el final de una con el principio de la siguiente")) {
            ThinSlider(Settings.crossfadeSec / 12f, Modifier.width(150.dp),
                onChange = { Settings.changeCrossfade((it * 12).toInt()) }, onCommit = { Settings.changeCrossfade((it * 12).toInt()) })
            Text(if (Settings.crossfadeSec == 0) tr("No") else "${Settings.crossfadeSec} s", color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(44.dp))
        }
        RowLine()
        SettingSwitch(Ico.Autorenew, tr("Reproducción automática"), tr("Al acabar la cola, sigue con canciones parecidas"), Settings.autoplay) { Settings.changeAutoplay(it) }
        RowLine()
        var hidden by remember { mutableStateOf(false) }
        SettingRow(Ico.Block, tr("No me interesa"), hiddenLabel(Hidden.all.size)) { SmallButton(tr("Ver")) { hidden = true } }
        if (hidden) HiddenDialog { hidden = false }
        RowLine()
        SettingSwitch(Ico.VisibilityOff, tr("Sesión privada"), tr("No se guarda en el historial ni cambia tus recomendaciones"), Settings.privateSession) { Settings.changePrivate(it) }
    }
}

/** Lo que marcaste como «No me interesa», para volver a verlo recomendado si cambias de idea. */
@Composable
internal fun HiddenDialog(onClose: () -> Unit) {
    val all = Hidden.all
    AlertDialog(
        onDismissRequest = onClose, containerColor = MenuColor,
        title = { Text(tr("No me interesa"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(if (all.isEmpty()) tr("En las opciones de una canción puedes pedir que no te la recomendemos más, o a su artista.") else tr("No salen en mixes, radios ni recomendaciones. Si los buscas o los tienes en una playlist, suenan igual."), color = TextSub)
                Column(Modifier.padding(top = 8.dp).heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    all.forEach { e ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (e.isArtist) Ico.Person else Ico.MusicNote, null, tint = TextSub, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.label, color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                e.back()?.let { Text(it, color = TextSub, fontSize = 12.sp) }
                            }
                            HoverIcon(Ico.Close, tr("Quitar {0}", e.label), tint = TextSub, size = 18.dp) { Hidden.show(e) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Cerrar"), color = TextMain) } }
    )
}

@Composable
private fun StorageSettings() {
    var cache by remember { mutableStateOf(Player.cacheBytes()) }
    SettingsLabel(tr("Descargas"), first = true)
    SettingsCard {
        SettingRow(Ico.Download, tr("Canciones descargadas"), tr("Ocupan ") + megas(Downloads.bytes()) + " · " + songsLabel(Downloads.music.size) + (Downloads.songs.size - Downloads.music.size).let { if (it > 0) " · " + episodesLabel(it) else "" }) {
            SmallButton(tr("Ver")) { Nav.go(Screen.Downloads) }
        }
        RowLine()
        SettingRow(Ico.Folder, tr("Carpeta de descargas"), Downloads.dir.absolutePath + (if (Downloads.isDefaultDir) tr(" · carpeta por defecto") else "")) {
            SmallButton(tr("Abrir")) { Downloads.openFolder() }
            SmallButton(tr("Cambiar")) { chooseFolder() }
        }
        RowLine()
        SettingSwitch(Ico.DownloadForOffline, tr("Mixes sin conexión"), tr("Cada día se bajan solos los 5 primeros (unos 500 MB) y se borran los de ayer"), OfflineMixes.enabled) { OfflineMixes.change(it) }
        RowLine()
        SettingSwitch(Ico.Lyrics, tr("Guardar también la letra"), tr("Al descargar una canción se guarda su letra, para verla sin conexión. Ocupa muy poco"), Settings.downloadLyrics) { Settings.changeDownloadLyrics(it) }
        RowLine()
        SettingSwitch(Ico.Mic, tr("Borrar los episodios al terminarlos"), tr("Los descargados, cuando los acabes de oír. Los que ya habías oído se quedan"), com.agomm.music.Podcasts.dropsHeard) { com.agomm.music.Podcasts.dropHeard(it) }
        RowLine()
        CleanDownloadsRow()
    }
    SettingsLabel(tr("Espacio"))
    SettingsCard {
        SettingRow(Ico.Storage, tr("Música guardada en el PC"), tr("Ocupa ") + (cache / (1024 * 1024)) + tr(" MB de 1 GB · lo que más escuchas suena al instante")) {
            SmallButton(tr("Vaciar")) { Player.clearCache(); cache = Player.cacheBytes(); Nav.toast(tr("Caché vaciada")) }
        }
    }
}

/** «Quitar solas las que no escuchas»: cada cuánto y, antes de activarlo, cuántas se irían ya. */
@Composable
private fun CleanDownloadsRow() {
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<Pair<Int, OldDownloads.Found>?>(null) }
    var last by remember { mutableStateOf(Downloads.lastClean()) }
    val months = Settings.cleanMonths
    SettingRow(
        Ico.Schedule, tr("Quitar solas las que no escuchas"),
        (if (months == 0) tr("Se borra el archivo de las que lleven ese tiempo sin sonar") else tr("Se borra el archivo de las que lleven {0} sin sonar", monthsLabel(months))) +
            (last?.let { (n, bytes) -> " · " + tr("la última vez, {0}", foundLabel(n, bytes)) } ?: "")
    ) {
        Choice(OldDownloads.choices.map(::monthsLabel), OldDownloads.choices.indexOf(months).coerceAtLeast(0), small = true) { i ->
            val n = OldDownloads.choices[i]
            if (n == 0) Settings.changeCleanMonths(0) else scope.launch {
                val found = withContext(Dispatchers.IO) { Downloads.old(n) }
                if (found.songs.isEmpty()) Settings.changeCleanMonths(n) else ask = n to found
            }
        }
    }
    ask?.let { (n, found) ->
        AlertDialog(
            onDismissRequest = { ask = null }, containerColor = MenuColor,
            title = { Text(foundLabel(found), color = TextMain, fontWeight = FontWeight.Bold) },
            text = { Text(tr("Sin sonar desde hace más de {0}. Al aceptar se borra el archivo y, desde hoy, pasará solo con todo lo que llegue a ese tiempo. Tus playlists y tus me gusta no se tocan.", monthsLabel(n)), color = TextSub) },
            confirmButton = { TextButton(onClick = { ask = null; Settings.changeCleanMonths(n); Downloads.clean(found); last = Downloads.lastClean() }) { Text(tr("Quitar"), color = DangerColor, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text(tr("Cancelar"), color = TextMain) } }
        )
    }
}

private fun chooseFolder() = javax.swing.SwingUtilities.invokeLater {
    val chooser = javax.swing.JFileChooser(Downloads.dir).apply {
        fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
        dialogTitle = tr("Elige dónde guardar las descargas")
    }
    if (chooser.showDialog(null, tr("Usar esta carpeta")) == javax.swing.JFileChooser.APPROVE_OPTION) {
        val ok = Downloads.changeDir(chooser.selectedFile)
        Nav.toast(if (ok) tr("Las descargas se guardarán en esta carpeta") else tr("No se pudo usar esa carpeta"))
    }
}

@Composable
private fun ImportSettings() = SettingsCard {
    SettingRow(Ico.Link, tr("Con un enlace"), tr("Una playlist o un disco de Spotify, Deezer, Apple Music o YouTube")) { SmallButton(tr("Pegar enlace"), filled = true) { Nav.showImport = true } }
    RowLine()
    var ytLinked by remember(Nav.showYtAccount) { YtMusicAccount.open(YtMusicStore); mutableStateOf(YtMusicAccount.isSignedIn) }
    SettingRow(Ico.QueueMusic, "YouTube Music", if (ytLinked) tr("Cuenta vinculada · importa tus listas y tus Me gusta") else tr("Trae tus playlists y tus Me gusta con tu cuenta de Google")) {
        if (ytLinked) SmallButton(tr("Desvincular")) { YtMusicAccount.forget(); ytLinked = false; Nav.toast(tr("Cuenta de YouTube Music desvinculada")) }
        SmallButton(tr("Importar"), filled = true) { Nav.showYtAccount = true }
    }
    RowLine()
    var linked by remember(Nav.showSpotifyAccount) { mutableStateOf(SpotifyAccount.isSignedIn()) }
    SettingRow(Ico.MusicNote, "Spotify", if (linked) tr("Cuenta vinculada · importa tus listas y tus Me gusta") else tr("Vincula tu cuenta para importar tus listas y tus Me gusta")) {
        if (linked) SmallButton(tr("Desvincular")) { SpotifyAccount.signOut(); linked = false; Nav.toast(tr("Cuenta de Spotify desvinculada")) }
        SmallButton(if (linked) tr("Importar") else tr("Vincular"), filled = true) { Nav.showSpotifyAccount = true }
    }
    RowLine()
    val music = com.agomm.music.LocalMusic.folder
    SettingRow(Ico.FolderOpen, tr("Música de este PC"), music?.path ?: tr("Las canciones que ya tienes en archivos, como los MP3")) {
        if (music != null) SmallButton(tr("Quitar")) { forgetMusic() }
        SmallButton(if (music != null) tr("Cambiar") else tr("Elegir carpeta"), filled = music == null) { chooseMusic() }
    }
    RowLine()
    SettingRow(Ico.History, tr("Tu historial de Spotify"), tr("Lo que has escuchado allí cuenta en tu resumen y en lo que te recomendamos")) { SmallButton(tr("Traer"), filled = true) { Nav.spotifyHistory = true } }
}

@Composable
private fun WindowsSettings() = SettingsCard {
    SettingSwitch(Ico.Computer, tr("Abrir al encender el PC"), tr("AgommMusic se abre sola (minimizada) al iniciar Windows"), Settings.startWithWindows) { Settings.changeStartWithWindows(it) }
    RowLine()
    SettingSwitch(Ico.PlayArrow, tr("Seguir sonando al cerrar"), tr("Al cerrar la ventana se queda en el icono junto al reloj"), Settings.closeToTray) { Settings.changeCloseToTray(it) }
    RowLine()
    SettingSwitch(Ico.DeskLyrics, tr("Letra en el escritorio"), tr("El verso que suena, encima de cualquier programa. Se mueve arrastrándolo. También con Ctrl + D"), DeskLyrics.on) { DeskLyrics.turn(it) }
    RowLine()
    SettingSwitch(Ico.MusicNote, tr("Avisar al cambiar de canción"), tr("Un aviso de Windows con la canción nueva cuando AgommMusic está en segundo plano"), Settings.songNotifications) { Settings.changeSongNotifications(it) }
    RowLine()
    SettingSwitch(Ico.Mic, tr("Avisar de episodios nuevos"), tr("Cuando sale uno de un pódcast que sigues"), Settings.episodeNotifications) { Settings.changeEpisodeNotifications(it) }
    RowLine()
    SettingSwitch(Ico.Album, tr("Avisar de estrenos"), tr("Cuando un artista que sigues saca un disco o un sencillo nuevo"), Settings.discNotifications) { Settings.changeDiscNotifications(it) }
    if (Discord.app.isNotEmpty()) {
        RowLine()
        SettingSwitch(Ico.Group, tr("Mostrar en Discord"), tr("Tus amigos ven en tu perfil lo que escuchas (menos en sesión privada)"), Discord.enabled) { Discord.change(it) }
    }
    RowLine()
    SettingRow(Ico.Keyboard, tr("Atajos de teclado"), tr("Pulsa F1 en cualquier momento para verlos")) { SmallButton(tr("Ver")) { Nav.showShortcuts = true } }
}

@Composable
private fun LibrarySettings() {
    var askHistory by remember { mutableStateOf(false) }
    var askClear by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    if (cleaning) CleanLibraryDialog { cleaning = false }
    SettingsCard {
        SettingRow(Ico.AutoAwesome, tr("Limpiar la biblioteca"), tr("Busca canciones repetidas y las que ya no se pueden escuchar")) {
            SmallButton(tr("Buscar"), filled = true) { cleaning = true }
        }
    }
    BackupSettings()
    SettingsLabel(tr("Borrar"))
    SettingsCard {
        SettingRow(Ico.History, tr("Borrar historial de escucha"), tr("Se usa para «Recientes» y para tus recomendaciones"), danger = true) {
            SmallButton(tr("Borrar"), danger = true) { askHistory = true }
        }
        RowLine()
        SettingRow(Ico.Delete, tr("Borrar toda la biblioteca"), tr("Playlists, me gusta, artistas que sigues y recientes, en todos tus dispositivos"), danger = true) {
            SmallButton(if (busy) tr("Borrando…") else tr("Borrar todo"), danger = true) { if (!busy) askClear = true }
        }
    }
    if (askHistory) AlertDialog(
        onDismissRequest = { askHistory = false }, containerColor = MenuColor,
        title = { Text(tr("¿Borrar el historial?"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = { Text(tr("Se vaciará «Escuchado recientemente». Tus playlists y me gusta no se tocan."), color = TextSub) },
        confirmButton = { TextButton(onClick = { askHistory = false; LibraryStore.clearHistory(); Nav.toast(tr("Historial borrado")) }) { Text(tr("Borrar"), color = DangerColor, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { askHistory = false }) { Text(tr("Cancelar"), color = TextMain) } }
    )
    if (askClear) ClearLibraryDialog({ askClear = false }) {
        askClear = false; busy = true
        AccountSync.clearLibrary { problem -> busy = false; Nav.toast(problem ?: tr("Biblioteca borrada")) }
    }
}

/** Borrarlo todo no tiene vuelta atrás: hay que escribir la palabra. */
@Composable
internal fun ClearLibraryDialog(onClose: () -> Unit, onClear: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val word = tr("BORRAR")
    val ready = typed.trim().equals(word, ignoreCase = true)
    AlertDialog(
        onDismissRequest = onClose, containerColor = MenuColor,
        title = { Text(tr("¿Borrar toda la biblioteca?"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Se borran tus playlists ({0}), tus me gusta ({1}), los artistas que sigues y los recientes, en tu cuenta y en todos tus dispositivos. No se puede deshacer.", LibraryStore.playlists.size, LibraryStore.liked.size), color = TextMain)
                Text(tr("Se quedan las descargas y tus estadísticas. Si alguien colabora en una playlist tuya, se queda con una copia."), color = TextSub, fontSize = 13.sp)
                DisposableEffect(Unit) { Nav.textFocused = true; onDispose { Nav.textFocused = false } }
                OutlinedTextField(
                    typed, { typed = it }, singleLine = true, label = { Text(tr("Escribe {0} para confirmar", word)) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Green, focusedBorderColor = Green, focusedLabelColor = Green, unfocusedLabelColor = TextSub)
                )
            }
        },
        confirmButton = { TextButton(onClick = onClear, enabled = ready) { Text(tr("Borrar todo"), color = if (ready) DangerColor else TextMain.copy(alpha = 0.3f), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancelar"), color = TextMain) } }
    )
}

/** Lo que quiera contar quien prueba una versión antes que los demás. */
@Composable
internal fun TrialDialog(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val ready = text.trim().length >= 3 && !sending
    AlertDialog(
        onDismissRequest = onClose, containerColor = MenuColor,
        title = { Text(tr("¿Qué tal la prueba?"), color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Se manda con tu correo y tu versión ({0}), y nada más.", AppRelease.name), color = TextSub, fontSize = 13.sp)
                DisposableEffect(Unit) { Nav.textFocused = true; onDispose { Nav.textFocused = false } }
                OutlinedTextField(
                    text, { text = it.take(1500) }, minLines = 5, maxLines = 9, modifier = Modifier.width(420.dp),
                    placeholder = { Text(tr("Qué hacías y qué ha pasado"), color = TextSub) },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Green, focusedBorderColor = Green)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                sending = true
                scope.launch {
                    val bad = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Account.sayTrial(text.trim()) }; sending = false
                    Nav.toast(bad ?: tr("Enviado, gracias")); if (bad == null) onClose()
                }
            }) { Text(tr("Enviar"), color = if (ready) Green else TextMain.copy(alpha = 0.3f), fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancelar"), color = TextMain) } }
    )
}

@Composable
private fun AboutSettings() {
    SettingsCard {
        SettingRow(
            Ico.SystemUpdateAlt, tr("Actualizaciones · versión ") + AppRelease.name,
            Updater.ready?.let { tr("La versión {0} está lista", it) } ?: Updater.status.ifBlank { tr("Se descargan solas y se ponen al volver a abrir la app") }
        ) {
            if ((Updater.ready != null || Updater.available != null) && Updater.canInstall) SmallButton(tr("Actualizar"), filled = true) { Updater.dismissed = false; Updater.updateNow() }
            else SmallButton(tr("Buscar")) { Updater.checkNow() }
        }
        if (AppRelease.trial > 0 && Account.email != null) {
            var writing by remember { mutableStateOf(false) }
            RowLine()
            SettingRow(Ico.Edit, tr("¿Qué tal la prueba?"), tr("Cuenta qué falla o qué cambiarías: le llega al autor")) { SmallButton(tr("Escribir")) { writing = true } }
            if (writing) TrialDialog { writing = false }
        }
    }
    SettingsLabel(tr("Legal"))
    SettingsCard {
        SettingRow(Ico.Policy, tr("Privacidad"), tr("Qué datos se guardan y tus derechos")) { SmallButton(tr("Ver")) { Legal.open(Legal.PRIVACY) } }
        RowLine()
        SettingRow(Ico.Gavel, tr("Condiciones de uso y aviso legal"), tr("Las normas de la app")) { SmallButton(tr("Ver")) { Legal.open(Legal.TERMS) } }
        RowLine()
        SettingRow(Ico.Code, tr("Licencias"), tr("Código abierto (GPLv3) y librerías que usa")) { SmallButton(tr("Ver")) { Legal.showLicenses = true } }
    }
    if (LocalFind.current == null) Text(tr("AgommMusic · software libre (GPLv3) · no está afiliada a YouTube, Google ni Spotify"), color = TextSub, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 16.dp))
}

// ---------------------------------------------------------------------- Piezas

internal val DangerColor = Color(0xFFF0706E)

@Composable
internal fun SettingsLabel(title: String, first: Boolean = false) =
    if (LocalFind.current != null) Unit else Text(title, color = TextSub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = if (first) 0.dp else 24.dp, bottom = 8.dp))

@Composable
internal fun SettingsCard(content: @Composable ColumnScope.() -> Unit) =
    if (LocalFind.current != null) Column(content = content) // buscando, van todas juntas en una sola
    else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f)), content = content)

@Composable
internal fun RowLine() = if (LocalFind.current != null) Unit else HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 1.dp, color = Color.White.copy(alpha = 0.06f))

/** Lo común a todas las filas: icono, título y explicación, con lo que toque a la derecha. */
@Composable
internal fun SettingRow(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, danger: Boolean = false, end: @Composable RowScope.() -> Unit = {}) =
    if (!wanted(title, subtitle)) Unit else Row(modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) DangerColor else TextMain.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) DangerColor else TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) Text(subtitle, color = TextSub, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = end)
    }

@Composable
internal fun SettingSwitch(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(icon, title, subtitle, Modifier.pointerHoverIcon(PointerIcon.Hand).clickable { onChange(!checked) }) {
        Switch(checked, onChange, colors = SwitchDefaults.colors(
            checkedTrackColor = Green, checkedThumbColor = Color.White, uncheckedTrackColor = Color(0xFF565656), uncheckedThumbColor = Color(0xFFDADADA), uncheckedBorderColor = Color.Transparent))
    }

@Composable
internal fun SmallButton(text: String, filled: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bg by animateColorAsState(
        when {
            filled -> if (hovered) GreenHover else Green
            danger -> DangerColor.copy(alpha = if (hovered) 0.28f else 0.16f)
            else -> Color.White.copy(alpha = if (hovered) 0.18f else 0.10f)
        }, tween(120)
    )
    Box(
        Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(bg).hoverable(source).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (filled) Color.Black else if (danger) DangerColor else TextMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
}
