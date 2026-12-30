package com.example.mussicbrave.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.mussicbrave.R
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.playback.Teacher
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary
import com.example.mussicbrave.ui.theme.SpotifyTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lo que se ve al llamarla: abajo, en el centro, la burbuja con el logotipo y sus ondas; encima, lo que va entendiendo y lo
 * que contesta. Tocando se quita. [inApp]: dentro de la app, no encima de otra.
 */
@Composable
fun AssistantOverlay(modifier: Modifier = Modifier, inApp: Boolean = true) {
    val state = Assistant.state; val listening = state == Assistant.State.LISTENING; val working = state == Assistant.State.WORKING
    val says = Assistant.says; val heard = Assistant.heard; val up = listening || working || says.isNotEmpty()
    val now = if (listening) heard.ifEmpty { says.ifEmpty { tr("Te escucho…") } } else says.ifEmpty { heard }
    val idea = remember(up) { assistantIdeas().random().second }
    var text by remember { mutableStateOf("") }; if (up && now.isNotEmpty()) text = now // al irse, que no se quede en blanco
    AnimatedVisibility(up, modifier, enter = fadeIn(tween(180)), exit = fadeOut(tween(320))) {
        if (inApp) BackHandler(listening || working) { Assistant.cancel() }
        Column(
            Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, onClickLabel = tr("Dejar de escuchar")) { Assistant.cancel() }
                .background(Brush.verticalGradient(0f to Color.Transparent, .16f to Color.Black.copy(alpha = .5f), .34f to Color.Black.copy(alpha = .92f), 1f to Color.Black.copy(alpha = .97f)))
                .navigationBarsPadding().padding(start = 28.dp, end = 28.dp, top = 140.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedContent(text, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) using SizeTransform(clip = false) }, contentAlignment = Alignment.BottomCenter, label = "dice") {
                Text(it, color = Color.White, fontSize = if (it.length < 60) 23.sp else 18.sp, lineHeight = if (it.length < 60) 29.sp else 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (!listening || heard.isNotEmpty()) "" else if (says.isEmpty()) idea else tr("Dilo ahora, sin llamarla otra vez"),
                color = SpotifyTextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp).heightIn(min = 20.dp)
            )
            Bubble(if (listening) BubbleMood.LISTENS else if (working && says.isEmpty()) BubbleMood.THINKS else if (working) BubbleMood.TALKS else BubbleMood.CALM, Modifier.size(190.dp)) { Assistant.level }
        }
    }
}

/** La misma burbuja encima de otras apps o de la pantalla de inicio, en una ventana abajo. Hace falta el permiso [allowed]. */
class AssistantWindow(private val context: Context) : LifecycleOwner, SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: ComposeView? = null

    fun show() {
        if (view != null) return
        life.currentState = Lifecycle.State.RESUMED
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(this@AssistantWindow); setViewTreeSavedStateRegistryOwner(this@AssistantWindow)
            setContent { SpotifyTheme { Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { AssistantOverlay(inApp = false) } } }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, (480 * context.resources.displayMetrics.density).toInt(),
            @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM; if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0; title = "AgommMusic" }
        if (runCatching { windows.addView(v, params) }.isSuccess) view = v
    }

    fun hide() { view?.let { v -> runCatching { windows.removeViewImmediate(v) }; v.disposeComposition(); view = null; life.currentState = Lifecycle.State.CREATED } }

    companion object {
        fun allowed(c: Context): Boolean = Settings.canDrawOverlays(c)
        /** La página de Android donde se da ese permiso. */
        fun ask(c: Context) = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.packageName))
    }
}

