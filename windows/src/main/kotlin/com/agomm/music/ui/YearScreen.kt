package com.agomm.music.ui

import com.agomm.music.PlayLog
import com.agomm.music.Player
import com.agomm.music.YearRecap
import com.agomm.music.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

private val es: Locale get() = com.agomm.music.Lang.locale
internal val momentNames: List<String> get() = listOf(tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno"))
private val momentText: List<String> get() = listOf(
    tr("Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana."),
    tr("Las tardes son tuyas: es cuando más le das al play."),
    tr("Cuando cae el sol subes el volumen: escuchas sobre todo por la noche."),
    tr("De madrugada, cuando todos duermen, tú sigues escuchando.")
)
private val Soft = Color.White.copy(alpha = 0.7f)
private const val PAGES = 9

internal fun nice(v: Long) = "%,d".format(es, v)
internal fun monthNames(style: TextStyle) = (1..12).map { m -> java.time.Month.of(m).getDisplayName(style, es).replaceFirstChar { it.uppercase() }.removeSuffix(".") }

/** Las portadas de lo más escuchado, listas para pintar el número del año. */
@Composable
internal fun yearCovers(r: YearRecap?): List<ImageBitmap> {
    val l by produceState(emptyList<ImageBitmap>(), r?.covers) { value = r?.let { ShareImages.covers(it.covers) }.orEmpty() }
    return l
}

/** Los colores de una portada, quietos, y perdiéndose hacia el negro. */
@Composable
internal fun YearGlow(url: String?) {
    val still = remember { mutableStateOf(24_000L) }
    CoverBackdrop(url, still, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.28f), 0.6f to Color.Black.copy(alpha = 0.52f), 1f to Color.Black.copy(alpha = 0.85f))))
}

/** «Tu <año>»: el que se haya elegido en «Tu resumen» o, si no, el que toca por la fecha. */
@Composable
fun YearScreen() {
    val year = remember { Nav.year ?: YearRecap.current() }
    val first = remember { Nav.yearPage }
    val recap by produceState<YearRecap?>(null, PlayLog.version) { value = withContext(Dispatchers.IO) { YearRecap.compute(year, PlayLog.entries(0)) } }
    val r = recap
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            r == null -> Text(tr("Preparando tu año…"), color = TextSub, modifier = Modifier.align(Alignment.Center))
            r.isEmpty -> Column(Modifier.align(Alignment.CenterStart).padding(start = 72.dp)) {
                Text(tr("Tu {0}", year), color = TextMain, fontSize = 72.sp, fontWeight = FontWeight.Black)
                Text(tr("Todavía no hay escuchas este año. Pon música y vuelve en un rato."), color = TextSub, fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp))
            }
            else -> Story(r, first)
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 24.dp).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).bounceClick { Nav.back() }, contentAlignment = Alignment.Center) {
            Icon(Ico.Close, tr("Cerrar"), tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Story(r: YearRecap, first: Int) {
    var page by remember { mutableStateOf(first) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    val covers = yearCovers(r)
    fun go(p: Int) { page = p.coerceIn(0, PAGES - 1) }
    LaunchedEffect(page) { progress.snapTo(if (page == PAGES - 1) 1f else 0f) }
    LaunchedEffect(page, paused) {
        if (paused || page == PAGES - 1) return@LaunchedEffect
        if (progress.value >= 1f) progress.snapTo(0f)
        progress.animateTo(1f, tween(((1f - progress.value) * 9000).toInt(), easing = LinearEasing))
        go(page + 1)
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val artist = r.topArtists.firstOrNull()?.third; val song = r.topSongs.firstOrNull()?.first?.thumbnailUrl
    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable().onKeyEvent { e ->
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
        // Cada pantalla, con los colores de la portada de la que habla
        YearGlow(when (page) { 0, 8 -> song; 1 -> r.covers.getOrNull(2); 2 -> artist; 3 -> r.topArtists.getOrNull(1)?.third; 4 -> song; 5 -> r.covers.getOrNull(1); 6 -> r.covers.getOrNull(3); else -> r.covers.getOrNull(4) } ?: song)
        // Tocar a la izquierda = atrás, a la derecha = siguiente
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { go(page - 1) })
            Box(Modifier.weight(2f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { go(page + 1) })
        }
        AnimatedContent(page, Modifier.fillMaxSize(), transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(420, 140)) + slideInHorizontally(tween(520, easing = FastOutSlowInEasing)) { it / 12 * dir }) togetherWith fadeOut(tween(200))
        }) { p ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(start = 72.dp, end = 72.dp, top = 64.dp, bottom = 56.dp), contentAlignment = Alignment.CenterStart) {
                val side = minOf(maxWidth * 0.42f, maxHeight * 0.8f)
                when (p) {
                    0 -> Intro(r, covers, maxWidth)
                    1 -> Minutes(r)
                    2 -> r.topArtists.firstOrNull()?.let { (name, min, cover) -> Hero(tr("Tu artista del año"), name, tr("{0} minutos juntos", nice(min)), cover, side, side / 2) }
                    3 -> Tops(tr("Tus artistas"), r.topArtists.map { Row3(it.first, "", nice(it.second) + " min", it.third) }, true)
                    4 -> r.topSongs.firstOrNull()?.let { (s, n) -> Hero(tr("Tu canción del año"), s.title, s.artist + "\n" + tr("Sonó {0} {1}", nice(n.toLong()), if (n == 1) tr("vez") else tr("veces")), s.thumbnailUrl, side, 28.dp) }
                    5 -> Tops(tr("Tus canciones"), r.topSongs.take(5).map { (s, n) -> Row3(s.title, s.artist, "$n ${if (n == 1) tr("vez") else tr("veces")}", s.thumbnailUrl) }, false)
                    6 -> Days(r)
                    7 -> Moment(r, side)
                    else -> Summary(r, covers) { go(0) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(PAGES) { i ->
                Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(when { i < page -> 1f; i > page -> 0f; else -> progress.value }).fillMaxHeight().background(Color.White))
                }
            }
        }
        Text(if (paused) tr("En pausa · pulsa P para seguir") else tr("← →  para pasar · P para pausar"), color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 72.dp, bottom = 22.dp).clickable { paused = !paused })
    }
}

