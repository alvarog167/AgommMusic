package com.example.mussicbrave.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Quiz
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.NoSignal
import com.example.mussicbrave.playback.OfflineDownloads
import com.example.mussicbrave.recommend.Taste
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** «Adivina la canción»: una partida con tu música. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizSheet(db: PlaylistDatabaseHelper, /** Solo con las canciones de una lista. */ from: Quiz.From? = null, onPlay: (List<Song>, Int, String) -> Unit, onDismiss: () -> Unit) = SpotifySheet(onDismiss, scrolls = true) { dismiss ->
    val context = LocalContext.current
    val saved = remember { context.getSharedPreferences("quiz", android.content.Context.MODE_PRIVATE) }
    val record = if (from == null) "best" else "best:" + from.name
    var turn by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().heightIn(min = 560.dp).padding(horizontal = 20.dp).padding(bottom = 12.dp), contentAlignment = Alignment.TopCenter) {
        key(turn) {
            var ready by remember { mutableStateOf(false) }
            var game by remember { mutableStateOf<QuizGame?>(null) }
            var offline by remember { mutableStateOf(false) }
            val best = remember { saved.getInt(record, 0) }
            val held = remember { arrayOfNulls<StorySound>(1) }
            val story = rememberYearSound(emptyMap()) { p -> game?.paused = p; held[0]?.sound?.pause(p) }
            held[0] = story
            LaunchedEffect(Unit) {
                val last = saved.getString("last", "").orEmpty().split(",").toSet()
                offline = !NoSignal.online(context)
                val rounds = withContext(Dispatchers.IO) {
                    // Sin conexión, solo con lo descargado
                    val here = if (!offline) null else OfflineDownloads.downloaded.value.keys
                    val mine = from?.songs ?: db.getLikedSongs() + db.getAllPlaylists().flatMap { db.getSongsForPlaylist(it.id) }
                    Quiz.rounds((if (from == null) db.heard(0, 20_000) else emptyList()).filter { here == null || it.song.id in here }, mine.filter { here == null || it.id in here }, last, key = Taste::trackKey)
                }
                val g = if (rounds.isEmpty()) null else QuizGame(rounds)
                game = g; ready = true
                if (g == null || story == null) return@LaunchedEffect
                g.play(story.sound)
                saved.edit().putString("last", g.results.joinToString(",") { it.song.id }).apply { if (g.score > best) putInt(record, g.score) }.apply()
            }
            if (story == null) Text(tr("En un Jam o en otro altavoz no se puede jugar: se oiría allí"), color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 40.dp))
            else if (ready) QuizStage(game, best, SpotifyGreen, { s, m -> Artwork(s.thumbnailUrl, m, RectangleShape) }, list = from?.name, offline = offline, onShare = { t ->
                context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, t), null))
            }, onAgain = { turn++ }, onListen = { l -> story.keepQuiet(); dismiss { onPlay(l, 0, tr("Adivina la canción")) } })
        }
    }
}
