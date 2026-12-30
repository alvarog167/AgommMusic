package com.example.mussicbrave.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.mussicbrave.OldDownloads
import com.example.mussicbrave.es
import com.example.mussicbrave.foundLabel
import com.example.mussicbrave.hiddenLabel
import com.example.mussicbrave.back
import com.example.mussicbrave.monthsLabel
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.player.CoverMode
import com.example.mussicbrave.ui.player.movementAllowed
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifySheet
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ajustes: una portada con los apartados y cómo está cada uno, y dentro lo suyo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    controller: PlayerController,
    cacheBytes: Long,
    downloadBytes: Long,
    onClearCache: () -> Unit,
    onClearDownloads: () -> Unit,
    onClearHistory: () -> Unit,
    /** Cuántas playlists y cuántos me gusta hay. */
    librarySize: Pair<Int, Int>,
    onClearLibrary: () -> Unit,
    onCleanLibrary: () -> Unit,
    onDismiss: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenAlarm: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onRestoreBackup: () -> Unit = {},
    onLinkPc: () -> Unit = {},
    onSyncPc: () -> Unit = {},
    onPcRemote: () -> Unit = {},
    onSpotifyAccount: () -> Unit = {},
    onYtAccount: () -> Unit = {},
    onSpotifyHistory: () -> Unit = {},
    onLocal: () -> Unit = {},
    onImportLink: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Confirmación antes de borrar (título, explicación, acción)
    var confirm by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    var showLicenses by remember { mutableStateOf(false) }
    var showWidgets by remember { mutableStateOf(false) }
    var askClear by remember { mutableStateOf(false) }
    var find by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    SpotifySheet(onDismiss) { dismiss ->
      androidx.activity.compose.BackHandler(page != null || find.isNotEmpty()) { if (page != null) page = null else find = "" }
      confirm?.let { (title, text, action) ->
          androidx.compose.material3.AlertDialog(
              onDismissRequest = { confirm = null },
              containerColor = com.example.mussicbrave.ui.theme.DialogColor,
              title = { Text(title, color = Color.White, fontWeight = FontWeight.Bold) },
              text = { Text(text, color = SpotifyTextSecondary) },
              confirmButton = {
                  androidx.compose.material3.TextButton(onClick = { confirm = null; dismiss(action) }) {
                      Text(if (title.startsWith(tr("¿Desvincular"))) tr("Desvincular") else tr("Borrar"), color = Color(0xFFE35A5A), fontWeight = FontWeight.Bold)
                  }
              },
              dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = null }) { Text(tr("Cancelar"), color = Color.White) } }
          )
      }
      if (askClear) ClearLibraryDialog(librarySize, onBackup = { onExportBackup() }, onClose = { askClear = false }) { askClear = false; dismiss(onClearLibrary) }
      if (showLicenses) LicensesDialog { showLicenses = false }
      if (showWidgets) {
          val pin: (Class<*>) -> Unit = { cls ->
              showWidgets = false
              val manager = android.appwidget.AppWidgetManager.getInstance(context)
              val provider = android.content.ComponentName(context, cls)
              if (android.os.Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported) {
                  manager.requestPinAppWidget(provider, null, null)
              } else {
                  android.widget.Toast.makeText(context, tr("Mantén pulsada la pantalla de inicio → Widgets → AgommMusic"), android.widget.Toast.LENGTH_LONG).show()
              }
          }
          androidx.compose.material3.AlertDialog(
              onDismissRequest = { showWidgets = false },
              containerColor = com.example.mussicbrave.ui.theme.DialogColor,
              title = { Text(tr("Añadir widget"), color = Color.White, fontWeight = FontWeight.Bold) },
              text = {
                  Column {
                      SettingAction(Ico.MusicNote, tr("Reproductor"), tr("Lo que suena, con portada y controles")) {
                          pin(com.example.mussicbrave.playback.PlayerWidget::class.java)
                      }
                      SettingAction(Ico.Alarm, tr("Próxima alarma"), tr("La hora y qué sonará")) {
                          pin(com.example.mussicbrave.playback.AlarmWidget::class.java)
                      }
                      SettingAction(Ico.Favorite, tr("Accesos rápidos"), tr("Me gusta, Descargas y Recientes a un toque")) {
                          pin(com.example.mussicbrave.playback.QuickPlayWidget::class.java)
                      }
                      SettingAction(Ico.PlayArrow, tr("Botón en los ajustes rápidos"), tr("Reproduce o pausa deslizando desde arriba")) {
                          showWidgets = false
                          if (!com.example.mussicbrave.playback.PlayTile.offer(context)) {
                              android.widget.Toast.makeText(context, tr("Desliza desde arriba, pulsa el lápiz y arrastra el botón de AgommMusic"), android.widget.Toast.LENGTH_LONG).show()
                          }
                      }
                  }
              },
              confirmButton = { androidx.compose.material3.TextButton(onClick = { showWidgets = false }) { Text(tr("Cerrar"), color = Color.White) } }
          )
      }
      val show: @Composable (SettingsPage) -> Unit = { p ->
          when (p) {
              SettingsPage.LOOK -> LookSettings(controller)
              SettingsPage.SOUND -> SoundSettings(controller) { dismiss(onOpenEqualizer) }
              SettingsPage.VOICE -> VoiceSettings(controller)
              SettingsPage.STORAGE -> StorageSettings(cacheBytes, downloadBytes,
                  onClearCache = { dismiss(onClearCache) },
                  onClearDownloads = { confirm = Triple(tr("¿Borrar todas las descargas?"), tr("Las canciones descargadas dejarán de estar disponibles sin conexión. Tus playlists no se tocan."), onClearDownloads) })
              SettingsPage.IMPORT -> SettingsCard {
                  SettingAction(Ico.FolderOpen, tr("Música de este móvil"), tr("Las canciones que ya tienes en archivos, como los MP3")) { dismiss(onLocal) }
                  RowLine()
                  SettingAction(Ico.Link, tr("Importar con un enlace"), tr("Una playlist o un disco de Spotify, Deezer, Apple Music o YouTube")) { dismiss(onImportLink) }
                  RowLine()
                  SettingAction(Ico.LibraryMusic, tr("Importar desde YouTube Music"), tr("Tus playlists y tus Me gusta, con tu cuenta de Google")) { dismiss(onYtAccount) }
                  RowLine()
                  val ytLinked = remember { com.example.mussicbrave.YtMusicAccount.run { open(com.example.mussicbrave.YtMusicStore(context)); isSignedIn } }
                  if (ytLinked) {
                      SettingAction(Ico.LinkOff, tr("Desvincular YouTube Music"), tr("AgommMusic olvida tu cuenta de Google; lo ya importado se queda"), danger = true) {
                          confirm = Triple(tr("¿Desvincular YouTube Music?"), tr("Lo que ya has importado se queda en tu biblioteca."), { com.example.mussicbrave.YtMusicAccount.forget() })
                      }
                      RowLine()
                  }
                  val spotifyLinked = remember { com.example.mussicbrave.SpotifyAccount.isSignedIn(context) }
                  SettingAction(
                      Ico.MusicNote,
                      if (spotifyLinked) tr("Importar desde Spotify") else tr("Vincular tu cuenta de Spotify"),
                      if (spotifyLinked) tr("Elige qué listas y Me gusta traer de tu cuenta") else tr("Entra con tu cuenta e importa tus listas y tus Me gusta")
                  ) { dismiss(onSpotifyAccount) }
                  RowLine()
                  SettingAction(Ico.History, tr("Tu historial de Spotify"), tr("Lo que has escuchado allí cuenta en tu resumen y en lo que te recomendamos")) { dismiss(onSpotifyHistory) }
                  if (spotifyLinked) RowLine()
                  if (spotifyLinked) SettingAction(Ico.LinkOff, tr("Desvincular Spotify"), tr("AgommMusic olvida tu cuenta de Spotify; lo ya importado se queda"), danger = true) {
                      confirm = Triple(tr("¿Desvincular Spotify?"), tr("Lo que ya has importado se queda en tu biblioteca."), {
                          com.example.mussicbrave.SpotifyAccount.signOut(context)
                      })
                  }
              }
              SettingsPage.PC -> SettingsCard {
                  val pcName = com.example.mussicbrave.PcLink.linkedName
                  val linkScope = rememberCoroutineScope()
                  var searching by remember { mutableStateOf(false) }
                  var notFound by remember { mutableStateOf(false) }
                  if (pcName == null) {
                      if (com.example.mussicbrave.CloudAccount.email != null) {
                          SettingAction(
                              Ico.Computer, tr("Vincular con el PC"),
                              if (searching) tr("Buscando tu PC…") else if (notFound) tr("No encuentro tu PC: ábrelo con la misma cuenta y vuelve a tocar aquí") else tr("Se vincula solo: abre AgommMusic en el PC con tu misma cuenta · toca para buscarlo ya")
                          ) {
                              if (!searching) linkScope.launch {
                                  searching = true
                                  com.example.mussicbrave.PcLink.linkWithAccount(context, force = true)
                                  notFound = com.example.mussicbrave.PcLink.linkedName == null
                                  searching = false
                              }
                          }
                      } else SettingAction(
                          Ico.Computer, tr("Vincular con el PC"),
                          tr("Entra con tu cuenta y se vincula solo con tu PC")
                      ) { }
                  } else {
                      val last = com.example.mussicbrave.PcLink.lastSync
                      SettingAction(
                          Ico.Computer, tr("Vinculado con ") + pcName,
                          (if (com.example.mussicbrave.PcLink.online) (when {
                              com.example.mussicbrave.PcLink.viaRelay -> tr("Conectado por internet (buzón cifrado) · ")
                              else -> tr("Conectado en casa · ")
                          }) else "") +
                          (if (last == 0L) tr("Aún sin sincronizar") else tr("Última vez: ") + java.text.SimpleDateFormat("d MMM HH:mm", com.example.mussicbrave.Lang.locale).format(java.util.Date(last))) +
                              tr(" · toca para sincronizar ya")
                      ) { onSyncPc() }
                      RowLine()
                      SettingAction(Ico.SettingsRemote, tr("Mando del PC"), tr("Mira qué suena en el PC y contrólalo desde aquí")) { dismiss(onPcRemote) }
                      RowLine()
                      SettingAction(Ico.LinkOff, tr("Desvincular el PC"), tr("El PC deja de recibir tus cambios"), danger = true) {
                          confirm = Triple(tr("¿Desvincular ") + pcName + "?", tr("Tu biblioteca no se toca. No se volverá a vincular solo hasta que pulses «Vincular con el PC»."), {
                              com.example.mussicbrave.PcLink.unlink(context, manual = true)
                          })
                      }
                  }
              }
              SettingsPage.LIBRARY -> LibrarySettings(
                  onExportBackup = { dismiss(onExportBackup) }, onRestoreBackup = { dismiss(onRestoreBackup) },
                  onClearHistory = { confirm = Triple(tr("¿Borrar el historial?"), tr("Se vaciará «Escuchado recientemente». Tus playlists y me gusta no se tocan."), onClearHistory) },
                  onClearLibrary = { askClear = true }, onCleanLibrary = { dismiss(onCleanLibrary) })
              SettingsPage.ABOUT -> AboutSettings(onDismiss) { showLicenses = true }
          }
      }
      AnimatedContent(page, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) }, label = "ajustes") { p ->
        Column(Modifier.fillMaxSize().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 24.dp)) {
            if (p == null) {
                Text(tr("Ajustes"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 26.sp, modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 16.dp))
                if (com.example.mussicbrave.CloudAccount.available) AccountRow { dismiss { com.example.mussicbrave.CloudAccount.showSheet = true } }
                SettingsFinder(find) { find = it }
                if (find.isNotBlank()) {
                    FoundSettings(find, show)
                    return@Column
                }
                UpdateBanner()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile(Ico.Insights, tr("Tu resumen"), Modifier.weight(1f)) { dismiss(onOpenStats) }
                    QuickTile(Ico.Alarm, tr("Alarmas"), Modifier.weight(1f)) { dismiss(onOpenAlarm) }
                    QuickTile(Ico.Widgets, "Widgets", Modifier.weight(1f)) { showWidgets = true }
                }
                SettingsCard {
                    SettingsPage.entries.forEachIndexed { i, it ->
                        if (i > 0) RowLine()
                        SettingAction(it.icon, tr(it.title), it.now(context, controller, cacheBytes + downloadBytes)) { page = it }
                    }
                }
                Text(
                    tr("AgommMusic · software libre (GPLv3) · no está afiliada a YouTube, Google ni Spotify"),
                    color = SpotifyTextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp)
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { page = null }) { Icon(Ico.ArrowBack, tr("Atrás"), tint = Color.White) }
                    Spacer(Modifier.width(4.dp))
                    Text(tr(p.title), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                }
                show(p)
            }
        }
      }
    }
}

