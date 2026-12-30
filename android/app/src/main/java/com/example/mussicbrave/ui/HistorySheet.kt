package com.example.mussicbrave.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.mussicbrave.PlayEvent
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.SpotifyHistory
import com.example.mussicbrave.ui.theme.SpotifyGreen
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistorySheet(db: PlaylistDatabaseHelper, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { all ->
        HistoryTrip.read(all.map { uri -> { app.contentResolver.openInputStream(uri) } })
    }
    SpotifySheet(onDismiss, scrolls = true) { dismiss ->
        Box(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            HistoryForm(
                SpotifyGreen, File(app.filesDir, SpotifyHistory.MEMORY), { Legal.open(context, it) },
                pick = { runCatching { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "application/octet-stream")) } },
                save = { all -> db.addCloudPlays(all.map { PlayEvent(it.song, it.at, it.ms, 0, false) }) }, onClose = { dismiss {} }
            )
        }
    }
}
