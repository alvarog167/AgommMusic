package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Player
import com.agomm.music.PlayLog
import com.agomm.music.YearRecap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

private val es: Locale get() = com.agomm.music.Lang.locale
private val momentNames: List<String> get() = listOf(tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno"))
private val momentText: List<String> get() = listOf(
    tr("Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana."),
    tr("Las tardes son tuyas: es cuando más le das al play."),
    tr("Cuando cae el sol subes el volumen: escuchas sobre todo por la noche."),
    tr("De madrugada, cuando todos duermen, tú sigues escuchando.")
)

/** Colores de cada pantalla (fondo degradado que se funde al pasar). */
private val pageColors = listOf(
    Color(0xFF1ED760) to Color(0xFF1E3264),
    Color(0xFFFF4632) to Color(0xFF7A1E8C),
    Color(0xFF2D46B9) to Color(0xFF1ED760),
    Color(0xFFF59B23) to Color(0xFFAF2896),
    Color(0xFF8D67AB) to Color(0xFF148A08),
    Color(0xFFE8115B) to Color(0xFF1E3264),
    Color(0xFF27856A) to Color(0xFF509BF5),
    Color(0xFF0D1B4C) to Color(0xFF8D67AB),
    Color(0xFF1ED760) to Color(0xFF000000)
)
private const val PAGES = 9

/** El año que se enseña: en enero aún se ve el anterior. */
fun recapYear(): Int {
    val d = java.time.LocalDate.now()
    return if (d.monthValue == 1) d.year - 1 else d.year
}

/** "Tu 2026": pantallas animadas una tras otra, como el Wrapped de Spotify. */
@Composable
fun YearScreen() {
    val year = remember { recapYear() }
    val recap by produceState<YearRecap?>(null, PlayLog.version) {
        value = withContext(Dispatchers.IO) { YearRecap.compute(year, PlayLog.entries(0)) }
    }
    val r = recap
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            r == null -> Text(tr("Preparando tu año…"), color = TextSub, modifier = Modifier.align(Alignment.Center))
            r.isEmpty -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("Tu {0}", year), color = TextMain, fontSize = 56.sp, fontWeight = FontWeight.Black)
                Text(tr("Todavía no hay escuchas este año. Pon música y vuelve en un rato."), color = TextSub, modifier = Modifier.padding(top = 12.dp))
            }
            else -> Story(r)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 24.dp).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))
            .bounceClick { Nav.back() }, contentAlignment = Alignment.Center) {
            Icon(Ico.Close, tr("Cerrar"), tint = Color.White)
        }
    }
}

@Composable
private fun Story(r: YearRecap) {
    var page by remember { mutableStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    fun go(p: Int) { page = p.coerceIn(0, PAGES - 1) }
    LaunchedEffect(page, paused) {
        if (paused) return@LaunchedEffect
        if (page == PAGES - 1) { progress.snapTo(1f); return@LaunchedEffect }
        progress.snapTo(0f)
        progress.animateTo(1f, tween(9000, easing = LinearEasing))
        go(page + 1)
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val (c1, c2) = pageColors[page % pageColors.size]
    val a by animateColorAsState(c1, tween(700))
    val b by animateColorAsState(c2, tween(700))
    val inf = rememberInfiniteTransition()
    val drift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse))

    Box(
        Modifier.fillMaxSize()
            .focusRequester(focus).focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionRight, Key.Spacebar -> { go(page + 1); true }
                    Key.DirectionLeft -> { go(page - 1); true }
                    Key.Escape -> { Nav.back(); true }
                    Key.P -> { paused = !paused; true }
                    else -> false
                }
            }
    ) {
        // Fondo: degradado que se mueve despacio + dos manchas de luz
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.linearGradient(listOf(a, b), Offset(0f, size.height * drift), Offset(size.width, size.height * (1 - drift))))
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), Offset(size.width * (0.2f + 0.6f * drift), size.height * 0.25f), size.minDimension * 0.6f),
                size.minDimension * 0.6f, Offset(size.width * (0.2f + 0.6f * drift), size.height * 0.25f))
            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), Offset(size.width * (0.8f - 0.5f * drift), size.height * 0.85f), size.minDimension * 0.7f),
                size.minDimension * 0.7f, Offset(size.width * (0.8f - 0.5f * drift), size.height * 0.85f))
        }
        // Tocar a la izquierda = atrás, a la derecha = siguiente
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { go(page - 1) })
            Box(Modifier.weight(2f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { if (page < PAGES - 1) go(page + 1) })
        }
        AnimatedContent(page, Modifier.fillMaxSize(), transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(450, 120)) + scaleIn(tween(500, 120), 0.92f) + androidx.compose.animation.slideInHorizontally(tween(500, easing = FastOutSlowInEasing)) { it / 6 * dir }) togetherWith
                (fadeOut(tween(220)) + androidx.compose.animation.slideOutHorizontally(tween(300)) { -it / 8 * dir })
        }) { p ->
            Box(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 72.dp), contentAlignment = Alignment.Center) {
                when (p) {
                    0 -> PageIntro(r)
                    1 -> PageMinutes(r)
                    2 -> PageTopArtist(r)
                    3 -> PageTopArtists(r)
                    4 -> PageTopSong(r)
                    5 -> PageTopSongs(r)
                    6 -> PageMonths(r)
                    7 -> PageMoment(r)
                    else -> PageSummary(r) { go(0) }
                }
            }
        }
        // Barritas de progreso arriba (como las historias)
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(PAGES) { i ->
                val f = when { i < page -> 1f; i > page -> 0f; else -> progress.value }
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Color.White))
                }
            }
        }
        Text(if (paused) tr("En pausa · pulsa P para seguir") else tr("← →  para pasar · P para pausar"), color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).clickable { paused = !paused })
    }
}