/** Los apartados de Ajustes, en el orden en que salen. */
private enum class SettingsPage(val title: String, val icon: ImageVector) {
    LOOK(es("Apariencia"), Ico.Palette),
    SOUND(es("Reproducción y sonido"), Ico.GraphicEq),
    VOICE(es("Asistente por voz"), Ico.Mic),
    STORAGE(es("Descargas y espacio"), Ico.Download),
    IMPORT(es("Trae tu música"), Ico.LibraryAdd),
    PC(es("Ordenador"), Ico.Computer),
    LIBRARY(es("Biblioteca y copia"), Ico.LibraryMusic),
    ABOUT(es("Acerca de"), Ico.Policy);

    /** Cómo está ahora, para no tener que entrar a mirarlo. */
    fun now(c: android.content.Context, p: PlayerController, bytes: Long): String = when (this) {
        LOOK -> tr(com.example.mussicbrave.ui.theme.Accent.name) + " · " + coverModeName(p.coverMode) + " · " + when (com.example.mussicbrave.Lang.chosen) { "es" -> "Español"; "en" -> "English"; else -> tr("Idioma automático") }
        SOUND -> tr("Calidad {0}", tr(listOf(es("baja"), es("normal"), es("alta"))[p.audioQuality.coerceIn(0, 2)])) + " · " + if (p.crossfadeSeconds == 0) tr("sin fundido") else tr("fundido de {0} s", p.crossfadeSeconds)
        VOICE -> if (Assistant.on && Assistant.carOnly) tr("Activado · solo con Android Auto") else if (Assistant.on) tr("Activado · di «{0}»", Assistant.name) else tr("Desactivado")
        STORAGE -> tr("{0} ocupados", formatBytes(bytes)) + if (com.example.mussicbrave.playback.OfflineDownloads.wifiOnly) tr(" · solo con Wi-Fi") else ""
        IMPORT -> tr("YouTube, Spotify, Deezer y Apple Music")
        PC -> com.example.mussicbrave.PcLink.linkedName?.let { tr("Vinculado con ") + it } ?: tr("Sin vincular")
        LIBRARY -> com.example.mussicbrave.Backup.lastAutoBackup(c).let { if (it == 0L) tr("Aún no hay copia") else tr("Última copia: {0}", day(it)) }
        ABOUT -> tr("Versión ") + com.example.mussicbrave.BuildConfig.VERSION_NAME
    }
}