/** Lo que se le puede pedir, con ejemplos. */
fun assistantIdeas() = listOf(
    Ico.MusicNote to tr("«Pon Columbia de Quevedo y sube el volumen»"), Ico.QueueMusic to tr("«Pon mi playlist del gimnasio en aleatorio»"), Ico.Album to tr("«Pon el último disco de Rosalía»"),
    Ico.Autorenew to tr("«Pon algo alegre» y, si no te gusta, «pon otra lista»"), Ico.History to tr("«¿Qué ha sonado antes?»"), Ico.RemoveCircleOutline to tr("«Quita Columbia de Verano» o «de la cola»"),
    Ico.VolumeUp to tr("«Volumen al 40» o «no se oye nada»"), Ico.SkipNext to tr("«Siguiente», «para», «sigue» o «desde el principio»"), Ico.Favorite to tr("«Me gusta» o «pon mis me gusta»"),
    Ico.PlaylistAdd to tr("«Añádela a la playlist Verano» o «pon Columbia después»"), Ico.Shuffle to tr("«Pon el aleatorio» o «repite esta canción»"), Ico.Radio to tr("«Pon algo parecido» o «más de este artista»"),
    Ico.PushPin to tr("«Fija la playlist Verano» o «10 minutos más»"), Ico.Bedtime to tr("«Apágate en media hora» o «al acabar la canción»"), Ico.Alarm to tr("«Despiértame a las ocho con Quevedo»"),
    Ico.Search to tr("«¿Qué suena?», «¿de qué disco es?» o «¿cuánto le queda?»"), Ico.Insights to tr("«¿Cuál es mi canción más escuchada?»"), Ico.Lyrics to tr("«Enséñame la letra» o «abre la cola»"),
    Ico.Person to tr("«¿Quién es este artista?» o «sigue a este artista»"), Ico.PlaylistPlay to tr("«¿Cuáles son las próximas canciones?»"), Ico.LibraryMusic to tr("«¿En qué playlist está esta canción?»"),
    Ico.Radio to tr("«Pon la radio Los 40» o «guarda esta emisora»"),
    Ico.Album to tr("«Ponla en directo» o «otras versiones de esta canción»"),
    Ico.Bookmark to tr("«Guarda este momento» o «enséñame mis momentos»"), Ico.Speed to tr("«Más lenta» o «repite los últimos 20 segundos»"),
    Ico.Chorus to tr("«Solo los estribillos» o «ve al estribillo»"), Ico.Discover to tr("«Quiero descubrir música nueva» o «sorpréndeme»"),
    Ico.Edit to tr("«Apunta que me recuerda a Ana» o «lee mi nota»"), Ico.Snooze to tr("«Dame un descanso de esta canción»"), Ico.History to tr("«Pon lo que escuchaba hace un año»"),
    Ico.Person to tr("«¿Quién la ha escrito?» o «¿quién la ha producido?»"), Ico.Mic to tr("«Modo karaoke» o «sube el tono»"),
    Ico.Lyrics to tr("«Pon la letra flotante»"),
    Ico.Mic to tr("«Sigue con el pódcast»"), Ico.Download to tr("«Descarga esta canción»"), Ico.Share to tr("«Comparte esta canción»"),
    Ico.Palette to tr("«Pon la app en azul»"), Ico.Tune to tr("«Quita el fundido» o «activa la sesión privada»"), Ico.Restore to tr("«Deshaz eso»"), Ico.AutoAwesome to tr("«Cuéntame un chiste»")
)

enum class BubbleMood { CALM, LISTENS, THINKS, TALKS }