/** Entra subiendo y apareciendo, con [delayMs] de retraso. */
@Composable
private fun Modifier.enter(delayMs: Int, dist: Float = 40f): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 120f)) }
    return graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1f - p.value) * dist; val s = 0.94f + 0.06f * p.value; scaleX = s; scaleY = s }
}

@Composable
private fun Big(text: String, size: Int = 64, modifier: Modifier = Modifier) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, lineHeight = (size * 1.05).sp, textAlign = TextAlign.Center, modifier = modifier)

@Composable
private fun Sub(text: String, modifier: Modifier = Modifier) =
    Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp, textAlign = TextAlign.Center, lineHeight = 28.sp, modifier = modifier.widthIn(max = 640.dp))

@Composable
private fun PageIntro(r: YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Sub(tr("AgommMusic presenta"), Modifier.enter(0))
    val inf = rememberInfiniteTransition()
    val pulse by inf.animateFloat(1f, 1.04f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    Big(tr("Tu {0}", r.year), 140, Modifier.enter(250, 80f).graphicsLayer { scaleX = pulse; scaleY = pulse })
    Sub(tr("Lo que más ha sonado en tu año, en el PC y en el móvil"), Modifier.enter(700))
}

@Composable
private fun PageMinutes(r: YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Sub(tr("Este año has escuchado"), Modifier.enter(0))
    val n = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(300); n.animateTo(r.minutes.toFloat(), tween(2200, easing = FastOutSlowInEasing)) }
    Big("%,d".format(es, n.value.toLong()), 120, Modifier.enter(200, 60f))
    Big(tr("minutos"), 44, Modifier.enter(400))
    val days = r.minutes / 1440.0
    Sub(
        (if (days >= 1) tr("Eso son %.1f días seguidos de música. ").format(es, days) else "") +
            tr("{0} escuchas de {1} canciones y {2} artistas.", r.plays, r.songsCount, r.artistsCount),
        Modifier.enter(1400)
    )
}

@Composable
private fun PageTopArtist(r: YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    val top = r.topArtists.firstOrNull() ?: return@Column Sub(tr("Sin artistas este año"))
    Sub(tr("Tu artista del año"), Modifier.enter(0))
    val inf = rememberInfiniteTransition()
    val rot by inf.animateFloat(-3f, 3f, infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    Thumb(top.third, Modifier.enter(200, 80f).graphicsLayer { rotationZ = rot }.size(260.dp), corner = 130.dp)
    Big(top.first, 64, Modifier.enter(600))
    Sub(tr("{0} minutos juntos", "%,d".format(es, top.second)), Modifier.enter(900))
}

@Composable
private fun PageTopArtists(r: YearRecap) = Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Big(tr("Tus artistas top"), 52, Modifier.enter(0).fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    r.topArtists.forEachIndexed { i, (name, min, cover) ->
        Row(Modifier.enter(250 + i * 180, 60f), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(56.dp))
            Thumb(cover, Modifier.size(64.dp), corner = 32.dp)
            Text(name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 18.dp))
            Text("${"%,d".format(es, min)} min", color = Color.White.copy(alpha = 0.8f), fontSize = 18.sp)
        }
    }
}

@Composable
private fun PageTopSong(r: YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    val (song, n) = r.topSongs.firstOrNull() ?: return@Column Sub(tr("Sin canciones este año"))
    Sub(tr("Tu canción del año"), Modifier.enter(0))
    val inf = rememberInfiniteTransition()
    val bob by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse))
    Thumb(song.thumbnailUrl, Modifier.enter(200, 80f).graphicsLayer { translationY = bob * -12f }.size(280.dp), corner = 16.dp)
    Big(song.title, 52, Modifier.enter(600))
    Sub(song.artist, Modifier.enter(800))
    Sub(tr("Sonó {0} {1}", n, if (n == 1) tr("vez") else tr("veces")), Modifier.enter(1100))
}

