package com.example.mussicbrave.ui

import com.example.mussicbrave.Song
import com.example.mussicbrave.YearTale
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Las pantallas de «Tu año».
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 */

/** Lo que cada app pone a su manera. [wide]: apaisado (PC). [end]: la última pantalla, con la tarjeta y los botones. */
internal class YearKit(
    val wide: Boolean, val font: FontFamily, val accent: Color, val locale: Locale,
    val cover: @Composable (url: String, modifier: Modifier, shape: Shape) -> Unit,
    val moving: @Composable (url: String) -> Unit,
    val glow: @Composable (url: String?) -> Unit,
    val click: @Composable (Modifier, () -> Unit) -> Modifier,
    val end: @Composable (width: Dp, again: () -> Unit) -> Unit
)

internal enum class YearPage(val ms: Int) { INTRO(8000), MINUTES(9500), RHYTHM(9500), MONTHS(11000), FOUND(11000), ARTISTS(10000), ARTIST(13000), COUNT(22000), GUESS(15000), SONG(16000), LOOP(11000), DAYS(9500), MOMENT(10000), YOU(11000), END(0) }

private val LocalKit = staticCompositionLocalOf<YearKit> { error("sin YearKit") }
private val Soft = Color.White.copy(alpha = 0.7f)
private const val COUNTED = 4

internal fun yearPages(t: YearTale): List<YearPage> = YearPage.entries.filter {
    when (it) {
        YearPage.RHYTHM -> (t.streak?.days ?: 0) >= 2
        YearPage.MONTHS -> t.monthly.count { m -> m != null } >= 3
        YearPage.FOUND -> t.found != null
        YearPage.ARTISTS -> t.topArtists.size >= 2
        YearPage.ARTIST -> t.topArtists.isNotEmpty()
        YearPage.COUNT -> t.topSongs.size > COUNTED
        YearPage.GUESS -> t.guess.isNotEmpty()
        YearPage.LOOP -> t.loop != null
        else -> true
    }
}

/** Lo que suena en cada pantalla. En la cuenta atrás, una por puesto: de la quinta a la segunda. */
private fun YearTale.songsOn(p: YearPage): List<Song> = when (p) {
    YearPage.INTRO, YearPage.MINUTES -> listOfNotNull(introSong)
    YearPage.RHYTHM -> listOfNotNull(rhythmSong)
    YearPage.MONTHS -> listOfNotNull(monthsSong)
    YearPage.FOUND -> listOfNotNull(found?.star?.song)
    YearPage.ARTISTS -> listOfNotNull(artistsSong)
    YearPage.ARTIST -> listOfNotNull(artistSong)
    YearPage.COUNT -> (COUNTED downTo 1).map { topSongs[it].first }
    YearPage.GUESS, YearPage.SONG, YearPage.END -> listOfNotNull(topSongs.firstOrNull()?.first)
    YearPage.LOOP -> listOfNotNull(loop?.song)
    YearPage.DAYS -> listOfNotNull(daySong)
    YearPage.MOMENT -> listOfNotNull(momentSong)
    YearPage.YOU -> listOfNotNull(youSong)
}

/** Por dónde va la historia. La mueven los toques (Android) o el ratón y las teclas (PC). */
internal class YearWalk(val tale: YearTale, first: Int) {
    val pages = yearPages(tale)
    init { YearSound.story = java.lang.ref.WeakReference(this) }
    var page by mutableStateOf(first.coerceIn(0, pages.lastIndex))
    var paused by mutableStateOf(false)
    /** Adivinar la canción: la que se ha tocado, y si ya se ha dicho cuál era. */
    var picked by mutableStateOf<String?>(null)
    var told by mutableStateOf(false)
    val now get() = pages[page]
    fun go(p: Int) { page = p.coerceIn(0, pages.lastIndex) }
    fun next() = go(page + 1)
    fun back() = go(page - 1)
}

