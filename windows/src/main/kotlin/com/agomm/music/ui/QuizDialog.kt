package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.LibraryStore
import com.agomm.music.Online
import com.agomm.music.Player
import com.agomm.music.Quiz
import com.agomm.music.Song
import com.agomm.music.Taste
import com.agomm.music.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val prefs = java.util.prefs.Preferences.userRoot().node("agommmusic")

/** «Adivina la canción»: una partida con tu música. Con las teclas 1 a 4 también se contesta. */
@Composable
fun QuizDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { QuizView(onDismiss) }

@Composable
internal fun QuizView(onDismiss: () -> Unit) {
    var turn by remember { mutableIntStateOf(0) }
    val from = remember { Nav.quizFrom }
    // En las preferencias las claves tienen un tope de letras
    val record = if (from == null) "quiz_best" else "quiz_best_" + from.name.hashCode()
    val focus = remember { FocusRequester() }
    var game by remember { mutableStateOf<QuizGame?>(null) }
    LaunchedEffect(turn) { runCatching { focus.requestFocus() } }
    Box(
        Modifier.width(480.dp).heightIn(min = 300.dp, max = 720.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
            val g = game?.takeIf { e.type == KeyEventType.KeyDown && !it.done } ?: return@onPreviewKeyEvent false
            val n = when (e.key) { Key.One, Key.NumPad1 -> 0; Key.Two, Key.NumPad2 -> 1; Key.Three, Key.NumPad3 -> 2; Key.Four, Key.NumPad4 -> 3; Key.Spacebar, Key.Enter -> 9; else -> return@onPreviewKeyEvent false }
            if (g.shown) g.next() else g.round.options.getOrNull(n)?.let(g::pick)
            true
        }.verticalScroll(rememberScrollState()).padding(26.dp), contentAlignment = Alignment.TopCenter
    ) {
        key(turn) {
            var ready by remember { mutableStateOf(false) }
            var offline by remember { mutableStateOf(false) }
            val best = remember { prefs.getInt(record, 0) }
            val sound = rememberYearSound(emptyMap())
            LaunchedEffect(Unit) {
                game = null
                val mine = from?.songs ?: (LibraryStore.liked + LibraryStore.playlists.flatMap { it.songs })
                val rounds = withContext(Dispatchers.IO) {
                    offline = !Online.check()
                    // Sin conexión, solo con lo que ya está en el PC
                    val here = HashMap<String, Boolean>()
                    fun ok(s: Song) = !offline || here.getOrPut(s.id) { Player.onDisk(s.id) != null }
                    Quiz.rounds((if (from == null) heard() else emptyList()).filter { ok(it.song) }, mine.filter(::ok), prefs.get("quiz_last", "").split(",").toSet(), key = Taste::trackKey) }
                val g = if (rounds.isEmpty()) null else QuizGame(rounds)
                game = g; ready = true
                if (g == null || sound == null) return@LaunchedEffect
                g.play(sound)
                prefs.put("quiz_last", g.results.joinToString(",") { it.song.id }); if (g.score > best) prefs.putInt(record, g.score)
            }
            if (sound == null) Text(tr("En un Jam o en otro altavoz no se puede jugar: se oiría allí"), color = TextSub, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 40.dp))
            else if (ready) QuizStage(game, best, Green, { s, m -> Thumb(s.thumbnailUrl, m, 0.dp) }, list = from?.name, offline = offline, onShare = { com.agomm.music.SharedPlaylist.copyToClipboard(it); Nav.toast(tr("Copiado: pégalo donde quieras")) }, onAgain = { turn++ }, onListen = { l -> onDismiss(); Player.play(l, source = tr("Adivina la canción")) })
        }
    }
}

/** La entrada al juego, en el inicio. */
@Composable
fun QuizCard(modifier: Modifier = Modifier) = Row(
    modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).pointerHoverIcon(PointerIcon.Hand).clickable { Nav.quiz = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically
) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) { Icon(Ico.Quiz, null, tint = TextMain, modifier = Modifier.size(21.dp)) }
    Column(Modifier.padding(start = 14.dp, end = 10.dp)) {
        Text(tr("Adivina la canción"), color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(tr("Un juego con tu música"), color = TextSub, fontSize = 13.sp)
    }
}