@Composable
private fun PageTopSongs(r: YearRecap) = Column(Modifier.widthIn(max = 760.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Big(tr("Tus canciones top"), 52, Modifier.enter(0).fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    r.topSongs.forEachIndexed { i, (s, n) ->
        Row(Modifier.enter(250 + i * 180, 60f), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(56.dp))
            Thumb(s.thumbnailUrl, Modifier.size(64.dp), corner = 8.dp)
            Column(Modifier.weight(1f).padding(start = 18.dp)) {
                Text(s.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("$n ${if (n == 1) tr("vez") else tr("veces")}", color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp)
        }
    }
}

@Composable
private fun PageMonths(r: YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    val best = r.months.indices.maxBy { r.months[it] }
    val monthName = java.time.Month.of(best + 1).getDisplayName(TextStyle.FULL, es)
    Sub(tr("Tu mes más musical fue"), Modifier.enter(0))
    Big(monthName.replaceFirstChar { it.uppercase() }, 80, Modifier.enter(200, 60f))
    val max = (r.months.maxOrNull() ?: 1L).coerceAtLeast(1L)
    Row(Modifier.enter(500).height(200.dp).widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        r.months.forEachIndexed { i, m ->
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(600L + i * 70); shown = true }
            val h by animateFloatAsState(if (shown) m.toFloat() / max else 0f, tween(900, easing = FastOutSlowInEasing))
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(Modifier.fillMaxWidth().fillMaxHeight((h * 0.85f).coerceAtLeast(0.02f)).clip(RoundedCornerShape(6.dp))
                    .background(if (i == best) Color.White else Color.White.copy(alpha = 0.35f)))
                Text(java.time.Month.of(i + 1).getDisplayName(TextStyle.NARROW, es).uppercase(), color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    r.bestDay?.let { d ->
        Sub(tr("Tu día récord: el {0} de {1}, con {2} minutos", d.dayOfMonth, d.month.getDisplayName(TextStyle.FULL, es), r.bestDayMinutes), Modifier.enter(1500))
    }
}

@Composable
private fun PageMoment(r: YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Sub(tr("Por cómo escuchas, eres"), Modifier.enter(0))
    Big(momentNames[r.moment].replaceFirstChar { it.uppercase() }, 84, Modifier.enter(250, 70f))
    Sub(momentText[r.moment], Modifier.enter(700))
    val max = (r.hours.maxOrNull() ?: 1L).coerceAtLeast(1L)
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(900); grow.animateTo(1f, tween(1200, easing = FastOutSlowInEasing)) }
    Canvas(Modifier.enter(900).width(640.dp).height(120.dp)) {
        val w = size.width / 24f
        r.hours.forEachIndexed { h, m ->
            val bh = size.height * (m.toFloat() / max) * grow.value
            drawRoundRect(Color.White.copy(alpha = if (h in listOf(6..11, 12..17, 18..23, 0..5)[r.moment]) 0.95f else 0.35f),
                Offset(h * w + w * 0.15f, size.height - bh), androidx.compose.ui.geometry.Size(w * 0.7f, bh), androidx.compose.ui.geometry.CornerRadius(4f))
        }
    }
    Text("0 h                                     12 h                                     23 h", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
}

@Composable
private fun PageSummary(r: YearRecap, again: () -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(48.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.enter(0, 60f).size(width = 360.dp, height = 640.dp).clip(RoundedCornerShape(20.dp))) { RecapCard(r) }
    val scope = rememberCoroutineScope()
    Column(Modifier.widthIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Big(tr("Así ha sonado tu {0}", r.year), 44, Modifier.enter(200))
        Sub(tr("Guarda tu tarjeta para compartirla o escucha tus canciones del año."), Modifier.enter(400))
        Spacer(Modifier.height(6.dp))
        YearButton(tr("▶  Escuchar Tus canciones de {0}", r.year), true, Modifier.enter(600)) {
            Player.play(r.playlist, source = tr("Tus canciones de {0}", r.year))
        }
        YearButton(tr("Guardar imagen"), false, Modifier.enter(750)) {
            scope.launch {
                val f = runCatching { saveCard(r) }.getOrNull()
                if (f == null) Nav.toast(tr("No se pudo guardar la imagen"))
                else {
                    Nav.toast(tr("Guardada en Imágenes: {0}", f.name))
                    runCatching { ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start() }
                }
            }
        }
        YearButton(tr("Volver a verlo"), false, Modifier.enter(900)) { again() }
    }
}

@Composable
private fun YearButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.bounceClick(0.95f, 1.03f, onClick).clip(RoundedCornerShape(50))
        .background(if (primary) Color.White else Color.White.copy(alpha = 0.15f)).padding(horizontal = 26.dp, vertical = 14.dp)) {
        Text(text, color = if (primary) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

/** La imagen que se guarda, tal cual queda. */
@Composable
private fun RecapCard(r: YearRecap) {
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, r) { value = ShareImages.year(r) }
    Box(Modifier.fillMaxSize().background(Color(0xFF17131F))) { image?.let { androidx.compose.foundation.Image(it, tr("Tu resumen de {0}", r.year), Modifier.fillMaxSize()) } }
}

/** Pinta la tarjeta a 1080×1920 y la guarda en Imágenes. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private suspend fun saveCard(r: YearRecap): File {
    val image = ShareImages.year(r) ?: error("sin imagen")
    return withContext(Dispatchers.IO) {
        val dir = File(System.getProperty("user.home"), "Pictures").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))
        File(dir, "AgommMusic-Mi-${r.year}.png").also { it.writeBytes(ShareImages.png(image)) }
    }
}