/** Entra subiendo un poco y apareciendo, con [delayMs] de retraso. */
@Composable
private fun Modifier.enter(delayMs: Int): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    return graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 28f }
}

@Composable
private fun Big(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 3) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, lineHeight = (size * 1.04).sp, letterSpacing = (-size * 0.02).sp, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier)

@Composable
private fun Sub(text: String, modifier: Modifier = Modifier, strong: Boolean = false) =
    Text(text, color = if (strong) Color.White else Soft, fontSize = 21.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 30.sp, modifier = modifier.widthIn(max = 620.dp))

/** Los nombres largos, más pequeños. */
private fun fit(t: String) = when { t.length <= 12 -> 84; t.length <= 22 -> 66; t.length <= 40 -> 52; else -> 42 }

@Composable
private fun Intro(r: YearRecap, covers: List<ImageBitmap>, width: Dp) = Column {
    Big(tr("Tu año"), 60, Modifier.enter(0))
    CoverText("${r.year}", covers, minOf(width.value * 0.4f, 430f).sp, Figtree, Modifier.padding(top = 26.dp, bottom = 30.dp).enter(180), 3)
    Sub(tr("Lo que más ha sonado en tu año, en el PC y en el móvil"), Modifier.enter(500))
}

@Composable
private fun Minutes(r: YearRecap) = Column {
    val n = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(200); n.animateTo(r.minutes.toFloat(), tween(1700, easing = FastOutSlowInEasing)) }
    Sub(tr("Has escuchado"), Modifier.enter(0), strong = true)
    Big(nice(n.value.toLong()), 190, Modifier.enter(120), 1)
    Big(tr("minutos de música"), 44, Modifier.enter(250))
    val days = r.minutes / 1440.0
    if (days >= 1) Sub(tr("Eso son %.1f días seguidos de música. ").format(es, days).trim(), Modifier.padding(top = 14.dp).enter(500))
    Facts(r, Modifier.padding(top = 46.dp).enter(700))
}

@Composable
internal fun Facts(r: YearRecap, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(44.dp)) {
    listOf(r.plays to tr("escuchas"), r.songsCount to tr("canciones"), r.artistsCount to tr("artistas")).forEach { (v, t) ->
        Column { Text(nice(v.toLong()), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black); Text(t, color = Soft, fontSize = 15.sp) }
    }
}

/** El artista o la canción del año: el nombre en grande y su portada al lado. */
@Composable
private fun Hero(label: String, name: String, detail: String, cover: String, side: Dp, corner: Dp) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 48.dp)) {
        Sub(label, Modifier.enter(0), strong = true)
        Big(name, fit(name), Modifier.padding(top = 10.dp, bottom = 18.dp).enter(150))
        Sub(detail, Modifier.enter(350))
    }
    Thumb(cover.replace("hqdefault", "sddefault"), Modifier.enter(200).size(side), corner)
}

private class Row3(val title: String, val under: String, val value: String, val cover: String)

