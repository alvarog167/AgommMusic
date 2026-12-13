package com.example.mussicbrave.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.bounceClick
import com.example.mussicbrave.ui.components.hiResThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.TextStyle
import java.util.Locale

private val es = Locale.forLanguageTag("es-ES")
private val momentNames = listOf("de mañanas", "de tardes", "de noches", "búho nocturno")
private val momentText = listOf(
    "Lo tuyo es empezar el día con música: tus horas fuertes son por la mañana.",
    "Las tardes son tuyas: es cuando más le das al play.",
    "Cuando cae el sol subes el volumen: escuchas sobre todo por la noche.",
    "De madrugada, cuando todos duermen, tú sigues escuchando."
)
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

/** El año que se enseña: en enero aún el anterior. */
fun recapYear(): Int {
    val d = java.time.LocalDate.now()
    return if (d.monthValue == 1) d.year - 1 else d.year
}

/** Banner de "Tu año" con un brillo que pasa. */
@Composable
fun YearBanner(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "banner")
    val shine by inf.animateFloat(-0.3f, 1.3f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "shine")
    Box(
        modifier.fillMaxWidth().height(96.dp).bounceClick(0.97f, onClick).clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFF4632), Color(0xFFAF2896), Color(0xFF1E3264))))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width * shine
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(x - 120f, 0f), Offset(x + 120f, size.height)))
        }
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 20.dp)) {
            Text("Tu ${recapYear()} ya está aquí", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text("Tu artista y tu canción del año, tus minutos y más →", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
        }
    }
}

/** "Tu <año>": historias a pantalla completa (toca a la derecha/izquierda, mantén para pausar). */
@Composable
fun YearStory(r: TasteEngine.YearRecap, onPlay: (List<Song>, Int, String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var page by remember { mutableIntStateOf(0) }
        var paused by remember { mutableStateOf(false) }
        val progress = remember { Animatable(0f) }
        fun go(p: Int) { page = p.coerceIn(0, PAGES - 1) }
        LaunchedEffect(page, paused) {
            if (paused) return@LaunchedEffect
            if (page == PAGES - 1) { progress.snapTo(1f); return@LaunchedEffect }
            if (progress.value >= 1f) progress.snapTo(0f)
            progress.animateTo(1f, tween(((1f - progress.value) * 8000).toInt(), easing = LinearEasing))
            progress.snapTo(0f)
            go(page + 1)
        }
        val (c1, c2) = pageColors[page]
        val a by animateColorAsState(c1, tween(700), label = "a")
        val b by animateColorAsState(c2, tween(700), label = "b")
        val inf = rememberInfiniteTransition(label = "bg")
        val drift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { paused = true; tryAwaitRelease(); paused = false },
                        onTap = { o -> if (o.x < size.width / 3f) go(page - 1) else if (page < PAGES - 1) go(page + 1) }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.linearGradient(listOf(a, b), Offset(0f, size.height * drift), Offset(size.width, size.height * (1 - drift))))
                val c = Offset(size.width * (0.2f + 0.6f * drift), size.height * 0.25f)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), c, size.minDimension * 0.7f), size.minDimension * 0.7f, c)
            }
            AnimatedContent(page, Modifier.fillMaxSize(), label = "page", transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (fadeIn(tween(450, 120)) + scaleIn(tween(500, 120), 0.92f) + slideInHorizontally(tween(500, easing = FastOutSlowInEasing)) { it / 5 * dir }) togetherWith
                    (fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 6 * dir })
            }) { p ->
                Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 64.dp), contentAlignment = Alignment.Center) {
                    when (p) {
                        0 -> PageIntro(r)
                        1 -> PageMinutes(r)
                        2 -> PageTopArtist(r)
                        3 -> PageTopArtists(r)
                        4 -> PageTopSong(r)
                        5 -> PageTopSongs(r)
                        6 -> PageMonths(r)
                        7 -> PageMoment(r)
                        else -> PageSummary(r, onPlay = { onPlay(r.playlist, 0, "Tus canciones de ${r.year}"); onDismiss() }) { go(0) }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(PAGES) { i ->
                        val f = when { i < page -> 1f; i > page -> 0f; else -> progress.value }
                        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.3f))) {
                            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Color.White))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tu ${r.year}", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).bounceClick(0.9f) { onDismiss() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, "Cerrar", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.enter(delayMs: Int, dist: Float = 60f): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delayMs.toLong()); p.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 120f)) }
    return graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1f - p.value) * dist; val s = 0.94f + 0.06f * p.value; scaleX = s; scaleY = s }
}

