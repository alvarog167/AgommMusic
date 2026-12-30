package com.example.mussicbrave.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Song
import com.example.mussicbrave.Tasting
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.absoluteValue

/*
 * La pantalla de «Descubre deslizando». La música, con el reproductor de «Tu año» (YearSound): no toca la cola ni cuenta como escucha.
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 */

/** Lo que se puede hacer con cada canción. */
class TastingActs(val liked: (Song) -> Boolean, val like: (Song) -> Unit, val add: (Song) -> Unit, val whole: (Song) -> Unit, val hide: (Song) -> Unit, val close: () -> Unit)

private val Faint = Color.White.copy(alpha = 0.6f)

/** [online]: si hay internet; se mira de fondo. [inside]: lo que hay que dejar libre alrededor, hasta donde sí llega el color. [cover]: cómo se pinta una portada. [tint]: su color. [paused]: se ha tocado la portada, o ha entrado una llamada. */
@Composable
fun TastingStage(t: Tasting, online: () -> Boolean, pager: PagerState, sound: YearSound, paused: Boolean, onPause: (Boolean) -> Unit, accent: Color, cover: @Composable (Song, Modifier) -> Unit, tint: @Composable (Song) -> Color, acts: TastingActs, modifier: Modifier = Modifier, inside: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var left by remember { mutableFloatStateOf(0f) }
    var mute by remember { mutableIntStateOf(0) }
    val stopped by rememberUpdatedState(paused)
    val now = t.songs.getOrNull(pager.settledPage)
    LaunchedEffect(Unit) { t.fill(0) }
    var off by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { off = !withContext(Dispatchers.IO) { online() }; delay(if (off) 2_000 else 8_000) } }
    LaunchedEffect(pager.settledPage, now?.id) {
        val s = now ?: return@LaunchedEffect
        val at = pager.settledPage
        left = 0f; onPause(false)
        scope.launch { t.fill(at) }
        suspend fun on() { if (at + 1 < pager.pageCount) pager.animateScrollToPage(at + 1, animationSpec = tween(520)) }
        fun plays() = sound.song?.id == s.id
        while (true) {
            sound.play(s, t.songs.drop(at + 1).take(2))
            withTimeoutOrNull(14_000) { snapshotFlow { plays() || off }.first { it } }
            if (plays()) break
            // Sin internet se espera en esta y sigue sola cuando vuelve; con él, una que no suena se pasa
            if (off) { snapshotFlow { plays() || !off }.first { it }; if (plays()) break else continue }
            if (++mute < 3) on()
            return@LaunchedEffect
        }
        mute = 0; t.seen(s)
        var spent = 0L
        while (spent < Tasting.SPAN) { delay(50); if (!stopped && !pager.isScrollInProgress) spent += 50; left = spent / Tasting.SPAN.toFloat() }
        on()
    }
    val color by animateColorAsState(t.songs.getOrNull(pager.currentPage)?.let { tint(it) } ?: Color(0xFF202020), tween(600), label = "color")
    Box(modifier.background(Color(0xFF0B0B0B)).drawBehind { drawRect(Brush.verticalGradient(0f to color.copy(alpha = 0.55f), 0.62f to color.copy(alpha = 0.12f), 1f to Color.Transparent)) }.then(inside)) {
        if (t.songs.isEmpty()) Text(
            if (t.loading) tr("Buscando música nueva para ti…") else tr("Ahora mismo no hay canciones nuevas. Mira si tienes internet o escucha un poco más de música."),
            color = Faint, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(horizontal = 40.dp)
        )
        else VerticalPager(pager, Modifier.fillMaxSize(), key = { t.songs.getOrNull(it)?.id ?: "p$it" }) { i ->
            val s = t.songs.getOrNull(i) ?: return@VerticalPager
            BoxWithConstraints(Modifier.fillMaxSize().padding(top = 58.dp, bottom = 22.dp)) {
                val side = minOf(maxWidth * 0.8f, maxHeight - 290.dp, 420.dp).coerceAtLeast(140.dp)
                Column(
                    Modifier.fillMaxSize().graphicsLayer { val off = ((pager.currentPage - i) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f); alpha = 1f - 0.5f * off; scaleX = 1f - 0.08f * off; scaleY = scaleX },
                    Arrangement.Center, Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(side).clip(RoundedCornerShape(18.dp)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = if (paused) tr("Reproducir") else tr("Pausar"), role = Role.Button) { if (i == pager.settledPage) onPause(!paused) }, Alignment.Center) {
                        cover(s, Modifier.fillMaxSize())
                        if (paused && i == pager.settledPage) Box(Modifier.size(76.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)), Alignment.Center) { Icon(Ico.PlayArrow, null, tint = Color.White, modifier = Modifier.size(38.dp)) }
                    }
                    Text(s.title, color = Color.White, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 22.dp))
                    Text(s.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 3.dp))
                    Box(Modifier.padding(horizontal = 28.dp).height(56.dp), Alignment.Center) {
                        if (i == pager.settledPage) Text(sound.line, color = Faint, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        val liked = acts.liked(s)
                        Round(Ico.Block, tr("No me interesa"), 50.dp) { acts.hide(s); scope.launch { if (i + 1 < pager.pageCount) pager.animateScrollToPage(i + 1) } }
                        Round(Ico.PlaylistAdd, tr("Añadir a una playlist"), 50.dp) { onPause(true); acts.add(s) }
                        Round(if (liked) Ico.Favorite else Ico.FavoriteBorder, if (liked) tr("Quitar de Tus me gusta") else tr("Añadir a Tus me gusta"), 68.dp, if (liked) accent else Color.White) { acts.like(s); t.like(s, !liked) }
                        Round(Ico.MusicNote, tr("Escuchar entera"), 50.dp) { acts.whole(s) }
                        Round(Ico.KeyboardArrowDown, tr("Siguiente"), 50.dp) { scope.launch { if (i + 1 < pager.pageCount) pager.animateScrollToPage(i + 1) } }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Descubre deslizando"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (mute >= 3 || (off && now != null && sound.song?.id != now.id)) Text(tr("No se puede escuchar nada. Mira si tienes internet."), color = Faint, fontSize = 13.sp)
            }
            Round(Ico.Close, tr("Cerrar"), 44.dp, onClick = acts.close)
        }
        if (t.songs.isNotEmpty()) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
            // Se pinta aparte: así cada paso no rehace la pantalla
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.White.copy(alpha = 0.7f), size = size.copy(width = size.width * left)) })
        }
    }
}

@Composable
private fun Round(icon: ImageVector, text: String, size: Dp, tint: Color = Color.White, onClick: () -> Unit) =
    Box(Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).clickable(role = Role.Button, onClickLabel = text, onClick = onClick), Alignment.Center) { Icon(icon, text, tint = tint, modifier = Modifier.size(size * 0.46f)) }