private fun day(at: Long): String = java.text.SimpleDateFormat("d MMM", com.example.mussicbrave.Lang.locale).format(java.util.Date(at))
private fun coverModeName(m: CoverMode): String = when (m) { CoverMode.CANVAS -> "Canvas"; CoverMode.SCREEN -> tr("Portada a pantalla completa"); CoverMode.ANIMATION -> tr("Animación"); CoverMode.OFF -> tr("Portada quieta") }

// ---------------------------------------------------------------------- Apartados

@Composable
private fun LookSettings(controller: PlayerController) {
    val ctx = LocalContext.current
    SettingsCard {
        SettingBlock(Ico.Palette, tr("Color de la app"), tr(com.example.mussicbrave.ui.theme.Accent.name)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                com.example.mussicbrave.ui.theme.Accent.options.forEach { (n, c) ->
                    val sel = com.example.mussicbrave.ui.theme.Accent.name == n
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(c)
                            .border(if (sel) 3.dp else 0.dp, if (sel) Color.White else Color.Transparent, CircleShape)
                            .clickable { com.example.mussicbrave.ui.theme.Accent.choose(ctx, n) }.colorName(tr(n), sel),
                        contentAlignment = Alignment.Center
                    ) { if (sel) Icon(Ico.Check, tr(n), tint = Color.Black, modifier = Modifier.size(18.dp)) }
                }
            }
        }
        RowLine()
        SettingBlock(
            Ico.Image, tr("Portada en movimiento"),
            if (controller.coverMode != CoverMode.OFF && remember { !movementAllowed(ctx) }) tr("Ahora está quieta: el móvil tiene puesto el ahorro de batería o quitadas las animaciones")
            else when (controller.coverMode) {
                CoverMode.CANVAS -> tr("El vídeo oficial del disco, con Wi-Fi. Si no tiene, se anima el dibujo de la portada")
                CoverMode.SCREEN -> tr("Llena la pantalla del reproductor: el vídeo oficial con Wi-Fi o, si no tiene, el dibujo animado")
                CoverMode.ANIMATION -> tr("Se anima siempre el dibujo de la portada, sin descargar vídeos")
                CoverMode.OFF -> tr("La portada se queda quieta")
            }
        ) { Chips(listOf(CoverMode.CANVAS to "Canvas", CoverMode.SCREEN to tr("Pantalla completa"), CoverMode.ANIMATION to tr("Animación"), CoverMode.OFF to tr("Desactivada")), controller.coverMode) { controller.updateCoverMode(it) } }
        RowLine()
        SettingSwitch(Ico.DeskLyrics, tr("Letra flotante"), tr("El verso que suena, encima de cualquier app. Se mueve arrastrándolo y, al tocarlo, salen sus botones"), FloatLyrics.on && remember(FloatLyrics.on) { AssistantWindow.allowed(ctx) }, floatLyricsSwitch())
        RowLine()
        SettingSwitch(Ico.Lyrics, tr("Letra en la notificación"), tr("El verso que suena, donde pone el artista. También en la pantalla bloqueada, el reloj y los aparatos Bluetooth con pantalla. En Android Auto no sale, para no distraer"), controller.lyricsOutside) { controller.updateLyricsOutside(it) }
        RowLine()
        var rows by remember { mutableStateOf(false) }; val out = com.example.mussicbrave.HomeRows.run { count(phone) }
        SettingAction(Ico.Home, tr("Qué sale en Inicio"), if (out == 0) tr("Quita las filas que no uses") else if (out == 1) tr("1 fila quitada") else tr("{0} filas quitadas", out)) { rows = true }
        if (rows) HomeRowsDialog { rows = false }
        RowLine()
        SettingBlock(Ico.Translate, tr("Idioma de la app"), tr("En automático, el del móvil")) {
            Chips(listOf("" to tr("Automático"), "es" to "Español", "en" to "English"), com.example.mussicbrave.Lang.chosen) { com.example.mussicbrave.Lang.choose(it) }
        }
    }
}

