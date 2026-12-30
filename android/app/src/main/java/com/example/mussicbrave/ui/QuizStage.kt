package com.example.mussicbrave.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Quiz
import com.example.mussicbrave.Song
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * La pantalla de «Adivina la canción», y cómo va una partida. La música, con el reproductor de «Tu año» (YearSound): no toca la cola
 * ni cuenta como escucha. ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 */

class QuizGame(rounds: List<Quiz.Round>, private val time: Long = Quiz.TIME) {
    class Result(val song: Song, val right: Boolean, val points: Int)

    private val list = rounds.take(Quiz.ROUNDS).toMutableList()
    private val spare = ArrayDeque(rounds.drop(Quiz.ROUNDS))
    var at by mutableIntStateOf(0); private set
    var round by mutableStateOf(list[0]); private set
    /** Aún no suena. */
    var waiting by mutableStateOf(true); private set
    /** Lo que queda para contestar, de 1 a 0. */
    var left by mutableFloatStateOf(1f); private set
    var picked by mutableStateOf<Song?>(null); private set
    /** Ya se ve cuál era. */
    var shown by mutableStateOf(false); private set
    var done by mutableStateOf(false); private set
    val results = mutableStateListOf<Result>()
    var paused by mutableStateOf(false)
    private var skip = false
    val score get() = results.sumOf { it.points }

    fun pick(s: Song) { if (!waiting && !shown) { picked = s; shown = true } }
    fun next() { if (shown) skip = true }

    suspend fun play(sound: YearSound) {
        for (i in list.indices) {
            at = i; picked = null; shown = false; left = 1f; waiting = true; skip = false; round = list[i]
            while (true) {
                sound.play(round.song, list.drop(i + 1).take(1).map { it.song })
                if (withTimeoutOrNull(12_000) { snapshotFlow { sound.song?.id }.first { it == round.song.id } } != null) { waiting = false; break }
                // Esa no suena: otra en su lugar
                list[i] = spare.removeFirstOrNull() ?: break
                round = list[i]
            }
            if (waiting) continue
            var spent = 0L
            while (!shown && spent < time) { delay(50); if (!paused) spent += 50; left = (1 - spent / time.toFloat()).coerceAtLeast(0f) }
            shown = true
            val ok = picked?.id == round.song.id
            results += Result(round.song, ok, if (ok) Quiz.points(left) else 0)
            // La respuesta se queda un momento, con la canción sonando
            var held = 0; while (!skip && held < 3_200) { delay(50); if (!paused) held += 50 }
        }
        done = true
        sound.pause(true)
    }
}

/** [cover]: cómo se pinta una portada. [best]: el récord que había. [offline]: sin internet, solo lo descargado. */
@Composable
fun QuizStage(game: QuizGame?, best: Int, accent: Color, cover: @Composable (Song, Modifier) -> Unit, list: String? = null, offline: Boolean = false, onShare: (String) -> Unit, onAgain: () -> Unit, onListen: (List<Song>) -> Unit) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    if (game == null) {
        Text(tr("Adivina la canción"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(if (offline) tr("Sin internet solo se puede jugar con lo descargado, y hacen falta al menos {0} canciones", Quiz.ROUNDS) else tr("Escucha o guarda alguna canción más: hacen falta al menos {0} para jugar", Quiz.ROUNDS), color = Faint, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, bottom = 30.dp))
        return@Column
    }
    if (game.done) return@Column QuizEnd(game, best, accent, cover, list, onShare, onAgain, onListen)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr("Adivina la canción"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(tr("Canción {0} de {1}", game.at + 1, Quiz.ROUNDS) + list?.let { " · $it" }.orEmpty(), color = Faint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(points(game.score), color = accent, fontSize = 22.sp, fontWeight = FontWeight.Black)
    }
    val left = game.left
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxWidth(left).fillMaxHeight().clip(CircleShape).background(if (left < 0.25f) Wrong else accent))
    }
    Box(Modifier.padding(top = 18.dp).size(148.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
        if (!game.waiting && !game.shown) Text("?", color = Color.White.copy(alpha = 0.85f), fontSize = 64.sp, fontWeight = FontWeight.Black)
        else if (game.waiting) Text(tr("Preparando…"), color = Faint, fontSize = 14.sp)
        androidx.compose.animation.AnimatedVisibility(game.shown, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut()) { cover(game.round.song, Modifier.fillMaxSize()) }
    }
    Text(
        if (!game.shown) "" else if (game.picked == null) tr("¡Se acabó el tiempo!") else if (game.picked?.id == game.round.song.id) tr("¡Bien! +{0}", game.results.lastOrNull()?.points ?: 0) else tr("Casi…"),
        color = if (game.picked?.id == game.round.song.id) accent else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp).height(24.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
    Column(Modifier.padding(top = 8.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        game.round.options.forEach { s ->
            val right = game.shown && s.id == game.round.song.id; val wrong = game.shown && !right && s.id == game.picked?.id
            val back by animateColorAsState(if (right) accent else if (wrong) Wrong else Color.White.copy(alpha = if (game.shown) 0.05f else 0.1f), label = "opción")
            val ink = if (right) Color.Black else Color.White.copy(alpha = if (game.waiting || game.shown && !wrong) 0.55f else 1f)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(back).clickable(enabled = !game.waiting, role = Role.Button) { if (game.shown) game.next() else game.pick(s) }.padding(horizontal = 16.dp, vertical = 9.dp)) {
                Text(Quiz.title(s), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artist, color = ink.copy(alpha = ink.alpha * 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ColumnScope.QuizEnd(game: QuizGame, best: Int, accent: Color, cover: @Composable (Song, Modifier) -> Unit, list: String?, onShare: (String) -> Unit, onAgain: () -> Unit, onListen: (List<Song>) -> Unit) {
    val good = game.results.count { it.right }
    if (game.results.isEmpty()) {
        Text(tr("No ha sonado ninguna"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(tr("Mira si tienes conexión y vuelve a probar"), color = Faint, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    } else {
        Text(points(game.score), color = accent, fontSize = 52.sp, fontWeight = FontWeight.Black)
        Text(tr("{0} de {1} acertadas", good, game.results.size), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(if (game.score > best) tr("¡Nuevo récord!") else tr("Tu récord: {0}", points(best)), color = if (game.score > best) accent else Faint, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.padding(top = 16.dp).fillMaxWidth()) {
            game.results.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    cover(r.song, Modifier.size(38.dp).clip(RoundedCornerShape(6.dp)))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(Quiz.title(r.song), color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.song.artist, color = Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (r.right) Text("+" + r.points, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) else Icon(Ico.Close, tr("Fallada"), tint = Wrong, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
    Big(tr("Otra partida"), accent, Color.Black, Modifier.padding(top = 18.dp), onAgain)
    if (good > 0) Big(tr("Retar a un amigo"), Color.White.copy(alpha = 0.1f), Color.White, Modifier.padding(top = 8.dp)) { onShare(Quiz.told(good, game.results.size, points(game.score), list)) }
    if (game.results.isNotEmpty()) Big(tr("Escuchar estas canciones"), Color.White.copy(alpha = 0.1f), Color.White, Modifier.padding(top = 8.dp)) { onListen(game.results.map { it.song }) }
}

@Composable
private fun Big(text: String, back: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) =
    Text(text, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(back).clickable(role = Role.Button, onClick = onClick).padding(vertical = 13.dp))

private val Faint = Color.White.copy(alpha = 0.62f)
private val Wrong = Color(0xFFE5484D)
private fun points(n: Int) = "%,d".format(Lang.locale, n)
