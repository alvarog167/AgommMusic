package com.agomm.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Backup
import com.agomm.music.SongStory
import com.agomm.music.listsLabel
import com.agomm.music.songsLabel
import com.agomm.music.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

/** Guardar la biblioteca en un archivo y recuperarla. */
@Composable
internal fun BackupSettings() {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<Pair<Backup.Copy, Backup.Missing>?>(null) }
    SettingsLabel(tr("Copia de seguridad"))
    SettingsCard {
        SettingRow(Ico.Backup, tr("Guardar una copia"), tr("Tus playlists, me gusta, artistas, escuchas y momentos en un archivo. También vale para el móvil")) {
            SmallButton(tr("Guardar"), filled = true) { if (!busy) pick(save = true) { file -> scope.launch { busy = true; Nav.toast(save(file)); busy = false } } }
        }
        RowLine()
        SettingRow(Ico.Restore, tr("Recuperar de una copia"), tr("De este PC o del móvil. Solo añade lo que te falte: no borra nada")) {
            SmallButton(if (busy) tr("Un momento…") else tr("Elegir archivo")) {
                if (!busy) pick(save = false) { file ->
                    scope.launch {
                        busy = true
                        val r = withContext(Dispatchers.IO) { runCatching { file.takeIf { it.length() <= Backup.MAX_BYTES }?.let { Backup.read(it.readText()) }?.let { it to Backup.missing(it) } }.getOrNull() }
                        busy = false
                        when { r == null -> Nav.toast(tr("Ese archivo no es una copia de AgommMusic")); r.second.nothing -> Nav.toast(tr("Ya tienes todo lo de esta copia")); else -> found = r }
                    }
                }
            }
        }
    }
    found?.let { (copy, missing) ->
        RestoreDialog(copy.at, missing, { found = null }) {
            found = null
            scope.launch { busy = true; val ok = withContext(Dispatchers.IO) { runCatching { Backup.add(copy) }.isSuccess }; busy = false; Nav.toast(if (ok) tr("Copia recuperada") else tr("No se ha podido restaurar la copia")) }
        }
    }
}

private suspend fun save(file: File): String = withContext(Dispatchers.IO) {
    // Primero al lado: si se corta a medias, la copia que hubiera sigue entera
    val ok = runCatching { val t = File(file.path + ".tmp"); t.writeText(Backup.text()); java.nio.file.Files.move(t.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }.isSuccess
    if (ok) tr("Guardada en {0}", file.name) else tr("No se ha podido guardar el archivo")
}

private fun pick(save: Boolean, done: (File) -> Unit) = SwingUtilities.invokeLater {
    val home = File(System.getProperty("user.home")); val docs = File(home, "Documents").takeIf { it.isDirectory } ?: home
    val chooser = JFileChooser(docs).apply { dialogTitle = if (save) tr("Guardar una copia") else tr("Recuperar de una copia"); fileFilter = FileNameExtensionFilter("AgommMusic (.json)", "json"); if (save) selectedFile = File(docs, Backup.FILE) }
    if ((if (save) chooser.showSaveDialog(null) else chooser.showOpenDialog(null)) != JFileChooser.APPROVE_OPTION) return@invokeLater
    val file = chooser.selectedFile.let { if (!save || it.name.endsWith(".json", true)) it else File(it.path + ".json") }
    if (save && file.exists() && JOptionPane.showConfirmDialog(null, tr("Ya hay un archivo con ese nombre. ¿Lo cambio por este?"), file.name, JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return@invokeLater
    done(file)
}

@Composable
internal fun RestoreDialog(at: Long, m: Backup.Missing, onClose: () -> Unit, onAdd: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, containerColor = MenuColor,
    title = { Text(tr("¿Recuperar esta copia?"), color = TextMain, fontWeight = FontWeight.Bold) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (at > 0) Text(tr("Es del {0}.", SongStory.date(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate())), color = TextSub)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOfNotNull(
                    m.playlists.takeIf { it > 0 }?.let(::listsLabel),
                    m.songs.takeIf { it > 0 }?.let { tr("{0} en playlists que ya tienes", songsLabel(it)) },
                    m.liked.takeIf { it > 0 }?.let { tr("{0} en Tus me gusta", songsLabel(it)) },
                    m.followed.takeIf { it > 0 }?.let { if (it == 1) tr("1 artista que seguías") else tr("{0} artistas que seguías", it) },
                    m.plays.takeIf { it > 0 }?.let { if (it == 1) tr("1 escucha") else tr("{0} escuchas", it) },
                    m.marks.takeIf { it > 0 }?.let { tr("Momentos, recortes y notas: {0}", it) },
                    m.hidden.takeIf { it > 0 }?.let { tr("Cosas que no te interesan: {0}", it) }
                ).forEach { Text("+ $it", color = TextMain) }
            }
            Text(tr("Se añade a tu cuenta, así que saldrá en todos tus aparatos. Lo que ya tienes no se toca."), color = TextSub, fontSize = 13.sp)
        }
    },
    confirmButton = { TextButton(onClick = onAdd) { Text(tr("Recuperar"), color = Green, fontWeight = FontWeight.Bold) } },
    dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancelar"), color = TextMain) } }
)