@Composable
private fun SoundSettings(controller: PlayerController, onEqualizer: () -> Unit) {
    SettingsSection(tr("Sonido"))
    SettingsCard {
        SettingBlock(
            Ico.HighQuality, tr("Calidad de audio"),
            when (controller.audioQuality) {
                0 -> tr("Baja · ahorra datos (unos 15 MB por hora)")
                1 -> tr("Normal · unos 60 MB por hora")
                else -> tr("Alta · el mejor sonido (unos 75 MB por hora)")
            }
        ) { Chips(listOf(0 to tr("Baja"), 1 to "Normal", 2 to tr("Alta")), controller.audioQuality) { controller.updateAudioQuality(it) } }
        RowLine()
        SettingBlock(Ico.SignalCellular, tr("Con datos móviles"), if (controller.mobileQuality < 0) tr("La misma calidad que con Wi-Fi") else tr("Cambia sola al salir de casa; lo ya empezado sigue igual")) {
            Chips(listOf(-1 to tr("La misma"), 0 to tr("Baja"), 1 to "Normal", 2 to tr("Alta")), controller.mobileQuality) { controller.updateMobileQuality(it) }
        }
        RowLine()
        SettingAction(Ico.Equalizer, tr("Ecualizador"), tr("Graves, agudos y el sonido a tu gusto"), onClick = onEqualizer)
        RowLine()
        SettingSwitch(Ico.VolumeUp, tr("Igualar volumen"), tr("Todas las canciones suenan a un volumen parecido"), controller.levelVolume) { controller.updateLevelVolume(it) }
        RowLine()
        SettingSwitch(Ico.Headphones, tr("Sonido en mono"), tr("Lo mismo por los dos lados: con un solo auricular no te pierdes nada"), controller.mono) { controller.updateMono(it) }
    }
    SettingsSection(tr("Reproducción"))
    SettingsCard {
        SettingBlock(
            Ico.Tune, tr("Fundido entre canciones"), tr("Mezcla el final de una con el principio de la siguiente"),
            value = if (controller.crossfadeSeconds == 0) tr("No") else "${controller.crossfadeSeconds} s"
        ) { ThinSlider(controller.crossfadeSeconds.toFloat(), { controller.updateCrossfade(Math.round(it)) }, 0f..12f, Modifier.height(24.dp)) }
        RowLine()
        SettingSwitch(Ico.SkipNext, tr("Saltar silencios"), tr("Quita el silencio del principio y del final de las canciones"), controller.skipSilence) { controller.updateSkipSilence(it) }
        RowLine()
        SettingSwitch(Ico.Autorenew, tr("Reproducción automática"), tr("Al acabar la cola, sigue con canciones parecidas"), controller.autoplay) { controller.autoplay = it }
        RowLine()
        SettingSwitch(Ico.Bluetooth, tr("Seguir al volver a conectar"), tr("Si la música se para porque se desconectan los cascos o el coche, sigue sola cuando vuelven en unos minutos"), controller.backOn) { controller.updateBackOn(it) }
        RowLine()
        HiddenRow()
        RowLine()
        SettingSwitch(Ico.VisibilityOff, tr("Sesión privada"), tr("No se guarda en el historial ni cambia tus recomendaciones"), controller.privateSession) { controller.updatePrivateSession(it) }
    }
}

/** Que la burbuja del asistente salga también fuera de la app: el permiso lo da cada uno en los ajustes de Android. */
@Composable
private fun FloatRow() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(AssistantWindow.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { allowed = AssistantWindow.allowed(context) }
    SettingSwitch(
        Ico.PictureInPictureAlt, tr("Encima de otras apps"), if (allowed) tr("Al llamarla, la burbuja sale aunque estés en otra app") else tr("Que la burbuja salga aunque estés en otra app. Android te pide permiso para mostrarla"), allowed
    ) { runCatching { ask.launch(AssistantWindow.ask(context)) } }
}

/** Que el botón de asistente del móvil llame a este: se elige en los ajustes de Android. */
@Composable
private fun PhoneButtonRow() {
    val context = LocalContext.current
    fun mine() = android.os.Build.VERSION.SDK_INT >= 29 && context.getSystemService(android.app.role.RoleManager::class.java)?.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT) == true
    var chosen by remember { mutableStateOf(mine()) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { chosen = mine() }
    SettingAction(
        Ico.Mic, tr("Botón de asistente del móvil"),
        if (chosen) tr("Al mantenerlo pulsado, te escucha AgommMusic") else tr("Elige AgommMusic como app de asistente y te escuchará al mantenerlo pulsado, en lugar de Gemini")
    ) { runCatching { choose.launch(android.content.Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)) } }
}

