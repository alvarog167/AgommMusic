package com.example.mussicbrave.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.media3.common.Player
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.mussicbrave.LyricLine
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.playback.followLyrics
import com.example.mussicbrave.playback.toSong
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.AppFont
import com.example.mussicbrave.ui.theme.SpotifyTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * «Letra flotante»: el verso que suena, encima de cualquier otra app. Solo sale fuera de AgommMusic, con música y con la
 * pantalla encendida; si no, ni se mira la letra. Se arrastra arriba y abajo y, al tocarla, salen sus botones.
 */
object FloatLyrics {
    private const val PREFS = "float_lyrics"
    private val sizes = listOf(16, 19, 22, 26, 31)
    /** En pausa se queda un rato, por si se sigue. */
    private const val LINGER = 60_000L

    private val wanted = MutableStateFlow(false)
    private val away = MutableStateFlow(true)
    private var started = 0
    private lateinit var app: Application
    private val prefs get() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var on by mutableStateOf(false)
        private set
    private var size by mutableIntStateOf(2)
    val fontSize: Int get() = sizes[size]
    fun canGrow(by: Int) = size + by in sizes.indices
    fun grow(by: Int) { size = (size + by).coerceIn(sizes.indices); prefs.edit().putInt("size", size).apply() }

    fun init(a: Application) {
        app = a; on = prefs.getBoolean("on", false); wanted.value = on; size = prefs.getInt("size", 2).coerceIn(sizes.indices)
        a.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(x: Activity) { started++; away.value = false }
            override fun onActivityStopped(x: Activity) { started = (started - 1).coerceAtLeast(0); away.value = started == 0 }
            override fun onActivityCreated(x: Activity, b: Bundle?) = Unit
            override fun onActivityResumed(x: Activity) = Unit
            override fun onActivityPaused(x: Activity) = Unit
            override fun onActivitySaveInstanceState(x: Activity, b: Bundle) = Unit
            override fun onActivityDestroyed(x: Activity) = Unit
        })
    }

    fun turn(v: Boolean) { on = v; wanted.value = v; prefs.edit().putBoolean("on", v).apply() }

    /** A qué altura se dejó, de 0 (arriba) a 1. */
    internal var height: Float
        get() = prefs.getFloat("y", 0.1f)
        set(v) = prefs.edit().putFloat("y", v.coerceIn(0f, 1f)).apply()

    /** Lo que se ve: el verso y cuántas de sus palabras van ya. */
    internal var line by mutableStateOf<LyricLine?>(null)
    internal var done by mutableIntStateOf(0)
    internal var title by mutableStateOf("")
    internal var playing by mutableStateOf(false)

    /** El verso en el milisegundo [ms], cuántas de sus palabras van ya y cuánto falta para que cambie algo. null: aún no canta. */
    internal fun at(l: Lyrics, ms: Long): Triple<LyricLine?, Int, Long?> {
        val i = l.synced.indexOfLast { it.timeMs <= ms }
        val next = l.synced.getOrNull(i + 1)?.timeMs
        if (i < 0) return Triple(null, 0, next?.minus(ms))
        val x = l.synced[i]
        if (!l.byWord || x.words.isEmpty()) return Triple(x, Int.MAX_VALUE, next?.minus(ms))
        val word = x.words.firstOrNull { it.timeMs > ms }?.timeMs
        return Triple(x, x.words.count { it.timeMs <= ms }, listOfNotNull(word, next).minOrNull()?.minus(ms))
    }

    /** Mientras dure [scope]: la pone y la quita según haga falta. */
    fun watch(context: Context, player: Player, lit: StateFlow<Boolean>, scope: CoroutineScope) = scope.launch {
        combine(wanted, away, lit) { a, b, c -> a && b && c }.distinctUntilChanged().collectLatest { show -> if (show && AssistantWindow.allowed(context)) follow(context, player) }
    }

    private suspend fun follow(context: Context, player: Player) = coroutineScope {
        val window = FloatWindow(context, player); val now = MutableStateFlow(false to false)
        launch {
            // En pausa, al rato se va; vuelve al seguir
            now.collectLatest { (song, plays) ->
                if (song && plays) window.show() else { if (song) delay(LINGER); window.hide() }
                awaitCancellation()
            }
        }
        try {
            followLyrics(player) { item, l ->
                playing = player.isPlaying; now.value = (item != null) to playing
                title = item?.toSong()?.let { it.title + " · " + it.artist }.orEmpty()
                val (x, n, next) = l?.let { at(it, player.currentPosition) } ?: Triple(null, 0, null)
                line = x; done = n; next
            }
        } finally { window.hide() }
    }
}

