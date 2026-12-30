package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.AppDirs
import com.agomm.music.PlayLog
import com.agomm.music.SpotifyHistory
import com.agomm.music.tr
import java.io.File

@Composable
internal fun SpotifyHistoryDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { SpotifyHistoryPanel(onDismiss) }

@Composable
internal fun SpotifyHistoryPanel(onDismiss: () -> Unit) = Box(Modifier.width(520.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(24.dp)) {
    HistoryForm(Green, File(AppDirs.data, SpotifyHistory.MEMORY), Legal::open, pick = {
        javax.swing.SwingUtilities.invokeLater {
            val chooser = javax.swing.JFileChooser(File(System.getProperty("user.home"), "Downloads")).apply {
                dialogTitle = tr("Elige el archivo"); isMultiSelectionEnabled = true
                fileFilter = javax.swing.filechooser.FileNameExtensionFilter(tr("El archivo de Spotify (.zip o .json)"), "zip", "json")
            }
            if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) HistoryTrip.read(chooser.selectedFiles.map { f -> { f.inputStream() } })
        }
    }, save = { all -> PlayLog.keep(all.map { PlayLog.Entry(it.song, it.at, it.ms) }) }, onClose = onDismiss)
}