/** Toda la historia, menos los botones de cada app. [sound] null: sin música (en un Jam, o sonando en otro aparato). */
@Composable
internal fun YearStage(w: YearWalk, covers: List<ImageBitmap>, sound: YearSound?, kit: YearKit, modifier: Modifier = Modifier) = CompositionLocalProvider(LocalKit provides kit) {
    val t = w.tale
    val progress = remember { Animatable(0f) }
    LaunchedEffect(w.page) { progress.snapTo(if (w.now.ms == 0) 1f else 0f) }
    LaunchedEffect(w.page, w.paused) {
        val ms = w.now.ms
        if (w.paused || ms == 0) return@LaunchedEffect
        if (progress.value >= 1f) progress.snapTo(0f)
        progress.animateTo(1f, tween(((1f - progress.value) * ms).toInt(), easing = LinearEasing))
        if (w.now == YearPage.GUESS && !w.told) { w.told = true; delay(2200) }
        w.next()
    }
    // En la cuenta atrás, el puesto por el que va
    val step by remember { derivedStateOf { if (w.now == YearPage.COUNT) (progress.value * COUNTED).toInt().coerceAtMost(COUNTED - 1) else 0 } }
    LaunchedEffect(sound, w.page, step) {
        if (sound == null) return@LaunchedEffect
        delay(220) // al pasar deprisa no se busca nada
        val here = t.songsOn(w.now)
        sound.play(here.getOrNull(step) ?: here.lastOrNull(), here.drop(step + 1) + w.pages.drop(w.page + 1).take(3).flatMap(t::songsOn))
    }
    LaunchedEffect(sound, w.paused) { sound?.pause(w.paused) }
    val top = t.topSongs.firstOrNull()?.first?.thumbnailUrl
    Box(modifier.fillMaxSize()) {
        // Cada pantalla, con los colores de la portada de la que habla (la del año no se adelanta)
        kit.glow(when (w.now) {
            YearPage.GUESS -> if (w.told) top else t.covers.getOrNull(3)
            YearPage.ARTIST -> t.topArtists.firstOrNull()?.song?.thumbnailUrl
            else -> t.songsOn(w.now).let { it.getOrNull(step) ?: it.lastOrNull() }?.thumbnailUrl
        } ?: top)
        AnimatedContent(w.page, Modifier.fillMaxSize(), label = "year", transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(420, 140)) + slideInHorizontally(tween(560, easing = FastOutSlowInEasing)) { it / 10 * dir } + scaleIn(tween(560, easing = FastOutSlowInEasing), 0.96f)) togetherWith (fadeOut(tween(220)) + scaleOut(tween(320), 1.04f))
        }) { i ->
            val p = w.pages[i]
            if (p == YearPage.INTRO) CoverWall(covers)
            val pad = if (kit.wide) PaddingValues(start = 72.dp, end = 72.dp, top = 64.dp, bottom = 56.dp) else PaddingValues(start = 28.dp, end = 28.dp, top = 76.dp, bottom = 52.dp)
            BoxWithConstraints(Modifier.fillMaxSize().then(if (kit.wide) Modifier else Modifier.windowInsetsPadding(WindowInsets.systemBars)).padding(pad), contentAlignment = Alignment.CenterStart) {
                val side = if (kit.wide) minOf(maxWidth * 0.42f, maxHeight * 0.8f) else minOf(maxWidth * 0.8f, maxHeight * 0.42f)
                val width = maxWidth; val height = maxHeight
                when (p) {
                    YearPage.INTRO -> Intro(t, covers, width)
                    YearPage.MINUTES -> Minutes(t, width)
                    YearPage.RHYTHM -> Rhythm(t, side)
                    YearPage.MONTHS -> Months(t)
                    YearPage.FOUND -> t.found?.let { f -> Hero(tr("Tu descubrimiento del año"), f.star.name, tr("Llegó el {0} y ya lleváis {1} minutos juntos", date(f.since), nice(f.star.minutes)), f.star.song.thumbnailUrl, side, true) }
                    YearPage.ARTISTS -> Tops(tr("Tus artistas"), t.topArtists.take(5))
                    YearPage.ARTIST -> t.topArtists.firstOrNull()?.let { a ->
                        Hero(tr("Tu artista del año"), a.name, tr("{0} minutos juntos", nice(a.minutes)), a.song.thumbnailUrl, side, true) {
                            t.bond?.let { b -> Figures(listOf("${b.percent} %" to tr("de tu música"), nice(b.songs.toLong()) to if (b.songs == 1) tr("canción") else tr("canciones"), nice(b.plays.toLong()) to tr("escuchas"))) }
                        }
                    }
                    YearPage.COUNT -> Countdown(t, if (p == w.now) step else COUNTED - 1, side)
                    YearPage.GUESS -> Guess(w, width, height)
                    YearPage.SONG -> t.topSongs.firstOrNull()?.let { (s, n) -> TheSong(s, n, sound, side) }
                    YearPage.LOOP -> t.loop?.let { InLoop(it, side) }
                    YearPage.DAYS -> Days(t, width, height)
                    YearPage.MOMENT -> Moment(t, side)
                    YearPage.YOU -> You(t, side)
                    YearPage.END -> kit.end(width) { w.picked = null; w.told = false; w.go(0) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().then(if (kit.wide) Modifier else Modifier.statusBarsPadding()).padding(horizontal = if (kit.wide) 24.dp else 16.dp, vertical = if (kit.wide) 14.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(w.pages.size) { i ->
                Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(when { i < w.page -> 1f; i > w.page -> 0f; else -> progress.value }).fillMaxHeight().background(Color.White))
                }
            }
        }
        // Qué suena (al adivinar no se dice)
        if (sound != null && w.now != YearPage.END) Crossfade(sound.song.takeIf { !sound.muted && !(w.now == YearPage.GUESS && !w.told) }, Modifier.align(if (kit.wide) Alignment.BottomEnd else Alignment.BottomStart).then(if (kit.wide) Modifier else Modifier.navigationBarsPadding()).padding(start = 28.dp, end = if (kit.wide) 72.dp else 28.dp, bottom = 20.dp), tween(500), label = "song") { s ->
            if (s != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ico.MusicNote, null, tint = Soft, modifier = Modifier.size(15.dp))
                Text("${s.title} · ${s.artist}", color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 7.dp).widthIn(max = 420.dp))
            }
        }
    }
}

