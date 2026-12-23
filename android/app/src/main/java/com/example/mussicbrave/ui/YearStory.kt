package com.example.mussicbrave.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.CoverBackdrop
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.theme.AppFont
import com.example.mussicbrave.ui.theme.SpotifyGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.format.TextStyle
import java.util.Locale

private val es: Locale get() = com.example.mussicbrave.Lang.locale
internal val momentNames: List<String> get() = listOf(tr("de mañanas"), tr("de tardes"), tr("de noches"), tr("búho nocturno"))
private val momentText: List<String> get() = listOf(
    tr("Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana."),
    tr("Las tardes son tuyas: es cuando más le das al play."),
    tr("Cuando cae el sol subes el volumen: escuchas sobre todo por la noche."),
    tr("De madrugada, cuando todos duermen, tú sigues escuchando.")
)
private val Soft = Color.White.copy(alpha = 0.7f)
private const val PAGES = 9

internal fun nice(v: Int) = "%,d".format(es, v)
private fun monthNames(style: TextStyle) = (1..12).map { m -> java.time.Month.of(m).getDisplayName(style, es).replaceFirstChar { it.uppercase() }.removeSuffix(".") }
private fun times(n: Int) = "${nice(n)} ${if (n == 1) tr("vez") else tr("veces")}"

/** Los colores de una portada, quietos, y perdiéndose hacia el negro. */
@Composable
internal fun YearGlow(url: String?) {
    val still = remember { mutableStateOf(24_000L) }
    CoverBackdrop(url, still, Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.28f), 0.6f to Color.Black.copy(alpha = 0.52f), 1f to Color.Black.copy(alpha = 0.85f))))
}

/** «Tu <año>» a pantalla completa: toca a la derecha o a la izquierda para pasar, mantén para pausar. */
@Composable
fun YearStory(r: TasteEngine.YearRecap, first: Int = 0, onPlay: (List<Song>, Int, String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Con la letra del sistema muy grande, los titulares se saldrían
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.1f))) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (r.isEmpty) Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 28.dp)) {
                    Big(tr("Tu {0}", r.year), 64)
                    Sub(tr("Todavía no hay escuchas este año. Pon música y vuelve en un rato."), Modifier.padding(top = 12.dp))
                } else Story(r, first, onPlay, onDismiss)
                Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 26.dp, end = 16.dp).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).bounceClick(0.9f) { onDismiss() }, contentAlignment = Alignment.Center) {
                    Icon(Ico.Close, tr("Cerrar"), tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun Story(r: TasteEngine.YearRecap, first: Int, onPlay: (List<Song>, Int, String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var page by remember { mutableIntStateOf(first) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val covers by produceState(emptyList<ImageBitmap>(), r) { value = ShareCard.small(context, r.covers) }
    fun go(p: Int) { page = p.coerceIn(0, PAGES - 1) }
    LaunchedEffect(page) { progress.snapTo(if (page == PAGES - 1) 1f else 0f) }
    LaunchedEffect(page, paused) {
        if (paused || page == PAGES - 1) return@LaunchedEffect
        if (progress.value >= 1f) progress.snapTo(0f)
        progress.animateTo(1f, tween(((1f - progress.value) * 8000).toInt(), easing = LinearEasing))
        go(page + 1)
    }
    val song = r.stats.topSongs.firstOrNull(); val artist = r.stats.topArtists.firstOrNull()
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onPress = { paused = true; tryAwaitRelease(); paused = false },
                onTap = { o -> if (o.x < size.width / 3f) go(page - 1) else if (page < PAGES - 1) go(page + 1) }
            )
        }
    ) {
        // Cada pantalla, con los colores de la portada de la que habla
        YearGlow(when (page) { 0, 4, 8 -> null; 1 -> r.covers.getOrNull(2); 2 -> artist?.song?.thumbnailUrl; 3 -> r.stats.topArtists.getOrNull(1)?.song?.thumbnailUrl; 5 -> r.covers.getOrNull(1); 6 -> r.covers.getOrNull(3); else -> r.covers.getOrNull(4) } ?: song?.song?.thumbnailUrl)
        AnimatedContent(page, Modifier.fillMaxSize(), label = "page", transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(420, 140)) + slideInHorizontally(tween(520, easing = FastOutSlowInEasing)) { it / 12 * dir }) togetherWith fadeOut(tween(200))
        }) { p ->
            BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, top = 76.dp, bottom = 28.dp), contentAlignment = Alignment.CenterStart) {
                val w = maxWidth; val side = minOf(maxWidth * 0.8f, maxHeight * 0.42f)
                when (p) {
                    0 -> Intro(r, covers, w)
                    1 -> Minutes(r, w)
                    2 -> artist?.let { Hero(tr("Tu artista del año"), it.name, tr("{0} minutos juntos", nice(it.minutes)), it.song.thumbnailUrl, side, CircleShape) }
                    3 -> Tops(tr("Tus artistas"), r.stats.topArtists.map { Line(it.name, "", nice(it.minutes) + " min", it.song.thumbnailUrl) }, true)
                    4 -> song?.let { Hero(tr("Tu canción del año"), it.song.title, it.song.artist + "\n" + tr("Sonó {0} {1}", nice(it.plays), if (it.plays == 1) tr("vez") else tr("veces")), it.song.thumbnailUrl, side, RoundedCornerShape(24.dp)) }
                    5 -> Tops(tr("Tus canciones"), r.stats.topSongs.take(5).map { Line(it.song.title, it.song.artist, times(it.plays), it.song.thumbnailUrl) }, false)
                    6 -> Days(r, w, maxHeight)
                    7 -> Moment(r, side)
                    else -> Summary(r, covers, w, onPlay = { onPlay(r.playlist, 0, tr("Tus canciones de {0}", r.year)); onDismiss() }) { go(0) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(PAGES) { i ->
                Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(when { i < page -> 1f; i > page -> 0f; else -> progress.value }).fillMaxHeight().background(Color.White))
                }
            }
        }
    }
}