@Composable
private fun VoiceSettings(controller: PlayerController) {
    val context = LocalContext.current
    var teach by remember { mutableStateOf(false) }
    val on = rememberMic { if (Assistant.trained) Assistant.turn(context, true) else teach = true }
    val again = rememberMic { teach = true }
    if (teach) TeachSheet { teach = false }
    SettingsCard {
        SettingSwitch(
            Ico.Mic, "«${Assistant.name}»",
            if (!Assistant.on) tr("Di su nombre y pide música sin tocar el móvil") else if (Assistant.quick(context)) tr("Di su nombre y, seguido, lo que quieras") else tr("Di su nombre, espera el aviso y pide lo que quieras"), Assistant.on
        ) { if (it) on() else Assistant.turn(context, false) }
        if (Assistant.trained) {
            RowLine()
            SettingSwitch(
                Ico.Car, tr("Solo con Android Auto"),
                tr("Espera su nombre solo con el móvil conectado al coche. El resto del tiempo no usa el micrófono y le hablas con los botones"), Assistant.carOnly
            ) { Assistant.updateCarOnly(context, it) }
            RowLine()
            SettingBlock(
                Ico.Tune, tr("Cuándo responde"),
                when (Assistant.care) {
                    0 -> tr("Solo si está muy claro. Ponlo así si salta sin que la llames")
                    1 -> tr("Cuando reconoce tu voz diciendo su nombre")
                    else -> tr("Aunque no lo oiga del todo bien. Puede saltar alguna vez sin que la llames")
                }
            ) { Chips(listOf(0 to tr("Muy claro"), 1 to "Normal", 2 to tr("Enseguida")), Assistant.care) { Assistant.updateCare(context, it) } }
            RowLine()
            FloatRow()
            RowLine()
            SettingAction(Ico.Widgets, tr("Botón en los ajustes rápidos"), tr("Para hablarle sin decir su nombre, deslizando desde arriba")) {
                if (!com.example.mussicbrave.playback.TalkTile.offer(context)) android.widget.Toast.makeText(context, tr("Desliza desde arriba, pulsa el lápiz y arrastra el botón «{0}»", tr("Pedir por voz")), android.widget.Toast.LENGTH_LONG).show()
            }
            RowLine()
            PhoneButtonRow()
            RowLine()
            SettingSwitch(Ico.VolumeUp, tr("Te contesta hablando"), tr("Te confirma lo que hace, responde a lo que le preguntas y avisa si no te entiende"), Assistant.talks) { Assistant.updateTalks(context, it) }
            RowLine()
            SettingAction(Ico.Refresh, tr("Volver a enseñarle el nombre"), if (Assistant.stale) tr("Ahora oye mejor con música, pero necesita oírte otra vez") else tr("Si no te reconoce o la va a usar otra persona"), onClick = again)
        }
    }
    Note(if (Assistant.carOnly) tr("Escucha mientras Android Auto está conectado, y solo entonces verás el punto verde de Android. Si al subir al coche no te oye, dale a la música en su pantalla. Su nombre lo reconoce tu móvil sin internet; lo que pides después lo entiende el reconocimiento de voz del móvil.")
    else tr("Escucha con la app abierta o mientras suena música, y gasta algo más de batería. Con la música muy alta le cuesta más oírte. Verás el punto verde de Android. Su nombre lo reconoce tu móvil sin internet; lo que pides después lo entiende el reconocimiento de voz del móvil."))
    SettingsSection(tr("Qué puedes pedir"))
    SettingsCard {
        assistantIdeas().forEachIndexed { i, (icon, text) -> if (i > 0) RowLine(); SettingRow(icon, text, "") }
    }
    SettingsSection("Gemini")
    SettingsCard {
        SettingBlock(
            Ico.Mic, tr("Al abrirla con Gemini"),
            when (controller.onGemini) {
                PlayerController.GEMINI_LISTEN -> tr("Di «Abre AgommMusic» y te escucha: pide una canción, un artista, un disco o una playlist")
                PlayerController.GEMINI_LIKED -> tr("Di «Abre AgommMusic» y suenan tus me gusta")
                PlayerController.GEMINI_GO_ON -> tr("Di «Abre AgommMusic» y sigue lo último que sonaba")
                else -> tr("Se abre sin más")
            }
        ) {
            Chips(
                listOf(PlayerController.GEMINI_LISTEN to tr("Te escucha"), PlayerController.GEMINI_LIKED to tr("Tus me gusta"), PlayerController.GEMINI_GO_ON to tr("Sigue sonando"), PlayerController.GEMINI_NOTHING to tr("Nada")),
                controller.onGemini
            ) { controller.updateOnGemini(it) }
        }
    }
}

@Composable
private fun Note(text: String) = if (LocalFind.current != null) Unit else Text(text, color = SpotifyTextSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 12.dp))

/** Lo que marcaste como «No me interesa», para volver a verlo recomendado si cambias de idea. */
@Composable
private fun HiddenRow() {
    var open by remember { mutableStateOf(false) }
    val all = com.example.mussicbrave.Hidden.all
    SettingAction(Ico.Block, tr("No me interesa"), hiddenLabel(all.size)) { open = true }
    if (open) androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false },
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("No me interesa"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(if (all.isEmpty()) tr("En las opciones de una canción puedes pedir que no te la recomendemos más, o a su artista.") else tr("No salen en mixes, radios ni recomendaciones. Si los buscas o los tienes en una playlist, suenan igual."), color = SpotifyTextSecondary, fontSize = 14.sp)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(top = 8.dp)) {
                    items(all.size, key = { all[it].isArtist to all[it].key }) { i ->
                        val e = all[i]
                        Row(Modifier.fillMaxWidth().animateItem().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (e.isArtist) Ico.Person else Ico.MusicNote, null, tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.label, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                e.back()?.let { Text(it, color = SpotifyTextSecondary, fontSize = 13.sp) }
                            }
                            IconButton(onClick = { com.example.mussicbrave.Hidden.show(e) }) { Icon(Ico.Close, tr("Quitar {0}", e.label), tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp)) }
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text(tr("Cerrar"), color = Color.White) } }
    )
}