/** Los cinco primeros: el primero manda y los demás van detrás. */
@Composable
private fun Tops(title: String, rows: List<Row3>, round: Boolean) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Big(title, 72, Modifier.weight(0.8f).padding(end = 32.dp).enter(0))
    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        rows.forEachIndexed { i, x ->
            val side = if (i == 0) 116.dp else 68.dp
            Row(Modifier.fillMaxWidth().enter(120 + i * 110), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(116.dp), contentAlignment = Alignment.CenterEnd) { Thumb(x.cover, Modifier.size(side), if (round) side / 2 else if (i == 0) 18.dp else 12.dp) }
                Column(Modifier.weight(1f).padding(horizontal = 22.dp)) {
                    Text(x.title, color = Color.White, fontSize = if (i == 0) 32.sp else 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (x.under.isNotEmpty()) Text(x.under, color = Soft, fontSize = if (i == 0) 17.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(x.value, color = Soft, fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun Days(r: YearRecap) = Column(Modifier.fillMaxWidth()) {
    Sub(tr("Tu mes más musical fue"), Modifier.enter(0), strong = true)
    Big(monthNames(TextStyle.FULL)[r.months.indices.maxBy { r.months[it] }], 92, Modifier.padding(bottom = 34.dp).enter(120))
    DayGrid(r.year, r.days, Green, Figtree, true, monthNames(TextStyle.SHORT), Modifier.fillMaxWidth().height(190.dp).enter(250))
    r.bestDay?.let { d ->
        Row(Modifier.padding(top = 26.dp).enter(700), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(end = 12.dp).size(14.dp).clip(RoundedCornerShape(4.dp)).background(Green))
            Sub(tr("Tu día récord: el {0} de {1}, con {2} minutos", d.dayOfMonth, d.month.getDisplayName(TextStyle.FULL, es), nice(r.bestDayMinutes)))
        }
    }
}

@Composable
private fun Moment(r: YearRecap, side: Dp) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 48.dp)) {
        Sub(tr("Por cómo escuchas, eres"), Modifier.enter(0), strong = true)
        Big(momentNames[r.moment].replaceFirstChar { it.uppercase() }, 84, Modifier.padding(top = 10.dp, bottom = 18.dp).enter(150))
        Sub(momentText[r.moment], Modifier.enter(350))
    }
    HourDial(r.hours, YearRecap.parts[r.moment], Green, Figtree, Modifier.enter(200).size(side))
}

@Composable
private fun Summary(r: YearRecap, covers: List<ImageBitmap>, again: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(56.dp), Alignment.CenterVertically) {
    val scope = rememberCoroutineScope()
    val image by produceState<ImageBitmap?>(null, r) { value = ShareImages.year(r) }
    Column(Modifier.weight(1f)) {
        CoverText("${r.year}", covers, 150.sp, Figtree, Modifier.enter(0))
        Big(tr("Llévatelo contigo"), 52, Modifier.padding(top = 22.dp).enter(120))
        Sub(tr("Guarda tu tarjeta para compartirla o escucha tus canciones del año."), Modifier.padding(top = 10.dp, bottom = 30.dp).enter(250))
        Row(Modifier.enter(400), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YearButton(tr("Escuchar mis canciones"), true) { Player.play(r.playlist, source = tr("Tus canciones de {0}", r.year)) }
            YearButton(tr("Guardar imagen"), false) {
                scope.launch {
                    val f = runCatching { saveCard(r) }.getOrNull()
                    if (f == null) Nav.toast(tr("No se pudo guardar la imagen"))
                    else {
                        Nav.toast(tr("Guardada en Imágenes: {0}", f.name))
                        runCatching { ProcessBuilder("explorer.exe", "/select,", f.absolutePath).start() }
                    }
                }
            }
        }
        Text(tr("Volver a verlo"), color = Soft, fontSize = 15.sp, modifier = Modifier.padding(top = 18.dp).enter(500).clip(RoundedCornerShape(50)).clickable(onClick = again).padding(horizontal = 4.dp, vertical = 8.dp))
    }
    BoxWithConstraints(Modifier.enter(150)) {
        val h = minOf(maxHeight, 620.dp)
        Box(Modifier.size(h * 9 / 16, h).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.08f))) {
            image?.let { androidx.compose.foundation.Image(it, tr("Tu resumen de {0}", r.year), Modifier.fillMaxSize()) }
        }
    }
}

@Composable
private fun YearButton(text: String, primary: Boolean, onClick: () -> Unit) =
    Box(Modifier.bounceClick(0.96f, 1.02f, onClick).clip(RoundedCornerShape(50)).background(if (primary) Green else Color.White.copy(alpha = 0.14f)).padding(horizontal = 28.dp, vertical = 15.dp)) {
        Text(text, color = if (primary) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }

/** Pinta la tarjeta a 1080×1920 y la guarda en Imágenes. */
private suspend fun saveCard(r: YearRecap): File {
    val image = ShareImages.year(r) ?: error("sin imagen")
    return withContext(Dispatchers.IO) {
        val dir = File(System.getProperty("user.home"), "Pictures").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))
        File(dir, "AgommMusic-Mi-${r.year}.png").also { it.writeBytes(ShareImages.png(image)) }
    }
}