@Composable
private fun Big(text: String, size: Int = 48, modifier: Modifier = Modifier) =
    Text(text, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Black, lineHeight = (size * 1.05).sp, textAlign = TextAlign.Center, modifier = modifier)

@Composable
private fun Sub(text: String, modifier: Modifier = Modifier) =
    Text(text, color = Color.White.copy(alpha = 0.88f), fontSize = 17.sp, textAlign = TextAlign.Center, lineHeight = 24.sp, modifier = modifier)

private fun n(v: Int) = "%,d".format(es, v)

@Composable
private fun PageIntro(r: TasteEngine.YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Sub("AgommMusic presenta", Modifier.enter(0))
    val inf = rememberInfiniteTransition(label = "pulse")
    val pulse by inf.animateFloat(1f, 1.05f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Big("Tu\n${r.year}", 96, Modifier.enter(250, 100f).graphicsLayer { scaleX = pulse; scaleY = pulse })
    Sub("Lo que más ha sonado en tu año, en el móvil y en el PC", Modifier.enter(700))
}

@Composable
private fun PageMinutes(r: TasteEngine.YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val s = r.stats
    Sub("Este año has escuchado", Modifier.enter(0))
    val v = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(300); v.animateTo(s.minutes.toFloat(), tween(2200, easing = FastOutSlowInEasing)) }
    Big(n(v.value.toInt()), 76, Modifier.enter(200, 80f))
    Big("minutos", 32, Modifier.enter(400))
    val days = s.minutes / 1440.0
    Sub((if (days >= 1) "Eso son %.1f días seguidos de música. ".format(es, days) else "") +
        "${n(s.plays)} escuchas de ${n(s.distinctSongs)} canciones y ${n(s.distinctArtists)} artistas.", Modifier.enter(1400))
}

@Composable
private fun PageTopArtist(r: TasteEngine.YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
    val top = r.stats.topArtists.firstOrNull() ?: return@Column Sub("Sin artistas este año")
    Sub("Tu artista del año", Modifier.enter(0))
    val inf = rememberInfiniteTransition(label = "rot")
    val rot by inf.animateFloat(-3f, 3f, infiniteRepeatable(tween(3000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "r")
    Artwork(hiResThumbnail(top.song.thumbnailUrl), Modifier.enter(200, 100f).graphicsLayer { rotationZ = rot }.size(230.dp), CircleShape)
    Big(top.name, 44, Modifier.enter(600))
    Sub("${n(top.minutes)} minutos juntos · ${n(top.plays)} escuchas", Modifier.enter(900))
}

@Composable
private fun PageTopArtists(r: TasteEngine.YearRecap) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Big("Tus artistas top", 38, Modifier.enter(0).fillMaxWidth())
    Spacer(Modifier.height(6.dp))
    r.stats.topArtists.forEachIndexed { i, a ->
        Row(Modifier.enter(250 + i * 180), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(40.dp))
            Artwork(a.song.thumbnailUrl, Modifier.size(56.dp), CircleShape)
            Text(a.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 14.dp))
            Text("${n(a.minutes)} min", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        }
    }
}