// ------------------------------------------------------------------ Piezas

/** Entra subiendo un poco y apareciendo, con [delayMs] de retraso. */
@Composable
internal fun Modifier.enter(delayMs: Int): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    return graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 28.dp.toPx() }
}

/** Entra creciendo, como si cayera en su sitio. */
@Composable
private fun Modifier.pop(delayMs: Int): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, androidx.compose.animation.core.spring(0.62f, 260f)) }
    return graphicsLayer { alpha = p.value.coerceIn(0f, 1f); scaleX = 0.7f + 0.3f * p.value; scaleY = scaleX }
}

@Composable
private fun size(phone: Int, pc: Int) = if (LocalKit.current.wide) pc else phone

@Composable
internal fun YearBig(text: String, size: Int, modifier: Modifier = Modifier, lines: Int = 3, align: TextAlign = TextAlign.Start) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, lineHeight = (size * 1.04).sp, letterSpacing = (-size * 0.02).sp, maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = modifier)

@Composable
internal fun YearSub(text: String, modifier: Modifier = Modifier, strong: Boolean = false, wide: Boolean = LocalKit.current.wide) =
    Text(text, color = if (strong) Color.White else Soft, fontSize = if (wide) 21.sp else 17.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal, lineHeight = if (wide) 30.sp else 24.sp, modifier = modifier.widthIn(max = 620.dp))

/** Los nombres largos, más pequeños. */
@Composable
private fun fit(t: String) = when { t.length <= 12 -> size(52, 84); t.length <= 22 -> size(42, 66); t.length <= 40 -> size(34, 52); else -> size(28, 42) }

@Composable
private fun date(d: LocalDate) = tr("{0} de {1}", d.dayOfMonth, d.month.getDisplayName(TextStyle.FULL, LocalKit.current.locale))

private fun monthsIn(l: Locale, style: TextStyle) = (1..12).map { m -> java.time.Month.of(m).getDisplayName(style, l).replaceFirstChar { it.uppercase() }.removeSuffix(".") }
private fun times(n: Int) = "${nice(n.toLong())} ${if (n == 1) tr("vez") else tr("veces")}"

/** El dibujo y lo que dice: al lado en el PC, encima en el móvil. */
@Composable
private fun Split(art: @Composable () -> Unit, words: @Composable ColumnScope.() -> Unit) {
    if (LocalKit.current.wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 48.dp), content = words); art() }
    else Column { art(); Spacer(Modifier.height(30.dp)); words() }
}

@Composable
private fun Figures(l: List<Pair<String, String>>, modifier: Modifier = Modifier) = Row(modifier, horizontalArrangement = Arrangement.spacedBy(size(26, 44).dp)) {
    l.forEach { (v, t) -> Column { Text(v, color = Color.White, fontSize = size(24, 34).sp, fontWeight = FontWeight.Black); Text(t, color = Soft, fontSize = size(13, 15).sp) } }
}