/** La burbuja con el logotipo de la app. Escuchando, las ondas crecen con la voz ([level], de 0 a 1). */
@Composable
fun Bubble(mood: BubbleMood, modifier: Modifier = Modifier, level: () -> Float) {
    val clock = rememberInfiniteTransition(label = "burbuja").animateFloat(0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "ondas")
    val voice = animateFloatAsState(if (mood == BubbleMood.LISTENS) level() else 0f, spring(dampingRatio = .7f, stiffness = 260f), label = "voz")
    val rings = animateFloatAsState(if (mood == BubbleMood.LISTENS) 1f else 0f, tween(400), label = "aros"); val thinks = animateFloatAsState(if (mood == BubbleMood.THINKS) 1f else 0f, tween(250), label = "piensa")
    val talks = animateFloatAsState(if (mood == BubbleMood.TALKS) 1f else 0f, tween(300), label = "habla")
    val logo = ImageBitmap.imageResource(R.drawable.agomm_logo); val color = SpotifyGreen; val path = remember { Path() }
    Canvas(modifier) {
        val t = clock.value * 2 * PI.toFloat(); val r = 39.dp.toPx()
        // Hablando no hay micrófono que seguir: sube y baja como quien habla
        val loud = (voice.value + talks.value * (.3f + .16f * sin(17 * t) + .12f * sin(29 * t))).coerceIn(0f, 1.15f)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .3f + .25f * loud), Color.Transparent), center, size.minDimension / 2), size.minDimension / 2)
        // Aros que se alejan, como el sonido
        for (k in 0..2) { val p = (clock.value * 5 + k / 3f) % 1f; drawCircle(color.copy(alpha = rings.value * .5f * (1 - p) * (1 - p)), r + p * 52.dp.toPx(), style = Stroke(1.5.dp.toPx())) }
        // Tres capas que ondulan, cada una a su aire
        for (k in 2 downTo 0) {
            val base = r + (4 + 5 * k).dp.toPx() + loud * (5 + 10 * k).dp.toPx(); val swing = (1.1f + k * .5f + loud * (2.2f + 1.7f * k)).dp.toPx(); val way = if (k == 1) -1 else 1
            path.rewind()
            for (i in 0..WAVE) {
                val a = 2 * PI.toFloat() * i / WAVE; val d = base + swing * (.62f * sin((if (k == 1) 3 else 2) * a + way * (7 + 2 * k) * t) + .38f * sin((if (k == 1) 2 else 3 + k / 2) * a - way * (10 - k) * t))
                val x = center.x + d * cos(a); val y = center.y + d * sin(a); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close(); drawPath(path, lerp(color, Color.White, .12f * (2 - k)).copy(alpha = .5f - .14f * k))
        }
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF2B2B2B), Color(0xFF050505)), center.y - r, center.y + r), r)
        drawCircle(Color.White.copy(alpha = .16f), r - .5.dp.toPx(), style = Stroke(1.dp.toPx()))
        // El dibujo del logotipo está un poco a la derecha y abajo: se centra. El negro no tapa el brillo de la burbuja
        val side = r * 1.7f; drawImage(logo, dstOffset = IntOffset((center.x - side * .55f).roundToInt(), (center.y - side * .548f).roundToInt()), dstSize = IntSize(side.roundToInt(), side.roundToInt()), blendMode = BlendMode.Screen)
        if (thinks.value > 0f) drawArc(color.copy(alpha = thinks.value), 360 * ((clock.value * 11) % 1f), 100f, false, center - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}

private const val WAVE = 96

/** Pide permiso para el micrófono y, con él, hace [then]; si no lo dan, lo dice y hace [without]. */
@Composable
fun rememberMic(without: () -> Unit = {}, then: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) then() else { Toast.makeText(context, tr("Sin permiso para usar el micrófono no puede oírte"), Toast.LENGTH_LONG).show(); without() }
    }
    return { if (Assistant.allowed(context)) then() else launcher.launch(Manifest.permission.RECORD_AUDIO) }
}

/** Enseñarle a reconocer su nombre con la voz de quien la va a llamar. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TeachSheet(onDismiss: () -> Unit) = SpotifySheet(onDismiss, scrolls = true) { dismiss ->
    val context = LocalContext.current
    val teacher = remember { Teacher(context) }
    val finished = teacher.done
    DisposableEffect(teacher) {
        Assistant.lend(context, true); teacher.start()
        onDispose { teacher.stop(); Assistant.lend(context, false) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Bubble(if (finished) BubbleMood.CALM else BubbleMood.LISTENS, Modifier.size(170.dp)) { if (teacher.hearing) .75f else 0f }
        Text(if (finished) tr("Ya reconoce su nombre") else tr("Di «{0}»", Assistant.name), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            when {
                finished -> if (Assistant.carOnly) tr("Di «{0}» en el coche, con Android Auto conectado.", Assistant.name) else if (Assistant.quick(context)) tr("Di «{0}» y, seguido, lo que quieras.", Assistant.name) else tr("Di «{0}», espera el aviso y pide lo que quieras.", Assistant.name)
                teacher.broken -> tr("Otra app está usando el micrófono. Ciérrala y vuelve a probar.")
                teacher.again -> tr("Esa ha sonado distinta. Dilo otra vez, igual que las demás.")
                else -> tr("Cuatro veces, con una pausa entre una y otra. Mejor en un sitio tranquilo.")
            },
            color = SpotifyTextSecondary, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).heightIn(min = 42.dp)
        )
        Row(Modifier.padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(Teacher.NEEDED) { i ->
                val got = i < teacher.count
                Box(Modifier.size(32.dp).clip(CircleShape).background(if (got) SpotifyGreen else Color.White.copy(alpha = 0.12f)), Alignment.Center) {
                    if (got) Icon(Ico.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp)) else Text("${i + 1}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (finished) Button({ dismiss {} }, Modifier.fillMaxWidth().height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)) { Text(tr("Hecho"), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        else Text(tr("Solo guarda cómo suena, no la grabación, y no sale de tu móvil."), color = SpotifyTextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}
