package com.example.mussicbrave.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.SongStory
import com.example.mussicbrave.SpotifyHistory
import com.example.mussicbrave.SpotifyImporter
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import kotlinx.coroutines.*
import java.io.File
import java.io.InputStream

/** Traer el historial de Spotify. Sigue aunque cierres la ventana: al volver a abrirla está donde iba. */
internal object HistoryTrip {
    sealed interface Step
    data object Ask : Step
    data object Reading : Step
    class Ready(val found: SpotifyHistory.Found) : Step
    class Going(val found: SpotifyHistory.Found, val total: Int) : Step
    class Done(val found: SpotifyHistory.Found, val result: SpotifyHistory.Result, val asked: Int) : Step

    var step by mutableStateOf<Step>(Ask)
    var done by mutableStateOf(0)
        private set
    var wrong by mutableStateOf(false)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun read(files: List<() -> InputStream?>) {
        if (files.isEmpty() || job?.isActive == true) return
        step = Reading; wrong = false
        job = scope.launch { val f = SpotifyHistory.read(files); wrong = f.plays == 0; step = if (wrong) Ask else Ready(f) }
    }

    /** [save]: guardarlas en este aparato; no se suben a la cuenta (son miles de golpe). */
    fun start(found: SpotifyHistory.Found, most: Int, memory: File, save: (List<SongStory.Play>) -> Unit) {
        if (job?.isActive == true) return
        val total = minOf(most, found.tracks.size); done = 0; step = Going(found, total)
        job = scope.launch {
            val r = SpotifyHistory.import(found, most, memory, { SpotifyImporter.findSure(it.title, it.artist) }, save) { done = it }
            ensureActive(); step = Done(found, r, total)
        }
    }

    fun stop() { val g = step as? Going; job?.cancel(); job = null; step = if (g != null) Ready(g.found) else Ask }
}

private val Soft = Color(0xFFB3B3B3)
private val sizes = listOf(100, 300, 1000, 3000)

/** Lo de dentro de la hoja o de la ventana. El mismo archivo en el PC y en el móvil. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryForm(accent: Color, memory: File, open: (String) -> Unit, pick: () -> Unit, save: (List<SongStory.Play>) -> Unit, onClose: () -> Unit) = Column(Modifier.fillMaxWidth()) {
    Text(tr("Tu historial de Spotify"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    @Composable fun Say(text: String, color: Color = Soft) = Text(text, color = color, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
    @Composable fun Big(text: String, main: Boolean = true, action: () -> Unit) = Text(
        text, color = if (main) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(if (main) accent else Color.White.copy(alpha = .1f)).clickable(role = Role.Button, onClick = action).padding(horizontal = 16.dp, vertical = 13.dp)
    )
    when (val s = HistoryTrip.step) {
        HistoryTrip.Ask -> {
            Say(tr("Lo que has escuchado allí pasa a contar aquí: en tu resumen, en las recomendaciones y en las playlists inteligentes."))
            Say(tr("1. Pide tus datos en la web de Spotify, en «Descargar tus datos». Te mandan un correo cuando están: tarda unos días."))
            Say(tr("2. Descarga el archivo .zip del correo y elígelo aquí, sin abrirlo."))
            Say(tr("Solo se leen las canciones y cuándo las escuchaste, y el archivo no sale de este aparato."))
            if (HistoryTrip.wrong) Say(tr("En ese archivo no hay escuchas de los tres últimos años. Elige el .zip que te mandó Spotify, tal cual."), Color(0xFFE35A5A))
            Big(tr("Elegir el archivo"), action = pick)
            Big(tr("Pedir mis datos a Spotify"), main = false) { open(SpotifyHistory.ASK) }
        }
        HistoryTrip.Reading -> { Say(tr("Leyendo el archivo…")); LinearProgressIndicator(Modifier.padding(vertical = 20.dp).fillMaxWidth().clip(RoundedCornerShape(3.dp)), color = accent, trackColor = Color.White.copy(alpha = .15f)) }
        is HistoryTrip.Ready -> {
            val f = s.found; val n = f.tracks.size
            var most by remember(f) { mutableStateOf(sizes.firstOrNull { it < n && f.share(it) >= 80 } ?: if (n <= sizes.last()) n else 1000) }
            Say(tr("Hay {0} escuchas de {1}: {2} horas de música desde {3}.", f.plays, songsLabel(n), f.hours, monthOf(f.first)), Color.White)
            Say(tr("¿Cuántas canciones traemos? Hay que buscarlas una a una, las más escuchadas primero."))
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (sizes.filter { it < n } + listOfNotNull(n.takeIf { it <= sizes.last() })).forEach { k ->
                    val on = most == k
                    Text(
                        if (k == n) tr("Todas ({0})", n) else tr("{0} · el {1} %", k, f.share(k)), color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) accent else Color.White.copy(alpha = .09f)).selectable(on, role = Role.RadioButton) { most = k }.padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
            Say(tr("El tanto por ciento es la parte de tus escuchas que son de esas canciones. Se guardan en este aparato; en los demás puedes hacer lo mismo."))
            Big(tr("Traer mi historial")) { HistoryTrip.start(f, most, memory, save) }
            Big(tr("Elegir otro archivo"), main = false, action = pick)
        }
        is HistoryTrip.Going -> {
            val part by animateFloatAsState(HistoryTrip.done / s.total.coerceAtLeast(1).toFloat())
            Say(tr("Buscando canciones… {0} de {1}", HistoryTrip.done, s.total), Color.White)
            LinearProgressIndicator({ part }, Modifier.padding(vertical = 14.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = accent, trackColor = Color.White.copy(alpha = .15f))
            Say(tr("Puedes seguir usando la app mientras. Si lo paras, lo que ya ha llegado se queda."))
            Big(tr("Seguir en la app"), action = onClose)
            Big(tr("Parar"), main = false) { HistoryTrip.stop() }
        }
        is HistoryTrip.Done -> {
            val r = s.result
            Say(if (r.songs == 0) tr("No se ha podido importar nada") else tr("Hecho: {0} escuchas de {1} ya cuentan como tuyas.", r.plays, songsLabel(r.songs)), Color.White)
            if (r.missing > 0) Say(tr("{0} no encontradas", r.missing))
            if (r.cut) Say(tr("Se ha parado porque no hay conexión. Cuando vuelva, sigue por donde iba."), Color(0xFFE35A5A))
            if (r.cut) Big(tr("Seguir")) { HistoryTrip.start(s.found, s.asked, memory, save) }
            else if (s.asked < s.found.tracks.size) Big(tr("Traer más"), main = false) { HistoryTrip.step = HistoryTrip.Ready(s.found) }
            Big(tr("Listo"), main = !r.cut) { HistoryTrip.step = HistoryTrip.Ask; onClose() }
        }
    }
}

private fun monthOf(at: Long) = java.text.SimpleDateFormat("LLLL yyyy", com.example.mussicbrave.Lang.locale).format(java.util.Date(at))