@Composable
private fun StorageSettings(cacheBytes: Long, downloadBytes: Long, onClearCache: () -> Unit, onClearDownloads: () -> Unit) {
    val context = LocalContext.current
    var wifiOnly by remember { mutableStateOf(com.example.mussicbrave.playback.OfflineDownloads.wifiOnly) }
    var withLyrics by remember { mutableStateOf(com.example.mussicbrave.playback.OfflineDownloads.withLyrics) }
    var offlineMixes by remember { mutableStateOf(com.example.mussicbrave.playback.OfflineMixes.enabled(context)) }
    var cacheMax by remember { mutableStateOf(com.example.mussicbrave.playback.AudioCache.maxBytes(context)) }
    SettingsSection(tr("Descargas"))
    SettingsCard {
        SettingSwitch(Ico.Wifi, tr("Descargar solo con Wi-Fi"), tr("Con datos móviles, las descargas esperan a que haya Wi-Fi"), wifiOnly) {
            wifiOnly = it
            com.example.mussicbrave.playback.OfflineDownloads.wifiOnly = it
        }
        RowLine()
        SettingSwitch(Ico.DownloadForOffline, tr("Mixes sin conexión"), tr("Cada día se bajan solos con Wi-Fi los 5 primeros (unos 400 MB) y se borran los de ayer"), offlineMixes) {
            offlineMixes = it
            com.example.mussicbrave.playback.OfflineMixes.change(context, it)
        }
        RowLine()
        SettingSwitch(Ico.Lyrics, tr("Guardar también la letra"), tr("Al descargar una canción se guarda su letra, para verla sin conexión. Ocupa muy poco"), withLyrics) {
            withLyrics = it
            com.example.mussicbrave.playback.OfflineDownloads.withLyrics = it
        }
        RowLine()
        SettingSwitch(Ico.Mic, tr("Borrar los episodios al terminarlos"), tr("Los descargados, cuando los acabes de oír. Los que ya habías oído se quedan"), com.example.mussicbrave.Podcasts.dropsHeard) { com.example.mussicbrave.Podcasts.dropHeard(it) }
        RowLine()
        CleanDownloadsBlock()
        RowLine()
        SettingAction(Ico.FolderOpen, tr("Abrir la carpeta de descargas"), tr("Cada canción es un archivo en Música/AgommMusic con su nombre")) {
            if (!com.example.mussicbrave.playback.DownloadFiles.openFolder(context))
                android.widget.Toast.makeText(context, tr("Están en Música/AgommMusic"), android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val spent by androidx.compose.runtime.produceState<com.example.mussicbrave.DataUse.Spent?>(null) { value = withContext(Dispatchers.IO) { com.example.mussicbrave.DataUse.read(context) } }
    spent?.let {
        SettingsSection(tr("Datos móviles"))
        SettingsCard {
            SettingRow(Ico.SignalCellular, tr("{0} este mes", formatBytes(it.month)), tr("{0} hoy · {1} el mes pasado", formatBytes(it.today), formatBytes(it.before)))
        }
    }
    SettingsSection(tr("Espacio"))
    SettingsCard {
        SettingBlock(Ico.Storage, tr("Tamaño máximo de la caché"), tr("Al llegar al tope se borra lo que hace más que no escuchas")) {
            Chips(com.example.mussicbrave.playback.AudioCache.SIZE_OPTIONS.map { it to if (it >= 1024L * 1024 * 1024) "1 GB" else (it / (1024 * 1024)).toString() + " MB" }, cacheMax) {
                cacheMax = it
                com.example.mussicbrave.playback.AudioCache.setMaxBytes(context, it)
            }
        }
        RowLine()
        SettingAction(Ico.DeleteSweep, tr("Borrar música en caché"), tr("Ocupa {0} · lo escuchado vuelve a sonar sin datos", formatBytes(cacheBytes)), onClick = onClearCache)
        RowLine()
        SettingAction(Ico.Delete, tr("Borrar descargas"), tr("Ocupan {0} · lo que tienes para oír sin conexión", formatBytes(downloadBytes)), danger = true, onClick = onClearDownloads)
    }
}

/** «Quitar solas las que no escuchas»: cada cuánto y, antes de activarlo, cuántas se irían ya. */
@Composable
private fun CleanDownloadsBlock() {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val clean = com.example.mussicbrave.playback.CleanDownloads
    var months by remember { mutableStateOf(clean.months(context)) }
    var ask by remember { mutableStateOf<Pair<Int, OldDownloads.Found>?>(null) }
    var last by remember { mutableStateOf(clean.last(context)) }
    fun choose(n: Int) { months = n; clean.change(context, n) }
    SettingBlock(
        Ico.Schedule, tr("Quitar solas las que no escuchas"),
        (if (months == 0) tr("Se borra el archivo de las que lleven ese tiempo sin sonar") else tr("Se borra el archivo de las que lleven {0} sin sonar", monthsLabel(months))) +
            (last?.let { (n, bytes) -> " · " + tr("la última vez, {0}", foundLabel(n, bytes)) } ?: "")
    ) {
        Chips(OldDownloads.choices.map { it to monthsLabel(it) }, months) { n ->
            if (n == 0) choose(0) else scope.launch {
                val found = withContext(Dispatchers.IO) { clean.look(context, n) }
                if (found.songs.isEmpty()) choose(n) else ask = n to found
            }
        }
    }
    ask?.let { (n, found) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { ask = null },
            containerColor = com.example.mussicbrave.ui.theme.DialogColor,
            title = { Text(foundLabel(found), color = Color.White, fontWeight = FontWeight.Bold) },
            text = { Text(tr("Sin sonar desde hace más de {0}. Al aceptar se borra el archivo y, desde hoy, pasará solo con todo lo que llegue a ese tiempo. Tus playlists y tus me gusta no se tocan.", monthsLabel(n)), color = SpotifyTextSecondary) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { ask = null; choose(n); clean.clean(context, found); last = clean.last(context) }) { Text(tr("Quitar"), color = Color(0xFFE35A5A), fontWeight = FontWeight.Bold) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { ask = null }) { Text(tr("Cancelar"), color = Color.White) } }
        )
    }
}

@Composable
private fun LibrarySettings(onExportBackup: () -> Unit, onRestoreBackup: () -> Unit, onClearHistory: () -> Unit, onClearLibrary: () -> Unit, onCleanLibrary: () -> Unit) {
    val context = LocalContext.current
    val lastBackup = remember { com.example.mussicbrave.Backup.lastAutoBackup(context) }
    SettingsCard {
        SettingAction(Ico.AutoAwesome, tr("Limpiar la biblioteca"), tr("Busca canciones repetidas y las que ya no se pueden escuchar"), onClick = onCleanLibrary)
    }
    SettingsSection(tr("Copia de seguridad"))
    SettingsCard {
        SettingAction(
            Ico.Backup, tr("Copia automática semanal"),
            if (lastBackup == 0L) tr("Aún no hay copia · toca para hacerla ya")
            else tr("Última: ") + day(lastBackup) + tr(" · en Descargas/AgommMusic · toca para actualizarla"),
            onClick = onExportBackup
        )
        RowLine()
        SettingAction(Ico.Restore, tr("Restaurar copia"), tr("Recupera tu biblioteca desde un archivo de copia"), onClick = onRestoreBackup)
    }
    SettingsSection(tr("Borrar"))
    SettingsCard {
        SettingAction(Ico.History, tr("Borrar historial de escucha"), tr("Se usa para «Recientes» y para tus recomendaciones"), danger = true, onClick = onClearHistory)
        RowLine()
        SettingAction(Ico.Delete, tr("Borrar toda la biblioteca"), tr("Playlists, me gusta, artistas que sigues y recientes, en todos tus dispositivos"), danger = true, onClick = onClearLibrary)
    }
}

@Composable
private fun AboutSettings(onDismiss: () -> Unit, onLicenses: () -> Unit) {
    val context = LocalContext.current
    val up = com.example.mussicbrave.Updater
    SettingsCard {
        SettingAction(
            Ico.SystemUpdate,
            up.ready?.let { tr("Actualizar a la versión {0}", it) } ?: tr("Buscar actualizaciones"),
            if (up.ready != null) tr("Toca para instalarla") else up.status.ifBlank { tr("Versión ") + com.example.mussicbrave.BuildConfig.VERSION_NAME + tr(" · se descargan solas") }
        ) { if (up.ready == null) up.check(context) else installUpdate(context) }
        RowLine()
        SettingAction(Ico.AutoAwesome, tr("Novedades"), tr("Lo nuevo de esta versión")) {
            WhatsNew.reopen = true
            onDismiss()
        }
        if (com.example.mussicbrave.Updater.trialNumber > 0 && com.example.mussicbrave.CloudAccount.email != null) {
            var writing by remember { mutableStateOf(false) }
            RowLine()
            SettingAction(Ico.Edit, tr("¿Qué tal la prueba?"), tr("Cuenta qué falla o qué cambiarías: le llega al autor")) { writing = true }
            if (writing) TrialDialog { writing = false }
        }
    }
    SettingsSection(tr("En el coche"))
    SettingsCard {
        SettingAction(Ico.MusicNote, tr("AgommMusic en el coche"), tr("Cómo activarla en Android Auto")) { CarGuide.open(context) }
        RowLine()
        SettingAction(Ico.Lyrics, tr("Pantalla para los de atrás"), tr("Portada, letra y cola a lo grande en este móvil o tablet. No es para quien conduce")) {
            onDismiss()
            CarActivity.open(context)
        }
    }
    SettingsSection(tr("Legal"))
    SettingsCard {
        SettingAction(Ico.Policy, tr("Privacidad"), tr("Qué datos se guardan y tus derechos")) { Legal.open(context, Legal.PRIVACY) }
        RowLine()
        SettingAction(Ico.Gavel, tr("Condiciones de uso y aviso legal"), tr("Las normas de la app")) { Legal.open(context, Legal.TERMS) }
        RowLine()
        SettingAction(Ico.Code, tr("Licencias"), tr("Código abierto (GPLv3) y librerías que usa"), onClick = onLicenses)
    }
}

private fun installUpdate(c: android.content.Context) {
    val up = com.example.mussicbrave.Updater
    if (up.needsPermission(c)) up.askPermission(c) else up.install(c, quiet = false)
}

// ---------------------------------------------------------------------- Piezas

/** Tu cuenta, arriba del todo. */
@Composable
private fun AccountRow(onClick: () -> Unit) {
    val email = com.example.mussicbrave.CloudAccount.email
    val last = com.example.mussicbrave.AccountSync.lastSync
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardColor).clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.example.mussicbrave.ui.components.UserAvatar(size = 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(com.example.mussicbrave.Names.run { name.ifBlank { if (user.isEmpty()) "" else "@$user" } }.ifBlank { email ?: tr("Tu cuenta") }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (com.example.mussicbrave.Names.name.isNotBlank() && com.example.mussicbrave.Names.user.isNotBlank()) "@" + com.example.mussicbrave.Names.user + " · " else "") + (if (last == 0L) tr("Aún sin sincronizar") else tr("Sincronizada el {0}", day(last))), color = SpotifyTextSecondary, fontSize = 13.sp)
        }
        Icon(Ico.KeyboardArrowRight, null, tint = SpotifyTextSecondary)
    }
}