/** Segundos que lleva abierta la pantalla, para lo que se mueve despacio. */
@Composable
private fun seconds(): State<Float> {
    val s = remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) { val t0 = withFrameNanos { it }; while (true) { withFrameNanos { s.value = (it - t0) / 1e9f }; delay(12) } }
    return s
}

private fun square(i: ImageBitmap): Pair<IntOffset, IntSize> {
    val cut = if (i.width > i.height * 1.2f) (i.height * 0.74f).toInt() else minOf(i.width, i.height)
    return IntOffset((i.width - cut) / 2, (i.height - cut) / 2) to IntSize(cut, cut)
}

/** Una pared inclinada con las portadas de tu año, que pasa despacio por detrás. */
@Composable
private fun CoverWall(covers: List<ImageBitmap>) {
    if (covers.isEmpty()) return
    val t = seconds()
    val seen by animateFloatAsState(1f, tween(1200), label = "wall")
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = seen }) {
        val rows = if (size.width > size.height) 5 else 8
        val side = size.height * 1.5f / rows; val gap = side * 0.08f; val cols = (size.width * 1.7f / side).toInt() + 3
        rotate(-14f) {
            for (y in 0 until rows) {
                val shift = (t.value * side * 0.09f * if (y % 2 == 0) 1 else -1) % (side * covers.size)
                val from = kotlin.math.floor(-shift / side).toInt()
                for (x in from until from + cols) {
                    val i = covers[Math.floorMod(x * 3 + y * 5, covers.size)]; val (o, z) = square(i)
                    val left = x * side + shift - size.width * 0.35f; val up = y * side - size.height * 0.25f
                    val path = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(left, up, left + side - gap, up + side - gap, androidx.compose.ui.geometry.CornerRadius(side * 0.1f))) }
                    clipPath(path) { drawImage(i, o, z, IntOffset(left.toInt(), up.toInt()), IntSize((side - gap).toInt() + 1, (side - gap).toInt() + 1), alpha = 0.55f, filterQuality = FilterQuality.Medium) }
                }
            }
        }
        // Se oscurece hacia donde está el texto
        drawRect(Color.Black.copy(alpha = 0.42f))
        if (size.width > size.height) drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.72f), 0.55f to Color.Black.copy(alpha = 0.35f), 1f to Color.Transparent))
        else drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.25f), 0.5f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.3f)))
    }
}

// ------------------------------------------------------------------ Pantallas

@Composable
private fun Intro(t: YearTale, covers: List<ImageBitmap>, width: Dp) = Column {
    val kit = LocalKit.current
    YearBig(tr("Tu año"), size(44, 60), Modifier.enter(0))
    CoverText("${t.year}", covers, if (kit.wide) minOf(width.value * 0.4f, 430f).sp else with(LocalDensity.current) { (width / 2.6f).toSp() }, kit.font, Modifier.padding(top = 22.dp, bottom = 26.dp).enter(180), 3)
    YearSub(tr("Sube el volumen: esto suena a ti."), Modifier.enter(500), strong = true)
}

@Composable
private fun Minutes(t: YearTale, width: Dp) = Column {
    val n = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(200); n.animateTo(t.minutes.toFloat(), tween(1900, easing = FastOutSlowInEasing)) }
    YearSub(tr("Has escuchado"), Modifier.enter(0), strong = true)
    YearBig(nice(n.value.toLong()), if (LocalKit.current.wide) 230 else (width.value / (nice(t.minutes).length * 0.6f)).toInt().coerceIn(48, 120), Modifier.enter(120), 1)
    YearBig(tr("minutos de música"), size(30, 44), Modifier.enter(250))
    val days = t.minutes / 1440.0; val trips = (t.minutes / 150).toInt()
    if (days >= 1) YearSub(tr("Eso son %.1f días seguidos de música. ").format(LocalKit.current.locale, days).trim() + " " + tr("Te da para ir de Madrid a Barcelona en tren {0} veces.", nice(trips.toLong())), Modifier.padding(top = 14.dp).enter(500))
    Figures(listOf(nice(t.plays.toLong()) to tr("escuchas"), nice(t.songsCount.toLong()) to tr("canciones"), nice(t.artistsCount.toLong()) to tr("artistas")), Modifier.padding(top = size(34, 44).dp).enter(700))
    t.change?.takeIf { it != 0 }?.let { c -> YearSub(if (c > 0) tr("Un {0} % más que el año pasado", nice(c.toLong())) else tr("Un {0} % menos que el año pasado", nice(-c.toLong())), Modifier.padding(top = 26.dp).enter(1000), strong = true) }
}