/** La ventana: la mueve ella misma, mirando dónde está el dedo en la pantalla (dentro de la ventana, se movería con ella y temblaría). */
private class FloatWindow(private val context: Context, private val player: Player) : LifecycleOwner, SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: Frame? = null

    fun show() {
        if (view != null) return
        life.currentState = Lifecycle.State.RESUMED
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP; y = (FloatLyrics.height * tall()).toInt(); title = "AgommMusic" }
        val frame = Frame(params)
        frame.setViewTreeLifecycleOwner(this); frame.setViewTreeSavedStateRegistryOwner(this)
        frame.addView(ComposeView(context).apply { setContent { SpotifyTheme { FloatLyricsView(::toggle, { player.seekToNextMediaItem() }, ::open) { FloatLyrics.turn(false) } } } })
        if (runCatching { windows.addView(frame, params) }.isSuccess) view = frame
    }

    fun hide() { view?.let { v -> runCatching { windows.removeViewImmediate(v) }; view = null; life.currentState = Lifecycle.State.CREATED } }

    private fun tall() = context.resources.displayMetrics.heightPixels
    private fun toggle() { if (player.isPlaying) player.pause() else { player.prepare(); player.play() } }
    private fun open() { runCatching { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    @SuppressLint("ViewConstructor")
    private inner class Frame(private val params: WindowManager.LayoutParams) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var from = 0f; private var top = 0; private var moving = false

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { from = e.rawY; top = params.y; moving = false }
                MotionEvent.ACTION_MOVE -> if (abs(e.rawY - from) > slop) moving = true
            }
            return moving
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                params.y = (top + e.rawY - from).toInt().coerceIn(0, (tall() - height).coerceAtLeast(0))
                runCatching { windows.updateViewLayout(this, params) }
            } else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) FloatLyrics.height = params.y.toFloat() / tall()
            return true
        }
    }
}

/** Ponerla o quitarla. La primera vez Android pregunta si puede salir encima de otras apps. */
@Composable
internal fun floatLyricsSwitch(): (Boolean) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { if (AssistantWindow.allowed(context)) FloatLyrics.turn(true) }
    return { v -> if (!v || AssistantWindow.allowed(context)) FloatLyrics.turn(v) else runCatching { ask.launch(AssistantWindow.ask(context)) } }
}

@Composable
internal fun FloatLyricsView(onToggle: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit, onClose: () -> Unit) {
    var open by remember { mutableStateOf(false) }; var touched by remember { mutableIntStateOf(0) }
    LaunchedEffect(open, touched) { if (open) { delay(4_000); open = false } }
    val shade by animateColorAsState(Color.Black.copy(alpha = if (open) 0.72f else 0f), label = "fondo")
    fun act(f: () -> Unit): () -> Unit = { touched++; f() }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(20.dp)).background(shade)
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = tr("Opciones")) { open = !open }.padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val line = FloatLyrics.line; val size = FloatLyrics.fontSize.toFloat()
        if (line == null || line.text.isBlank()) Outlined(AnnotatedString(if (line == null) FloatLyrics.title else "♪"), size * 0.78f, 1)
        else {
            Outlined(remember(line, FloatLyrics.done) { sung(line, FloatLyrics.done) }, size, 2)
            if (line.alt.isNotBlank()) Outlined(AnnotatedString(line.alt), size * 0.7f, 1)
        }
        AnimatedVisibility(open) {
            Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                Act(Ico.Remove, tr("Letra más pequeña"), FloatLyrics.canGrow(-1), act { FloatLyrics.grow(-1) })
                Act(Ico.Add, tr("Letra más grande"), FloatLyrics.canGrow(1), act { FloatLyrics.grow(1) })
                Act(if (FloatLyrics.playing) Ico.Pause else Ico.PlayArrow, if (FloatLyrics.playing) tr("Pausar") else tr("Reproducir"), true, act(onToggle))
                Act(Ico.SkipNext, tr("Siguiente"), true, act(onNext))
                Act(Ico.OpenInNew, tr("Abrir AgommMusic"), true, onOpen)
                Act(Ico.Close, tr("Quitar la letra flotante"), true, onClose)
            }
        }
    }
}

@Composable
private fun Act(icon: ImageVector, text: String, on: Boolean, onClick: () -> Unit) =
    IconButton(onClick, enabled = on) { Icon(icon, text, tint = Color.White.copy(alpha = if (on) 1f else 0.3f), modifier = Modifier.size(22.dp)) }

/** Lo ya cantado, blanco; lo que falta, más apagado. */
private fun sung(line: LyricLine, done: Int): AnnotatedString {
    if (done >= line.words.size) return AnnotatedString(line.text)
    val head = line.words.take(done).joinToString("") { it.text }.trimEnd()
    val cut = if (line.text.startsWith(head)) head.length else line.words.take(done).sumOf { it.text.trim().length + 1 }.coerceAtMost(line.text.length)
    return buildAnnotatedString {
        append(line.text.substring(0, cut))
        withStyle(SpanStyle(color = Color(0xFFB9BDC4))) { append(line.text.substring(cut)) }
    }
}

/** Texto blanco con borde oscuro: se lee sobre cualquier fondo. */
@Composable
private fun Outlined(text: AnnotatedString, size: Float, lines: Int) {
    val style = TextStyle(fontFamily = AppFont, fontSize = size.sp, lineHeight = (size * 1.18f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.01).em, textAlign = TextAlign.Center)
    Box(contentAlignment = Alignment.Center) {
        Text(AnnotatedString(text.text), maxLines = lines, overflow = TextOverflow.Ellipsis, style = style.copy(color = Color.Black.copy(alpha = 0.8f), drawStyle = Stroke(size * 0.45f, join = StrokeJoin.Round)))
        Text(text, maxLines = lines, overflow = TextOverflow.Ellipsis, style = style.copy(color = Color.White))
    }
}