@Composable
private fun PageTopSong(r: TasteEngine.YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    val top = r.stats.topSongs.firstOrNull() ?: return@Column Sub("Sin canciones este año")
    Sub("Tu canción del año", Modifier.enter(0))
    val inf = rememberInfiniteTransition(label = "bob")
    val bob by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    Artwork(hiResThumbnail(top.song.thumbnailUrl), Modifier.enter(200, 100f).graphicsLayer { translationY = bob * -14f }.size(250.dp), RoundedCornerShape(12.dp))
    Big(top.song.title, 34, Modifier.enter(600))
    Sub(top.song.artist, Modifier.enter(800))
    Sub("Sonó ${top.plays} ${if (top.plays == 1) "vez" else "veces"}", Modifier.enter(1100))
}

@Composable
private fun PageTopSongs(r: TasteEngine.YearRecap) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Big("Tus canciones top", 38, Modifier.enter(0).fillMaxWidth())
    Spacer(Modifier.height(6.dp))
    r.stats.topSongs.take(5).forEachIndexed { i, st ->
        Row(Modifier.enter(250 + i * 180), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(40.dp))
            Artwork(st.song.thumbnailUrl, Modifier.size(56.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(st.song.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(st.song.artist, color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("${st.plays}×", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        }
    }
}

@Composable
private fun PageMonths(r: TasteEngine.YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    val best = r.months.indices.maxBy { r.months[it] }
    Sub("Tu mes más musical fue", Modifier.enter(0))
    Big(java.time.Month.of(best + 1).getDisplayName(TextStyle.FULL, es).replaceFirstChar { it.uppercase() }, 56, Modifier.enter(200, 80f))
    val max = (r.months.maxOrNull() ?: 1).coerceAtLeast(1)
    Row(Modifier.enter(500).height(180.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        r.months.forEachIndexed { i, m ->
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(600L + i * 70); shown = true }
            val h by animateFloatAsState(if (shown) m.toFloat() / max else 0f, tween(900, easing = FastOutSlowInEasing), label = "h")
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(Modifier.fillMaxWidth().fillMaxHeight((h * 0.85f).coerceAtLeast(0.02f)).clip(RoundedCornerShape(4.dp))
                    .background(if (i == best) Color.White else Color.White.copy(alpha = 0.35f)))
                Text(java.time.Month.of(i + 1).getDisplayName(TextStyle.NARROW, es).uppercase(), color = Color.White, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    r.bestDay?.let { d -> Sub("Tu día récord: el ${d.dayOfMonth} de ${d.month.getDisplayName(TextStyle.FULL, es)}, con ${n(r.bestDayMinutes)} minutos", Modifier.enter(1500)) }
}

@Composable
private fun PageMoment(r: TasteEngine.YearRecap) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Sub("Por cómo escuchas, eres", Modifier.enter(0))
    Big(momentNames[r.moment].replaceFirstChar { it.uppercase() }, 54, Modifier.enter(250, 80f))
    Sub(momentText[r.moment], Modifier.enter(700))
    val max = (r.hours.maxOrNull() ?: 1).coerceAtLeast(1)
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(900); grow.animateTo(1f, tween(1200, easing = FastOutSlowInEasing)) }
    val range = listOf(6..11, 12..17, 18..23, 0..5)[r.moment]
    Canvas(Modifier.enter(900).fillMaxWidth().height(110.dp)) {
        val w = size.width / 24f
        r.hours.forEachIndexed { h, m ->
            val bh = size.height * (m.toFloat() / max) * grow.value
            drawRoundRect(Color.White.copy(alpha = if (h in range) 0.95f else 0.35f), Offset(h * w + w * 0.15f, size.height - bh), Size(w * 0.7f, bh), CornerRadius(4f))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text("0 h", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text("12 h", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
        Text("23 h", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

@Composable
private fun PageSummary(r: TasteEngine.YearRecap, onPlay: () -> Unit, again: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Big("Así ha sonado tu ${r.year}", 34, Modifier.enter(0))
        Column(Modifier.enter(200).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.25f)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Artistas top", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            r.stats.topArtists.forEachIndexed { i, a -> Text("${i + 1}  ${a.name}", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(8.dp))
            Text("Canciones top", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            r.stats.topSongs.take(5).forEachIndexed { i, s -> Text("${i + 1}  ${s.song.title}", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(8.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Minutos", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(n(r.stats.minutes), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("Eres", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(momentNames[r.moment], color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        StoryButton("▶  Escuchar Tus canciones de ${r.year}", true, Modifier.enter(500), onPlay)
        StoryButton("Compartir", false, Modifier.enter(650)) { scope.launch { shareYear(context, r) } }
        StoryButton("Volver a verlo", false, Modifier.enter(800), again)
    }
}

@Composable
private fun StoryButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().bounceClick(0.96f, onClick).clip(RoundedCornerShape(50))
        .background(if (primary) Color.White else Color.White.copy(alpha = 0.16f)).padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (primary) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

/** Tarjeta 1080×1920 para compartir (historias de Instagram, WhatsApp…). */
private suspend fun shareYear(context: Context, r: TasteEngine.YearRecap) {
    val uri = runCatching {
        val file = withContext(Dispatchers.IO) { renderYear(context, r) }
        FileProvider.getUriForFile(context, "com.example.mussicbrave.share", file)
    }.getOrNull()
    val text = "Mi ${r.year} en AgommMusic: ${n(r.stats.minutes)} minutos" +
        (r.stats.topArtists.firstOrNull()?.let { ", mi artista del año es ${it.name}" } ?: "")
    val intent = Intent(Intent.ACTION_SEND).apply {
        putExtra(Intent.EXTRA_TEXT, text)
        if (uri != null) { type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) } else type = "text/plain"
    }
    context.startActivity(Intent.createChooser(intent, "Compartir tu ${r.year}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun renderYear(context: Context, r: TasteEngine.YearRecap): File {
    val w = 1080; val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
        shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), intArrayOf(0xFF1ED760.toInt(), 0xFF1E3264.toInt(), 0xFF0B0B0B.toInt()), null, Shader.TileMode.CLAMP)
    })
    val black = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    fun p(size: Float, alpha: Int = 255, bold: Boolean = true) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(alpha, 255, 255, 255); textSize = size; typeface = if (bold) black else Typeface.DEFAULT }
    fun fit(t: String, paint: Paint, max: Float): String {
        if (paint.measureText(t) <= max) return t
        var s = t
        while (s.isNotEmpty() && paint.measureText("$s…") > max) s = s.dropLast(1)
        return "$s…"
    }
    var y = 230f
    c.drawText("Tu ${r.year}", 90f, y, p(170f)); y += 80f
    c.drawText("en AgommMusic", 96f, y, p(50f, 215, false)); y += 170f
    c.drawText("ARTISTAS TOP", 96f, y, p(40f, 190)); y += 80f
    r.stats.topArtists.forEachIndexed { i, a -> c.drawText(fit("${i + 1}  ${a.name}", p(58f), 900f), 96f, y, p(58f)); y += 82f }
    y += 60f
    c.drawText("CANCIONES TOP", 96f, y, p(40f, 190)); y += 80f
    r.stats.topSongs.take(5).forEachIndexed { i, s -> c.drawText(fit("${i + 1}  ${s.song.title}", p(58f), 900f), 96f, y, p(58f)); y += 82f }
    y = h - 330f
    c.drawText("MINUTOS", 96f, y, p(40f, 190)); c.drawText("ERES", 600f, y, p(40f, 190)); y += 110f
    c.drawText(n(r.stats.minutes), 96f, y, p(110f)); c.drawText(fit(momentNames[r.moment], p(66f), 420f), 600f, y - 10f, p(66f))
    val brand = p(44f)
    c.drawCircle(114f, h - 115f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1ED760.toInt() })
    c.drawText("AgommMusic", 150f, h - 100f, brand)
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val f = File(dir, "agommmusic_${r.year}_${System.currentTimeMillis()}.png")
    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return f
}