/** La racha, y un anillo con los días del año que han tenido música. */
@Composable
private fun Rhythm(t: YearTale, side: Dp) {
    val s = t.streak ?: return; val kit = LocalKit.current
    Split({
        val p = remember { Animatable(0f) }
        LaunchedEffect(Unit) { delay(300); p.animateTo(1f, tween(1500, easing = FastOutSlowInEasing)) }
        val part = (t.days.size / t.passed.coerceAtLeast(1).toFloat()).coerceAtMost(1f)
        Box(Modifier.enter(150).size(side), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = this.size.minDimension * 0.075f; val o = Offset(w / 2, w / 2); val z = Size(this.size.width - w, this.size.height - w)
                drawArc(Color.White.copy(alpha = 0.12f), 0f, 360f, false, o, z, style = Stroke(w))
                drawArc(kit.accent, -90f, 360f * part * p.value, false, o, z, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                YearBig("${(t.days.size * p.value).toInt()}", size(64, 96), lines = 1)
                YearSub(tr("de {0} días con música", t.passed))
            }
        }
    }) {
        YearSub(tr("Tu racha más larga"), Modifier.enter(0), strong = true)
        YearBig(tr("{0} días seguidos", s.days), size(44, 76), Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
        YearSub(tr("Del {0} al {1} no faltó música ni un día.", date(s.from), date(s.to)), Modifier.enter(350))
        val name = java.time.DayOfWeek.of(t.weekday).getDisplayName(TextStyle.FULL, kit.locale)
        YearSub(tr("Y tu día de la semana es el {0}.", name), Modifier.padding(top = 8.dp).enter(500))
    }
}

/** Quién mandó cada mes. */
@Composable
private fun Months(t: YearTale) = Column(Modifier.fillMaxWidth()) {
    val kit = LocalKit.current; val names = monthsIn(kit.locale, TextStyle.FULL); val cols = if (kit.wide) 6 else 3
    YearBig(tr("Tu año, mes a mes"), size(38, 64), Modifier.padding(bottom = size(20, 34).dp).enter(0), 2)
    Column(verticalArrangement = Arrangement.spacedBy(size(14, 26).dp)) {
        (0 until 12).chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(size(12, 20).dp)) {
                row.forEach { m ->
                    val a = t.monthly[m]
                    Column(Modifier.weight(1f).pop(200 + m * 90), horizontalAlignment = Alignment.CenterHorizontally) {
                        val pic = Modifier.fillMaxWidth(if (kit.wide) 0.86f else 0.74f).aspectRatio(1f)
                        if (a == null) Box(pic.clip(CircleShape).background(Color.White.copy(alpha = 0.07f))) else kit.cover(a.song.thumbnailUrl, pic, CircleShape)
                        Text(names[m], color = Soft, fontSize = size(12, 14).sp, modifier = Modifier.padding(top = 7.dp))
                        Text(a?.name ?: "—", color = Color.White, fontSize = size(13, 17).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** El nombre en grande y su portada, que respira. */
@Composable
private fun Hero(label: String, name: String, detail: String, cover: String, side: Dp, round: Boolean, more: (@Composable () -> Unit)? = null) = Split({ Alive(cover, side, if (round) CircleShape else RoundedCornerShape(28.dp)) }) {
    YearSub(label, Modifier.enter(0), strong = true)
    YearBig(name, fit(name), Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
    YearSub(detail, Modifier.enter(350))
    if (more != null) Box(Modifier.padding(top = size(22, 34).dp).enter(600)) { more() }
}

/** Una portada en grande, con vida y un halo alrededor. */
@Composable
private fun Alive(cover: String, side: Dp, shape: Shape) {
    val t = seconds()
    Box(Modifier.pop(120).size(side), contentAlignment = Alignment.Center) {
        if (shape == CircleShape) Canvas(Modifier.fillMaxSize()) {
            for (k in 0..2) { val p = (t.value / 4.5f + k / 3f) % 1f; drawCircle(Color.White.copy(alpha = 0.16f * (1 - p)), this.size.minDimension / 2 * (0.9f + 0.28f * p), style = Stroke(2.dp.toPx())) }
        }
        Box(Modifier.fillMaxSize(if (shape == CircleShape) 0.9f else 1f).clip(shape)) { LocalKit.current.cover(cover, Modifier.fillMaxSize(), shape); LocalKit.current.moving(cover) }
    }
}

/** Los cinco primeros, del quinto al primero. */
@Composable
private fun Tops(title: String, rows: List<YearTale.Star>) {
    val kit = LocalKit.current
    val list: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(size(14, 16).dp)) {
            rows.forEachIndexed { i, x ->
                val big = i == 0; val pic = if (big) size(96, 116) else size(60, 68); val col = size(96, 116)
                Row(Modifier.fillMaxWidth().enter(150 + (rows.size - 1 - i) * 420), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(col.dp), contentAlignment = Alignment.Center) { kit.cover(x.song.thumbnailUrl, Modifier.size(pic.dp), CircleShape) }
                    Column(Modifier.weight(1f).padding(start = size(16, 22).dp)) {
                        Text(x.name, color = Color.White, fontSize = (if (big) size(26, 34) else size(18, 21)).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(nice(x.minutes) + " min", color = Soft, fontSize = (if (big) size(15, 17) else size(13, 15)).sp)
                    }
                    Text("${i + 1}", color = Color.White.copy(alpha = if (big) 1f else 0.45f), fontSize = (if (big) size(40, 56) else size(24, 30)).sp, fontWeight = FontWeight.Black)
                }
            }
        }
    }
    if (kit.wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { YearBig(title, 72, Modifier.weight(0.8f).padding(end = 32.dp).enter(0)); list(Modifier.weight(1.2f)) }
    else Column(Modifier.fillMaxWidth()) { YearBig(title, 46, Modifier.padding(bottom = 24.dp).enter(0)); list(Modifier) }
}

/** De la quinta a la segunda, cada una con su trozo sonando. */
@Composable
private fun Countdown(t: YearTale, step: Int, side: Dp) {
    val kit = LocalKit.current
    AnimatedContent(step, Modifier.fillMaxWidth(), label = "count", transitionSpec = { (fadeIn(tween(380, 120)) + scaleIn(tween(520, easing = FastOutSlowInEasing), 0.86f)) togetherWith (fadeOut(tween(200)) + scaleOut(tween(300), 1.1f)) }) { i ->
        val place = COUNTED + 1 - i; val (s, n) = t.topSongs[place - 1]
        Split({
            Box(Modifier.size(side)) {
                kit.cover(s.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(size(24, 28).dp))
                YearBig("$place", size(150, 230), Modifier.align(Alignment.BottomEnd).offset(x = size(14, 34).dp, y = size(46, 70).dp), 1)
            }
        }) {
            YearSub(tr("Tus canciones, cuenta atrás"), strong = true)
            YearBig(s.title, fit(s.title), Modifier.padding(top = 6.dp, bottom = 10.dp))
            YearSub(s.artist + "\n" + tr("Sonó {0}", times(n)))
        }
    }
}

/** ¿Cuál es la del año? Está sonando; se toca una de las cuatro. */
@Composable
private fun Guess(w: YearWalk, width: Dp, height: Dp) {
    val kit = LocalKit.current; val right = w.tale.topSongs.first().first
    LaunchedEffect(w.picked) { if (w.picked != null) { w.told = true; delay(2600); if (w.now == YearPage.GUESS) w.next() } }
    Column(Modifier.fillMaxWidth()) {
        YearSub(tr("Está sonando tu canción del año"), Modifier.enter(0), strong = true)
        YearBig(when { !w.told -> tr("¿Cuál es?"); w.picked == null || w.picked == right.id -> if (w.picked == null) tr("¡Era esta!") else tr("¡Esa es!"); else -> tr("Casi… era esta") }, size(48, 84), Modifier.padding(top = 4.dp, bottom = size(22, 34).dp).enter(150), 1)
        val gap = size(14, 24).dp; val cols = if (kit.wide) 4 else 2
        val side = minOf((width - gap * (cols - 1)) / cols, if (kit.wide) height * 0.52f else (height - 250.dp) / 2 - 44.dp)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            w.tale.guess.chunked(cols).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEachIndexed { i, s ->
                        val good = s.id == right.id
                        val dim by animateFloatAsState(if (w.told && !good) 0.28f else 1f, tween(400), label = "dim")
                        val grow by animateFloatAsState(if (w.told && good) 1.04f else 1f, tween(400), label = "grow")
                        Column(Modifier.width(side).pop(300 + (r * cols + i) * 120)) {
                            val shape = RoundedCornerShape(size(18, 22).dp)
                            Box(kit.click(Modifier.size(side).graphicsLayer { alpha = dim; scaleX = grow; scaleY = grow }) { if (!w.told) w.picked = s.id }) {
                                kit.cover(s.thumbnailUrl, Modifier.fillMaxSize(), shape)
                                if (w.told && good) Box(Modifier.fillMaxSize().border(4.dp, kit.accent, shape))
                            }
                            Text(s.title, color = Color.White.copy(alpha = dim), fontSize = size(14, 17).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

/** La canción del año, con lo que se está cantando. */
@Composable
private fun TheSong(s: Song, n: Int, sound: YearSound?, side: Dp) = Split({ Alive(s.thumbnailUrl, side, RoundedCornerShape(28.dp)) }) {
    YearSub(tr("Tu canción del año"), Modifier.enter(0), strong = true)
    YearBig(s.title, fit(s.title), Modifier.padding(top = 6.dp, bottom = 10.dp).enter(200))
    YearSub(s.artist + "\n" + tr("Sonó {0}", times(n)), Modifier.enter(350))
    val line = sound?.takeIf { it.song?.id == s.id && !it.muted }?.line.orEmpty()
    // Sitio fijo: lo demás no salta al cambiar de línea
    Box(Modifier.padding(top = size(18, 34).dp).height(size(62, 96).dp)) {
        AnimatedContent(line, label = "line", transitionSpec = { fadeIn(tween(260, 80)) togetherWith fadeOut(tween(160)) }) { l ->
            Text(l, color = Color.White, fontSize = size(22, 32).sp, lineHeight = size(28, 40).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** La que se repitió sin parar un día: su portada, una y otra vez hacia el fondo. */
@Composable
private fun InLoop(l: YearTale.Loop, side: Dp) {
    val t = seconds(); val kit = LocalKit.current
    Split({
        Box(Modifier.enter(100).size(side), contentAlignment = Alignment.Center) {
            for (k in 5 downTo 0) Box(Modifier.fillMaxSize(0.72f).graphicsLayer {
                val open = (t.value / 1.4f).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) }
                rotationZ = k * 11f * open + sin(t.value * 0.5f) * k * 1.6f; val z = 1f + k * 0.055f * open; scaleX = z; scaleY = z; alpha = if (k == 0) 1f else 0.5f - k * 0.075f
            }) { kit.cover(l.song.thumbnailUrl, Modifier.fillMaxSize(), RoundedCornerShape(24.dp)) }
        }
    }) {
        YearSub(tr("Tu día en bucle"), Modifier.enter(0), strong = true)
        YearBig(tr("{0} en un solo día", times(l.times)), size(42, 72), Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
        YearSub(tr("El {0} no podías parar de poner «{1}», de {2}.", date(l.day), l.song.title, l.song.artist), Modifier.enter(350))
    }
}

@Composable
private fun Days(t: YearTale, width: Dp, height: Dp) = Column(Modifier.fillMaxWidth()) {
    val kit = LocalKit.current
    YearSub(tr("Tu mes más musical fue"), Modifier.enter(0), strong = true)
    YearBig(monthsIn(kit.locale, TextStyle.FULL)[t.months.indices.maxBy { t.months[it] }], size(52, 92), Modifier.padding(bottom = size(22, 34).dp).enter(120))
    DayGrid(t.year, t.days, kit.accent, kit.font, kit.wide, monthsIn(kit.locale, TextStyle.SHORT), Modifier.fillMaxWidth().height(if (kit.wide) 190.dp else minOf(width * 1.13f + 88.dp, height * 0.62f)).enter(250))
    t.bestDay?.let { d ->
        Row(Modifier.padding(top = size(10, 26).dp).enter(700), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(end = 12.dp).size(13.dp).clip(RoundedCornerShape(4.dp)).background(kit.accent))
            YearSub(tr("Tu día récord: el {0} de {1}, con {2} minutos", d.dayOfMonth, d.month.getDisplayName(TextStyle.FULL, kit.locale), nice(t.bestDayMinutes)))
        }
    }
}

private val momentText: List<String> get() = listOf(
    tr("Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana."),
    tr("Las tardes son tuyas: es cuando más le das al play."),
    tr("Cuando cae el sol subes el volumen: escuchas sobre todo por la noche."),
    tr("De madrugada, cuando todos duermen, tú sigues escuchando.")
)

@Composable
private fun Moment(t: YearTale, side: Dp) = Split({ HourDial(t.hours, t.momentHours, LocalKit.current.accent, LocalKit.current.font, Modifier.enter(150).size(side)) }) {
    YearSub(tr("Por cómo escuchas, eres"), Modifier.enter(0), strong = true)
    YearBig(momentNames[t.moment].replaceFirstChar { it.uppercase() }, size(50, 84), Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
    YearSub(momentText[t.moment], Modifier.enter(350))
}

/** Cómo escuchas, con tus artistas dando vueltas. */
@Composable
private fun You(t: YearTale, side: Dp) {
    val s = seconds(); val kit = LocalKit.current
    val (name, text) = when (t.kind) {
        YearTale.Kind.LOYAL -> tr("Fidelidad total") to tr("Cuando algo te gusta, te quedas. De cada 100 minutos, {0} fueron para {1}.", t.bond?.percent ?: 0, t.topArtists.first().name)
        YearTale.Kind.LOOP -> tr("Alma de bucle") to tr("Una buena canción se pone otra vez. Y otra. De media, cada una te ha sonado {0} veces.", t.plays / t.songsCount.coerceAtLeast(1))
        YearTale.Kind.EXPLORER -> tr("Mente curiosa") to tr("Siempre buscando algo más: este año han llegado {0} artistas nuevos a tu vida.", nice(t.newArtists.toLong()))
        YearTale.Kind.MARATHON -> tr("Música sin parar") to tr("Los días que le das al play, son {0} minutos de media. La vida con banda sonora.", nice(t.minutes / t.days.size.coerceAtLeast(1)))
        YearTale.Kind.OWL -> tr("Vida nocturna") to tr("Mientras el resto duerme, tu música sigue encendida.")
        YearTale.Kind.ALL -> tr("De todo un poco") to tr("{0} canciones de {1} artistas: no te casas con nadie.", nice(t.songsCount.toLong()), nice(t.artistsCount.toLong()))
    }
    val ring = remember(t) { (t.topArtists.drop(1).map { it.song.thumbnailUrl } + t.monthly.mapNotNull { it?.song?.thumbnailUrl } + t.covers).distinct().filter { it != t.topArtists.firstOrNull()?.song?.thumbnailUrl }.take(9) }
    Split({
        Box(Modifier.enter(100).size(side), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { for (r in listOf(0.29f, 0.43f)) drawCircle(Color.White.copy(alpha = 0.13f), this.size.minDimension * r, style = Stroke(1.5.dp.toPx())) }
            t.topArtists.firstOrNull()?.let { kit.cover(it.song.thumbnailUrl, Modifier.pop(150).size(side * 0.34f), CircleShape) }
            ring.forEachIndexed { i, url ->
                val inner = i < 3; val n = if (inner) minOf(3, ring.size) else ring.size - 3; val k = if (inner) i else i - 3
                Box(Modifier.graphicsLayer {
                    val a = (k / n.toFloat()) * 2 * PI + s.value * (if (inner) 0.16 else -0.1) + if (inner) 0.0 else 0.5
                    val r = side.toPx() * if (inner) 0.29f else 0.43f
                    translationX = (cos(a) * r).toFloat(); translationY = (sin(a) * r).toFloat()
                }) { kit.cover(url, Modifier.pop(300 + i * 90).size(side * if (inner) 0.145f else 0.13f), CircleShape) }
            }
        }
    }) {
        YearSub(tr("Lo tuyo este año"), Modifier.enter(0), strong = true)
        YearBig(name, fit(name), Modifier.padding(top = 6.dp, bottom = 12.dp).enter(200))
        YearSub(text, Modifier.enter(350))
        if (t.newArtists > 0 && t.kind != YearTale.Kind.EXPLORER) YearSub(if (t.newArtists == 1) tr("Y te has abierto a un artista nuevo.") else tr("Y te has abierto a {0} artistas nuevos.", nice(t.newArtists.toLong())), Modifier.padding(top = 8.dp).enter(550))
    }
}