/** Solo si hay una versión nueva ya bajada. */
@Composable
private fun UpdateBanner() {
    val context = LocalContext.current
    val ready = com.example.mussicbrave.Updater.ready ?: return
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SpotifyGreen.copy(alpha = 0.18f))
            .clickable { installUpdate(context) }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ico.SystemUpdate, null, tint = SpotifyGreen, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(tr("Actualizar a la versión {0}", ready), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(CardColor).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            label, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(8.sp, 13.sp, 0.5.sp) // con la letra grande del móvil no cabía
        )
    }
}

private val CardColor = com.example.mussicbrave.ui.theme.SheetCard
private val DangerColor = Color(0xFFF0706E)
// ---------------------------------------------------------------------- Buscar

/** Lo que se está buscando en Ajustes y cuántas filas salen. null: no se busca, sale todo. */
private class Find(text: String) {
    val words = plain(text).split(' ').filter { it.isNotEmpty() }
    var shown by mutableIntStateOf(0)
    fun fits(title: String, subtitle: String) = plain("$title $subtitle").let { t -> words.all { it in t } }

    companion object {
        fun plain(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }
    }
}

private val LocalFind = androidx.compose.runtime.compositionLocalOf<Find?> { null }

/** Si esa fila sale: sin buscar, siempre. */
@Composable
private fun wanted(title: String, subtitle: String): Boolean {
    val find = LocalFind.current ?: return true
    val yes = find.fits(title, subtitle)
    if (yes) androidx.compose.runtime.DisposableEffect(find) { find.shown++; onDispose { find.shown-- } }
    return yes
}

@Composable
private fun SettingsFinder(text: String, onText: (String) -> Unit) =
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(CardColor).padding(start = 16.dp, end = 4.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ico.Search, null, tint = SpotifyTextSecondary, modifier = Modifier.size(20.dp))
        androidx.compose.foundation.text.BasicTextField(
            text, onText, Modifier.weight(1f).padding(horizontal = 12.dp), singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = androidx.compose.ui.graphics.SolidColor(SpotifyGreen),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) Text(tr("Buscar en Ajustes"), color = SpotifyTextSecondary, fontSize = 15.sp, maxLines = 1); inner() } }
        )
        if (text.isNotEmpty()) IconButton(onClick = { onText("") }) { Icon(Ico.Close, tr("Borrar"), tint = SpotifyTextSecondary, modifier = Modifier.size(18.dp)) }
    }

/** Los ajustes que coinciden, de todos los apartados, y ya se pueden tocar aquí mismo. */
@Composable
private fun FoundSettings(text: String, show: @Composable (SettingsPage) -> Unit) {
    val find = remember(text) { Find(text) }
    androidx.compose.runtime.CompositionLocalProvider(LocalFind provides find) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardColor)) { SettingsPage.entries.forEach { show(it) } }
    }
    if (find.shown == 0) Text(tr("No hay ningún ajuste con «{0}»", text.trim()), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
}