/** Entra subiendo un poco y apareciendo, con [delayMs] de retraso. */
@Composable
private fun Modifier.enter(delayMs: Int): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    return graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 28.dp.toPx() }
}

@Composable
private fun Big(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 3) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, lineHeight = (size * 1.04).sp, letterSpacing = (-size * 0.02).sp, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier)

@Composable
private fun Sub(text: String, modifier: Modifier = Modifier, strong: Boolean = false) =
    Text(text, color = if (strong) Color.White else Soft, fontSize = 17.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 24.sp, modifier = modifier)

/** Los nombres largos, más pequeños. */
private fun fit(t: String) = when { t.length <= 12 -> 52; t.length <= 22 -> 42; t.length <= 40 -> 34; else -> 28 }

@Composable
private fun Intro(r: TasteEngine.YearRecap, covers: List<ImageBitmap>, width: Dp) = Column {
    Big(tr("Tu año"), 44, Modifier.enter(0))
    CoverText("${r.year}", covers, with(LocalDensity.current) { (width / 2.6f).toSp() }, AppFont, Modifier.padding(top = 18.dp, bottom = 22.dp).enter(180), 3)
    Sub(tr("Lo que más ha sonado en tu año, en el móvil y en el PC"), Modifier.enter(500))
}

@Composable
private fun Minutes(r: TasteEngine.YearRecap, width: Dp) = Column {
    val n = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(200); n.animateTo(r.stats.minutes.toFloat(), tween(1700, easing = FastOutSlowInEasing)) }
    Sub(tr("Has escuchado"), Modifier.enter(0), strong = true)
    Big(nice(n.value.toInt()), (width.value / (nice(r.stats.minutes).length * 0.6f)).toInt().coerceIn(48, 120), Modifier.enter(120), 1)
    Big(tr("minutos de música"), 30, Modifier.enter(250))
    val days = r.stats.minutes / 1440.0
    if (days >= 1) Sub(tr("Eso son %.1f días seguidos de música. ").format(es, days).trim(), Modifier.padding(top = 12.dp).enter(500))
    Facts(r, Modifier.padding(top = 36.dp).enter(700))
}

@Composable
internal fun Facts(r: TasteEngine.YearRecap, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
    listOf(r.stats.plays to tr("escuchas"), r.stats.distinctSongs to tr("canciones"), r.stats.distinctArtists to tr("artistas")).forEach { (v, t) ->
        Column { Text(nice(v), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black); Text(t, color = Soft, fontSize = 13.sp) }
    }
}