/** Donde empieza el texto de las filas: lo que va debajo se alinea con él. */
private val TextStart = 56.dp

@Composable
private fun SettingsSection(title: String) {
    if (LocalFind.current == null) Text(title, color = SpotifyTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 32.dp, end = 20.dp, top = 20.dp, bottom = 8.dp))
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    if (LocalFind.current != null) content() // buscando, van todas juntas en una sola
    else Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardColor)) { content() }
}

@Composable
private fun RowLine() { if (LocalFind.current == null) HorizontalDivider(Modifier.padding(start = TextStart), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f)) }

/** Lo común a todas las filas: icono, título y explicación, con lo que toque a la derecha. */
@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, danger: Boolean = false, end: @Composable () -> Unit = {}) {
    if (!wanted(title, subtitle)) return
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) DangerColor else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) DangerColor else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) Text(subtitle, color = SpotifyTextSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        }
        end()
    }
}

@Composable
private fun SettingAction(icon: ImageVector, title: String, subtitle: String, danger: Boolean = false, onClick: () -> Unit) =
    SettingRow(icon, title, subtitle, Modifier.clickable(onClick = onClick), danger) {
        if (!danger) Icon(Ico.KeyboardArrowRight, null, tint = SpotifyTextSecondary, modifier = Modifier.padding(start = 8.dp).size(20.dp))
    }

/** Para quien usa el lector de pantalla: qué color es y si es el puesto. */
private fun Modifier.colorName(name: String, on: Boolean) = semantics { contentDescription = name; selected = on }

@Composable
private fun SettingSwitch(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(icon, title, subtitle, Modifier.toggleable(checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)) {
        Switch(
            checked, null, Modifier.padding(start = 12.dp),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = SpotifyGreen, uncheckedThumbColor = Color(0xFFDADADA),
                uncheckedTrackColor = Color(0xFF565656), uncheckedBorderColor = Color.Transparent
            )
        )
    }

/** Una fila con algo debajo para elegir (colores, botones, una barra…). */
@Composable
private fun SettingBlock(icon: ImageVector, title: String, subtitle: String, value: String? = null, content: @Composable () -> Unit) {
    SettingRow(icon, title, subtitle) { if (value != null) Text(value, color = SpotifyGreen, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp)) }
    if (wanted(title, subtitle)) Box(Modifier.fillMaxWidth().padding(start = TextStart, end = 16.dp, bottom = 14.dp)) { content() }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, n) -> com.example.mussicbrave.ui.components.SpotifyChip(n, v == chosen, { onChoose(v) }) }
    }
}

/** Lo que quiera contar quien prueba una versión antes que los demás. */
@Composable
private fun TrialDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var text by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val ready = text.trim().length >= 3 && !sending
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("¿Qué tal la prueba?"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Se manda con tu correo y tu versión ({0}), y nada más.", com.example.mussicbrave.BuildConfig.VERSION_NAME), color = SpotifyTextSecondary, fontSize = 13.sp)
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = { text = it.take(1500) }, minLines = 4, maxLines = 8, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(tr("Qué hacías y qué ha pasado"), color = SpotifyTextSecondary) },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = SpotifyGreen, focusedBorderColor = SpotifyGreen
                    )
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = ready, onClick = {
                sending = true
                scope.launch {
                    val bad = com.example.mussicbrave.CloudAccount.sayTrial(text.trim()); sending = false
                    android.widget.Toast.makeText(context, bad ?: tr("Enviado, gracias"), android.widget.Toast.LENGTH_SHORT).show()
                    if (bad == null) onClose()
                }
            }) { Text(tr("Enviar"), color = if (ready) SpotifyGreen else Color.White.copy(alpha = 0.3f), fontWeight = FontWeight.Bold) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text(tr("Cancelar"), color = Color.White) } }
    )
}

/** Borrarlo todo no tiene vuelta atrás: hay que escribir la palabra. */
@Composable
private fun ClearLibraryDialog(size: Pair<Int, Int>, onBackup: () -> Unit, onClose: () -> Unit, onClear: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    val word = tr("BORRAR")
    val ready = typed.trim().equals(word, ignoreCase = true)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("¿Borrar toda la biblioteca?"), color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Se borran tus playlists ({0}), tus me gusta ({1}), los artistas que sigues y los recientes, en tu cuenta y en todos tus dispositivos. No se puede deshacer.", size.first, size.second), color = Color.White)
                Text(tr("Se quedan las descargas y tus estadísticas. Si alguien colabora en una playlist tuya, se queda con una copia."), color = SpotifyTextSecondary, fontSize = 13.sp)
                androidx.compose.material3.TextButton(onClick = onBackup, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(tr("Guardar antes una copia"), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
                androidx.compose.material3.OutlinedTextField(
                    value = typed, onValueChange = { typed = it }, singleLine = true,
                    label = { Text(tr("Escribe {0} para confirmar", word)) },
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = SpotifyGreen,
                        focusedBorderColor = SpotifyGreen, focusedLabelColor = SpotifyGreen, unfocusedLabelColor = SpotifyTextSecondary
                    )
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = ready, onClick = onClear) {
                Text(tr("Borrar todo"), color = if (ready) Color(0xFFE35A5A) else Color.White.copy(alpha = 0.3f), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text(tr("Cancelar"), color = Color.White) } }
    )
}

/** Barra fina estilo Spotify (verde con bolita blanca), con saltos de 1 en 1 si el rango es pequeño. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThinSlider(value: Float, onValueChange: (Float) -> Unit, valueRange: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier) {
    val colors = androidx.compose.material3.SliderDefaults.colors(
        thumbColor = Color.White, activeTrackColor = SpotifyGreen, inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent
    )
    androidx.compose.material3.Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        colors = colors,
        modifier = modifier,
        thumb = { Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White)) },
        track = { state ->
            androidx.compose.material3.SliderDefaults.Track(
                sliderState = state, colors = colors, drawStopIndicator = null, drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp, modifier = Modifier.height(5.dp)
            )
        }
    )
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "${bytes / (1024 * 1024)} MB"
    else -> "${bytes / 1024} KB"
}