/** El artista o la canción del año: su portada y el nombre en grande. */
@Composable
private fun Hero(label: String, name: String, detail: String, cover: String, side: Dp, shape: Shape) = Column {
    Artwork(hiResThumbnail(cover), Modifier.enter(150).size(side), shape, fallbackUrl = cover)
    Sub(label, Modifier.padding(top = 30.dp).enter(0), strong = true)
    Big(name, fit(name), Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
    Sub(detail, Modifier.enter(350))
}

private class Line(val title: String, val under: String, val value: String, val cover: String)

/** Los cinco primeros: el primero manda y los demás van detrás. */
@Composable
private fun Tops(title: String, rows: List<Line>, round: Boolean) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Big(title, 46, Modifier.padding(bottom = 14.dp).enter(0))
    rows.forEachIndexed { i, x ->
        Row(Modifier.fillMaxWidth().enter(120 + i * 110), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(96.dp), contentAlignment = Alignment.CenterStart) { Artwork(x.cover, Modifier.size(if (i == 0) 96.dp else 60.dp), if (round) CircleShape else RoundedCornerShape(if (i == 0) 16.dp else 10.dp)) }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(x.title, color = Color.White, fontSize = if (i == 0) 24.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOf(x.under, x.value).filter { it.isNotEmpty() }.joinToString(" · "), color = Soft, fontSize = if (i == 0) 15.sp else 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Days(r: TasteEngine.YearRecap, width: Dp, height: Dp) = Column(Modifier.fillMaxWidth()) {
    Sub(tr("Tu mes más musical fue"), Modifier.enter(0), strong = true)
    Big(monthNames(TextStyle.FULL)[r.months.indices.maxBy { r.months[it] }], 52, Modifier.padding(bottom = 22.dp).enter(120))
    DayGrid(r.year, r.days, SpotifyGreen, AppFont, false, monthNames(TextStyle.SHORT), Modifier.fillMaxWidth().height(minOf(width * 1.13f + 88.dp, height * 0.66f)).enter(250))
    r.bestDay?.let { d ->
        Row(Modifier.padding(top = 10.dp).enter(700), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(end = 12.dp).size(12.dp).clip(RoundedCornerShape(4.dp)).background(SpotifyGreen))
            Sub(tr("Tu día récord: el {0} de {1}, con {2} minutos", d.dayOfMonth, d.month.getDisplayName(TextStyle.FULL, es), nice(r.bestDayMinutes)))
        }
    }
}

@Composable
private fun Moment(r: TasteEngine.YearRecap, side: Dp) = Column {
    HourDial(r.hours.map { it.toLong() }, TasteEngine.dayParts[r.moment], SpotifyGreen, AppFont, Modifier.enter(150).size(side))
    Sub(tr("Por cómo escuchas, eres"), Modifier.padding(top = 32.dp).enter(0), strong = true)
    Big(momentNames[r.moment].replaceFirstChar { it.uppercase() }, 50, Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
    Sub(momentText[r.moment], Modifier.enter(350))
}

@Composable
private fun Summary(r: TasteEngine.YearRecap, covers: List<ImageBitmap>, width: Dp, onPlay: () -> Unit, again: () -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image by produceState<ImageBitmap?>(null, r) { value = ShareCard.year(context, r, nice(r.stats.minutes)) }
    CoverText("${r.year}", covers, with(LocalDensity.current) { (width / 5f).toSp() }, AppFont, Modifier.enter(0))
    Big(tr("Llévatelo contigo"), 30, Modifier.padding(top = 14.dp).enter(120))
    Box(Modifier.weight(1f).padding(vertical = 18.dp).enter(150), contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.08f))) {
            image?.let { Image(it, tr("Tu resumen de {0}", r.year), Modifier.fillMaxSize()) }
        }
    }
    YearButton(tr("Escuchar mis canciones"), true, Modifier.enter(350), onPlay)
    YearButton(tr("Compartir"), false, Modifier.padding(top = 10.dp).enter(450)) { scope.launch { ShareCard.shareYear(context, r, nice(r.stats.minutes), image) } }
    Text(tr("Volver a verlo"), color = Soft, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.enter(550).bounceClick(0.96f, again).padding(horizontal = 20.dp, vertical = 12.dp))
}

@Composable
private fun YearButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.fillMaxWidth().bounceClick(0.96f, onClick).clip(RoundedCornerShape(50)).background(if (primary) SpotifyGreen else Color.White.copy(alpha = 0.14f)).padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (primary) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
